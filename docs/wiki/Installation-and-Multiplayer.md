# Installation & Multiplayer

## Side Requirement (Client vs. Server)

Hive Mind is distributed as a **single universal `.jar` file** (`hivemind-<version>.jar`) containing both common/server logic and client UI/audio code.

| Environment | Where to install | Notes |
| --- | --- | --- |
| **Singleplayer** | **Client** (`mods/` folder) | Minecraft's integrated server automatically runs the server-side logic. |
| **LAN World** | **Host + all joining players** | Guests without Hive Mind cannot join. |
| **Dedicated Server** | **Dedicated Server + all players** | **Required on both sides.** Vanilla clients and mismatched protocol versions are disconnected during handshake. |

> **Important:** Download `hivemind-0.1.0-beta.jar`. Do **not** install the `-sources.jar` file in your `mods/` folder.

---

## Requirements

| Component | Verified Version |
| --- | --- |
| **Minecraft** | `26.3` |
| **Java** | JDK / JRE `25` |
| **Fabric Loader** | `0.20.1` or newer |
| **Fabric API** | `0.166.2+26.3` or newer |
| **Network Protocol** | Version `1` (must match between client and server) |

---

## Step-by-Step Installation

1. **Back up your world and player data.** Hive Mind alters shared persistent inventories, advancements, and death rules.
2. Install **Fabric Loader** (`0.20.1+`) for **Minecraft `26.3`** using **Java 25**.
3. Place the compatible **Fabric API** `.jar` inside your `mods/` folder.
4. Place **`hivemind-0.1.0-beta.jar`** inside your `mods/` folder (on the client, and on the server if playing multiplayer).
5. Launch the game or server and check the log for any Mixin or startup errors.

---

## Handshake & Version Compatibility

During the connection configuration phase, the server performs a version handshake (`hivemind:handshake`) before the player enters the world:

* **Clients without Hive Mind (or vanilla clients)** are cleanly disconnected with `"This server requires Hive Mind <version> (protocol 1)."` instead of crashing on custom packets.
* **Clients with a different protocol version** are disconnected with both the server and client versions shown.
* **Matching protocol versions** are accepted (different patch strings with the same protocol version are logged and allowed).

---

## Mod Compatibility

No compatibility matrix with other mods is claimed for this beta. Because Hive Mind uses extensive Mixins across inventory, entities, combat, progression, and UI, conflicts with mods that heavily alter those same systems are possible. If you hit a Mixin error, test with only **Fabric API + Hive Mind** first and isolate other mods one by one.
