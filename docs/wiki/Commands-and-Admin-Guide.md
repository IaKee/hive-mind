# Commands & Admin Guide

All `/hivemind` subcommands are restricted to:
* The **Singleplayer / LAN host**
* **Dedicated server operators (OPs)**
* **Server console / RCON**

LAN guests (even with cheats enabled) and non-OP players cannot run `/hivemind` commands and do not receive the command tutorial toast on join.

---

## Command Reference

```text
/hivemind help
/hivemind status
/hivemind list
/hivemind settings
/hivemind settings <option> <value>
/hivemind settings hive <id>
/hivemind settings hive <id> <option> <value>
/hivemind settings hive <id> inherit
/hivemind settings reload
/hivemind cleanup dry-run [retentionDays]
/hivemind cleanup confirm [retentionDays]
```

### Inspecting Hives
* `/hivemind status` — shows active Hive summary and server status.
* `/hivemind list` — lists active Hive groups, members, and team bindings.

### Global & Per-Hive Settings
* `/hivemind settings` — inspects global default settings.
* `/hivemind settings <option> <value>` — updates a global setting and persists to `config/hivemind.properties`.
* `/hivemind settings hive <id>` — inspects rules for a specific Hive (`default`, `<teamName>`, or `"team:<teamName>"`).
* `/hivemind settings hive <id> <option> <value>` — overrides a setting for that Hive only.
* `/hivemind settings hive <id> inherit` — clears per-Hive overrides and restores global defaults.
* `/hivemind settings reload` — reloads `config/hivemind.properties` from disk (keeping the active in-memory config intact if the edited file is invalid).

### Slot Grid Commands
You can also inspect or modify shared inventory slots (`0–35`) via commands:

```text
/hivemind settings [hive <id>] slots
/hivemind settings [hive <id>] slots ui
/hivemind settings [hive <id>] slots set <spec>
/hivemind settings [hive <id>] slots slot <index> <true|false>
/hivemind settings [hive <id>] slots range <from> <to> <true|false>
/hivemind settings [hive <id>] slots row <hotbar|row1|row2|row3|main> <true|false>
/hivemind settings [hive <id>] slots preset <all|hotbar-only|main-only|none>
```

---

## World Cleanup & Automatic Backups

Persisted Hive groups and stale personal inventories are **never purged automatically**. Server admins can clean up orphaned team Hives, inactive empty Hives, and stale personal states manually:

* `/hivemind cleanup dry-run [retentionDays]` — previews what would be removed without modifying the save.
* `/hivemind cleanup confirm [retentionDays]` — forces a world save, first creates a backup archive at `backups/hivemind-cleanup-<timestamp>.zip`, and **aborts the purge if the backup fails**.

---

## Scoreboard Team Management

To assign players to admin-managed (unmanaged by GUI) Hive groups:

```mcfunction
/team add red
/team join red PlayerName
```

Players in an admin-assigned `/team` cannot leave or switch Hives through the in-game GUI until an operator moves them.
