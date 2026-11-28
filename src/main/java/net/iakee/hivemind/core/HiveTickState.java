package net.iakee.hivemind.core;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Holds transient per-tick coordination state for a single {@link HiveMind}:
 * once-per-tick environment/food claims, 1x hazard cap windows, underwater flag,
 * and deterministic primary effect ticker selection.
 */
public final class HiveTickState {
    public enum HazardCapCategory {
        LAVA,
        DROWN,
        FIRE,
        FREEZE,
        POISON,
        WITHER,
        CACTUS,
        SWEET_BERRY_BUSH,
        DRAGON_BREATH
    }

    public static final class HazardWindowState {
        private long windowStartTick = Long.MIN_VALUE;
        private float maxPreCooldownDamage = 0.0F;
        private @Nullable UUID primarySourcePlayer = null;
        private final Map<UUID, Float> sharedDamageReceived = new HashMap<>();

        public long getWindowStartTick() {
            return this.windowStartTick;
        }

        public float getMaxPreCooldownDamage() {
            return this.maxPreCooldownDamage;
        }

        public @Nullable UUID getPrimarySourcePlayer() {
            return this.primarySourcePlayer;
        }

        public float getSharedDamageReceived(UUID playerId) {
            return this.sharedDamageReceived.getOrDefault(playerId, 0.0F);
        }

        public void recordSharedDamageReceived(UUID playerId, float amount) {
            if (amount > 0.0F) {
                this.sharedDamageReceived.merge(playerId, amount, Float::sum);
            }
        }

        public void resetWindow(long gameTime, float preCooldownDamage, @Nullable UUID sourcePlayer) {
            this.windowStartTick = gameTime;
            this.maxPreCooldownDamage = preCooldownDamage;
            this.primarySourcePlayer = sourcePlayer;
            this.sharedDamageReceived.clear();
        }

        public void updateMaxPreCooldownDamage(float preCooldownDamage) {
            if (preCooldownDamage > this.maxPreCooldownDamage) {
                this.maxPreCooldownDamage = preCooldownDamage;
            }
        }
    }

    private record EffectTickClaim(long gameTime, @Nullable UUID tickerUuid) {
    }

    private long lastFoodTickGameTime = -1L;
    private long lastPeacefulRegenTickGameTime = -1L;
    private long lastEnvironmentTickGameTime = -1L;
    private long lastFreezeIncrementGameTime = -1L;
    private final EnumMap<HazardCapCategory, HazardWindowState> hazardWindows = new EnumMap<>(HazardCapCategory.class);
    private boolean anyMemberUnderwater = false;
    private final Map<Holder<MobEffect>, EffectTickClaim> primaryEffectTickers = new HashMap<>();

    public void resetAll() {
        this.lastFoodTickGameTime = -1L;
        this.lastPeacefulRegenTickGameTime = -1L;
        this.lastEnvironmentTickGameTime = -1L;
        this.lastFreezeIncrementGameTime = -1L;
        this.hazardWindows.clear();
        this.anyMemberUnderwater = false;
        this.primaryEffectTickers.clear();
    }

    public HazardWindowState getOrCreateHazardWindow(HazardCapCategory category) {
        return this.hazardWindows.computeIfAbsent(category, ignored -> new HazardWindowState());
    }

    public @Nullable HazardWindowState getHazardWindowIfPresent(HazardCapCategory category) {
        return this.hazardWindows.get(category);
    }

    public void clearHazardWindows() {
        this.hazardWindows.clear();
    }

    public void clearPrimaryEffectTickers() {
        this.primaryEffectTickers.clear();
    }

    public boolean tryClaimFoodTick(long gameTime) {
        if (this.lastFoodTickGameTime == gameTime) {
            return false;
        }
        this.lastFoodTickGameTime = gameTime;
        return true;
    }

    public boolean tryClaimPeacefulRegenTick(long gameTime) {
        if (this.lastPeacefulRegenTickGameTime == gameTime) {
            return false;
        }
        this.lastPeacefulRegenTickGameTime = gameTime;
        return true;
    }

    public boolean isAnyMemberUnderwater() {
        return this.anyMemberUnderwater;
    }

    public void setAnyMemberUnderwater(boolean anyMemberUnderwater) {
        this.anyMemberUnderwater = anyMemberUnderwater;
    }

    public boolean tryClaimEnvironmentTick(long gameTime) {
        if (this.lastEnvironmentTickGameTime == gameTime) {
            return false;
        }
        this.lastEnvironmentTickGameTime = gameTime;
        return true;
    }

    public boolean tryClaimFreezeIncrement(long gameTime) {
        if (this.lastFreezeIncrementGameTime == gameTime) {
            return false;
        }
        this.lastFreezeIncrementGameTime = gameTime;
        return true;
    }

    public boolean isPrimaryEffectTicker(
        UUID playerUuid,
        Holder<MobEffect> effectHolder,
        long gameTime,
        List<ServerPlayer> eligibleMembers
    ) {
        EffectTickClaim claim = this.primaryEffectTickers.get(effectHolder);
        boolean chosenStillEligible = false;
        if (claim != null && claim.gameTime() == gameTime && claim.tickerUuid() != null) {
            for (ServerPlayer member : eligibleMembers) {
                if (member.getUUID().equals(claim.tickerUuid())) {
                    chosenStillEligible = true;
                    break;
                }
            }
        }
        if (!chosenStillEligible) {
            UUID chosen = null;
            for (ServerPlayer member : eligibleMembers) {
                if (chosen == null || member.getUUID().compareTo(chosen) < 0) {
                    chosen = member.getUUID();
                }
            }
            claim = new EffectTickClaim(gameTime, chosen);
            this.primaryEffectTickers.put(effectHolder, claim);
        }
        return playerUuid.equals(claim.tickerUuid());
    }
}
