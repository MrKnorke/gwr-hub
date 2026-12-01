# Kompiliert die reine Healbot-Logik (Raster-Geometrie, gespeicherte Konfigurationen; ohne Android)
# zusammen mit den Tests und führt sie aus.
# Voraussetzung: JDK 11+ im PATH (z. B. das OpenJDK aus Unitys Android Build Support).
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$out = Join-Path ([System.IO.Path]::GetTempPath()) 'gwrhub-healbot-tests'
if (Test-Path $out) { Remove-Item -Recurse -Force $out }
New-Item -ItemType Directory -Force $out | Out-Null

$sources = @(
    (Join-Path $root 'Assets/Plugins/Android/HealbotGridLayout.java'),
    (Join-Path $root 'Assets/Plugins/Android/HealbotPresets.java'),
    (Join-Path $root 'Tests/healbot/HealbotGridLayoutTests.java'),
    (Join-Path $root 'Tests/healbot/HealbotPresetsTests.java')
)

& javac -encoding UTF-8 -d $out @sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$failed = 0
foreach ($test in @('HealbotGridLayoutTests', 'HealbotPresetsTests')) {
    & java -cp $out "com.gwrhub.overlay.$test"
    if ($LASTEXITCODE -ne 0) { $failed = $LASTEXITCODE }
}
exit $failed
