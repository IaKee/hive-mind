param(
    [string]$OutputDir = "$PSScriptRoot\..\docs\wiki\assets\screenshots",
    [switch]$KeepStaging
)

$ErrorActionPreference = "Stop"
$RepoRoot = (Resolve-Path "$PSScriptRoot\..").Path
$ResolvedOut = [System.IO.Path]::GetFullPath($OutputDir)
$WikiAssetsDir = Split-Path -Parent $ResolvedOut
$StagingRoot = Join-Path $RepoRoot "build\wiki-screenshots-staging"
$UiStaging = Join-Path $StagingRoot "ui"
$HudStaging = Join-Path $StagingRoot "hud"

if (-not $env:JAVA_HOME) {
    throw "JAVA_HOME is not set. Point `$env:JAVA_HOME to a JDK 25 installation before running this script."
}

New-Item -ItemType Directory -Force -Path $ResolvedOut | Out-Null
New-Item -ItemType Directory -Force -Path $UiStaging | Out-Null
New-Item -ItemType Directory -Force -Path $HudStaging | Out-Null

$BannerSource = Join-Path $RepoRoot "docs\assets\hive-mind-banner.png"
$BannerTarget = Join-Path $WikiAssetsDir "hive-mind-banner.png"
if (Test-Path $BannerSource) {
    Copy-Item -Force -Path $BannerSource -Destination $BannerTarget
}

$UiShots = @(
    "01-settings-1280x720-top.png",
    "menu-01-hives.png",
    "menu-02-my-hive.png",
    "menu-03-create.png",
    "menu-04-manage.png",
    "menu-05-invite.png",
    "menu-06-password.png",
    "menu-07-slots.png",
    "chat-01-join-variants.png",
    "chat-02-hover-tooltip.png",
    "toast-02-link-members.png",
    "toast-04-affinity-partial.png"
)

$HudShots = @(
    "hud-gui2-batch1.png"
)

$env:HIVEMIND_UI_SCREENSHOTS_DIR = $UiStaging
$env:HIVEMIND_HUD_SCREENSHOTS_DIR = $HudStaging

try {
    Push-Location $RepoRoot
    Write-Host "Capturing Wiki screenshots (UI, menus, chat, toasts, and HUD) via runClientGameTest..."
    & "$RepoRoot\gradlew.bat" --no-parallel runClientGameTest
    if ($LASTEXITCODE -ne 0) {
        throw "runClientGameTest failed with exit code $LASTEXITCODE"
    }

    foreach ($file in $UiShots) {
        $src = Join-Path $UiStaging $file
        if (-not (Test-Path $src)) {
            throw "Expected UI screenshot not generated: $src"
        }
        Copy-Item -Force -Path $src -Destination (Join-Path $ResolvedOut $file)
    }

    foreach ($file in $HudShots) {
        $src = Join-Path $HudStaging $file
        if (-not (Test-Path $src)) {
            throw "Expected HUD screenshot not generated: $src"
        }
        Copy-Item -Force -Path $src -Destination (Join-Path $ResolvedOut $file)
    }

    Write-Host "Wiki screenshots saved to ${ResolvedOut}:"
    Get-ChildItem -Path $ResolvedOut -Filter "*.png" | Sort-Object Name | ForEach-Object {
        Write-Host " - $($_.Name) ($($_.Length) bytes)"
    }
} finally {
    Remove-Item Env:HIVEMIND_UI_SCREENSHOTS_DIR -ErrorAction SilentlyContinue
    Remove-Item Env:HIVEMIND_HUD_SCREENSHOTS_DIR -ErrorAction SilentlyContinue
    if (-not $KeepStaging -and (Test-Path $StagingRoot)) {
        Remove-Item -Recurse -Force -Path $StagingRoot -ErrorAction SilentlyContinue
    }
    Pop-Location
}
