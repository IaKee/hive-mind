# Affinity & Effects

**Affinity** (`0%` to `100%`, default `100%`) controls how strongly combat consequences, health/status propagation, and replicated effects pass across Hive members. You can adjust it under **Settings → World & Affinity**.

![World & Affinity — Affinity Slider at 75%](assets/screenshots/settings-04b-world-affinity-bottom.png)

---

## Shared Vitals, Progression & Death

* **Health & Absorption:** Damage and healing propagate based on Affinity.
* **Hunger & XP:** Scaled across the Hive by `hungerWeight` (default `1.0`) and `xpWeight` (default `1.0`).
* **Progression:** Advancements (`syncAdvancements`), unlocked recipes, enchantment seed, and respawn point are shared per Hive.
* **Collective Death:** At `100%` Affinity, one member dying triggers collective death for the Hive.
  * `excludeCreativeFromDeath` (`true` by default): keeps Creative-mode players out of cascade death.
  * `wipeCreativeInventoryOnDeath` (`true` by default): controls Creative inventory wipe on collective death.
  * `randomDeathLoot` (`true` by default): picks a random death location among dead Hive members for dropped loot.
  * `comunism` (`false` by default): enables the collective starvation rule (pair with `humorousDeathMessages=true` in `hivemind.properties` for custom `death.hivemind.comunism.*` messages).

### Multi-Member Hazard Modes (`1x` vs. `nx`)

When multiple Hive members stand in the same hazard simultaneously:

* `lavaDamageMode` (`1x` default) — lava damage
* `underwaterBreathMode` (`1x` default) — underwater air drain
* `dotDamageMode` (`1x` default) — continuous damage-over-time (fire, poison, wither, freezing, cactus, sweet berry bushes, dragon breath)

Setting a mode to **`1x`** caps the hazard rate instead of multiplying it by the number of affected players; **`nx`** applies multiplicative scaling across members.

---

## Replicated Effects at Partial Affinity (`1%`–`99%`)

When `syncEffects=true` and Affinity is `100%`, vanilla status effects replicate directly. When Affinity is between **`1%` and `99%`**, Hive Mind translates effects so partial bonds still feel meaningful:

| Multi-Player `Translucency` + `Faint Glow` (50% Affinity) | Active Replicated Effects in Inventory (60% Affinity) |
| :---: | :---: |
| ![Translucency & Faint Glow Between Players](assets/screenshots/effects-02-translucency-multiplayer.png) | ![Partial-Affinity Replicated Effects in Inventory](assets/screenshots/effects-01-inventory-partial.png) |

*In the left image above, `PeerAlice` (same Hive at 50% Affinity) appears semitransparent and pulses with `Faint Glow` while `PeerBob` (in a different Hive) remains opaque. In the right image, `Speed I + Fast Walking I`, `Keen Might III`, `Translucency`, `Twilight Vision`, `Ember Ward`, and `Aquatic Respiration` appear live in the player's inventory.*

### 1. Mechanical / Binary Counterparts (10 Effects)

All-or-nothing vanilla effects are replicated for the full source duration with intensity/probability scaled by Affinity:

| Vanilla Effect | Replicated Effect (`hivemind:*`) | Partial Behavior (`1%–99%`) |
| --- | --- | --- |
| **Invisibility** | `translucency` (*Translucency*) | Reduces mob detection range and renders players semitransparent proportional to Affinity |
| **Night Vision** | `twilight_vision` (*Twilight Vision*) | Partially brightens lighting and fog proportional to Affinity |
| **Water Breathing** | `aquatic_respiration` (*Aquatic Respiration*) | Preserves air with a per-tick probability equal to Affinity |
| **Slow Falling** | `cushioned_fall` (*Cushioned Fall*) | Interpolates fall gravity and reduces fall damage by Affinity |
| **Glowing** | `faint_glow` (*Faint Glow*) | Pulses the glowing outline at a cadence proportional to Affinity |
| **Fire Resistance** | `ember_ward` (*Ember Ward*) | Reduces fire/lava damage and expands visibility in lava by Affinity |
| **Levitation** | `partial_levitation` (*Buoyant Drift*) | Applies partial vertical lift and reduces fall damage by Affinity |
| **Dolphin's Grace** | `fluid_grace` (*Fluid Grace*) | Increases swim speed proportional to Affinity |
| **Conduit Power** | `conduit_echo` (*Conduit Echo*) | Combines air preservation, underwater vision, and partial mining speed |
| **Breath of the Nautilus** | `nautilus_echo` (*Nautilus Echo*) | Preserves submerged air with a probability equal to Affinity |

### 2. Coarse + Fine Interpolation (5:1 Subdivision)

Numeric/attribute effects split each vanilla level into **5 fine levels**:

| Vanilla Effect | Fine Counterpart (`hivemind:*`) |
| --- | --- |
| Speed | `fast_walking` (*Fast Walking*) |
| Slowness | `heavy_step` (*Heavy Step*) |
| Haste | `nimble_hands` (*Nimble Hands*) |
| Mining Fatigue | `weary_hands` (*Weary Hands*) |
| Strength | `might_surge` (*Keen Might*) |
| Weakness | `feeble_grip` (*Feeble Grip*) |
| Jump Boost | `spring_step` (*Spring Step*) |
| Resistance | `warding_aura` (*Warding Aura*) |
| Luck | `minor_fortune` (*Minor Fortune*) |
| Unluck | `minor_jinx` (*Minor Jinx*) |

*Example:* **Speed II** at **60% Affinity** gives **Speed I** (coarse) + **Fast Walking I** (fine, `+24%` total). Every `5` accumulated fine levels promote automatically into `1` full vanilla level. Below `1` fine unit, fine level I accumulates scaled duration.

### 3. Other / Third-Party Effects
* Any unmapped vanilla or modded effect uses deterministic **duration scaling** (`duration × affinity`) with remainder accumulation and preserved amplifier.
* Setting Affinity to `0%` or `100%`, disabling `syncEffects`, or leaving the Hive clears `hivemind:*` replicated effects. Turning off `syncEffects` does not strip already-active vanilla buffs—they expire naturally.
