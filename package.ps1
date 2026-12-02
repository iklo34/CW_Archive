# Збирає самодостатній застосунок для Windows: target\dist\Archiver\Archiver.exe (Java окремо не потрібна).
# Використання: .\package.ps1 [-Type app-image|msi|exe]; для msi та exe потрібен WiX Toolset.
param([ValidateSet('app-image', 'msi', 'exe')][string]$Type = 'app-image')
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

$jpackage = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\jpackage.exe' } else { $null }
if (-not $jpackage -or -not (Test-Path $jpackage)) {
    $javaHome = (mvn -v | Select-String 'runtime: (.+)$').Matches[0].Groups[1].Value.Trim()
    $jpackage = Join-Path $javaHome 'bin\jpackage.exe'
}
if (-not (Test-Path $jpackage)) { throw "jpackage not found: $jpackage" }

mvn -q clean verify
if ($LASTEXITCODE -ne 0) { throw 'Maven build failed' }

& $jpackage --type $Type --name Archiver --app-version 1.0.0 --vendor 'KPI' `
    --input archiver-ui\target\app --main-jar archiver-ui-1.0.0-SNAPSHOT.jar `
    --main-class ua.kpi.archiver.ui.Launcher --dest target\dist
if ($LASTEXITCODE -ne 0) { throw 'jpackage failed' }
Write-Host "Done: $(Join-Path $PSScriptRoot 'target\dist')"
