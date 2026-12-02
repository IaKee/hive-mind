# Changelog

All notable changes to Hive Mind are documented here.

## [0.1.0-beta] — Unreleased

First public beta candidate for Minecraft 26.3.

### Requirements

- Minecraft 26.3
- Java 25
- Fabric Loader 0.20.1 or newer
- Fabric API 0.166.2 or newer
- Hive Mind protocol version 1 on both client and server

### Highlights

- Shared Hive inventory, equipment, hunger, XP, health consequences, effects, advancements, sounds, HUD, and TAB indicators.
- Managed Hives with open/password/invite-only entry, join requests, persistent leadership, per-Hive rules, and an optional solo mode.
- Per-slot inventory sharing grid and server-controlled global Hive defaults.
- Concurrent edits to the slot grid and global Hive defaults merge as field-level deltas instead of overwriting unrelated changes from another editor.
- Protocol handshake rejects vanilla clients, missing-mod clients, and incompatible protocol versions with an explanatory disconnect message.
- 145 packaged locale files; only `en_us` and `pt_br` are reviewed. The other 143 are explicitly unreviewed experimental drafts and may contain English fallback or outdated terminology.

### Known limitations

- Windows is the only OS in the v1 manual test matrix; Linux client behavior is not certified for this beta.
- No compatibility matrix with other mods is claimed. Conflicts will be documented from reproducible reports.
- Real two-client latency, vanilla-client handshake, visual HUD/TAB, GUI-scale, and audio checks must be completed before publishing the final beta artifact.
- The network protocol is intentionally strict: client and server must use compatible Hive Mind builds.

### Support policy

Bug reports should include exact Minecraft, Java, Fabric Loader/API, Hive Mind, server topology, reproduction steps, and sanitized logs. Security-sensitive reports follow `SECURITY.md`. Only the latest beta is supported before the first stable release.
