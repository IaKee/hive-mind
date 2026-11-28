package net.iakee.hivemind.core;

import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;

import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.ObjDoubleConsumer;

/**
 * Tracks per-player fractional vitals and effect remainders accumulated under partial affinity.
 * Automatically prunes player entries once all remainders return to their neutral defaults.
 */
public final class HivePlayerRemainders {
    private static final double SCALE_EPSILON = 1.0E-9D;

    private static final class MutablePlayerRemainders {
        double damage;
        double heal;
        double absorption;
        double healthBoost;
        double infestedChanceScale = 1.0D;
        final Map<Holder<MobEffect>, Double> effectDurations = new LinkedHashMap<>();
        final Map<Holder<MobEffect>, Double> effectTriggers = new LinkedHashMap<>();

        boolean isEmpty() {
            return this.damage <= 0.0D
                && this.heal <= 0.0D
                && this.absorption <= 0.0D
                && this.healthBoost <= 0.0D
                && Math.abs(this.infestedChanceScale - 1.0D) <= SCALE_EPSILON
                && this.effectDurations.isEmpty()
                && this.effectTriggers.isEmpty();
        }
    }

    /**
     * Immutable persistence/export view of one player's non-empty fractional remainders.
     */
    public record Snapshot(
        double damage,
        double heal,
        double absorption,
        double healthBoost,
        double infestedChanceScale,
        Map<Holder<MobEffect>, Double> effectDurations,
        Map<Holder<MobEffect>, Double> effectTriggers
    ) {
    }

    private final Map<UUID, MutablePlayerRemainders> entries = new HashMap<>();

    public static double sanitizePositive(double value) {
        return Double.isFinite(value) && value > 0.0D ? value : 0.0D;
    }

    public static double sanitizeChanceScale(double scale) {
        return Double.isFinite(scale) ? Mth.clamp(scale, 0.0D, 1.0D) : 1.0D;
    }

    public double getDamage(UUID playerId) {
        MutablePlayerRemainders rem = this.entries.get(playerId);
        return rem != null ? rem.damage : 0.0D;
    }

    public void setDamage(UUID playerId, double value) {
        updateScalar(playerId, value, (rem, v) -> rem.damage = v);
    }

    public double getHeal(UUID playerId) {
        MutablePlayerRemainders rem = this.entries.get(playerId);
        return rem != null ? rem.heal : 0.0D;
    }

    public void setHeal(UUID playerId, double value) {
        updateScalar(playerId, value, (rem, v) -> rem.heal = v);
    }

    public double getAbsorption(UUID playerId) {
        MutablePlayerRemainders rem = this.entries.get(playerId);
        return rem != null ? rem.absorption : 0.0D;
    }

    public void setAbsorption(UUID playerId, double value) {
        updateScalar(playerId, value, (rem, v) -> rem.absorption = v);
    }

    public double getHealthBoost(UUID playerId) {
        MutablePlayerRemainders rem = this.entries.get(playerId);
        return rem != null ? rem.healthBoost : 0.0D;
    }

    public void setHealthBoost(UUID playerId, double value) {
        updateScalar(playerId, value, (rem, v) -> rem.healthBoost = v);
    }

    public double getInfestedChanceScale(UUID playerId) {
        MutablePlayerRemainders rem = this.entries.get(playerId);
        return rem != null ? rem.infestedChanceScale : 1.0D;
    }

    public void setInfestedChanceScale(UUID playerId, double scale) {
        double sanitized = sanitizeChanceScale(scale);
        if (Math.abs(sanitized - 1.0D) <= SCALE_EPSILON) {
            MutablePlayerRemainders rem = this.entries.get(playerId);
            if (rem != null) {
                rem.infestedChanceScale = 1.0D;
                if (rem.isEmpty()) {
                    this.entries.remove(playerId);
                }
            }
            return;
        }
        this.entries.computeIfAbsent(playerId, ignored -> new MutablePlayerRemainders()).infestedChanceScale = sanitized;
    }

    public double getEffectDuration(UUID playerId, Holder<MobEffect> effect) {
        MutablePlayerRemainders rem = this.entries.get(playerId);
        return rem != null ? rem.effectDurations.getOrDefault(effect, 0.0D) : 0.0D;
    }

    public void setEffectDuration(UUID playerId, Holder<MobEffect> effect, double value) {
        updateEffectMap(playerId, effect, value, rem -> rem.effectDurations);
    }

    public double getEffectTrigger(UUID playerId, Holder<MobEffect> effect) {
        MutablePlayerRemainders rem = this.entries.get(playerId);
        return rem != null ? rem.effectTriggers.getOrDefault(effect, 0.0D) : 0.0D;
    }

    public void setEffectTrigger(UUID playerId, Holder<MobEffect> effect, double value) {
        updateEffectMap(playerId, effect, value, rem -> rem.effectTriggers);
    }

    public void clearVital(UUID playerId) {
        MutablePlayerRemainders rem = this.entries.get(playerId);
        if (rem != null) {
            rem.damage = 0.0D;
            rem.heal = 0.0D;
            rem.absorption = 0.0D;
            rem.healthBoost = 0.0D;
            rem.infestedChanceScale = 1.0D;
            if (rem.isEmpty()) {
                this.entries.remove(playerId);
            }
        }
    }

    public void clearPlayer(UUID playerId) {
        this.entries.remove(playerId);
    }

    public void clearAll() {
        this.entries.clear();
    }

    public void clearAllEffects() {
        Iterator<Map.Entry<UUID, MutablePlayerRemainders>> iterator = this.entries.entrySet().iterator();
        while (iterator.hasNext()) {
            MutablePlayerRemainders rem = iterator.next().getValue();
            rem.effectDurations.clear();
            rem.effectTriggers.clear();
            if (rem.isEmpty()) {
                iterator.remove();
            }
        }
    }

    public Map<UUID, Snapshot> exportSnapshots() {
        if (this.entries.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Snapshot> snapshots = new LinkedHashMap<>();
        this.entries.forEach((uuid, rem) -> {
            if (!rem.isEmpty()) {
                snapshots.put(uuid, new Snapshot(
                    rem.damage,
                    rem.heal,
                    rem.absorption,
                    rem.healthBoost,
                    rem.infestedChanceScale,
                    Map.copyOf(rem.effectDurations),
                    Map.copyOf(rem.effectTriggers)
                ));
            }
        });
        return Collections.unmodifiableMap(snapshots);
    }

    public void importSnapshot(UUID playerId, Snapshot snapshot) {
        if (playerId == null || snapshot == null) {
            return;
        }
        MutablePlayerRemainders target = new MutablePlayerRemainders();
        target.damage = sanitizePositive(snapshot.damage());
        target.heal = sanitizePositive(snapshot.heal());
        target.absorption = sanitizePositive(snapshot.absorption());
        target.healthBoost = sanitizePositive(snapshot.healthBoost());
        target.infestedChanceScale = sanitizeChanceScale(snapshot.infestedChanceScale());
        snapshot.effectDurations().forEach((effect, rem) -> {
            double sanitized = sanitizePositive(rem);
            if (sanitized > 0.0D) {
                target.effectDurations.put(effect, sanitized);
            }
        });
        snapshot.effectTriggers().forEach((effect, rem) -> {
            double sanitized = sanitizePositive(rem);
            if (sanitized > 0.0D) {
                target.effectTriggers.put(effect, sanitized);
            }
        });
        if (!target.isEmpty()) {
            this.entries.put(playerId, target);
        }
    }

    private void updateScalar(
        UUID playerId,
        double value,
        ObjDoubleConsumer<MutablePlayerRemainders> setter
    ) {
        double sanitized = sanitizePositive(value);
        if (sanitized <= 0.0D) {
            MutablePlayerRemainders rem = this.entries.get(playerId);
            if (rem != null) {
                setter.accept(rem, 0.0D);
                if (rem.isEmpty()) {
                    this.entries.remove(playerId);
                }
            }
            return;
        }
        MutablePlayerRemainders rem = this.entries.computeIfAbsent(playerId, ignored -> new MutablePlayerRemainders());
        setter.accept(rem, sanitized);
    }

    private void updateEffectMap(
        UUID playerId,
        Holder<MobEffect> effect,
        double value,
        Function<MutablePlayerRemainders, Map<Holder<MobEffect>, Double>> mapGetter
    ) {
        double sanitized = sanitizePositive(value);
        if (sanitized <= 0.0D) {
            MutablePlayerRemainders rem = this.entries.get(playerId);
            if (rem != null) {
                mapGetter.apply(rem).remove(effect);
                if (rem.isEmpty()) {
                    this.entries.remove(playerId);
                }
            }
            return;
        }
        MutablePlayerRemainders rem = this.entries.computeIfAbsent(playerId, ignored -> new MutablePlayerRemainders());
        mapGetter.apply(rem).put(effect, sanitized);
    }
}
