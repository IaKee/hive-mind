# Inventory & Slot Grid

Hive Mind lets each Hive decide **which parts of the inventory are shared** and **which slots stay personal**.

---

## Visual Slot Grid Editor

Open the **Inventory Sharing Grid** from **Settings → Inventory & XP → Inventory Slot Grid...** (or via `/hivemind settings [hive <id>] slots ui`) to toggle any of the **36 main + hotbar slots** (`0–35`), armor slots, and hands visually:

| All Slots Shared (Default) | Custom Selection (`Hotbar` Preset / Unsaved Drop Warning) |
| :---: | :---: |
| ![Inventory Slot Grid — All Shared](assets/screenshots/menu-07-slots.png) | ![Inventory Slot Grid — Custom Hotbar Preset](assets/screenshots/menu-07b-slots-custom.png) |

* **Slots `0–8`:** Hotbar
* **Slots `9–35`:** Main inventory (3 rows of 9)
* You can toggle individual slots, rows (`hotbar`, `row1`, `row2`, `row3`, `main`), or presets (`all`, `hotbar-only`, `main-only`, `none`).
* Concurrent edits to the slot grid and global defaults merge as **field-level deltas** rather than overwriting unrelated edits made by another administrator at the same time.

---

## Equipment, Hands & Ender Chest

Alongside the `0–35` grid (`syncedInventorySlots`), each Hive controls:

| Setting | Default | Behavior |
| --- | --- | --- |
| `syncHotbar` | `true` | Syncs all 9 hotbar slots (`0–8`) regardless of each member's selected slot. |
| `syncMainHand` | `false` | Syncs the **selected main-hand item only**. Requires all 9 hotbar slots (`0–8`) to be shared. Does **not** propagate *in-use* states (such as drawing a bow). |
| `syncOffHand` | `false` | Syncs the offhand slot across members. |
| `syncHelmet` | `true` | Syncs the helmet armor slot. |
| `syncChestplate` | `true` | Syncs the chestplate armor slot. |
| `syncLeggings` | `true` | Syncs the leggings armor slot. |
| `syncBoots` | `true` | Syncs the boots armor slot. |

**Ender Chests** are shared within each Hive (`PlayerEnderChestContainer`).

---

## Remote Shared Storage (`sharedStorage`)

When `sharedStorage` is enabled (disabled by default):

* Opening **chests, barrels, Ender Chests, Shulker Boxes, hoppers, and dispensers** shares container views across the Hive remotely with anti-duplication synchronization.

---

## What Happens When Toggling Slots at Runtime?

Hive Mind never silently destroys or hides personal items when sharing rules change mid-game:

* **Personal → Shared:** Any personal item currently sitting in a slot that becomes shared is **dropped at the player's feet immediately** (or on next login if offline).
* **Shared → Personal:** The currently shared item in that slot is **dropped on the ground** before each player's personal storage for that slot is restored.
* **`syncMainHand` exception:** Disabling `syncMainHand` while `syncHotbar` stays enabled does **not** drop items, because all 9 hotbar slots remain shared—members simply regain independent hotbar cursor selection.
