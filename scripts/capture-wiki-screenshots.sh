#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
OUTPUT_DIR="${1:-$REPO_ROOT/docs/wiki/assets/screenshots}"
WIKI_ASSETS_DIR="$(dirname "$OUTPUT_DIR")"
STAGING_ROOT="$REPO_ROOT/build/wiki-screenshots-staging"
UI_STAGING="$STAGING_ROOT/ui"
HUD_STAGING="$STAGING_ROOT/hud"

if [[ -z "${JAVA_HOME:-}" ]]; then
  echo "JAVA_HOME is not set. Point JAVA_HOME to a JDK 25 installation before running this script." >&2
  exit 1
fi

mkdir -p "$OUTPUT_DIR" "$UI_STAGING" "$HUD_STAGING"

cleanup() {
  if [[ "${KEEP_WIKI_STAGING:-0}" != "1" ]]; then
    rm -rf "$STAGING_ROOT"
  fi
}
trap cleanup EXIT

if [[ -f "$REPO_ROOT/docs/assets/hive-mind-banner.png" ]]; then
  cp -f "$REPO_ROOT/docs/assets/hive-mind-banner.png" "$WIKI_ASSETS_DIR/hive-mind-banner.png"
fi

export HIVEMIND_UI_SCREENSHOTS_DIR="$UI_STAGING"
export HIVEMIND_HUD_SCREENSHOTS_DIR="$HUD_STAGING"

cd "$REPO_ROOT"
echo "Capturing Wiki screenshots (UI, menus, chat, toasts, and HUD) via runClientGameTest..."
if command -v xvfb-run >/dev/null 2>&1 && [[ -z "${DISPLAY:-}" ]]; then
  xvfb-run --auto-servernum --server-args="-screen 0 1280x720x24 +extension GLX +render -noreset" ./gradlew --no-parallel runClientGameTest
else
  ./gradlew --no-parallel runClientGameTest
fi

UI_SHOTS=(
  "menu-00-options-button.png"
  "menu-01-hives.png"
  "menu-01b-hives-password-selected.png"
  "menu-02-my-hive.png"
  "menu-02b-my-hive-requests.png"
  "menu-03-create.png"
  "menu-03b-create-password.png"
  "menu-04-manage.png"
  "menu-04b-confirm-disband.png"
  "menu-05-invite.png"
  "menu-06-password.png"
  "menu-07-slots.png"
  "menu-07b-slots-custom.png"
  "settings-01-general-access.png"
  "settings-02-inventory-xp.png"
  "settings-03-combat-death.png"
  "settings-04-world-affinity.png"
  "hud-02-tab-overlay.png"
  "hud-03-vitals-feed.png"
  "effects-01-inventory-partial.png"
  "effects-02-translucency-multiplayer.png"
  "chat-01-join-variants.png"
  "chat-02-hover-tooltip.png"
  "toast-02-link-members.png"
  "toast-04-affinity-partial.png"
)

OPTIONAL_UI_SHOTS=(
  "settings-01b-general-access-bottom.png"
  "settings-02b-inventory-xp-bottom.png"
  "settings-03b-combat-death-bottom.png"
  "settings-04b-world-affinity-bottom.png"
)

HUD_SHOTS=(
  "hud-gui2-batch1.png"
  "hud-gui2-batch2.png"
  "hud-gui2-batch3.png"
  "hud-gui2-batch4.png"
)

for file in "${UI_SHOTS[@]}"; do
  if [[ ! -f "$UI_STAGING/$file" ]]; then
    echo "Expected UI screenshot not generated: $UI_STAGING/$file" >&2
    exit 1
  fi
  cp -f "$UI_STAGING/$file" "$OUTPUT_DIR/$file"
done

for file in "${OPTIONAL_UI_SHOTS[@]}"; do
  if [[ -f "$UI_STAGING/$file" ]]; then
    cp -f "$UI_STAGING/$file" "$OUTPUT_DIR/$file"
  else
    rm -f "$OUTPUT_DIR/$file"
  fi
done

for file in "${HUD_SHOTS[@]}"; do
  if [[ ! -f "$HUD_STAGING/$file" ]]; then
    echo "Expected HUD screenshot not generated: $HUD_STAGING/$file" >&2
    exit 1
  fi
  cp -f "$HUD_STAGING/$file" "$OUTPUT_DIR/$file"
done

echo "Wiki screenshots saved to $OUTPUT_DIR:"
ls -lh "$OUTPUT_DIR"/*.png
