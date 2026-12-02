# FAQ & Troubleshooting

## Client disconnected when joining a server
**Cause:** Hive Mind is required on both the server and the client. During the handshake, vanilla clients, clients without Hive Mind, and clients on an incompatible protocol version are disconnected before entering the world.  
**Fix:** Make sure both the server and all players have `hivemind-0.1.0-beta.jar` (and matching Fabric Loader / Fabric API versions) installed in `mods/`.

---

## Changing settings in the main menu didn't affect my dedicated server
**Cause:** Opening **Options → Hive Mind...** from the Minecraft title screen edits your **local defaults** for Singleplayer/LAN worlds you host.  
**Fix:** On a dedicated server, either:
* Use the in-game **Hive Mind Hub (`H`) → Settings** while logged in as a **Server OP** or the **Hive Leader**,
* Run `/hivemind settings ...` or `/hivemind settings hive <id> ...` as an OP / from console / RCON, or
* Edit `config/hivemind.properties` on the server and run `/hivemind settings reload`.

---

## Items dropped on the ground after changing `sync*` or switching teams
* Toggling `syncHotbar`, `syncOffHand`, armor slots, or individual `0–35` slots at runtime **drops** displaced personal or shared items at the player's feet (or on next login if offline) so nothing is silently overwritten or duplicated.
* Disabling only `syncMainHand` (while `syncHotbar` stays enabled) does **not** drop items—each player simply regains independent hotbar cursor selection.
* Switching `/team` groups leaves the previous inventory with the source Hive and switches the player to the target Hive (returning any mid-draw bow/crossbow ammunition to the source Hive).

---

## Why do I see English text in another language?
Only **English (`en_us`)** and **Brazilian Portuguese (`pt_br`)** are human-reviewed in `0.1.0-beta`. The remaining **143 packaged language files** are explicitly unreviewed experimental drafts and may contain English fallback strings or pre-rename terminology. See [TRANSLATIONS.md](https://github.com/IaKee/hive-mind/blob/main/TRANSLATIONS.md) in the main repository for translation rules and contributions.

---

## Mixin failure on startup
Verify the exact versions listed on **[Installation & Multiplayer](Installation-and-Multiplayer)** (`Minecraft 26.3`, `Java 25`, `Fabric Loader 0.20.1+`, `Fabric API 0.166.2+`). Test with **only Fabric API + Hive Mind** installed, then re-enable other mods one by one to isolate conflicts.

---

## Corrupted `hivemind.properties`
On initial startup, if `config/hivemind.properties` fails to parse and a valid `.bak` backup exists, Hive Mind automatically recovers from the backup and restores the main file. On `/hivemind settings reload`, an invalid file keeps your active in-memory settings intact.

---

## Known Limitations (`0.1.0-beta`)
* Each player can belong to **one Hive group at a time** (by design).
* No mod compatibility matrix is claimed due to extensive Mixins.
* Windows is the primary manually tested OS for this beta snapshot; Linux client behavior is not certified beyond headless CI checks.
* Persisted Hives and stale personal states are not purged automatically (use `/hivemind cleanup dry-run` and `/hivemind cleanup confirm`).
