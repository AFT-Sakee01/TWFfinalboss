param([Parameter(Mandatory)][string]$Jar)
$ErrorActionPreference = 'Stop'
$path = (Resolve-Path -LiteralPath $Jar).Path
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::OpenRead($path)
try {
    function Read-GarrisonEntry([string]$Name) {
        $entry = $zip.GetEntry($Name)
        if ($null -eq $entry -or $entry.Length -eq 0) { throw "Missing $Name" }
        $reader = [IO.StreamReader]::new($entry.Open(),[Text.Encoding]::UTF8)
        try { return $reader.ReadToEnd() } finally { $reader.Dispose() }
    }
    function Confirm-GarrisonEntry([string]$Name) {
        $entry = $zip.GetEntry($Name)
        if ($null -eq $entry -or $entry.Length -eq 0) { throw "Missing $Name" }
    }
    $manifest = Read-GarrisonEntry 'META-INF/MANIFEST.MF'
    if ($manifest -notmatch 'Implementation-Version: (1\.32\.0)\s') { throw 'Unexpected version' }
    $version=$Matches[1]
    if ($version -ne '1.27.0') {
        Confirm-GarrisonEntry 'dev/twf/finalboss/boss/GarrisonCombat$MistPoison.class'
    }
    if ($version -in '1.29.0','1.30.0','1.31.0','1.32.0') {
        Confirm-GarrisonEntry 'dev/twf/finalboss/boss/GpuEffects.class'
        Confirm-GarrisonEntry 'dev/twf/finalboss/weapon/staff/StaffTrace.class'
        foreach ($shader in 'light','crystal') {
            foreach ($ext in 'json','vsh','fsh') {
                Confirm-GarrisonEntry "assets/twffinalboss/shaders/core/knight_$shader.$ext"
            }
        }
        'GPU rendering, both shader sets and staff tracing verified.'
    }
    if ($version -in '1.30.0','1.31.0','1.32.0') {
        Confirm-GarrisonEntry 'dev/twf/finalboss/client/RenderCompat.class'
        foreach ($type in 'MeshSky','QuadBatches','RemixMaterial') {
            Confirm-GarrisonEntry "dev/twf/finalboss/boss/$type.class"
        }
        foreach ($name in 'knight','sigil','target','bolt','ward') {
            Confirm-GarrisonEntry "assets/twffinalboss/textures/entity/remix/$name.png"
            Confirm-GarrisonEntry "assets/twffinalboss/textures/entity/remix/${name}_s.png"
        }
        Confirm-GarrisonEntry 'assets/twffinalboss/textures/entity/garrison_s.png'
        if ($zip.Entries.FullName -match '(^net/vulkanmod/|^com/nvidia/|\.(dll|so|dylib)$|Check\.class$|RendererTrace)') {
            throw 'Unexpected backend dependency or test class in archive'
        }
        'Portable rendering classes and Remix material resources verified.'
    }
    Confirm-GarrisonEntry 'META-INF/neoforge.mods.toml'
    Confirm-GarrisonEntry 'META-INF/accesstransformer.cfg'
    Confirm-GarrisonEntry 'twffinalboss.client.mixins.json'
    Confirm-GarrisonEntry 'dev/twf/finalboss/mixin/GazeboTextMixin.class'
    $entries = $zip.Entries.FullName
    if ($entries -match '(^META-INF/mods.toml|^dev/sakee/|/gametest/|ChunkBoundaryCheck|\.gametest\.mixins|^data/twffinalboss/(advancements|loot_tables)/)') { throw 'Unexpected archive entry' }
    if (@($entries -match '^assets/twffinalboss/textures/item/.+_s\.png$').Count -ne 21) { throw 'Missing LabPBR maps' }
    'NeoForge metadata, client mixin, access transformer and 21 relic/trophy material maps verified.'
    if ($entries -match '(^net/minecraft/|^twilightforest/|GameTests?\.class|[Tt]ests\.class|Smoke\.class|GarrisonCastleChecks\.class)') { throw 'Test code or dependency classes in archive' }
    $resources = @{}
    foreach ($file in $entries -match '\.json$') {
        $resources[$file] = (Read-GarrisonEntry $file | ConvertFrom-Json -AsHashtable)
    }
    foreach ($class in 'GarrisonEliteFx','GarrisonSeals','KnightSeals','SealRewards','SealRewards$Crown','OathCast','OathArt','GarrisonMob','GarrisonKind','GarrisonCombat','GarrisonFx','GarrisonBolt','GarrisonPin','GarrisonBoltRenderer',
           'GarrisonRenderer','GarrisonModelPose','GarrisonModels','GarrisonSites','GarrisonSpawns','GarrisonSite','GarrisonData','KnightRegistry','ApocalypseKnight') {
        Confirm-GarrisonEntry "dev/twf/finalboss/boss/$class.class"
    }
    $assets='assets/twffinalboss'
    $data='data/twffinalboss'
    Confirm-GarrisonEntry "$assets/textures/entity/garrison.png"
    Confirm-GarrisonEntry "$data/damage_type/resonance.json"
    if ('twffinalboss:resonance' -notin $resources['data/minecraft/tags/damage_type/bypasses_shield.json']['values']) { throw 'Missing shield tag' }
    $shapes = $resources["$assets/models/entity/garrison.json"]
    $ids = [ordered]@{
        guard='cracked_halberdier'; hound='briar_hound'; raven='starfeather_raven'; moth='lantern_moth';
        beetle='bell_beetle'; spider='starweaver_matriarch'; bell='crescent_bellkeeper'; forge='sunforge_warden'
        golem='shackle_golem'; jailer='storm_jailer'; beast='rotthorn_beast'
    }
    $total=0
    foreach ($name in $ids.Keys) {
        $id=$ids[$name]
        $cubes=0
        foreach ($bone in $shapes[$name].GetEnumerator()) { $cubes+=$bone.Value.Count }
        if ($cubes -lt 20) { throw "Empty rig $name" }
        $total+=$cubes
        Confirm-GarrisonEntry "$data/loot_table/entities/$id.json"
        foreach ($locale in 'zh_cn','en_us') {
            if (!$resources["$assets/lang/$locale.json"]."entity.twffinalboss.$id") { throw "Missing $locale $id" }
        }
    }
    foreach ($item in 'shuttle_brooch','crescent_pendulum','sunforge_crest','shackle_heart','storm_key','rotthorn_seed') {
        Confirm-GarrisonEntry "$assets/textures/item/$item.png"
        Confirm-GarrisonEntry "$assets/models/item/$item.json"
        foreach ($locale in 'zh_cn','en_us') {
            if (!$resources["$assets/lang/$locale.json"]."item.twffinalboss.$item") { throw "Missing $locale $item" }
        }
    }
    $crown = $resources["$assets/models/item/apocalypse_crown.json"]
    if($crown.elements.Count -lt 10 -or !$crown.display.head){throw 'Missing equip model'}
    foreach($id in 'break_chains','lonely_king','defy_fate'){
        Confirm-GarrisonEntry "$data/advancement/seals/$id.json"
        foreach ($locale in 'zh_cn','en_us'){
            $language = $resources["$assets/lang/$locale.json"]
            if(!$language."advancements.twffinalboss.$id" -or !$language."advancements.twffinalboss.$id.desc" -or !$language.'item.twffinalboss.apocalypse_crown'){throw "Missing $locale advancement $id"}
        }
    }
    "Minecraft 1.21.1 / twffinalboss $version / $(Split-Path $path -Leaf)"
    "$($zip.Entries.Count) entries, $($resources.Count) JSON files. 11 rigs, $total cubes, 11 loot tables, 6 trophies, 3 advancements and 1 crown verified."
} finally {
    $zip.Dispose()
}
"SHA-256 $((Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash)"


