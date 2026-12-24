# Check the packaged tables, including the two different Minecraft reference formats.
param([Parameter(Mandatory=$true)][string[]]$Jar)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$expected = @('toll_lance','hoof_greatsword','mirror_buckler','storm_crossbow','eclipse_staff','four_riders_bell',
    'starbound_helmet','sundered_bell_chestplate','stormstride_leggings','thorncrown_boots')

function Read-KnightTable([string]$Name) {
    $entry = $archive.GetEntry("$directory/$Name.json")
    if (!$entry) { throw "Missing table $Name" }
    $reader = [IO.StreamReader]::new($entry.Open())
    try { $reader.ReadToEnd() | ConvertFrom-Json } finally { $reader.Dispose() }
}

function Test-KnightRoll($Pool,[string]$Name,[double]$Chance) {
    $entry = $Pool.entries[0]
    if ($Pool.rolls -ne 1 -or $Pool.entries.Count -ne 1 -or $entry.type -ne 'minecraft:loot_table' -or
        $entry.$reference -ne "twffinalboss:chests/$Name") { throw "Invalid roll for $Name" }
    if ($Chance -eq 1) {
        if ($Pool.conditions) { throw "Unexpected condition on guaranteed roll for $Name" }
    } elseif ($Pool.conditions.Count -ne 1 -or $Pool.conditions[0].condition -ne 'minecraft:random_chance' -or
        [Math]::Abs($Pool.conditions[0].chance - $Chance) -gt 0.000001) { throw "Bad $Name probability" }
}

foreach ($file in $Jar) {
    $archive = [IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $file).Path)
    try {
        $neo = $null -ne $archive.GetEntry('META-INF/neoforge.mods.toml')
        $directory = if ($neo) { 'data/twffinalboss/loot_table/chests' } else { 'data/twffinalboss/loot_tables/chests' }
        $reference = if ($neo) { 'value' } else { 'name' }
        $chest = Read-KnightTable 'apocalypse_knight'
        $bonus = Read-KnightTable 'knight_bonus'
        $gear = Read-KnightTable 'knight_weapon'
        if ($chest.pools.Count -ne 4 -or $bonus.pools.Count -ne 2 -or $gear.pools.Count -ne 1) { throw 'Unexpected pools' }
        if ($chest.pools[0].entries[0].name -ne 'twffinalboss:apocalypse_knight_trophy' -or
            $chest.pools[0].rolls -ne 1 -or $chest.pools[3].rolls.min -ne 2 -or
            $chest.pools[3].rolls.max -ne 4) { throw 'Unexpected trophy or treasure count' }
        Test-KnightRoll $chest.pools[1] 'knight_weapon' 1
        Test-KnightRoll $chest.pools[2] 'knight_bonus' 0.12
        Test-KnightRoll $bonus.pools[0] 'knight_weapon' 1
        Test-KnightRoll $bonus.pools[1] 'knight_weapon' (1/6)
        $pool = $gear.pools[0]
        if ($pool.rolls -ne 1 -or $pool.entries.Count -ne $expected.Count -or $pool.conditions) { throw 'Bad equipment pool' }
        for ($i=0; $i -lt $expected.Count; $i++) {
            $item = $pool.entries[$i]
            if ($item.type -ne 'minecraft:item' -or $item.name -ne "twffinalboss:$($expected[$i])" -or
                ($null -ne $item.weight -and $item.weight -ne 1) -or $item.quality -or $item.conditions) {
                throw "Invalid equipment entry $($i+1)"
            }
        }
        Write-Output "$(Split-Path -Leaf $file) verified 10 equal items, 88/10/2, one trophy and 2-4 treasure rolls"
    } finally { $archive.Dispose() }
}
