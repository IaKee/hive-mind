package net.iakee.hivemind.core;

import com.mojang.serialization.Codec;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.config.HiveSettings;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Canonical shared runtime state and domain rules for a single non-overlapping Hive Mind group.
 * Persistence schema lives in {@link HiveMindCodec}, fractional remainders in {@link HivePlayerRemainders},
 * and per-tick hazard/ticker tracking in {@link HiveTickState}.
 */
public final class HiveMind {
    public static final int MAIN_INVENTORY_SIZE = Inventory.INVENTORY_SIZE;
    public static final int ENDER_CHEST_SIZE = 27;
    public static final int DEFAULT_AIR_SUPPLY = 300;
    public static final Codec<HiveMind> CODEC = HiveMindCodec.CODEC;

    private static final String PBKDF2_PREFIX = "pbkdf2_sha256$";
    private static final int PBKDF2_ITERATIONS = 120_000;
    private static final int PBKDF2_SALT_BYTES = 16;
    private static final int PBKDF2_KEY_BITS = 256;
    private static final SecureRandom PASSWORD_RANDOM = new SecureRandom();

    private final String id;
    private boolean initialized;
    private final NonNullList<ItemStack> items;
    private final NonNullList<ItemStack> enderChestItems;
    private final EnumMap<EquipmentSlot, ItemStack> equipmentMap;
    private int selectedHotbarSlot = 0;
    private final FoodData foodData;
    private float health;
    private float absorption;
    private int airSupply;
    private int remainingFireTicks;
    private int ticksFrozen;
    private int experienceLevel;
    private int totalExperience;
    private float experienceProgress;
    private int enchantmentSeed;
    private ServerPlayer.@Nullable RespawnConfig respawnConfig;
    private final Map<Holder<MobEffect>, MobEffectInstance> effects;
    private final Map<Identifier, AdvancementProgress> advancements;
    private final Set<ResourceKey<Recipe<?>>> knownRecipes;
    private final Set<ResourceKey<Recipe<?>>> highlightRecipes;
    private final HivePlayerRemainders remainders;
    private final HiveTickState tickState;
    private final List<ItemStack> pendingSyncDrops;
    private long lastActiveEpoch;
    private long lastActiveGameTime;
    private boolean orphaned;
    private long orphanedEpoch;
    private @Nullable UUID leaderUuid;
    private String leaderName = "";
    private String displayName = "";
    private HivePrivacyMode privacyMode = HivePrivacyMode.OPEN;
    private String passwordHash = "";
    private final Map<UUID, String> knownMembers = new LinkedHashMap<>();
    private boolean customSettings = false;
    private boolean managed = false;
    private HiveSettings settings;
    private HiveMindConfig.SlotSyncState lastAppliedSlotSync;
    private boolean lastAppliedSyncEffects;
    private boolean lastAppliedSyncAdvancements;
    private int lastAppliedAffinityPercent;
    private double xpRemainder = 0.0D;
    private double xpLevelRemainder = 0.0D;

    public HiveMind(String id) {
        this.id = id;
        this.initialized = false;
        this.items = NonNullList.withSize(MAIN_INVENTORY_SIZE, ItemStack.EMPTY);
        this.enderChestItems = NonNullList.withSize(ENDER_CHEST_SIZE, ItemStack.EMPTY);
        this.equipmentMap = new EnumMap<>(EquipmentSlot.class);
        this.foodData = new FoodData();
        this.health = 20.0F;
        this.absorption = 0.0F;
        this.airSupply = DEFAULT_AIR_SUPPLY;
        this.remainingFireTicks = 0;
        this.ticksFrozen = 0;
        this.experienceLevel = 0;
        this.totalExperience = 0;
        this.experienceProgress = 0.0F;
        this.enchantmentSeed = nonZeroRandomSeed();
        this.respawnConfig = null;
        this.effects = new LinkedHashMap<>();
        this.advancements = new LinkedHashMap<>();
        this.knownRecipes = new LinkedHashSet<>();
        this.highlightRecipes = new LinkedHashSet<>();
        this.remainders = new HivePlayerRemainders();
        this.tickState = new HiveTickState();
        this.pendingSyncDrops = new ArrayList<>();
        HiveSettings defaults = HiveMindConfig.toHiveSettings();
        this.settings = defaults;
        this.lastAppliedSlotSync = defaults.slotSyncState();
        this.lastAppliedSyncEffects = defaults.syncEffects();
        this.lastAppliedSyncAdvancements = defaults.syncAdvancements();
        this.lastAppliedAffinityPercent = defaults.affinity();
    }

    private static int nonZeroRandomSeed() {
        int seed = ThreadLocalRandom.current().nextInt();
        return seed != 0 ? seed : 1;
    }

    void applyLifecycleFromCodec(
        boolean initialized,
        long lastActiveEpoch,
        long lastActiveGameTime,
        boolean orphaned,
        long orphanedEpoch
    ) {
        this.initialized = initialized;
        this.lastActiveEpoch = Math.max(0L, lastActiveEpoch);
        this.lastActiveGameTime = Math.max(0L, lastActiveGameTime);
        this.orphaned = orphaned;
        this.orphanedEpoch = orphaned ? Math.max(0L, orphanedEpoch) : 0L;
    }

    void applyManagementFromCodec(
        @Nullable UUID leaderUuid,
        @Nullable String leaderName,
        @Nullable HivePrivacyMode privacyMode,
        @Nullable String passwordHash,
        Map<UUID, String> knownMembers,
        boolean customSettings,
        @Nullable HiveSettings settings,
        Optional<Boolean> managed
    ) {
        applyManagementFromCodec(
            leaderUuid,
            leaderName,
            "",
            privacyMode,
            passwordHash,
            knownMembers,
            customSettings,
            settings,
            managed
        );
    }

    void applyManagementFromCodec(
        @Nullable UUID leaderUuid,
        @Nullable String leaderName,
        @Nullable String displayName,
        @Nullable HivePrivacyMode privacyMode,
        @Nullable String passwordHash,
        Map<UUID, String> knownMembers,
        boolean customSettings,
        @Nullable HiveSettings settings,
        Optional<Boolean> managed
    ) {
        this.leaderUuid = leaderUuid;
        this.leaderName = leaderName != null ? leaderName : "";
        this.displayName = displayName != null ? displayName.trim() : "";
        this.privacyMode = privacyMode != null ? privacyMode : HivePrivacyMode.OPEN;
        this.passwordHash = passwordHash != null ? passwordHash : "";
        this.knownMembers.clear();
        this.knownMembers.putAll(knownMembers);
        this.customSettings = customSettings;
        // Saves written before the flag existed: hives created through the GUI always had a leader.
        this.managed = managed.orElse(this.leaderUuid != null);
        if (settings != null) {
            this.settings = settings.sanitized();
        }
        HiveSettings effective = effectiveSettings();
        this.lastAppliedSlotSync = effective.slotSyncState();
        this.lastAppliedSyncEffects = effective.syncEffects();
        this.lastAppliedSyncAdvancements = effective.syncAdvancements();
        this.lastAppliedAffinityPercent = effective.affinity();
    }

    HivePlayerRemainders remainders() {
        return this.remainders;
    }

    List<ItemStack> pendingSyncDropsView() {
        return this.pendingSyncDrops;
    }

    String passwordHashForCodec() {
        return this.passwordHash != null ? this.passwordHash : "";
    }

    HiveSettings rawSettingsForCodec() {
        return this.settings != null ? this.settings : HiveSettings.defaults();
    }

    public String getId() {
        return this.id;
    }

    public String getDisplayName() {
        return this.displayName;
    }

    public void setDisplayName(@Nullable String displayName) {
        this.displayName = displayName != null ? displayName.trim() : "";
    }

    public String getDisplayNameOrTeamName() {
        if (this.displayName != null && !this.displayName.isBlank()) {
            return this.displayName;
        }
        if (this.id.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
            return this.id.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
        }
        return this.id;
    }

    public boolean isWorldDefaultHive() {
        return HiveMindData.DEFAULT_HIVE_ID.equals(this.id);
    }

    public @Nullable UUID getLeaderUuid() {
        return this.leaderUuid;
    }

    public String getLeaderName() {
        return this.leaderName;
    }

    public boolean isLeader(@Nullable UUID playerId) {
        return playerId != null && Objects.equals(this.leaderUuid, playerId);
    }

    public void setLeader(@Nullable UUID uuid, @Nullable String name) {
        this.leaderUuid = uuid;
        this.leaderName = name != null ? name : "";
        if (uuid != null && name != null && !name.isBlank()) {
            this.knownMembers.put(uuid, name);
        }
    }

    public void clearLeader() {
        this.leaderUuid = null;
        this.leaderName = "";
    }

    public HivePrivacyMode getPrivacyMode() {
        return this.privacyMode;
    }

    public void setPrivacyMode(HivePrivacyMode privacyMode) {
        this.privacyMode = privacyMode != null ? privacyMode : HivePrivacyMode.OPEN;
    }

    public boolean hasPassword() {
        return this.passwordHash != null && !this.passwordHash.isEmpty();
    }

    public boolean isLegacyPasswordHash() {
        return hasPassword() && !this.passwordHash.startsWith(PBKDF2_PREFIX);
    }

    public void setPassword(@Nullable String rawPassword) {
        if (rawPassword == null || rawPassword.isEmpty()) {
            this.passwordHash = "";
        } else {
            this.passwordHash = hashPassword(rawPassword);
        }
    }

    public boolean matchesPassword(@Nullable String candidate) {
        if (this.passwordHash == null || this.passwordHash.isEmpty()) {
            return true;
        }
        if (candidate == null) {
            return false;
        }
        if (this.passwordHash.startsWith(PBKDF2_PREFIX)) {
            return verifyPbkdf2Password(this.passwordHash, candidate);
        }
        if (verifyLegacySha256Password(this.id, this.passwordHash, candidate)) {
            // Migrate saved legacy SHA-256 hashes to PBKDF2 with random salt on first successful check.
            this.passwordHash = hashPassword(candidate);
            return true;
        }
        return false;
    }

    public static String hashPassword(String rawPassword) {
        byte[] salt = new byte[PBKDF2_SALT_BYTES];
        PASSWORD_RANDOM.nextBytes(salt);
        byte[] derived = derivePbkdf2(rawPassword, salt, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS);
        HexFormat hex = HexFormat.of();
        return PBKDF2_PREFIX + PBKDF2_ITERATIONS + "$" + hex.formatHex(salt) + "$" + hex.formatHex(derived);
    }

    static String legacySha256Hash(String hiveId, String rawPassword) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(("hivemind:" + hiveId + ":" + rawPassword).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static boolean verifyPbkdf2Password(String storedHash, String candidate) {
        String[] parts = storedHash.split("\\$", 5);
        if (parts.length != 4 || !"pbkdf2_sha256".equals(parts[0])) {
            return false;
        }
        try {
            int iterations = Integer.parseInt(parts[1]);
            if (iterations < 1000 || iterations > 1_000_000) {
                return false;
            }
            HexFormat hex = HexFormat.of();
            byte[] salt = hex.parseHex(parts[2]);
            byte[] expected = hex.parseHex(parts[3]);
            if (salt.length == 0 || expected.length == 0) {
                return false;
            }
            byte[] actual = derivePbkdf2(candidate, salt, iterations, expected.length * 8);
            return MessageDigest.isEqual(actual, expected);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean verifyLegacySha256Password(String hiveId, String storedHash, String candidate) {
        String candidateHex = legacySha256Hash(hiveId, candidate);
        return MessageDigest.isEqual(
            candidateHex.getBytes(StandardCharsets.UTF_8),
            storedHash.getBytes(StandardCharsets.UTF_8)
        );
    }

    private static byte[] derivePbkdf2(String rawPassword, byte[] salt, int iterations, int keyBits) {
        PBEKeySpec spec = new PBEKeySpec(rawPassword.toCharArray(), salt, iterations, keyBits);
        try {
            SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return factory.generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("PBKDF2WithHmacSHA256 unavailable", e);
        } finally {
            spec.clearPassword();
        }
    }

    public Map<UUID, String> getKnownMembers() {
        return Collections.unmodifiableMap(this.knownMembers);
    }

    public void recordKnownMember(UUID uuid, String name) {
        if (uuid != null && name != null && !name.isBlank()) {
            this.knownMembers.put(uuid, name);
            if (uuid.equals(this.leaderUuid)) {
                this.leaderName = name;
            }
        }
    }

    public void removeKnownMember(UUID uuid) {
        this.knownMembers.remove(uuid);
    }

    /**
     * Whether this hive was created through the Hive management GUI. Plain vanilla {@code /team} teams
     * are unmanaged: only Host/OP may move players into or out of them.
     */
    public boolean isManaged() {
        return this.managed;
    }

    public void setManaged(boolean managed) {
        this.managed = managed;
    }

    public boolean isCustomSettings() {
        return this.customSettings;
    }

    public void setCustomSettings(boolean customSettings) {
        this.customSettings = customSettings;
    }

    public HiveSettings effectiveSettings() {
        return this.customSettings ? this.settings : HiveMindConfig.toHiveSettings();
    }

    public void setSettings(HiveSettings settings) {
        this.settings = settings != null ? settings.sanitized() : HiveSettings.defaults();
    }

    public HiveMindConfig.SlotSyncState getLastAppliedSlotSync() {
        return this.lastAppliedSlotSync;
    }

    public void setLastAppliedSlotSync(HiveMindConfig.SlotSyncState state) {
        this.lastAppliedSlotSync = state;
    }

    public boolean isLastAppliedSyncEffects() {
        return this.lastAppliedSyncEffects;
    }

    public void setLastAppliedSyncEffects(boolean enabled) {
        this.lastAppliedSyncEffects = enabled;
    }

    public boolean isLastAppliedSyncAdvancements() {
        return this.lastAppliedSyncAdvancements;
    }

    public void setLastAppliedSyncAdvancements(boolean enabled) {
        this.lastAppliedSyncAdvancements = enabled;
    }

    public int getLastAppliedAffinityPercent() {
        return this.lastAppliedAffinityPercent;
    }

    public void setLastAppliedAffinityPercent(int percent) {
        this.lastAppliedAffinityPercent = percent;
    }

    public boolean isInitialized() {
        return this.initialized;
    }

    public void markInitializedEmpty() {
        this.initialized = true;
    }

    public long getLastActiveEpoch() {
        return this.lastActiveEpoch;
    }

    public void setLastActiveEpoch(long lastActiveEpoch) {
        this.lastActiveEpoch = Math.max(0L, lastActiveEpoch);
    }

    public long getLastActiveGameTime() {
        return this.lastActiveGameTime;
    }

    public void setLastActiveGameTime(long lastActiveGameTime) {
        this.lastActiveGameTime = Math.max(0L, lastActiveGameTime);
    }

    public boolean isOrphaned() {
        return this.orphaned;
    }

    public long getOrphanedEpoch() {
        return this.orphanedEpoch;
    }

    public void markOrphaned(long epochSeconds) {
        this.orphaned = true;
        if (this.orphanedEpoch <= 0L) {
            this.orphanedEpoch = Math.max(0L, epochSeconds);
        }
    }

    public void clearOrphaned() {
        this.orphaned = false;
        this.orphanedEpoch = 0L;
    }

    public void touchActivity(long epochSeconds, long gameTime) {
        this.lastActiveEpoch = Math.max(0L, epochSeconds);
        this.lastActiveGameTime = Math.max(0L, gameTime);
        if (this.orphaned) {
            clearOrphaned();
        }
    }

    public void initializeFrom(ServerPlayer player, PersonalInventoryState personal) {
        NonNullList<ItemStack> playerItems = ((HiveInventoryAccess) player.getInventory()).hivemind$getItems();
        HiveSettings activeSettings = this.effectiveSettings();
        for (int i = 0; i < MAIN_INVENTORY_SIZE; i++) {
            ItemStack copy = playerItems.get(i).copy();
            if (activeSettings.isInventorySlotSynced(i)) {
                this.items.set(i, copy);
            } else {
                personal.getItems().set(i, copy);
            }
        }

        this.selectedHotbarSlot = Mth.clamp(
            player.getInventory().getSelectedSlot(),
            0,
            PersonalInventoryState.HOTBAR_SIZE - 1
        );

        NonNullList<ItemStack> playerEnderChest = ((HiveInventoryAccess) player.getEnderChestInventory()).hivemind$getItems();
        for (int i = 0; i < ENDER_CHEST_SIZE; i++) {
            this.enderChestItems.set(i, playerEnderChest.get(i).copy());
        }

        this.equipmentMap.clear();
        EnumMap<EquipmentSlot, ItemStack> playerEquip =
            ((HiveEquipmentAccess) ((HiveLivingEntityAccess) player).hivemind$getEquipment()).hivemind$getEquipmentItems();
        playerEquip.forEach((slot, stack) -> {
            if (slot != EquipmentSlot.MAINHAND && !stack.isEmpty()) {
                if (activeSettings.isEquipmentSlotSynced(slot)) {
                    this.equipmentMap.put(slot, stack.copy());
                } else {
                    personal.getEquipmentMap().put(slot, stack.copy());
                }
            }
        });

        this.health = player.getHealth() > 0.0F ? player.getHealth() : player.getMaxHealth();
        this.absorption = Math.max(0.0F, player.getAbsorptionAmount());

        FoodData playerFood = player.getFoodData();
        this.foodData.setFoodLevel(playerFood.getFoodLevel());
        this.foodData.setSaturation(playerFood.getSaturationLevel());
        ((HiveFoodDataFieldsAccess) this.foodData)
            .hivemind$setExhaustionLevel(((HiveFoodDataFieldsAccess) playerFood).hivemind$getExhaustionLevel());
        ((HiveFoodDataFieldsAccess) this.foodData)
            .hivemind$setTickTimer(((HiveFoodDataFieldsAccess) playerFood).hivemind$getTickTimer());

        this.airSupply = player.getAirSupply();
        this.remainingFireTicks = Math.max(0, player.getRemainingFireTicks());
        this.ticksFrozen = Math.max(0, player.getTicksFrozen());

        this.experienceLevel = Math.max(0, player.experienceLevel);
        this.totalExperience = Math.max(0, player.totalExperience);
        this.experienceProgress = Mth.clamp(player.experienceProgress, 0.0F, 1.0F);
        int playerSeed = ((HivePlayerProgressAccess) player).hivemind$getEnchantmentSeed();
        this.enchantmentSeed = playerSeed != 0 ? playerSeed : nonZeroRandomSeed();
        this.respawnConfig = player.getRespawnConfig();

        this.effects.clear();
        for (MobEffectInstance effect : player.getActiveEffects()) {
            this.effects.put(effect.getEffect(), new MobEffectInstance(effect));
        }

        this.advancements.clear();
        ((HivePlayerAdvancementsAccess) player.getAdvancements()).hivemind$exportProgress()
            .forEach((advId, prog) -> {
                if (prog.hasProgress()) {
                    this.advancements.put(advId, prog);
                }
            });

        this.knownRecipes.clear();
        this.knownRecipes.addAll(((HiveServerRecipeBookAccess) player.getRecipeBook()).hivemind$exportKnown());
        this.highlightRecipes.clear();
        this.highlightRecipes.addAll(((HiveServerRecipeBookAccess) player.getRecipeBook()).hivemind$exportHighlight());

        this.initialized = true;
    }

    public void resetVitalsForRespawn(float maxHealth) {
        this.health = maxHealth > 0.0F ? maxHealth : 20.0F;
        this.absorption = 0.0F;
        this.foodData.setFoodLevel(20);
        this.foodData.setSaturation(5.0F);
        ((HiveFoodDataFieldsAccess) this.foodData).hivemind$setExhaustionLevel(0.0F);
        ((HiveFoodDataFieldsAccess) this.foodData).hivemind$setTickTimer(0);
        this.airSupply = DEFAULT_AIR_SUPPLY;
        this.remainingFireTicks = 0;
        this.ticksFrozen = 0;
        this.effects.clear();
        this.remainders.clearAll();
        this.tickState.clearHazardWindows();
    }

    public void resetExperience() {
        this.experienceLevel = 0;
        this.totalExperience = 0;
        this.experienceProgress = 0.0F;
        this.xpRemainder = 0.0D;
        this.xpLevelRemainder = 0.0D;
    }

    public double getXpRemainder() {
        return this.xpRemainder;
    }

    public void setXpRemainder(double xpRemainder) {
        this.xpRemainder = HivePlayerRemainders.sanitizePositive(xpRemainder);
    }

    public double getXpLevelRemainder() {
        return this.xpLevelRemainder;
    }

    public void setXpLevelRemainder(double xpLevelRemainder) {
        this.xpLevelRemainder = HivePlayerRemainders.sanitizePositive(xpLevelRemainder);
    }

    public double getDamageRemainder(UUID playerId) {
        return this.remainders.getDamage(playerId);
    }

    public void setDamageRemainder(UUID playerId, double value) {
        this.remainders.setDamage(playerId, value);
    }

    public double getHealRemainder(UUID playerId) {
        return this.remainders.getHeal(playerId);
    }

    public void setHealRemainder(UUID playerId, double value) {
        this.remainders.setHeal(playerId, value);
    }

    public double getAbsorptionRemainder(UUID playerId) {
        return this.remainders.getAbsorption(playerId);
    }

    public void setAbsorptionRemainder(UUID playerId, double value) {
        this.remainders.setAbsorption(playerId, value);
    }

    public double getHealthBoostRemainder(UUID playerId) {
        return this.remainders.getHealthBoost(playerId);
    }

    public void setHealthBoostRemainder(UUID playerId, double value) {
        this.remainders.setHealthBoost(playerId, value);
    }

    public double getInfestedChanceScale(UUID playerId) {
        return this.remainders.getInfestedChanceScale(playerId);
    }

    public void setInfestedChanceScale(UUID playerId, double scale) {
        this.remainders.setInfestedChanceScale(playerId, scale);
    }

    public double getEffectDurationRemainder(UUID playerId, Holder<MobEffect> effect) {
        return this.remainders.getEffectDuration(playerId, effect);
    }

    public void setEffectDurationRemainder(UUID playerId, Holder<MobEffect> effect, double value) {
        this.remainders.setEffectDuration(playerId, effect, value);
    }

    public double getEffectTriggerRemainder(UUID playerId, Holder<MobEffect> effect) {
        return this.remainders.getEffectTrigger(playerId, effect);
    }

    public void setEffectTriggerRemainder(UUID playerId, Holder<MobEffect> effect, double value) {
        this.remainders.setEffectTrigger(playerId, effect, value);
    }

    public void clearPlayerVitalRemainders(UUID playerId) {
        this.remainders.clearVital(playerId);
    }

    public void clearPlayerRemainders(UUID playerId) {
        this.remainders.clearPlayer(playerId);
    }

    public void clearAllPlayerRemainders() {
        this.remainders.clearAll();
    }

    public void clearAllEffectRemainders() {
        this.remainders.clearAllEffects();
    }

    public void clearPrimaryEffectTickers() {
        this.tickState.clearPrimaryEffectTickers();
    }

    public void addPendingSyncDrop(ItemStack stack) {
        if (!stack.isEmpty()) {
            this.pendingSyncDrops.add(stack.copy());
        }
    }

    public List<ItemStack> drainPendingSyncDrops() {
        if (this.pendingSyncDrops.isEmpty()) {
            return List.of();
        }
        List<ItemStack> drained = new ArrayList<>(this.pendingSyncDrops);
        this.pendingSyncDrops.clear();
        return drained;
    }

    public void setExperience(int level, int total, float progress) {
        this.experienceLevel = Math.max(0, level);
        this.totalExperience = Math.max(0, total);
        this.experienceProgress = Mth.clamp(progress, 0.0F, 1.0F);
    }

    public NonNullList<ItemStack> getItems() {
        return this.items;
    }

    public NonNullList<ItemStack> getEnderChestItems() {
        return this.enderChestItems;
    }

    public EnumMap<EquipmentSlot, ItemStack> getEquipmentMap() {
        return this.equipmentMap;
    }

    public int getSelectedHotbarSlot() {
        return this.selectedHotbarSlot;
    }

    public void setSelectedHotbarSlot(int slot) {
        this.selectedHotbarSlot = Mth.clamp(slot, 0, PersonalInventoryState.HOTBAR_SIZE - 1);
    }

    public FoodData getFoodData() {
        return this.foodData;
    }

    public float getHealth() {
        return this.health;
    }

    public void setHealth(float health) {
        this.health = Math.max(0.0F, health);
    }

    public float getAbsorption() {
        return this.absorption;
    }

    public void setAbsorption(float absorption) {
        this.absorption = Math.max(0.0F, absorption);
    }

    public int getAirSupply() {
        return this.airSupply;
    }

    public void setAirSupply(int airSupply) {
        this.airSupply = airSupply;
    }

    public int getRemainingFireTicks() {
        return this.remainingFireTicks;
    }

    public void setRemainingFireTicks(int remainingFireTicks) {
        this.remainingFireTicks = Math.max(0, remainingFireTicks);
    }

    public int getTicksFrozen() {
        return this.ticksFrozen;
    }

    public void setTicksFrozen(int ticksFrozen) {
        this.ticksFrozen = Math.max(0, ticksFrozen);
    }

    public int getExperienceLevel() {
        return this.experienceLevel;
    }

    public int getTotalExperience() {
        return this.totalExperience;
    }

    public float getExperienceProgress() {
        return this.experienceProgress;
    }

    public int getEnchantmentSeed() {
        return this.enchantmentSeed;
    }

    public void setEnchantmentSeed(int enchantmentSeed) {
        this.enchantmentSeed = enchantmentSeed != 0 ? enchantmentSeed : nonZeroRandomSeed();
    }

    public int advanceEnchantmentSeed() {
        this.enchantmentSeed = nextDeterministicSeed(this.enchantmentSeed);
        return this.enchantmentSeed;
    }

    private static int nextDeterministicSeed(int current) {
        // SplitMix32 step for deterministic non-zero enchantment offer progression across the hive.
        int z = current + 0x9E3779B9;
        z = (z ^ (z >>> 16)) * 0x85EBCA6B;
        z = (z ^ (z >>> 13)) * 0xC2B2AE35;
        z = z ^ (z >>> 16);
        return z != 0 ? z : 1;
    }

    public ServerPlayer.@Nullable RespawnConfig getRespawnConfig() {
        return this.respawnConfig;
    }

    public void setRespawnConfig(ServerPlayer.@Nullable RespawnConfig respawnConfig) {
        this.respawnConfig = respawnConfig;
    }

    public Map<Holder<MobEffect>, MobEffectInstance> getEffects() {
        return this.effects;
    }

    public void putEffect(MobEffectInstance effect) {
        this.effects.put(effect.getEffect(), new MobEffectInstance(effect));
    }

    public void removeEffect(Holder<MobEffect> effectHolder) {
        this.effects.remove(effectHolder);
    }

    public void snapshotEffectsFrom(Collection<MobEffectInstance> activeEffects) {
        this.effects.clear();
        for (MobEffectInstance effect : activeEffects) {
            this.effects.put(effect.getEffect(), new MobEffectInstance(effect));
        }
    }

    public Map<Identifier, AdvancementProgress> getAdvancements() {
        return this.advancements;
    }

    public void grantAdvancementCriterion(AdvancementHolder holder, String criterion) {
        AdvancementProgress prog = this.advancements.computeIfAbsent(holder.id(), ignored -> {
            AdvancementProgress fresh = new AdvancementProgress();
            fresh.update(holder.value().requirements());
            return fresh;
        });
        prog.update(holder.value().requirements());
        prog.grantProgress(criterion);
    }

    public void revokeAdvancementCriterion(AdvancementHolder holder, String criterion) {
        AdvancementProgress prog = this.advancements.get(holder.id());
        if (prog != null) {
            prog.update(holder.value().requirements());
            prog.revokeProgress(criterion);
            if (!prog.hasProgress()) {
                this.advancements.remove(holder.id());
            }
        }
    }

    public Set<ResourceKey<Recipe<?>>> getKnownRecipes() {
        return this.knownRecipes;
    }

    public Set<ResourceKey<Recipe<?>>> getHighlightRecipes() {
        return this.highlightRecipes;
    }

    public void addRecipes(Collection<RecipeHolder<?>> recipes) {
        for (RecipeHolder<?> recipe : recipes) {
            if (!recipe.value().isSpecial()) {
                this.knownRecipes.add(recipe.id());
                this.highlightRecipes.add(recipe.id());
            }
        }
    }

    public void removeRecipes(Collection<RecipeHolder<?>> recipes) {
        for (RecipeHolder<?> recipe : recipes) {
            this.knownRecipes.remove(recipe.id());
            this.highlightRecipes.remove(recipe.id());
        }
    }

    public void resetTickClaims() {
        this.tickState.resetAll();
    }

    public HiveTickState.HazardWindowState getOrCreateHazardWindow(HiveTickState.HazardCapCategory category) {
        return this.tickState.getOrCreateHazardWindow(category);
    }

    public HiveTickState.@Nullable HazardWindowState getHazardWindowIfPresent(HiveTickState.HazardCapCategory category) {
        return this.tickState.getHazardWindowIfPresent(category);
    }

    public void clearHazardWindows() {
        this.tickState.clearHazardWindows();
    }

    public boolean tryClaimFoodTick(long gameTime) {
        return this.tickState.tryClaimFoodTick(gameTime);
    }

    public boolean tryClaimPeacefulRegenTick(long gameTime) {
        return this.tickState.tryClaimPeacefulRegenTick(gameTime);
    }

    public boolean isAnyMemberUnderwater() {
        return this.tickState.isAnyMemberUnderwater();
    }

    public void setAnyMemberUnderwater(boolean anyMemberUnderwater) {
        this.tickState.setAnyMemberUnderwater(anyMemberUnderwater);
    }

    public boolean tryClaimEnvironmentTick(long gameTime) {
        return this.tickState.tryClaimEnvironmentTick(gameTime);
    }

    public boolean tryClaimFreezeIncrement(long gameTime) {
        return this.tickState.tryClaimFreezeIncrement(gameTime);
    }

    public boolean isPrimaryEffectTicker(
        ServerPlayer player,
        Holder<MobEffect> effectHolder,
        long gameTime,
        List<ServerPlayer> eligibleMembers
    ) {
        return this.tickState.isPrimaryEffectTicker(player.getUUID(), effectHolder, gameTime, eligibleMembers);
    }
}
