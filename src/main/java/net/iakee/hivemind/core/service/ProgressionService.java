package net.iakee.hivemind.core.service;

import net.iakee.hivemind.core.HiveEnchantmentMenuAccess;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HivePlayerProgressAccess;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jspecify.annotations.Nullable;

import java.util.Collection;

/**
 * Synchronizes canonical progression state across hive members: weighted XP points/levels
 * with fractional remainders, shared enchantment seeds, respawn anchors, advancements,
 * and unlocked recipe books.
 *
 * <p><strong>Scope &amp; invariants:</strong> Uses domain re-entrancy guards
 * ({@code syncingExperience}, {@code syncingRespawn}, {@code syncingAdvancements},
 * {@code syncingRecipes}) so broadcasts never echo recursively.
 */
public final class ProgressionService {
    private final HiveMindContexts.Progression ctx;

    public ProgressionService(HiveMindContexts.Progression ctx) {
        this.ctx = ctx;
    }

    public int scaleExperiencePoints(ServerPlayer player, int rawPoints) {
        if (this.ctx.isSyncingExperience() || rawPoints <= 0 || !this.ctx.isAttached(player)) {
            return rawPoints;
        }
        String hiveId = this.ctx.getAttachedHiveId(player.getUUID());
        if (hiveId == null) {
            return rawPoints;
        }
        HiveMind hive = this.ctx.data().getIfPresent(hiveId);
        if (hive == null) {
            return rawPoints;
        }
        float weight = hive.effectiveSettings().xpWeight();
        int denominator = this.ctx.getHungerScaleDenominator(hiveId);
        if (hive.getXpRemainder() <= 0.0D && Float.compare(weight, 1.0F) == 0 && denominator == 1) {
            return rawPoints;
        }
        double scaled = ((double) weight * (double) rawPoints) / (double) denominator;
        double total = hive.getXpRemainder() + scaled;
        int whole = Mth.floor(total + HiveMindContexts.FRACTIONAL_EPSILON);
        hive.setXpRemainder(Math.max(0.0D, total - whole));
        this.ctx.data().setDirty();
        return whole;
    }

    public int scaleExperienceLevels(ServerPlayer player, int rawLevels) {
        if (this.ctx.isSyncingExperience() || rawLevels <= 0 || !this.ctx.isAttached(player)) {
            return rawLevels;
        }
        String hiveId = this.ctx.getAttachedHiveId(player.getUUID());
        if (hiveId == null) {
            return rawLevels;
        }
        HiveMind hive = this.ctx.data().getIfPresent(hiveId);
        if (hive == null) {
            return rawLevels;
        }
        float weight = hive.effectiveSettings().xpWeight();
        int denominator = this.ctx.getHungerScaleDenominator(hiveId);
        if (hive.getXpLevelRemainder() <= 0.0D && Float.compare(weight, 1.0F) == 0 && denominator == 1) {
            return rawLevels;
        }
        double scaled = ((double) weight * (double) rawLevels) / (double) denominator;
        double total = hive.getXpLevelRemainder() + scaled;
        int whole = Mth.floor(total + HiveMindContexts.FRACTIONAL_EPSILON);
        hive.setXpLevelRemainder(Math.max(0.0D, total - whole));
        this.ctx.data().setDirty();
        return whole;
    }

    public void onExperienceChanged(ServerPlayer source) {
        if (this.ctx.isSyncingExperience()
            || this.ctx.isCascadingDeath()
            || !this.ctx.isAttached(source)
            || source.isDeadOrDying()) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        if (hive == null) {
            return;
        }

        hive.setExperience(source.experienceLevel, source.totalExperience, source.experienceProgress);
        this.ctx.data().setDirty();

        this.ctx.setSyncingExperience(true);
        try {
            for (ServerPlayer other : this.ctx.getAliveMembers(hiveId)) {
                if (other == source) {
                    continue;
                }
                other.experienceLevel = source.experienceLevel;
                other.totalExperience = source.totalExperience;
                other.experienceProgress = source.experienceProgress;
                other.connection.send(new ClientboundSetExperiencePacket(
                    other.experienceProgress,
                    other.totalExperience,
                    other.experienceLevel
                ));
            }
        } finally {
            this.ctx.setSyncingExperience(false);
        }
    }

    public int getEnchantmentSeed(ServerPlayer player) {
        HiveMind hive = this.ctx.getHiveForPlayer(player);
        return hive != null ? hive.getEnchantmentSeed() : 0;
    }

    public void onEnchantmentPerformed(ServerPlayer source) {
        onExperienceChanged(source);
        if (!this.ctx.isAttached(source) || source.isDeadOrDying()) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        if (hive == null) {
            return;
        }

        int nextSeed = hive.advanceEnchantmentSeed();
        this.ctx.data().setDirty();

        for (ServerPlayer member : this.ctx.getOnlineMembers(hiveId)) {
            ((HivePlayerProgressAccess) member).hivemind$setEnchantmentSeed(nextSeed);
            if (member.containerMenu instanceof HiveEnchantmentMenuAccess enchantMenu && !enchantMenu.hivemind$isInClick()) {
                enchantMenu.hivemind$refreshSeed(nextSeed);
            }
        }
    }

    public void onRespawnPositionChanged(
        ServerPlayer source,
        ServerPlayer.@Nullable RespawnConfig respawnConfig,
        boolean showMessage
    ) {
        if (this.ctx.isSyncingRespawn() || !this.ctx.isAttached(source)) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        if (hive == null) {
            return;
        }

        hive.setRespawnConfig(respawnConfig);
        this.ctx.data().setDirty();

        this.ctx.setSyncingRespawn(true);
        try {
            for (ServerPlayer other : this.ctx.getOnlineMembers(hiveId)) {
                if (other == source) {
                    continue;
                }
                other.setRespawnPosition(respawnConfig, showMessage);
            }
        } finally {
            this.ctx.setSyncingRespawn(false);
        }
    }

    public void onAdvancementAwarded(ServerPlayer source, AdvancementHolder holder, String criterion) {
        if (this.ctx.isSyncingAdvancements() || !this.ctx.isAttached(source)) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        if (hive == null || !hive.effectiveSettings().syncAdvancements()) {
            return;
        }

        hive.grantAdvancementCriterion(holder, criterion);
        this.ctx.data().setDirty();

        this.ctx.setSyncingAdvancements(true);
        try {
            for (ServerPlayer other : this.ctx.getOnlineMembers(hiveId)) {
                if (other == source) {
                    continue;
                }
                other.getAdvancements().award(holder, criterion);
            }
        } finally {
            this.ctx.setSyncingAdvancements(false);
        }
    }

    public void onAdvancementRevoked(ServerPlayer source, AdvancementHolder holder, String criterion) {
        if (this.ctx.isSyncingAdvancements() || !this.ctx.isAttached(source)) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        if (hive == null || !hive.effectiveSettings().syncAdvancements()) {
            return;
        }

        hive.revokeAdvancementCriterion(holder, criterion);
        this.ctx.data().setDirty();

        this.ctx.setSyncingAdvancements(true);
        try {
            for (ServerPlayer other : this.ctx.getOnlineMembers(hiveId)) {
                if (other == source) {
                    continue;
                }
                other.getAdvancements().revoke(holder, criterion);
            }
        } finally {
            this.ctx.setSyncingAdvancements(false);
        }
    }

    public void onRecipesAdded(ServerPlayer source, Collection<RecipeHolder<?>> recipes) {
        if (this.ctx.isSyncingRecipes() || !this.ctx.isAttached(source)) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        if (hive == null) {
            return;
        }

        hive.addRecipes(recipes);
        this.ctx.data().setDirty();

        this.ctx.setSyncingRecipes(true);
        try {
            for (ServerPlayer other : this.ctx.getOnlineMembers(hiveId)) {
                if (other == source) {
                    continue;
                }
                other.getRecipeBook().addRecipes(recipes, other);
            }
        } finally {
            this.ctx.setSyncingRecipes(false);
        }
    }

    public void onRecipesRemoved(ServerPlayer source, Collection<RecipeHolder<?>> recipes) {
        if (this.ctx.isSyncingRecipes() || !this.ctx.isAttached(source)) {
            return;
        }
        String hiveId = this.ctx.getAttachedHiveId(source.getUUID());
        HiveMind hive = hiveId != null ? this.ctx.data().getIfPresent(hiveId) : null;
        if (hive == null) {
            return;
        }

        hive.removeRecipes(recipes);
        this.ctx.data().setDirty();

        this.ctx.setSyncingRecipes(true);
        try {
            for (ServerPlayer other : this.ctx.getOnlineMembers(hiveId)) {
                if (other == source) {
                    continue;
                }
                other.getRecipeBook().removeRecipes(recipes, other);
            }
        } finally {
            this.ctx.setSyncingRecipes(false);
        }
    }
}
