package net.iakee.hivemind.core;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence codec and serialization DTOs for {@link HiveMind}.
 * Keeps SavedData schema details separated from runtime hive domain rules.
 */
public final class HiveMindCodec {
    private HiveMindCodec() {
    }

    private record InventoryState(
        List<ItemStackWithSlot> items,
        List<ItemStackWithSlot> enderChest,
        Map<EquipmentSlot, ItemStack> equipment,
        int selectedHotbarSlot
    ) {
        static final InventoryState EMPTY = new InventoryState(List.of(), List.of(), Map.of(), 0);
        static final Codec<InventoryState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ItemStackWithSlot.CODEC.listOf().optionalFieldOf("items", List.of()).forGetter(InventoryState::items),
            ItemStackWithSlot.CODEC.listOf().optionalFieldOf("ender_chest", List.of()).forGetter(InventoryState::enderChest),
            Codec.unboundedMap(EquipmentSlot.CODEC, ItemStack.CODEC)
                .optionalFieldOf("equipment", Map.of())
                .forGetter(InventoryState::equipment),
            Codec.INT.optionalFieldOf("selected_hotbar_slot", 0).forGetter(InventoryState::selectedHotbarSlot)
        ).apply(instance, InventoryState::new));
    }

    private record VitalsState(
        float health,
        float absorption,
        int foodLevel,
        float saturationLevel,
        float exhaustionLevel,
        int foodTickTimer,
        int airSupply,
        int fireTicks,
        int freezeTicks,
        List<MobEffectInstance> effects
    ) {
        static final VitalsState DEFAULT = new VitalsState(
            20.0F,
            0.0F,
            20,
            5.0F,
            0.0F,
            0,
            HiveMind.DEFAULT_AIR_SUPPLY,
            0,
            0,
            List.of()
        );
        static final Codec<VitalsState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.FLOAT.optionalFieldOf("health", 20.0F).forGetter(VitalsState::health),
            Codec.FLOAT.optionalFieldOf("absorption", 0.0F).forGetter(VitalsState::absorption),
            Codec.INT.optionalFieldOf("food_level", 20).forGetter(VitalsState::foodLevel),
            Codec.FLOAT.optionalFieldOf("saturation_level", 5.0F).forGetter(VitalsState::saturationLevel),
            Codec.FLOAT.optionalFieldOf("exhaustion_level", 0.0F).forGetter(VitalsState::exhaustionLevel),
            Codec.INT.optionalFieldOf("food_tick_timer", 0).forGetter(VitalsState::foodTickTimer),
            Codec.INT.optionalFieldOf("air_supply", HiveMind.DEFAULT_AIR_SUPPLY).forGetter(VitalsState::airSupply),
            Codec.INT.optionalFieldOf("fire_ticks", 0).forGetter(VitalsState::fireTicks),
            Codec.INT.optionalFieldOf("freeze_ticks", 0).forGetter(VitalsState::freezeTicks),
            MobEffectInstance.CODEC.listOf().optionalFieldOf("effects", List.of()).forGetter(VitalsState::effects)
        ).apply(instance, VitalsState::new));
    }

    private record PlayerRemainderState(
        double damage,
        double heal,
        double absorption,
        double healthBoost,
        double infestedChanceScale,
        Map<Holder<MobEffect>, Double> effectDurations,
        Map<Holder<MobEffect>, Double> effectTriggers
    ) {
        static final Codec<PlayerRemainderState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.DOUBLE.optionalFieldOf("damage", 0.0D).forGetter(PlayerRemainderState::damage),
            Codec.DOUBLE.optionalFieldOf("heal", 0.0D).forGetter(PlayerRemainderState::heal),
            Codec.DOUBLE.optionalFieldOf("absorption", 0.0D).forGetter(PlayerRemainderState::absorption),
            Codec.DOUBLE.optionalFieldOf("health_boost", 0.0D).forGetter(PlayerRemainderState::healthBoost),
            Codec.DOUBLE.optionalFieldOf("infested_chance_scale", 1.0D).forGetter(PlayerRemainderState::infestedChanceScale),
            Codec.unboundedMap(MobEffect.CODEC, Codec.DOUBLE)
                .optionalFieldOf("effect_durations", Map.of())
                .forGetter(PlayerRemainderState::effectDurations),
            Codec.unboundedMap(MobEffect.CODEC, Codec.DOUBLE)
                .optionalFieldOf("effect_triggers", Map.of())
                .forGetter(PlayerRemainderState::effectTriggers)
        ).apply(instance, PlayerRemainderState::new));
    }

    private record ProgressState(
        int xpLevel,
        int xpTotal,
        float xpProgress,
        double xpRemainder,
        double xpLevelRemainder,
        int enchantmentSeed,
        Optional<ServerPlayer.RespawnConfig> respawn,
        Map<Identifier, AdvancementProgress> advancements,
        List<ResourceKey<Recipe<?>>> knownRecipes,
        List<ResourceKey<Recipe<?>>> highlightRecipes
    ) {
        static final ProgressState DEFAULT = new ProgressState(0, 0, 0.0F, 0.0D, 0.0D, 0, Optional.empty(), Map.of(), List.of(), List.of());
        static final Codec<ProgressState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("xp_level", 0).forGetter(ProgressState::xpLevel),
            Codec.INT.optionalFieldOf("xp_total", 0).forGetter(ProgressState::xpTotal),
            Codec.FLOAT.optionalFieldOf("xp_progress", 0.0F).forGetter(ProgressState::xpProgress),
            Codec.DOUBLE.optionalFieldOf("xp_remainder", 0.0D).forGetter(ProgressState::xpRemainder),
            Codec.DOUBLE.optionalFieldOf("xp_level_remainder", 0.0D).forGetter(ProgressState::xpLevelRemainder),
            Codec.INT.optionalFieldOf("enchantment_seed", 0).forGetter(ProgressState::enchantmentSeed),
            ServerPlayer.RespawnConfig.CODEC.optionalFieldOf("respawn").forGetter(ProgressState::respawn),
            Codec.unboundedMap(Identifier.CODEC, AdvancementProgress.CODEC)
                .optionalFieldOf("advancements", Map.of())
                .forGetter(ProgressState::advancements),
            Recipe.KEY_CODEC.listOf().optionalFieldOf("known_recipes", List.of()).forGetter(ProgressState::knownRecipes),
            Recipe.KEY_CODEC.listOf().optionalFieldOf("highlight_recipes", List.of()).forGetter(ProgressState::highlightRecipes)
        ).apply(instance, ProgressState::new));
    }

    private record ManagementState(
        Optional<String> leaderUuid,
        String leaderName,
        String displayName,
        HivePrivacyMode privacy,
        String passwordHash,
        Map<String, String> knownMembers,
        boolean customSettings,
        HiveSettings settings,
        Optional<Boolean> managed
    ) {
        static final ManagementState DEFAULT = new ManagementState(
            Optional.empty(),
            "",
            "",
            HivePrivacyMode.OPEN,
            "",
            Map.of(),
            false,
            HiveSettings.defaults(),
            Optional.empty()
        );
        static final Codec<ManagementState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.optionalFieldOf("leader_uuid").forGetter(ManagementState::leaderUuid),
            Codec.STRING.optionalFieldOf("leader_name", "").forGetter(ManagementState::leaderName),
            Codec.STRING.optionalFieldOf("display_name", "").forGetter(ManagementState::displayName),
            HivePrivacyMode.CODEC.optionalFieldOf("privacy", HivePrivacyMode.OPEN).forGetter(ManagementState::privacy),
            Codec.STRING.optionalFieldOf("password_hash", "").forGetter(ManagementState::passwordHash),
            Codec.unboundedMap(Codec.STRING, Codec.STRING)
                .optionalFieldOf("known_members", Map.of())
                .forGetter(ManagementState::knownMembers),
            Codec.BOOL.optionalFieldOf("custom_settings", false).forGetter(ManagementState::customSettings),
            HiveSettings.persisted(HiveSettings.CODEC, "settings", HiveSettings.defaults()).forGetter(ManagementState::settings),
            Codec.BOOL.optionalFieldOf("managed").forGetter(ManagementState::managed)
        ).apply(instance, ManagementState::new));
    }

    public static final Codec<HiveMind> CODEC = RecordCodecBuilder.create(instance -> instance.group(
        Codec.STRING.fieldOf("id").forGetter(HiveMind::getId),
        Codec.BOOL.optionalFieldOf("initialized", false).forGetter(HiveMind::isInitialized),
        InventoryState.CODEC.optionalFieldOf("inventory_state", InventoryState.EMPTY).forGetter(HiveMindCodec::encodeInventoryState),
        VitalsState.CODEC.optionalFieldOf("vitals_state", VitalsState.DEFAULT).forGetter(HiveMindCodec::encodeVitalsState),
        ProgressState.CODEC.optionalFieldOf("progress_state", ProgressState.DEFAULT).forGetter(HiveMindCodec::encodeProgressState),
        Codec.unboundedMap(Codec.STRING, PlayerRemainderState.CODEC)
            .optionalFieldOf("player_remainders", Map.of())
            .forGetter(HiveMindCodec::encodePlayerRemainders),
        ItemStack.CODEC.listOf().optionalFieldOf("pending_sync_drops", List.of()).forGetter(HiveMindCodec::encodePendingSyncDrops),
        Codec.LONG.optionalFieldOf("last_active_epoch", 0L).forGetter(HiveMind::getLastActiveEpoch),
        Codec.LONG.optionalFieldOf("last_active_game_time", 0L).forGetter(HiveMind::getLastActiveGameTime),
        Codec.BOOL.optionalFieldOf("orphaned", false).forGetter(HiveMind::isOrphaned),
        Codec.LONG.optionalFieldOf("orphaned_epoch", 0L).forGetter(HiveMind::getOrphanedEpoch),
        ManagementState.CODEC.optionalFieldOf("management", ManagementState.DEFAULT).forGetter(HiveMindCodec::encodeManagementState)
    ).apply(instance, HiveMindCodec::fromCodec));

    private static HiveMind fromCodec(
        String id,
        boolean initialized,
        InventoryState invState,
        VitalsState vitals,
        ProgressState progress,
        Map<String, PlayerRemainderState> remainders,
        List<ItemStack> pendingSyncDrops,
        long lastActiveEpoch,
        long lastActiveGameTime,
        boolean orphaned,
        long orphanedEpoch,
        ManagementState management
    ) {
        HiveMind hive = new HiveMind(id);
        hive.applyLifecycleFromCodec(initialized, lastActiveEpoch, lastActiveGameTime, orphaned, orphanedEpoch);

        if (management != null) {
            UUID leaderUuid = parseUuidOrNull(management.leaderUuid().orElse(null));
            Map<UUID, String> parsedMembers = new LinkedHashMap<>();
            management.knownMembers().forEach((uuidStr, name) -> {
                UUID uuid = parseUuidOrNull(uuidStr);
                if (uuid != null && name != null && !name.isBlank()) {
                    parsedMembers.put(uuid, name);
                }
            });
            hive.applyManagementFromCodec(
                leaderUuid,
                management.leaderName(),
                management.displayName(),
                management.privacy(),
                management.passwordHash(),
                parsedMembers,
                management.customSettings(),
                management.settings(),
                management.managed()
            );
        }

        for (ItemStackWithSlot entry : invState.items()) {
            if (entry.isValidInContainer(HiveMind.MAIN_INVENTORY_SIZE)) {
                hive.getItems().set(entry.slot(), entry.stack().copy());
            }
        }
        for (ItemStackWithSlot entry : invState.enderChest()) {
            if (entry.isValidInContainer(HiveMind.ENDER_CHEST_SIZE)) {
                hive.getEnderChestItems().set(entry.slot(), entry.stack().copy());
            }
        }
        invState.equipment().forEach((slot, stack) -> {
            if (slot != EquipmentSlot.MAINHAND && !stack.isEmpty()) {
                hive.getEquipmentMap().put(slot, stack.copy());
            }
        });
        hive.setSelectedHotbarSlot(invState.selectedHotbarSlot());

        hive.setHealth(vitals.health());
        hive.setAbsorption(vitals.absorption());
        FoodData food = hive.getFoodData();
        food.setFoodLevel(Mth.clamp(vitals.foodLevel(), 0, 20));
        food.setSaturation(Mth.clamp(vitals.saturationLevel(), 0.0F, 20.0F));
        ((HiveFoodDataFieldsAccess) food).hivemind$setExhaustionLevel(Math.max(0.0F, vitals.exhaustionLevel()));
        ((HiveFoodDataFieldsAccess) food).hivemind$setTickTimer(Math.max(0, vitals.foodTickTimer()));
        hive.setAirSupply(Mth.clamp(vitals.airSupply(), -20, HiveMind.DEFAULT_AIR_SUPPLY));
        hive.setRemainingFireTicks(vitals.fireTicks());
        hive.setTicksFrozen(Mth.clamp(vitals.freezeTicks(), 0, 140));
        for (MobEffectInstance effect : vitals.effects()) {
            hive.putEffect(effect);
        }

        hive.setExperience(progress.xpLevel(), progress.xpTotal(), progress.xpProgress());
        hive.setXpRemainder(progress.xpRemainder());
        hive.setXpLevelRemainder(progress.xpLevelRemainder());
        hive.setEnchantmentSeed(progress.enchantmentSeed());
        hive.setRespawnConfig(progress.respawn().orElse(null));
        progress.advancements().forEach((advId, advProg) -> {
            if (advProg.hasProgress()) {
                hive.getAdvancements().put(advId, advProg);
            }
        });
        hive.getKnownRecipes().addAll(progress.knownRecipes());
        hive.getHighlightRecipes().addAll(progress.highlightRecipes());

        remainders.forEach((uuidStr, state) -> {
            UUID uuid = parseUuidOrNull(uuidStr);
            if (uuid != null) {
                hive.remainders().importSnapshot(uuid, new HivePlayerRemainders.Snapshot(
                    state.damage(),
                    state.heal(),
                    state.absorption(),
                    state.healthBoost(),
                    state.infestedChanceScale(),
                    state.effectDurations(),
                    state.effectTriggers()
                ));
            }
        });

        for (ItemStack pending : pendingSyncDrops) {
            hive.addPendingSyncDrop(pending);
        }

        return hive;
    }

    private static UUID parseUuidOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static List<ItemStack> encodePendingSyncDrops(HiveMind hive) {
        List<ItemStack> drops = hive.pendingSyncDropsView();
        if (drops.isEmpty()) {
            return List.of();
        }
        List<ItemStack> copies = new ArrayList<>(drops.size());
        for (ItemStack stack : drops) {
            if (!stack.isEmpty()) {
                copies.add(stack.copy());
            }
        }
        return copies;
    }

    private static InventoryState encodeInventoryState(HiveMind hive) {
        EnumMap<EquipmentSlot, ItemStack> equip = new EnumMap<>(EquipmentSlot.class);
        hive.getEquipmentMap().forEach((slot, stack) -> {
            if (slot != EquipmentSlot.MAINHAND && !stack.isEmpty()) {
                equip.put(slot, stack.copy());
            }
        });
        return new InventoryState(
            encodeSlotList(hive.getItems()),
            encodeSlotList(hive.getEnderChestItems()),
            equip,
            hive.getSelectedHotbarSlot()
        );
    }

    private static List<ItemStackWithSlot> encodeSlotList(NonNullList<ItemStack> slotList) {
        List<ItemStackWithSlot> list = new ArrayList<>();
        for (int i = 0; i < slotList.size(); i++) {
            ItemStack stack = slotList.get(i);
            if (!stack.isEmpty()) {
                list.add(new ItemStackWithSlot(i, stack.copy()));
            }
        }
        return list;
    }

    private static VitalsState encodeVitalsState(HiveMind hive) {
        List<MobEffectInstance> effectCopies = new ArrayList<>(hive.getEffects().size());
        for (MobEffectInstance effect : hive.getEffects().values()) {
            effectCopies.add(new MobEffectInstance(effect));
        }
        FoodData food = hive.getFoodData();
        return new VitalsState(
            hive.getHealth(),
            hive.getAbsorption(),
            food.getFoodLevel(),
            food.getSaturationLevel(),
            ((HiveFoodDataFieldsAccess) food).hivemind$getExhaustionLevel(),
            ((HiveFoodDataFieldsAccess) food).hivemind$getTickTimer(),
            hive.getAirSupply(),
            hive.getRemainingFireTicks(),
            hive.getTicksFrozen(),
            effectCopies
        );
    }

    private static ProgressState encodeProgressState(HiveMind hive) {
        Map<Identifier, AdvancementProgress> advMap = new LinkedHashMap<>();
        hive.getAdvancements().forEach((advId, prog) -> {
            if (prog.hasProgress()) {
                advMap.put(advId, prog);
            }
        });
        return new ProgressState(
            hive.getExperienceLevel(),
            hive.getTotalExperience(),
            hive.getExperienceProgress(),
            hive.getXpRemainder(),
            hive.getXpLevelRemainder(),
            hive.getEnchantmentSeed(),
            Optional.ofNullable(hive.getRespawnConfig()),
            advMap,
            List.copyOf(hive.getKnownRecipes()),
            List.copyOf(hive.getHighlightRecipes())
        );
    }

    private static Map<String, PlayerRemainderState> encodePlayerRemainders(HiveMind hive) {
        Map<UUID, HivePlayerRemainders.Snapshot> snapshots = hive.remainders().exportSnapshots();
        if (snapshots.isEmpty()) {
            return Map.of();
        }
        Map<String, PlayerRemainderState> encoded = new LinkedHashMap<>(snapshots.size());
        snapshots.forEach((uuid, snap) -> encoded.put(uuid.toString(), new PlayerRemainderState(
            snap.damage(),
            snap.heal(),
            snap.absorption(),
            snap.healthBoost(),
            snap.infestedChanceScale(),
            snap.effectDurations(),
            snap.effectTriggers()
        )));
        return encoded;
    }

    private static ManagementState encodeManagementState(HiveMind hive) {
        Map<String, String> members = new LinkedHashMap<>(hive.getKnownMembers().size());
        hive.getKnownMembers().forEach((uuid, name) -> members.put(uuid.toString(), name));
        return new ManagementState(
            Optional.ofNullable(hive.getLeaderUuid()).map(UUID::toString),
            hive.getLeaderName(),
            hive.getDisplayName(),
            hive.getPrivacyMode(),
            hive.passwordHashForCodec(),
            members,
            hive.isCustomSettings(),
            hive.rawSettingsForCodec(),
            Optional.of(hive.isManaged())
        );
    }
}
