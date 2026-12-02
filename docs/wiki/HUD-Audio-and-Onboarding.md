# HUD, Audio & Onboarding

Hive Mind includes visual indicators, synchronized audio cues, join summaries, and optional onboarding cards to keep teammates aware of what is happening across the Hive.

---

## HUD Feed & `TAB` Overlay

* **HUD Feed:** Displays shared damage (left), food/hunger gains (right), and underwater air drain (right) across Hive teammates, including half-heart precision and `xN` overflow indicators for heavy hits (>10 hearts).
* **`TAB` List Indicators:** Shows a colored Hive group bar on the left and active bond percentages (`hunger%`, `effects%`, `damage%`, or a golden honeycomb `100%` badge at full canonical settings) next to each connected player.

| Live Multi-Player HUD Vitals Feed (Damage, Food & Air) | Multi-Player `TAB` Overlay Bond Indicators |
| :---: | :---: |
| ![Live Multi-Player HUD Vitals Feed](assets/screenshots/hud-03-vitals-feed.png) | ![Multi-Player TAB Overlay Bond Indicators](assets/screenshots/hud-02-tab-overlay.png) |

### All 19 Damage Icon Categories

Every damage type maps to a dedicated HUD icon:

| Melee · Projectile · Trident · Mace · Fire | Lava · Drown · Fall · Explosion · Freeze |
| :---: | :---: |
| ![Melee, Projectile, Trident, Mace, Fire](assets/screenshots/hud-gui2-batch1.png) | ![Lava, Drown, Fall, Explosion, Freeze](assets/screenshots/hud-gui2-batch2.png) |

| Starve · Wither · Magic · Lightning · Thorns | Crush · Sonic · Void · Generic |
| :---: | :---: |
| ![Starve, Wither, Magic, Lightning, Thorns](assets/screenshots/hud-gui2-batch3.png) | ![Crush, Sonic, Void, Generic](assets/screenshots/hud-gui2-batch4.png) |

---

## Shared Audio

Each Hive can independently enable or tune:
* **Mob Sounds (`sharedMobSounds`):** Replicates nearby mob audio to Hive members, filterable by `all`, `hostile`, `neutral`, or `none`, with `sharedMobSoundVolume` (`0–100%`) scaled by Affinity.
* **Cave Sounds (`sharedCaveSounds`):** Replicates eerie cave ambient sounds across the group.
* **Underwater Muffle (`underwaterMuffle`):** Syncs underwater muffled audio feedback when Hive members dive.

---

## Join Chat Summary

When joining a world or server, players receive a compact chat summary showing their active Hive, current members, and Affinity. Large member lists are automatically truncated with a hover tooltip showing the full roster.

![Join Chat Summary Variants](assets/screenshots/chat-01-join-variants.png)

![Join Chat Hover Tooltip](assets/screenshots/chat-02-hover-tooltip.png)

---

## Visitor Onboarding Toasts

When `visitorTutorialToasts=true`, new visitors receive up to 4 sequential tutorial toast cards explaining:
1. Active Hive link & members
2. Affinity & shared consequences
3. Shared traits & controls (`H` key)
4. Admin command quick-reference *(only shown to Host/OPs)*

| Link & Members Toast | Partial Affinity Toast |
| :---: | :---: |
| ![Link Members Toast](assets/screenshots/toast-02-link-members.png) | ![Partial Affinity Toast](assets/screenshots/toast-04-affinity-partial.png) |
