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
    "menu-00-options-button.png",
    "menu-01-hives.png",
    "menu-01b-hives-password-selected.png",
    "menu-02-my-hive.png",
    "menu-02b-my-hive-requests.png",
    "menu-03-create.png",
    "menu-03b-create-password.png",
    "menu-04-manage.png",
    "menu-04b-confirm-disband.png",
    "menu-05-invite.png",
    "menu-06-password.png",
    "menu-07-slots.png",
    "menu-07b-slots-custom.png",
    "settings-01-general-access.png",
    "settings-02-inventory-xp.png",
    "settings-03-combat-death.png",
    "settings-04-world-affinity.png",
    "hud-02-tab-overlay.png",
    "hud-03-vitals-feed.png",
    "effects-01-inventory-partial.png",
    "effects-02-translucency-multiplayer.png",
    "chat-01-join-variants.png",
    "chat-02-hover-tooltip.png",
    "toast-02-link-members.png",
    "toast-04-affinity-partial.png"
)

$OptionalUiShots = @(
    "settings-01b-general-access-bottom.png",
    "settings-02b-inventory-xp-bottom.png",
    "settings-03b-combat-death-bottom.png",
    "settings-04b-world-affinity-bottom.png"
)

$HudShots = @(
    "hud-gui2-batch1.png",
    "hud-gui2-batch2.png",
    "hud-gui2-batch3.png",
    "hud-gui2-batch4.png"
)

$env:HIVEMIND_UI_SCREENSHOTS_DIR = $UiStaging
$env:HIVEMIND_HUD_SCREENSHOTS_DIR = $HudStaging

try {
    Push-Location $RepoRoot
    Write-Host "Capturing Wiki screenshots (UI, menus, settings tabs, chat, toasts, TAB, and HUD) via runClientGameTest..."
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

    foreach ($file in $OptionalUiShots) {
        $src = Join-Path $UiStaging $file
        $dst = Join-Path $ResolvedOut $file
        if (Test-Path $src) {
            Copy-Item -Force -Path $src -Destination $dst
        } elseif (Test-Path $dst) {
            Remove-Item -Force -Path $dst
        }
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
