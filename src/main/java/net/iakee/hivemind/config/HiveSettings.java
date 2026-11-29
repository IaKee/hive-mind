package net.iakee.hivemind.config;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.iakee.hivemind.config.HiveMindConfig.MobSoundFilter;
import net.iakee.hivemind.config.HiveMindConfig.MultiMemberScalingMode;
import net.iakee.hivemind.config.HiveMindConfig.SlotSyncState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.EquipmentSlot;

/**
 * Immutable snapshot of per-hive sharing and scaling rules.
 * Can be customized per hive by its leader or inherited from {@link HiveMindConfig} defaults.
 */
public record HiveSettings(
    boolean sharedKnockback,
    boolean sharedEnderPearl,
    boolean sharedPortals,
    boolean underwaterMuffle,
    boolean sharedMobSounds,
    MobSoundFilter sharedMobSoundFilter,
    int sharedMobSoundVolume,
    boolean sharedCaveSounds,
    MultiMemberScalingMode lavaDamageMode,
    MultiMemberScalingMode underwaterBreathMode,
    MultiMemberScalingMode dotDamageMode,
    boolean comunism,
    boolean friendlyPets,
    boolean excludeCreativeFromDeath,
    boolean wipeCreativeInventoryOnDeath,
    boolean randomDeathLoot,
    float hungerWeight,
    float xpWeight,
    int affinity,
    boolean syncEffects,
    boolean syncAdvancements,
    boolean syncHotbar,
    boolean syncHelmet,
    boolean syncChestplate,
    boolean syncLeggings,
    boolean syncBoots,
    boolean syncMainHand,
    boolean syncOffHand,
    boolean sharedStorage
) {
    private record SlotGroup(
        boolean syncHotbar,
        boolean syncMainHand,
        boolean syncOffHand,
        boolean syncHelmet,
        boolean syncChestplate,
        boolean syncLeggings,
        boolean syncBoots
    ) {
        static final Codec<SlotGroup> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("sync_hotbar", true).forGetter(SlotGroup::syncHotbar),
            Codec.BOOL.optionalFieldOf("sync_main_hand", false).forGetter(SlotGroup::syncMainHand),
            Codec.BOOL.optionalFieldOf("sync_off_hand", false).forGetter(SlotGroup::syncOffHand),
            Codec.BOOL.optionalFieldOf("sync_helmet", true).forGetter(SlotGroup::syncHelmet),
            Codec.BOOL.optionalFieldOf("sync_chestplate", true).forGetter(SlotGroup::syncChestplate),
            Codec.BOOL.optionalFieldOf("sync_leggings", true).forGetter(SlotGroup::syncLeggings),
            Codec.BOOL.optionalFieldOf("sync_boots", true).forGetter(SlotGroup::syncBoots)
        ).apply(instance, SlotGroup::new));
    }

    private record CombatDeathGroup(
        boolean sharedKnockback,
        boolean friendlyPets,
        MultiMemberScalingMode lavaDamageMode,
        MultiMemberScalingMode underwaterBreathMode,
        MultiMemberScalingMode dotDamageMode,
        boolean excludeCreativeFromDeath,
        boolean wipeCreativeInventoryOnDeath,
        boolean randomDeathLoot,
        boolean comunism
    ) {
        static final Codec<MultiMemberScalingMode> SCALING_CODEC = Codec.STRING.xmap(
            MultiMemberScalingMode::fromString,
            MultiMemberScalingMode::configValue
        );
        static final Codec<CombatDeathGroup> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("shared_knockback", true).forGetter(CombatDeathGroup::sharedKnockback),
            Codec.BOOL.optionalFieldOf("friendly_pets", true).forGetter(CombatDeathGroup::friendlyPets),
            SCALING_CODEC.optionalFieldOf("lava_damage_mode", MultiMemberScalingMode.CAP_1X).forGetter(CombatDeathGroup::lavaDamageMode),
            SCALING_CODEC.optionalFieldOf("underwater_breath_mode", MultiMemberScalingMode.CAP_1X).forGetter(CombatDeathGroup::underwaterBreathMode),
            SCALING_CODEC.optionalFieldOf("dot_damage_mode", MultiMemberScalingMode.CAP_1X).forGetter(CombatDeathGroup::dotDamageMode),
            Codec.BOOL.optionalFieldOf("exclude_creative_from_death", true).forGetter(CombatDeathGroup::excludeCreativeFromDeath),
            Codec.BOOL.optionalFieldOf("wipe_creative_inventory_on_death", true).forGetter(CombatDeathGroup::wipeCreativeInventoryOnDeath),
            Codec.BOOL.optionalFieldOf("random_death_loot", true).forGetter(CombatDeathGroup::randomDeathLoot),
            Codec.BOOL.optionalFieldOf("comunism", false).forGetter(CombatDeathGroup::comunism)
        ).apply(instance, CombatDeathGroup::new));
    }

    private record ProgressionAudioGroup(
        float hungerWeight,
        float xpWeight,
        int affinity,
        boolean syncEffects,
        boolean syncAdvancements,
        boolean sharedEnderPearl,
        boolean sharedPortals,
        boolean underwaterMuffle,
        boolean sharedMobSounds,
        MobSoundFilter sharedMobSoundFilter,
        int sharedMobSoundVolume,
        boolean sharedCaveSounds
    ) {
        static final Codec<MobSoundFilter> SOUND_FILTER_CODEC = Codec.STRING.xmap(
            MobSoundFilter::fromString,
            MobSoundFilter::configValue
        );
        static final Codec<ProgressionAudioGroup> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.FLOAT.optionalFieldOf("hunger_weight", 1.0F).forGetter(ProgressionAudioGroup::hungerWeight),
            Codec.FLOAT.optionalFieldOf("xp_weight", 1.0F).forGetter(ProgressionAudioGroup::xpWeight),
            Codec.INT.optionalFieldOf("affinity", HiveMindConfig.MAX_AFFINITY).forGetter(ProgressionAudioGroup::affinity),
            Codec.BOOL.optionalFieldOf("sync_effects", true).forGetter(ProgressionAudioGroup::syncEffects),
            Codec.BOOL.optionalFieldOf("sync_advancements", true).forGetter(ProgressionAudioGroup::syncAdvancements),
            Codec.BOOL.optionalFieldOf("shared_ender_pearl", true).forGetter(ProgressionAudioGroup::sharedEnderPearl),
            Codec.BOOL.optionalFieldOf("shared_portals", true).forGetter(ProgressionAudioGroup::sharedPortals),
            Codec.BOOL.optionalFieldOf("underwater_muffle", true).forGetter(ProgressionAudioGroup::underwaterMuffle),
            Codec.BOOL.optionalFieldOf("shared_mob_sounds", true).forGetter(ProgressionAudioGroup::sharedMobSounds),
            SOUND_FILTER_CODEC.optionalFieldOf("shared_mob_sound_filter", MobSoundFilter.ALL).forGetter(ProgressionAudioGroup::sharedMobSoundFilter),
            Codec.INT.optionalFieldOf("shared_mob_sound_volume", HiveMindConfig.MAX_SHARED_MOB_SOUND_VOLUME).forGetter(ProgressionAudioGroup::sharedMobSoundVolume),
            Codec.BOOL.optionalFieldOf("shared_cave_sounds", true).forGetter(ProgressionAudioGroup::sharedCaveSounds)
        ).apply(instance, ProgressionAudioGroup::new));
    }

    public static final Codec<HiveSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
        SlotGroup.CODEC.optionalFieldOf("slots", new SlotGroup(true, false, false, true, true, true, true)).forGetter(HiveSettings::toSlotGroup),
        CombatDeathGroup.CODEC.optionalFieldOf("combat_death", new CombatDeathGroup(true, true, MultiMemberScalingMode.CAP_1X, MultiMemberScalingMode.CAP_1X, MultiMemberScalingMode.CAP_1X, true, true, true, false)).forGetter(HiveSettings::toCombatDeathGroup),
        ProgressionAudioGroup.CODEC.optionalFieldOf("progression_audio", new ProgressionAudioGroup(1.0F, 1.0F, HiveMindConfig.MAX_AFFINITY, true, true, true, true, true, true, MobSoundFilter.ALL, HiveMindConfig.MAX_SHARED_MOB_SOUND_VOLUME, true)).forGetter(HiveSettings::toProgressionAudioGroup),
        Codec.BOOL.optionalFieldOf("shared_storage", false).forGetter(HiveSettings::sharedStorage)
    ).apply(instance, HiveSettings::fromGroups));

    public static final StreamCodec<FriendlyByteBuf, HiveSettings> STREAM_CODEC = StreamCodec.of(
        HiveSettings::write,
        HiveSettings::read
    );

    public static HiveSettings defaults() {
        return new HiveSettings(
            true,
            true,
            true,
            true,
            true,
            MobSoundFilter.ALL,
            HiveMindConfig.MAX_SHARED_MOB_SOUND_VOLUME,
            true,
            MultiMemberScalingMode.CAP_1X,
            MultiMemberScalingMode.CAP_1X,
            MultiMemberScalingMode.CAP_1X,
            false,
            true,
            true,
            true,
            true,
            1.0F,
            1.0F,
            HiveMindConfig.MAX_AFFINITY,
            true,
            true,
            true,
            true,
            true,
            true,
            true,
            false,
            false,
            false
        );
    }

    private SlotGroup toSlotGroup() {
        return new SlotGroup(this.syncHotbar, this.syncMainHand, this.syncOffHand, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots);
    }

    private CombatDeathGroup toCombatDeathGroup() {
        return new CombatDeathGroup(
            this.sharedKnockback,
            this.friendlyPets,
            this.lavaDamageMode,
            this.underwaterBreathMode,
            this.dotDamageMode,
            this.excludeCreativeFromDeath,
            this.wipeCreativeInventoryOnDeath,
            this.randomDeathLoot,
            this.comunism
        );
    }

    private ProgressionAudioGroup toProgressionAudioGroup() {
        return new ProgressionAudioGroup(
            this.hungerWeight,
            this.xpWeight,
            this.affinity,
            this.syncEffects,
            this.syncAdvancements,
            this.sharedEnderPearl,
            this.sharedPortals,
            this.underwaterMuffle,
            this.sharedMobSounds,
            this.sharedMobSoundFilter,
            this.sharedMobSoundVolume,
            this.sharedCaveSounds
        );
    }

    private static HiveSettings fromGroups(SlotGroup slots, CombatDeathGroup cd, ProgressionAudioGroup pa, boolean sharedStorage) {
        return new HiveSettings(
            cd.sharedKnockback(),
            pa.sharedEnderPearl(),
            pa.sharedPortals(),
            pa.underwaterMuffle(),
            pa.sharedMobSounds(),
            pa.sharedMobSoundFilter(),
            pa.sharedMobSoundVolume(),
            pa.sharedCaveSounds(),
            cd.lavaDamageMode(),
            cd.underwaterBreathMode(),
            cd.dotDamageMode(),
            cd.comunism(),
            cd.friendlyPets(),
            cd.excludeCreativeFromDeath(),
            cd.wipeCreativeInventoryOnDeath(),
            cd.randomDeathLoot(),
            pa.hungerWeight(),
            pa.xpWeight(),
            pa.affinity(),
            pa.syncEffects(),
            pa.syncAdvancements(),
            slots.syncHotbar(),
            slots.syncHelmet(),
            slots.syncChestplate(),
            slots.syncLeggings(),
            slots.syncBoots(),
            slots.syncMainHand(),
            slots.syncOffHand(),
            sharedStorage
        ).sanitized();
    }

    public HiveSettings sanitized() {
        float cleanHunger = Float.isFinite(this.hungerWeight)
            ? Math.max(HiveMindConfig.MIN_HUNGER_WEIGHT, Math.min(HiveMindConfig.MAX_HUNGER_WEIGHT, this.hungerWeight))
            : 1.0F;
        float cleanXp = Float.isFinite(this.xpWeight)
            ? Math.max(HiveMindConfig.MIN_XP_WEIGHT, Math.min(HiveMindConfig.MAX_XP_WEIGHT, this.xpWeight))
            : 1.0F;
        int cleanAffinity = Math.max(HiveMindConfig.MIN_AFFINITY, Math.min(HiveMindConfig.MAX_AFFINITY, this.affinity));
        int cleanVolume = Math.max(HiveMindConfig.MIN_SHARED_MOB_SOUND_VOLUME, Math.min(HiveMindConfig.MAX_SHARED_MOB_SOUND_VOLUME, this.sharedMobSoundVolume));
        MobSoundFilter cleanFilter = this.sharedMobSoundFilter != null ? this.sharedMobSoundFilter : MobSoundFilter.ALL;
        MultiMemberScalingMode cleanLava = this.lavaDamageMode != null ? this.lavaDamageMode : MultiMemberScalingMode.CAP_1X;
        MultiMemberScalingMode cleanBreath = this.underwaterBreathMode != null ? this.underwaterBreathMode : MultiMemberScalingMode.CAP_1X;
        MultiMemberScalingMode cleanDot = this.dotDamageMode != null ? this.dotDamageMode : MultiMemberScalingMode.CAP_1X;
        return new HiveSettings(
            this.sharedKnockback,
            this.sharedEnderPearl,
            this.sharedPortals,
            this.underwaterMuffle,
            this.sharedMobSounds,
            cleanFilter,
            cleanVolume,
            this.sharedCaveSounds,
            cleanLava,
            cleanBreath,
            cleanDot,
            this.comunism,
            this.friendlyPets,
            this.excludeCreativeFromDeath,
            this.wipeCreativeInventoryOnDeath,
            this.randomDeathLoot,
            cleanHunger,
            cleanXp,
            cleanAffinity,
            this.syncEffects,
            this.syncAdvancements,
            this.syncHotbar,
            this.syncHelmet,
            this.syncChestplate,
            this.syncLeggings,
            this.syncBoots,
            this.syncMainHand,
            this.syncOffHand,
            this.sharedStorage
        );
    }

    private static void write(FriendlyByteBuf out, HiveSettings s) {
        HiveSettings clean = s.sanitized();
        out.writeBoolean(clean.sharedKnockback);
        out.writeBoolean(clean.sharedEnderPearl);
        out.writeBoolean(clean.sharedPortals);
        out.writeBoolean(clean.underwaterMuffle);
        out.writeBoolean(clean.sharedMobSounds);
        out.writeVarInt(clean.sharedMobSoundFilter.ordinal());
        out.writeVarInt(clean.sharedMobSoundVolume);
        out.writeBoolean(clean.sharedCaveSounds);
        out.writeVarInt(clean.lavaDamageMode.ordinal());
        out.writeVarInt(clean.underwaterBreathMode.ordinal());
        out.writeVarInt(clean.dotDamageMode.ordinal());
        out.writeBoolean(clean.comunism);
        out.writeBoolean(clean.friendlyPets);
        out.writeBoolean(clean.excludeCreativeFromDeath);
        out.writeBoolean(clean.wipeCreativeInventoryOnDeath);
        out.writeBoolean(clean.randomDeathLoot);
        out.writeFloat(clean.hungerWeight);
        out.writeFloat(clean.xpWeight);
        out.writeVarInt(clean.affinity);
        out.writeBoolean(clean.syncEffects);
        out.writeBoolean(clean.syncAdvancements);
        out.writeBoolean(clean.syncHotbar);
        out.writeBoolean(clean.syncHelmet);
        out.writeBoolean(clean.syncChestplate);
        out.writeBoolean(clean.syncLeggings);
        out.writeBoolean(clean.syncBoots);
        out.writeBoolean(clean.syncMainHand);
        out.writeBoolean(clean.syncOffHand);
        out.writeBoolean(clean.sharedStorage);
    }

    private static HiveSettings read(FriendlyByteBuf in) {
        boolean sharedKnockback = in.readBoolean();
        boolean sharedEnderPearl = in.readBoolean();
        boolean sharedPortals = in.readBoolean();
        boolean underwaterMuffle = in.readBoolean();
        boolean sharedMobSounds = in.readBoolean();
        MobSoundFilter[] filters = MobSoundFilter.values();
        int filterOrd = in.readVarInt();
        MobSoundFilter filter = (filterOrd >= 0 && filterOrd < filters.length) ? filters[filterOrd] : MobSoundFilter.ALL;
        int volume = in.readVarInt();
        boolean sharedCaveSounds = in.readBoolean();
        MultiMemberScalingMode[] modes = MultiMemberScalingMode.values();
        int lavaOrd = in.readVarInt();
        MultiMemberScalingMode lavaMode = (lavaOrd >= 0 && lavaOrd < modes.length) ? modes[lavaOrd] : MultiMemberScalingMode.CAP_1X;
        int breathOrd = in.readVarInt();
        MultiMemberScalingMode breathMode = (breathOrd >= 0 && breathOrd < modes.length) ? modes[breathOrd] : MultiMemberScalingMode.CAP_1X;
        int dotOrd = in.readVarInt();
        MultiMemberScalingMode dotMode = (dotOrd >= 0 && dotOrd < modes.length) ? modes[dotOrd] : MultiMemberScalingMode.CAP_1X;
        boolean comunism = in.readBoolean();
        boolean friendlyPets = in.readBoolean();
        boolean excludeCreative = in.readBoolean();
        boolean wipeCreative = in.readBoolean();
        boolean randomDeathLoot = in.readBoolean();
        float hungerWeight = in.readFloat();
        float xpWeight = in.readFloat();
        int affinity = in.readVarInt();
        boolean syncEffects = in.readBoolean();
        boolean syncAdvancements = in.readBoolean();
        boolean syncHotbar = in.readBoolean();
        boolean syncHelmet = in.readBoolean();
        boolean syncChestplate = in.readBoolean();
        boolean syncLeggings = in.readBoolean();
        boolean syncBoots = in.readBoolean();
        boolean syncMainHand = in.readBoolean();
        boolean syncOffHand = in.readBoolean();
        boolean sharedStorage = in.readBoolean();
        return new HiveSettings(
            sharedKnockback,
            sharedEnderPearl,
            sharedPortals,
            underwaterMuffle,
            sharedMobSounds,
            filter,
            volume,
            sharedCaveSounds,
            lavaMode,
            breathMode,
            dotMode,
            comunism,
            friendlyPets,
            excludeCreative,
            wipeCreative,
            randomDeathLoot,
            hungerWeight,
            xpWeight,
            affinity,
            syncEffects,
            syncAdvancements,
            syncHotbar,
            syncHelmet,
            syncChestplate,
            syncLeggings,
            syncBoots,
            syncMainHand,
            syncOffHand,
            sharedStorage
        ).sanitized();
    }

    public SlotSyncState slotSyncState() {
        return new SlotSyncState(
            this.syncHotbar,
            this.syncMainHand,
            this.syncOffHand,
            this.syncHelmet,
            this.syncChestplate,
            this.syncLeggings,
            this.syncBoots
        );
    }

    public boolean isMainHandSynced() {
        return this.syncHotbar && this.syncMainHand;
    }

    public boolean isHotbarSlotSynced(int slot) {
        if (slot < 0 || slot >= 9) {
            return true;
        }
        return this.syncHotbar;
    }

    public boolean isEquipmentSlotSynced(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> this.syncHelmet;
            case CHEST -> this.syncChestplate;
            case LEGS -> this.syncLeggings;
            case FEET -> this.syncBoots;
            case OFFHAND -> this.syncOffHand;
            case MAINHAND -> isMainHandSynced();
            default -> true;
        };
    }

    public boolean isFullAffinity() {
        return this.affinity >= HiveMindConfig.MAX_AFFINITY;
    }

    public float affinityFactor() {
        return this.affinity / 100.0F;
    }

    public double affinityFactorDouble() {
        return this.affinity / 100.0D;
    }

    public float sharedMobSoundVolumeFactor() {
        return this.sharedMobSoundVolume / 100.0F;
    }

    public boolean isLavaDamageCapped1x() {
        return this.lavaDamageMode.isCapped1x();
    }

    public boolean isUnderwaterBreathCapped1x() {
        return this.underwaterBreathMode.isCapped1x();
    }

    public boolean isDotDamageCapped1x() {
        return this.dotDamageMode.isCapped1x();
    }

    public HiveSettings withBooleanSetting(String key, boolean enabled) {
        return switch (key) {
            case HiveMindConfig.KEY_SHARED_KNOCKBACK -> new HiveSettings(enabled, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_SHARED_ENDER_PEARL -> new HiveSettings(this.sharedKnockback, enabled, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_SHARED_PORTALS -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, enabled, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_UNDERWATER_MUFFLE -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, enabled, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_SHARED_MOB_SOUNDS -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, enabled, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_SHARED_CAVE_SOUNDS -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, enabled, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_COMUNISM -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, enabled, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_FRIENDLY_PETS -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, enabled, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_EXCLUDE_CREATIVE_FROM_DEATH -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, enabled, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_WIPE_CREATIVE_INVENTORY_ON_DEATH -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, enabled, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_RANDOM_DEATH_LOOT -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, enabled, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_SYNC_EFFECTS -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, enabled, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_SYNC_ADVANCEMENTS -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, enabled, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_SYNC_HOTBAR -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, enabled, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_SYNC_HELMET -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, enabled, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_SYNC_CHESTPLATE -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, enabled, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_SYNC_LEGGINGS -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, enabled, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_SYNC_BOOTS -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, enabled, this.syncMainHand, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_SYNC_MAIN_HAND -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, enabled, this.syncOffHand, this.sharedStorage);
            case HiveMindConfig.KEY_SYNC_OFF_HAND -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, enabled, this.sharedStorage);
            case HiveMindConfig.KEY_SHARED_STORAGE -> new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, enabled);
            default -> this;
        };
    }

    public HiveSettings withSharedMobSoundFilter(MobSoundFilter filter) {
        return new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, filter != null ? filter : MobSoundFilter.ALL, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
    }

    public HiveSettings withSharedMobSoundVolume(int volume) {
        int clean = Math.max(HiveMindConfig.MIN_SHARED_MOB_SOUND_VOLUME, Math.min(HiveMindConfig.MAX_SHARED_MOB_SOUND_VOLUME, volume));
        return new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, clean, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
    }

    public HiveSettings withLavaDamageMode(MultiMemberScalingMode mode) {
        return new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, mode != null ? mode : MultiMemberScalingMode.CAP_1X, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
    }

    public HiveSettings withUnderwaterBreathMode(MultiMemberScalingMode mode) {
        return new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, mode != null ? mode : MultiMemberScalingMode.CAP_1X, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
    }

    public HiveSettings withDotDamageMode(MultiMemberScalingMode mode) {
        return new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, mode != null ? mode : MultiMemberScalingMode.CAP_1X, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
    }

    public HiveSettings withHungerWeight(float weight) {
        float clean = Float.isFinite(weight)
            ? Math.max(HiveMindConfig.MIN_HUNGER_WEIGHT, Math.min(HiveMindConfig.MAX_HUNGER_WEIGHT, weight))
            : 1.0F;
        return new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, clean, this.xpWeight, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
    }

    public HiveSettings withXpWeight(float weight) {
        float clean = Float.isFinite(weight)
            ? Math.max(HiveMindConfig.MIN_XP_WEIGHT, Math.min(HiveMindConfig.MAX_XP_WEIGHT, weight))
            : 1.0F;
        return new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, clean, this.affinity, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
    }

    public HiveSettings withAffinity(int percent) {
        int clean = Math.max(HiveMindConfig.MIN_AFFINITY, Math.min(HiveMindConfig.MAX_AFFINITY, percent));
        return new HiveSettings(this.sharedKnockback, this.sharedEnderPearl, this.sharedPortals, this.underwaterMuffle, this.sharedMobSounds, this.sharedMobSoundFilter, this.sharedMobSoundVolume, this.sharedCaveSounds, this.lavaDamageMode, this.underwaterBreathMode, this.dotDamageMode, this.comunism, this.friendlyPets, this.excludeCreativeFromDeath, this.wipeCreativeInventoryOnDeath, this.randomDeathLoot, this.hungerWeight, this.xpWeight, clean, this.syncEffects, this.syncAdvancements, this.syncHotbar, this.syncHelmet, this.syncChestplate, this.syncLeggings, this.syncBoots, this.syncMainHand, this.syncOffHand, this.sharedStorage);
    }

    public HiveSettings withIntSetting(String key, int value) {
        return switch (key) {
            case HiveMindConfig.KEY_AFFINITY -> withAffinity(value);
            case HiveMindConfig.KEY_SHARED_MOB_SOUND_VOLUME -> withSharedMobSoundVolume(value);
            default -> this;
        };
    }

    public HiveSettings withFloatSetting(String key, float value) {
        return switch (key) {
            case HiveMindConfig.KEY_HUNGER_WEIGHT -> withHungerWeight(value);
            case HiveMindConfig.KEY_XP_WEIGHT -> withXpWeight(value);
            default -> this;
        };
    }

    public HiveSettings withScalingModeSetting(String key, MultiMemberScalingMode mode) {
        return switch (key) {
            case HiveMindConfig.KEY_LAVA_DAMAGE_MODE -> withLavaDamageMode(mode);
            case HiveMindConfig.KEY_UNDERWATER_BREATH_MODE -> withUnderwaterBreathMode(mode);
            case HiveMindConfig.KEY_DOT_DAMAGE_MODE -> withDotDamageMode(mode);
            default -> this;
        };
    }
}
