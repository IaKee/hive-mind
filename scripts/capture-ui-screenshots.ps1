param(
    [string]$OutputDir = "$PSScriptRoot\..\build\ui-screenshots\en_us"
)

$ErrorActionPreference = "Stop"
$RepoRoot = (Resolve-Path "$PSScriptRoot\..").Path
$ResolvedOut = [System.IO.Path]::GetFullPath($OutputDir)

New-Item -ItemType Directory -Force -Path $ResolvedOut | Out-Null

if (-not $env:JAVA_HOME) {
    throw "JAVA_HOME is not set. Point `$env:JAVA_HOME to a JDK 25 installation before running this script."
}
$env:HIVEMIND_UI_SCREENSHOTS_DIR = $ResolvedOut

try {
    Push-Location $RepoRoot
    Write-Host "Capturing en_us UI, join chat, and onboarding toast screenshots into $ResolvedOut..."
    & "$RepoRoot\gradlew.bat" runClientGameTest
    if ($LASTEXITCODE -ne 0) {
        throw "runClientGameTest failed with exit code $LASTEXITCODE"
    }
    Write-Host "Screenshots captured:"
    Get-ChildItem -Path $ResolvedOut -Filter "*.png" | Sort-Object Name | ForEach-Object {
        Write-Host " - $($_.FullName) ($($_.Length) bytes)"
    }
} finally {
    Remove-Item Env:HIVEMIND_UI_SCREENSHOTS_DIR -ErrorAction SilentlyContinue
    Pop-Location
}
