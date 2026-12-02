# HUD, Audio & Onboarding

Hive Mind includes visual indicators, synchronized audio cues, join summaries, and optional onboarding cards to keep teammates aware of what is happening across the Hive.

---

## HUD Feed & `TAB` Overlay

* **HUD Feed:** Displays shared damage, food/hunger, and underwater air events at a glance across supported GUI scales.
* **`TAB` List Indicators:** Shows Hive bond indicators next to connected players in the `TAB` overlay.

![HUD Damage Feed Icons](assets/screenshots/hud-gui2-batch1.png)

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
