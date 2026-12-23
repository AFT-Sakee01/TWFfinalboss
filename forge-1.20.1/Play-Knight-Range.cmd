@echo off
setlocal
pushd "%~dp0" || exit /b 1
if not defined GRADLE_USER_HOME set "GRADLE_USER_HOME=%USERPROFILE%\.gradle"
if not defined TWILIGHT_DEV_JAR set "TWILIGHT_DEV_JAR=%GRADLE_USER_HOME%\caches\forge_gradle\deobf_dependencies\curse\maven\the-twilight-forest-227639\5468648_mapped_official_1.20.1\the-twilight-forest-227639-5468648_mapped_official_1.20.1.jar"
if not exist "%TWILIGHT_DEV_JAR%" (
    echo Set TWILIGHT_DEV_JAR to the mapped Twilight Forest 4.3.2508 development jar.
    popd
    pause
    exit /b 1
)
if not defined JAVA_HOME (
    for /d %%J in ("%USERPROFILE%\.jdks\jdk-17*") do if exist "%%~fJ\bin\javac.exe" set "JAVA_HOME=%%~fJ"
)
set "ALSOFT_DRIVERS="
set "RANGE_AUDIO=-PknightRangeAudio"
if /i "%~1"=="--silent" (
    set "ALSOFT_DRIVERS=null"
    set "RANGE_AUDIO="
)
if /i "%~1"=="--pilot" (
    set "RANGE_AUDIO=-PknightRangeAudio -PknightPilot"
    echo Straw pilot. C switches view. V takes control or resumes auto. P toggles free observation.
)
if /i "%~1"=="--demo" (
    set "RANGE_AUDIO=-PknightRangeAudio -PknightDemo"
    echo Free movement and camera. The knight automatically loses health. Press R to change modes.
)
if /i "%~1"=="--orbit" (
    set "RANGE_AUDIO=-PknightRangeAudio -PknightDemo -PknightOrbit"
    echo Orbit showcase. Free movement and camera. Press R to change modes.
)
if /i "%~1"=="--barrage" (
    set "RANGE_AUDIO=-PknightRangeAudio -PknightDemo -PknightBarrage"
    echo Barrage preview. Nine attacks on four moving straw targets. Press R then 6 to restart.
)
if /i "%~1"=="--finale" (
    set "RANGE_AUDIO=-PknightRangeAudio -PknightDemo -PknightFinale"
    echo Last stand. Dodge for thirty seconds after the knight returns. Free camera. No real damage or rewards.
)
if /i "%~1"=="--pace" (
    set "RANGE_AUDIO=-PknightRangeAudio -PknightDemo -PknightPace"
    echo Cross waves on four moving targets. Press R, select an attack, then press T to loop.
)
if /i "%~1"=="--targets" (
    set "RANGE_AUDIO=-PknightRangeAudio -PknightDemo -PknightTargets"
    echo Four moving targets. Press R, select an attack, then press T to loop.
)
if /i "%~1"=="--show" (
    set "RANGE_AUDIO=-PknightRangeAudio -PknightDemo -PknightShow"
    echo Straw targets and 63 skills. Press R then 4 or 5 for air combat. Page Up and Page Down switch phases.
)
if /i "%~1"=="--air" (
    set "RANGE_AUDIO=-PknightRangeAudio -PknightDemo -PknightAir"
    echo Aerial combat. Starting at phase 4. Press R then 5 for the final phase.
)
echo Opening a creative test world at the Twilight Forest final castle.
if "%TWF_KNIGHT_VULKAN%"=="1" set "RANGE_AUDIO=%RANGE_AUDIO% -PknightVulkan"
if /i not "%~1"=="--demo" if /i not "%~1"=="--orbit" if /i not "%~1"=="--show" if /i not "%~1"=="--barrage" if /i not "%~1"=="--targets" if /i not "%~1"=="--air" if /i not "%~1"=="--pace" if /i not "%~1"=="--finale" echo Right-click to fire the loaded crossbow. Press R to choose an attack. Use hotbar slots 1-6 for relics and 9 for an empty hand.
call gradlew.bat --offline --console=plain --max-workers=2 ^
    --project-cache-dir "%LOCALAPPDATA%\TWFfinalboss\knight-1.30.0\cache" ^
    -I "boss-dev\isolated.gradle" -PweaponsOnly=false ^
    -PknightBattle -PknightCastle -PknightRange %RANGE_AUDIO% "-PtwilightDevJar=%TWILIGHT_DEV_JAR%" runClient
set "result=%errorlevel%"
popd
if not "%result%"=="0" pause
exit /b %result%
