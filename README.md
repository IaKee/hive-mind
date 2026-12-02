<p align="center">
  <img src="docs/assets/hive-mind-banner.png" alt="Hive Mind — shared inventory, armor, health, hunger, XP, progress, effects, Ender Chest and respawn" width="800">
</p>

# Hive Mind

> **Version: `0.1.0-beta`.** Open beta snapshot for Minecraft `26.3`, including unit tests, server GameTests, Client GameTests, and automated translation validation.

> **Visual note:** the mod icon and cover artwork are **illustrative only** of shared in-game player mechanics.

Hive Mind (formerly *One Inventory, Many Regrets*) is a Fabric mod for Minecraft that turns players in the same **hive group** into a collective mind. A single world or server can run **0 to N hive groups** simultaneously without conflict, and each player belongs to **exactly one hive group at a time** (by design). By default, players without a custom team join the `default` hive; scoreboard teams (`/team`) create separate hive groups. Inventory and several progression states are shared within each hive, while affinity and server options control how much of effects, damage, and resources flows across hive members.

## Implemented Features

- automatic grouping by vanilla scoreboard teams, with a default group (`world` / `default`) for players without a custom team;
- visual Hive management inspired by Simple Voice Chat (press `H` or open it from settings): creation and browsing with `Open`, `Password` (with masking and rate-limit cooldown against repeated attempts), and `Invite Only` modes, expiring invitations with send rate limits, confirmation prompts on destructive actions (leave, leave as last member, kick, transfer leadership, and disband), and persistent leadership (retained even while offline);
- per-Hive authority and server team protection: only the active Hive Leader or a Server Host/OP can view and edit sharing rules; players placed on admin-assigned `/team` teams (unmanaged) cannot leave, create, join, or accept invitations through the GUI (only a Host/OP can move them), and unmanaged teams remain hidden in the list for non-admins;
- shared inventory, equipment, Ender Chest, hunger, experience, recipes, advancements, enchantment seed, and respawn point per Hive;
- shared health, absorption, status effects, environmental damage, and collective death at full affinity;
- configurable affinity, hunger, and experience scaling;
- options to sync or separate the hotbar, main hand (selected item only, requiring `syncHotbar` enabled and without propagating *in-use* states such as drawing a bow), offhand (`syncOffHand`, disabled by default), and each armor slot;
- configurable sharing for knockback, Ender Pearls, portals, underwater muffling, and mob/cave sounds;
- friendly tamed pets between members of the same group;
- custom localized death messages with server-sent localized fallbacks;
- TAB overlay panel with bond indicators and a voluntary [Ko-fi](https://ko-fi.com/iakee) support button in the options screen and Hive menus;
- join chat summary with long-list truncation (including full-list tooltip) and sequential welcome tutorial toasts (`visitorTutorialToasts`) for new visitors;
- commands for status, listing, cleanup, and managing global or per-Hive settings (`/hivemind settings hive <id>`).

The automated test suite covers inventory, combat, status effects, hunger, experience, progression, death, teleportation, audio, persistence, and configuration scenarios.

## Requirements and Compatibility

| Component | Verified version |
| --- | --- |
| Minecraft | `26.3` |
| Fabric Loader | `0.20.1` or newer, as declared in the mod manifest |
| Fabric API | tested against `0.166.2+26.3` |
| Java | JDK/JRE `25` |
| Environment | common and client code; installing on both sides is recommended |

The build is verified with Java 25, Minecraft 26.3, Fabric Loader 0.20.1, and Fabric API 0.166.2+26.3. Clients without Hive Mind or with an incompatible protocol version are disconnected during the handshake with an explanatory message.

No mod compatibility matrix is provided. The implementation uses extensive Mixins across inventory, entities, combat, progression, and UI, so conflicts with other mods are possible.

## Installation

1. Back up your world and player data. The mod alters shared persistent state and death rules.
2. Install a Fabric Loader version compatible with Minecraft 26.3.
3. Place a compatible Fabric API JAR in the `mods` folder.
4. Place `hivemind-0.1.0-beta.jar` in the `mods` folder. Do not install the `-sources.jar` file.
5. Start the game or server and check the log for any Mixin or configuration errors.

## Usage

Players without a vanilla scoreboard team join the `default` hive. To separate hive groups (0 to N simultaneous groups in the same world/server, 1 hive per player), use scoreboard teams, for example:

```mcfunction
/team add red
/team join red PlayerName
```

Moving a player between teams changes their active hive and may replace or synchronize their state. Test on a world copy first.

Available commands (restricted to the Singleplayer/LAN host, dedicated server operators, or console/RCON):

```text
/hivemind status
/hivemind list
/hivemind settings
/hivemind settings <option> <value>
/hivemind settings hive <id>
/hivemind settings hive <id> <option> <value>
/hivemind settings hive <id> inherit
/hivemind settings reload
/hivemind cleanup dry-run [days]
/hivemind cleanup confirm [days]
```

All subcommands (`/hivemind status`, `list`, `settings`, and `cleanup`) are restricted to the Singleplayer/LAN host, dedicated server operators, or console/RCON; LAN guests (even with cheats enabled) and non-OP members cannot run commands and do not receive the command tutorial toast on join. `/hivemind settings hive <id>` accepts `default`, `<teamName>`, or `"team:<teamName>"` to inspect or override rules for a specific Hive (and `inherit` removes overrides to restore global defaults). The inventory slot grid can also be edited via `/hivemind settings [hive <id>] slots ...`. `cleanup dry-run` lists orphaned team Hives, inactive empty Hives, and stale personal states without modifying the save; `cleanup confirm` forces a save and first creates `backups/hivemind-cleanup-<timestamp>.zip`, aborting the purge if the backup fails.

## Configuration and Hive Management

The default server configuration file is stored at `config/hivemind.properties`. In a world or server, press **`H`** (rebindable under Controls) or open **Options → Hive Mind...** to manage Hives:

- **Global Hive (`default`):** the default shared Hive, named after the world when `defaultHiveName` is blank. `defaultHiveJoinMode` controls new logins only (`everyone`, `selected`, or `nobody`); switching to `nobody` or `selected` does not remove already-attached members.
- **Custom Hives (GUI-managed):** players can create a Hive (`Open`, `Password`, or `Invite Only`), join directly, send a join request, or accept invitations. By default, only the Leader approves requests and sends invitations (`invitePermission=leader_only`), though each Hive can choose `any_member` or `admin_only`. The Leader can transfer leadership, kick members, change privacy/password settings, or disband the Hive.
- **Solo mode:** when `allowNoHive=true`, leaving to solo mode wipes personal inventory, personal slots, Ender Chest, XP, and bed spawn before respawning. A solo player placed into a `/team` by an admin and later removed returns to the global Hive even if the default join mode is `nobody`.
- **Admin-assigned `/team` teams (unmanaged):** teams created externally via `/team` are not managed through the GUI. Players on an unmanaged team **cannot** leave, create a Hive, join another Hive, or accept invitations through the UI (the leave button is locked; only a Host/OP can move them), and unmanaged teams are hidden in the list for non-admins.
- **Sharing rule authority:** each Hive holds its own configuration (`HiveSettings`). Players who are **neither** the Hive Leader nor a Host/OP cannot view or edit sharing rules (they only see the Hive manager and Ko-fi support). Hosts/OPs (including console/RCON) can also inspect and adjust rules for `world` and any custom Hive via `/hivemind settings` and `/hivemind settings hive <id>`.

<https://ko-fi.com/iakee> — voluntary support link also available in the in-game menus and mod metadata (`Mod Menu`).

| Key | Default | Summary |
| --- | ---: | --- |
| `affinity` | `100` | bond strength, from 0 to 100% |
| `visitorTutorialToasts` | `true` | shows 4 welcome tutorial toasts upon joining a world/server |
| `defaultHiveName` | blank | base name of the global Hive; blank uses the world name |
| `defaultHiveJoinMode` | `everyone` | auto-join mode for new logins into the global Hive (`everyone`, `selected`, `nobody`) |
| `defaultHiveMembers` | blank | allowed player names/UUIDs when mode is `selected` |
| `allowNoHive` | `true` | allows leaving all Hives into destructive solo mode |
| `invitePermission` | `leader_only` | who can invite/approve (`leader_only`, `any_member`, `admin_only`) |
| `hungerWeight` | `1.0` | shared hunger exhaustion multiplier |
| `xpWeight` | `1.0` | shared experience gain multiplier |
| `sharedKnockback` | `true` | shares knockback across the Hive |
| `sharedEnderPearl` | `true` | shares Ender Pearl teleportation |
| `sharedPortals` | `true` | shares Nether and End portal travel |
| `underwaterMuffle` | `true` | syncs underwater muffled audio effect |
| `sharedMobSounds` | `true` | replicates mob sounds to the group |
| `sharedMobSoundFilter` | `all` | filters propagated channels (`all`, `hostile`, `neutral`, `none`) |
| `sharedMobSoundVolume` | `100` | volume scale (`0`–`100%`) for replicated sounds before Affinity |
| `friendlyPets` | `true` | prevents hostility from allied tamed pets |
| `excludeCreativeFromDeath` | `true` | excludes Creative mode players from cascade death |
| `wipeCreativeInventoryOnDeath` | `true` | controls Creative inventory wipe on collective death |
| `randomDeathLoot` | `true` | chooses a random death location among dead Hive members for dropped loot |
| `lavaDamageMode` | `1x` | controls multi-member lava damage (`1x` cap or `nx` multiplicative) |
| `underwaterBreathMode` | `1x` | controls multi-member underwater air drain (`1x` cap or `nx` multiplicative) |
| `dotDamageMode` | `1x` | controls continuous DoT damage (fire, poison, wither, freezing, cactus, berries, dragon breath) across members (`1x` cap or `nx` multiplicative) |
| `comunism` | `false` | enables the collective starvation rule; the humorous copy also requires `humorousDeathMessages` |
| `humorousDeathMessages` | `false` | file-only setting; unlocks `death.hivemind.comunism.*` messages (not shown in GUI/commands) |
| `syncEffects` | `true` | syncs status effects with duration across Hive members |
| `syncHotbar` | `true` | syncs all 9 hotbar slots regardless of each member's selected slot |
| `syncedInventorySlots` | `0-35` | shared slot mask/list (`all`, `none`, `hotbar`, `main`, or ranges like `0-8,12`) |
| `syncMainHand` | `false` | requires all 9 slots `0-8` shared; syncs selected slot without propagating *in-use* states |
| `syncOffHand` | `false` | syncs the offhand slot |
| `syncHelmet` | `true` | syncs the helmet slot |
| `syncChestplate` | `true` | syncs the chestplate slot |
| `syncLeggings` | `true` | syncs the leggings slot |
| `syncBoots` | `true` | syncs the boots slot |
| `sharedStorage` | `false` | opens chests, barrels, Ender Chests, Shulker Boxes, hoppers, and dispensers remotely for the whole Hive with anti-duplication sync |

> **Note on runtime slot changes:** personal items are never hidden when a slot becomes shared—they are dropped at the player's feet immediately, or on next login if offline. When unsharing slots, the currently shared item is also dropped before restoring personal storage. `syncMainHand` only takes effect when all 9 hotbar slots are shared; disabling it does not drop items, since it only affects the selected cursor slot.

### Replicated Effects at Partial Affinity (`0% < affinity < 100%`)

When affinity is between `1%` and `99%`, purely numeric or periodic effects (such as Speed, Strength, Poison, Absorption, and Health Boost) scale by duration or numeric magnitude, while mechanical/binary vanilla effects are transmitted to teammates using dedicated mod-replicated effects with full duration and intensity proportional to affinity:

| Original effect | Replicated effect (`hivemind:*`) | Partial behavior |
| --- | --- | --- |
| Invisibility | `translucency` (Translucency) | reduces mob detection range and applies visual semitransparency proportional to affinity |
| Night Vision | `twilight_vision` (Twilight Vision) | partially brightens lighting and fog proportional to affinity |
| Water Breathing | `aquatic_respiration` (Aquatic Respiration) | preserves air with a per-tick probability equal to affinity |
| Slow Falling | `cushioned_fall` (Cushioned Fall) | interpolates fall gravity and reduces fall damage by affinity |
| Glowing | `faint_glow` (Faint Glow) | pulses the glowing outline at a cadence proportional to affinity |
| Fire Resistance | `ember_ward` (Ember Ward) | reduces fire/lava damage and expands visibility in lava by affinity |
| Levitation | `partial_levitation` (Buoyant Drift) | applies partial vertical lift and reduces fall damage by affinity |
| Dolphin's Grace | `fluid_grace` (Fluid Grace) | increases swim speed proportional to affinity |
| Conduit Power | `conduit_echo` (Conduit Echo) | combines air preservation, underwater vision, and partial mining speed |
| Breath of the Nautilus | `nautilus_echo` (Nautilus Echo) | preserves submerged air with a probability equal to affinity |

For numeric/attribute effects (`Speed`, `Slowness`, `Haste`, `Mining Fatigue`, `Strength`, `Weakness`, `Jump Boost`, `Resistance`, `Luck`, `Unluck`), the mod applies **coarse + fine (5:1)** interpolation: each vanilla level equals **5 levels** of its fractional counterpart (`fast_walking`, `heavy_step`, `nimble_hands`, `weary_hands`, `might_surge`, `feeble_grip`, `spring_step`, `warding_aura`, `minor_fortune`, `minor_jinx`). For example, `Speed II` at `60%` affinity yields `Speed I` (coarse) + `Fast Walking I` (fine, `+24%` total); every `5` accumulated fine levels promote automatically into `1` full level of the original effect. Below `1` fine unit, fine level I accumulates scaled duration.

Unmapped effects or effects from other mods use a deterministic duration-scaling fallback (`duration × affinity`) with a fractional remainder accumulator and preserved amplifier. Setting affinity to `100%` or `0%`, disabling `syncEffects`, or leaving the group clears the mod's own replicated effects. Turning off `syncEffects` does not forcibly strip already-active vanilla buffs; they expire naturally.

## Building and Testing for Contributors

Prerequisites: Git and JDK 25. Make sure Gradle itself runs on Java 25; configuring only a toolchain is not enough because the current Fabric Loom version requires Gradle to run on Java 25.

On Windows:

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-25'
./gradlew.bat build
```

On Linux/macOS:

```bash
export JAVA_HOME=/path/to/jdk-25
./gradlew build
```

The `build` task runs the configured unit tests and server GameTests. The Client GameTest has its own task because it launches the graphical client:

```text
node scripts/validate-translations.mjs --strict-all
./gradlew test
./gradlew runGameTest
./gradlew runClientGameTest
```

On Linux, CI runs the last command under `xvfb-run` with software rendering. The client test opens `HiveMindSettingsScreen` at 640×360, verifies narratable titles, control coupling (`syncHotbar`/`MainHand`, `excludeCreative`/`wipeCreative`, `sharedMobSounds`/filter/volume, `sharedCaveSounds`, `syncAdvancements`, `visitorTutorialToasts`), label widths, scrolling, footer layout, `InBedChatScreen`, and safe client state defaults; UI/chat/toast and HUD screenshots can also be captured on demand via `scripts/capture-ui-screenshots.ps1` or `HIVEMIND_UI_SCREENSHOTS_DIR` / `HIVEMIND_HUD_SCREENSHOTS_DIR`.

Expected build artifacts:

```text
build/libs/hivemind-0.1.0-beta.ja
build/libs/hivemind-0.1.0-beta-sources.ja
```

## Troubleshooting

### “Dependency requires at least JVM runtime version 25”

Gradle was started with Java 21 or earlier. Point `JAVA_HOME` to a JDK 25 installation and run the build again.

### Mixin failure on startup

Verify the exact dependency versions listed in the compatibility table above and test with only Fabric API installed. Then re-enable other mods one by one to isolate any conflict.

### Settings do not change on a dedicated serve

Changes made in the options screen from the main menu only apply to local defaults for Singleplayer/LAN worlds you host. To configure a dedicated server, run `/hivemind settings` (or `/hivemind settings hive <id>`) as an operator or via console/RCON, or edit `config/hivemind.properties` and run `/hivemind settings reload`. Non-OP players do not have access to commands or `world` rules.

If initial loading of `hivemind.properties` detects corrupted contents and a valid `.bak` file exists, the mod recovers the latest backup and restores the main file. An invalid reload at runtime keeps the active configuration intact.

### Client disconnected on join

Hive Mind is required on both client and server. The protocol handshake disconnects vanilla clients, clients without Hive Mind, and incompatible protocol versions before full login completes, displaying the reason and expected/received versions when available.

### Items changed or dropped after toggling `sync*` or switching teams

Disabling `syncHotbar`, `syncOffHand`, or armor slots at runtime drops currently shared items from those slots on the ground before re-enabling per-player storage. Disabling only `syncMainHand` (while `syncHotbar` remains on) does not drop items because all 9 hotbar slots stay shared—each member simply regains independent hotbar cursor selection. When switching `/team` teams, the previous shared inventory remains with the source hive and the player switches to the target hive's state (and any ammunition reserved mid-*draw* is returned to the previous hive).

### English text appearing in another language

Releases include `en_us` and `pt_br` as officially supported languages alongside 143 unreviewed experimental draft translations. Those drafts may contain outdated terminology or English fallback strings; see [TRANSLATIONS.md](TRANSLATIONS.md) for policy and contribution details.

## Known Limitations

- each player belongs to only one hive group at a time (by design, via single scoreboard team or `default` binding), while a world or server supports 0 to N simultaneous hive groups;
- no compatibility matrix with other mods is guaranteed due to extensive Mixin usage;
- the 143 experimental language drafts share the translation key schema, remain unreviewed, and may display English fallbacks or pre-rename terminology;
- persisted hive groups and personal inventories are not purged automatically (cleanup is manual via `/hivemind cleanup dry-run|confirm`).

## Contributing

Before submitting a change:

1. open an issue or clearly describe the problem and scenario;
2. keep changes focused and preserve save compatibility;
3. run `./gradlew build` with Java 25;
4. include GameTests for server behavior and Client GameTests for automatable visual flows;
5. update affected documentation and translations and run `node scripts/validate-translations.mjs`.

Source repository: <https://github.com/IaKee/hive-mind>

## Credits

- mod authorship and repository history: Giordano Souza (`iakee`);
- Fabric Loader, Fabric API, Fabric Loom, Gradle, and Minecraft belong to their respective projects and owners;
- additional translations are credited only after review and confirmed provenance; see [TRANSLATIONS.md](TRANSLATIONS.md).

## License

Project-owned code and original content are licensed under the [MIT License](LICENSE), copyright 2025–2026 Giordano Souza (`iakee`). The Fabric manifest is aligned to `MIT`.

This license does not relicense third-party components. Scripts and the Gradle wrapper retain the Apache-2.0 notices present in those files. The 143 experimental translations are packaged as unreviewed drafts without a claim of human translation. The exception inventory is documented in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md), which is also bundled in the build artifact.
