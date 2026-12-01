# Kompiliert die reine Tab-Sichtbarkeits-Logik (ohne Android) zusammen mit den Tests und führt sie aus.
# Voraussetzung: JDK 11+ im PATH (z. B. das OpenJDK aus Unitys Android Build Support).
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$out = Join-Path ([System.IO.Path]::GetTempPath()) 'gwrhub-tabs-tests'
if (Test-Path $out) { Remove-Item -Recurse -Force $out }
New-Item -ItemType Directory -Force $out | Out-Null

$sources = @(
    (Join-Path $root 'Assets/Plugins/Android/TabVisibility.java'),
    (Join-Path $root 'Tests/tabs/TabVisibilityTests.java')
)

& javac -encoding UTF-8 -d $out @sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& java -cp $out com.gwrhub.overlay.TabVisibilityTests
exit $LASTEXITCODE
