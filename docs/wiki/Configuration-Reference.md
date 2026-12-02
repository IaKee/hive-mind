# Configuration Reference

Global server defaults live in **`config/hivemind.properties`** (with automatic `.bak` recovery on startup if the main file is corrupted). Each Hive also holds its own `HiveSettings` overrides editable in-game via the **Hive Mind Hub** (`H` → **Settings**) or `/hivemind settings hive <id>`.

Inside **Settings**, parameters are organized into **4 category sub-tabs**:

### 1. General & Access
Controls onboarding toasts, the Ko-fi link, invite permissions, and global `default` Hive auto-join behavior:

| General & Onboarding | Default World Hive |
| :---: | :---: |
| ![Settings — General & Onboarding](assets/screenshots/settings-01-general-access.png) | ![Settings — Default World Hive](assets/screenshots/settings-01b-general-access-bottom.png) |

### 2. Inventory & XP
Controls Hunger/XP weights, Effects/Advancements sync, the visual Inventory Slot Grid, Shared Storage, hotbar/hands, and armor slots:

| Progression & Equipment | Armor & Slot Rules |
| :---: | :---: |
| ![Settings — Progression & Equipment](assets/screenshots/settings-02-inventory-xp.png) | ![Settings — Armor & Slot Rules](assets/screenshots/settings-02b-inventory-xp-bottom.png) |

### 3. Combat & Death
Controls knockback, friendly pets, `1x`/`nx` multi-member hazard scaling, Creative death exclusions, loot drops, and Communism mode:

| Combat & Hazards | Death Rules |
| :---: | :---: |
| ![Settings — Combat & Hazards](assets/screenshots/settings-03-combat-death.png) | ![Settings — Death Rules](assets/screenshots/settings-03b-combat-death-bottom.png) |

### 4. World & Affinity
Controls Ender Pearls, portals, underwater muffle, mob/cave sound sharing, and the Affinity slider with its live heart-damage preview:

| Teleport & Audio | Cave Sounds & Affinity |
| :---: | :---: |
| ![Settings — Teleport & Audio](assets/screenshots/settings-04-world-affinity.png) | ![Settings — Cave Sounds & Affinity](assets/screenshots/settings-04b-world-affinity-bottom.png) |

> **Singleplayer vs. Dedicated Server:** Changing settings from the main menu's **Options → Hive Mind...** edits your local defaults for Singleplayer/LAN worlds you host. On a dedicated server, configure via `config/hivemind.properties` (plus `/hivemind settings reload`), `/hivemind settings`, or the in-game **Settings** tab as an operator/Leader.

---

## Per-Hive & Global Sharing Settings

| Key | Default | Description |
| --- | ---: | --- |
| `affinity` | `100` | Bond strength from `0` to `100` (`%`). |
| `hungerWeight` | `1.0` | Shared hunger exhaustion multiplier (`0.0–100.0`). |
| `xpWeight` | `1.0` | Shared experience gain multiplier (`0.0–100.0`). |
| `syncEffects` | `true` | Syncs status effects with duration across Hive members. |
| `syncAdvancements` | `true` | Syncs advancement progress across Hive members. |
| `syncHotbar` | `true` | Syncs all 9 hotbar slots (`0–8`) across members. |
| `syncedInventorySlots` | `0-35` | Shared slot mask/list (`all`, `none`, `hotbar`, `main`, or ranges like `0-8,12`). |
| `syncMainHand` | `false` | Syncs selected main-hand item (requires `0–8` shared; no *in-use* propagation). |
| `syncOffHand` | `false` | Syncs the offhand slot. |
| `syncHelmet` | `true` | Syncs the helmet armor slot. |
| `syncChestplate` | `true` | Syncs the chestplate armor slot. |
| `syncLeggings` | `true` | Syncs the leggings armor slot. |
| `syncBoots` | `true` | Syncs the boots armor slot. |
| `sharedStorage` | `false` | Enables remote synchronized containers (chests, barrels, Shulkers, hoppers, dispensers, Ender Chests). |
| `sharedKnockback` | `true` | Propagates knockback across the Hive. |
| `sharedEnderPearl` | `true` | Shares Ender Pearl teleportation. |
| `sharedPortals` | `true` | Shares Nether and End portal travel. |
| `underwaterMuffle` | `true` | Syncs underwater muffled audio effect across members. |
| `sharedMobSounds` | `true` | Replicates nearby mob sounds to teammates. |
| `sharedMobSoundFilter` | `all` | Sound filter: `all`, `hostile`, `neutral`, or `none`. |
| `sharedMobSoundVolume` | `100` | Replicated mob sound volume (`0–100%`) before Affinity scaling. |
| `sharedCaveSounds` | `true` | Replicates cave ambient sounds across the Hive. |
| `friendlyPets` | `true` | Prevents hostility from allied tamed pets. |
| `excludeCreativeFromDeath` | `true` | Excludes Creative-mode players from collective cascade death. |
| `wipeCreativeInventoryOnDeath` | `true` | Controls Creative inventory wipe during collective death. |
| `randomDeathLoot` | `true` | Picks a random death location among dead members for dropped loot. |
| `lavaDamageMode` | `1x` | Multi-member lava damage scaling: `1x` (capped) or `nx` (multiplicative). |
| `underwaterBreathMode` | `1x` | Multi-member underwater air drain scaling: `1x` or `nx`. |
| `dotDamageMode` | `1x` | Multi-member continuous DoT scaling (fire, poison, wither, freezing, cactus, berries, dragon breath): `1x` or `nx`. |
| `comunism` | `false` | Enables the collective starvation rule. |
| `invitePermission` | `leader_only` | Who can invite/approve join requests: `leader_only`, `any_member`, or `admin_only`. |

---

## Global Server-Only Settings (`hivemind.properties`)

| Key | Default | Description |
| --- | ---: | --- |
| `visitorTutorialToasts` | `true` | Shows 4 sequential onboarding tutorial toasts when joining a world/server. |
| `defaultHiveName` | *(blank)* | Base name of the global `default` Hive; blank uses the world name. |
| `defaultHiveJoinMode` | `everyone` | Auto-join rule for new logins into the global Hive (`everyone`, `selected`, `nobody`). |
| `defaultHiveMembers` | *(blank)* | Allowed player names or UUIDs (comma/semicolon/newline separated) when `defaultHiveJoinMode=selected`. |
| `allowNoHive` | `true` | Allows players to leave all Hives into Solo mode. |
| `showKofiButton` | `true` | Shows the voluntary Ko-fi support button in Hive Mind menus. |
| `humorousDeathMessages` | `false` | File-only option; unlocks `death.hivemind.comunism.*` messages when `comunism=true` (not shown in GUI/commands). |
