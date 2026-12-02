# Hives & Management

A single world or server can run **0 to N independent Hive groups** at the same time. By design, each player belongs to **at most one Hive group at a time**.

Open the Hive Mind Hub at any time by pressing **`H`** (rebindable in **Controls**) or via **Options → Hive Mind...**.

| Options Screen Entry Point | Hive Mind Hub — Hives Tab |
| :---: | :---: |
| ![Options Screen — Hive Mind Button](assets/screenshots/menu-00-options-button.png) | ![Hive Mind Hub — Hives Tab](assets/screenshots/menu-01-hives.png) |

Selecting any Hive in the list opens its details and available actions in the right-hand inspector (for example, **Enter Password** or **Request Join** for a password-protected Hive):

![Hives Tab — Password-Protected Hive Selected](assets/screenshots/menu-01b-hives-password-selected.png)

---

## Types of Hives

### 1. Global Hive (`default`)
* Automatically groups players who do not belong to a custom Hive or scoreboard team.
* Named after the world by default unless `defaultHiveName` is set.
* Auto-join behavior for **new logins** is controlled by `defaultHiveJoinMode`:
  * `everyone` — all new players join the global Hive automatically.
  * `selected` — only players listed in `defaultHiveMembers` (names or UUIDs) auto-join.
  * `nobody` — new players do not auto-join the global Hive.
* Changing `defaultHiveJoinMode` to `nobody` or `selected` only affects future logins; already-attached members remain in the group.

### 2. Custom Hives (GUI-Managed)
Players can create and browse custom Hives from the in-game menu (`H`):

| Open Hive Creation | Password-Protected Creation |
| :---: | :---: |
| ![Create Hive — Open Mode](assets/screenshots/menu-03-create.png) | ![Create Hive — Password Mode](assets/screenshots/menu-03b-create-password.png) |

Each custom Hive uses one of three privacy modes:
* **Open:** anyone can join immediately.
* **Password:** requires entering the Hive password (masked input with a show/hide toggle and cooldown rate-limiting against repeated failed attempts).
* **Invite Only:** players can only join via an invitation or after their join request is approved.

![Password Entry Screen](assets/screenshots/menu-06-password.png)

### 3. Admin-Assigned `/team` Hives (Unmanaged)
You can still create separate Hive groups using vanilla Minecraft scoreboard teams:

```mcfunction
/team add red
/team join red PlayerName
```

* Teams created externally via `/team` are **unmanaged** by the GUI.
* Players placed on an unmanaged `/team` **cannot** leave, create a Hive, join another Hive, or accept invitations through the GUI (their leave button is locked; only a Host/OP can move them).
* Unmanaged teams remain hidden in the public Hive list for non-admins.
* Moving a player between teams changes their active Hive and replaces/synchronizes their state to match the target Hive (and returns any mid-draw ammunition to the previous Hive).

---

## Active Group, Leadership & Invites

Inside **My Hive**, members can see online/offline teammates, pending invitations, and management actions. Scrolling down reveals incoming join requests (**Accept** / **Decline**) and per-member leader controls (**Leader** transfer / **Kick**).

| My Hive — Overview & Actions | My Hive — Join Requests & Member Controls |
| :---: | :---: |
| ![My Hive — Active Group Screen](assets/screenshots/menu-02-my-hive.png) | ![My Hive — Requests and Kick/Transfer](assets/screenshots/menu-02b-my-hive-requests.png) |

* **Persistent Leadership:** Every custom Hive tracks a Leader, retained even while that player is offline.
* **Leader Actions:** Transfer leadership, kick members, change privacy mode or password, approve/reject join requests, or disband the Hive. Destructive actions (leave, leave as last member, kick, transfer leadership, disband) ask for confirmation.
* **Sharing Rule Authority:** Only the **active Hive Leader** or a **Server Host/OP** can view and edit a Hive's sharing rules. Regular members only see the Hive manager and the optional Ko-fi link.

| Manage Privacy & Password | Disband Confirmation Prompt |
| :---: | :---: |
| ![Manage Hive Screen](assets/screenshots/menu-04-manage.png) | ![Confirm Disband Dialog](assets/screenshots/menu-04b-confirm-disband.png) |

* **Invitations & Requests:** Invitations expire automatically and have send rate limits. Who can invite or approve requests is controlled per Hive via `invitePermission`:
  * `leader_only` *(default)*
  * `any_member`
  * `admin_only`

![Invite Player Screen](assets/screenshots/menu-05-invite.png)

---

## Solo Mode (`allowNoHive`)

When `allowNoHive=true` (enabled by default), players can leave their Hive to play **Solo**:

* Leaving to Solo mode **wipes** the player's personal copy of shared inventory, personal slots, Ender Chest, XP, and bed spawn before respawning so items cannot be duplicated out of the Hive.
* If a Solo player is placed into a `/team` by an admin and later removed from that team, they return to the global Hive even if `defaultHiveJoinMode` is `nobody`.
