package net.iakee.hivemind;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.DataResult;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.iakee.hivemind.command.HiveMindCommand;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.effect.HiveMindMobEffects;
import net.iakee.hivemind.core.HiveFoodDataFieldsAccess;
import net.iakee.hivemind.core.HiveFoxAccess;
import net.iakee.hivemind.core.HiveLivingEntityAccess;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HiveMindManager;
import net.iakee.hivemind.core.HiveServerPlayerGameModeAccess;
import net.iakee.hivemind.network.DamageIconType;
import net.iakee.hivemind.network.HiveMindAirFeedPayload;
import net.iakee.hivemind.network.HiveMindBondSyncPayload;
import net.iakee.hivemind.network.HiveMindCaveSoundPayload;
import net.iakee.hivemind.network.HiveMindDamageFeedPayload;
import net.iakee.hivemind.network.HiveMindFoodFeedPayload;
import net.iakee.hivemind.network.HiveMindGroundSleepPayload;
import net.iakee.hivemind.network.HiveMindNetworking;
import net.iakee.hivemind.network.HiveMindUnderwaterSyncPayload;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.ai.goal.target.DefendVillageTargetGoal;
import net.minecraft.world.entity.ai.village.ReputationEventType;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.projectile.arrow.SpectralArrow;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.WindCharge;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.consume_effects.ClearAllStatusEffectsConsumeEffect;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static net.iakee.hivemind.HiveMindTestSupport.*;

public class AudioSyncGameTests {

    @GameTest
    public void testUnderwaterSyncPayloadAndNewConfigDefaults(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel level = helper.getLevel();
        boolean prevPearl = HiveMindConfig.isSharedEnderPearlEnabled();
        boolean prevPortals = HiveMindConfig.isSharedPortalsEnabled();
        boolean prevUnderwater = HiveMindConfig.isUnderwaterMuffleEnabled();
        boolean prevMobSounds = HiveMindConfig.isSharedMobSoundsEnabled();
        int prevAffinity = HiveMindConfig.getAffinityPercent();
        ServerPlayer alice = spawnTestPlayer(server, level, "HiveAlice41");
        ServerPlayer bob = spawnTestPlayer(server, level, "HiveBob41");
        BlockPos waterPos = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos eyeWaterPos = waterPos.above();
        try {
            HiveMindConfig.setAffinityPercent(100);
            HiveMindConfig.setUnderwaterMuffle(true);
            HiveMindUnderwaterSyncPayload payload = HiveMindUnderwaterSyncPayload.fromState(true);
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            HiveMindUnderwaterSyncPayload.STREAM_CODEC.encode(buf, payload);
            HiveMindUnderwaterSyncPayload decoded = HiveMindUnderwaterSyncPayload.STREAM_CODEC.decode(buf);
            helper.assertTrue(decoded.enabled() && decoded.hiveUnderwater(),
                "Underwater sync payload must round-trip enabled=true, hiveUnderwater=true");

            // Submerge Alice (both feet & eye blocks) and keep Bob on land
            level.setBlock(waterPos, Blocks.WATER.defaultBlockState(), 3);
            level.setBlock(eyeWaterPos, Blocks.WATER.defaultBlockState(), 3);
            alice.teleportTo(waterPos.getX() + 0.5, waterPos.getY(), waterPos.getZ() + 0.5);
            bob.teleportTo(waterPos.getX() + 6.5, waterPos.getY(), waterPos.getZ() + 0.5);
            alice.baseTick();
            bob.baseTick();
            helper.assertTrue(alice.isEyeInFluid(FluidTags.WATER),
                "Alice must detect eye-in-water after baseTick in water column");
            HiveMindManager.onEndServerTick(server);
            HiveMind hive = HiveMindManager.getHiveForPlayer(alice);
            helper.assertTrue(hive != null && hive.isAnyMemberUnderwater(),
                "Hive underwater state must activate when an alive non-spectator member's eye is in water");

            // Spectator underwater must not trigger hive underwater state
            alice.setGameMode(GameType.SPECTATOR);
            HiveMindManager.onEndServerTick(server);
            helper.assertFalse(hive.isAnyMemberUnderwater(),
                "Spectator member in water must not activate hive underwater state");
            alice.setGameMode(GameType.SURVIVAL);

            // Dead teammate on join gets updated state without throwing or clearing alive underwater state
            bob.setHealth(0.0F);
            HiveMindManager.syncUnderwaterOnJoin(bob);
            helper.assertTrue(hive.isAnyMemberUnderwater(),
                "syncUnderwaterOnJoin for a dead teammate must keep active hive underwater state");
            bob.setHealth(20.0F);

            // Removing water resets hive underwater state cleanly
            level.setBlock(waterPos, Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(eyeWaterPos, Blocks.AIR.defaultBlockState(), 3);
            alice.baseTick();
            HiveMindManager.onEndServerTick(server);
            helper.assertFalse(hive.isAnyMemberUnderwater(),
                "Hive underwater state must clear once no alive member has eyes in water");

            HiveMindConfig.setSharedEnderPearl(false);
            HiveMindConfig.setSharedPortals(false);
            HiveMindConfig.setUnderwaterMuffle(false);
            HiveMindConfig.setSharedMobSounds(false);
            HiveMindConfig.setSharedMobSoundFilter(HiveMindConfig.MobSoundFilter.HOSTILE);
            HiveMindConfig.setSharedMobSoundVolumePercent(35);
            HiveMindConfig.load();
            helper.assertFalse(HiveMindConfig.isSharedEnderPearlEnabled()
                    || HiveMindConfig.isSharedPortalsEnabled()
                    || HiveMindConfig.isUnderwaterMuffleEnabled()
                    || HiveMindConfig.isSharedMobSoundsEnabled(),
                "New config toggles must persist false across HiveMindConfig.load()");
            helper.assertTrue(HiveMindConfig.getSharedMobSoundFilter() == HiveMindConfig.MobSoundFilter.HOSTILE
                    && HiveMindConfig.getSharedMobSoundVolumePercent() == 35,
                "Mob sound filter and volume must persist across HiveMindConfig.load()");

            helper.succeed();
        } finally {
            level.setBlock(waterPos, Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(eyeWaterPos, Blocks.AIR.defaultBlockState(), 3);
            HiveMindConfig.setSharedEnderPearl(prevPearl);
            HiveMindConfig.setSharedPortals(prevPortals);
            HiveMindConfig.setUnderwaterMuffle(prevUnderwater);
            HiveMindConfig.setSharedMobSounds(prevMobSounds);
            HiveMindConfig.setSharedMobSoundFilter(HiveMindConfig.MobSoundFilter.ALL);
            HiveMindConfig.setSharedMobSoundVolumePercent(HiveMindConfig.MAX_SHARED_MOB_SOUND_VOLUME);
            HiveMindConfig.setAffinityPercent(prevAffinity);
            cleanupPlayers(server, alice, bob);
        }
    }

    @GameTest
    public void testReplicatedMobSoundsOrientationDistanceProbabilityAndAffinity(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel level = helper.getLevel();
        boolean prevMobSounds = HiveMindConfig.isSharedMobSoundsEnabled();
        HiveMindConfig.MobSoundFilter prevFilter = HiveMindConfig.getSharedMobSoundFilter();
        int prevVolumePercent = HiveMindConfig.getSharedMobSoundVolumePercent();
        int prevAffinity = HiveMindConfig.getAffinityPercent();
        TestPlayerHandle aliceHandle = spawnTestPlayerWithChannel(server, level, "HiveAlice42");
        TestPlayerHandle bobHandle = spawnTestPlayerWithChannel(server, level, "HiveBob42");
        TestPlayerHandle carolHandle = spawnTestPlayerWithChannel(server, level, "HiveCarol42");
        ServerPlayer alice = aliceHandle.player();
        ServerPlayer bob = bobHandle.player();
        ServerPlayer carol = carolHandle.player();
        Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
        var cow = EntityTypes.COW.create(level, EntitySpawnReason.COMMAND);
        try {
            helper.assertTrue(zombie != null && cow != null, "Zombie and Cow must spawn");
            HiveMindConfig.setSharedMobSounds(true);
            HiveMindConfig.setSharedMobSoundFilter(HiveMindConfig.MobSoundFilter.ALL);
            HiveMindConfig.setSharedMobSoundVolumePercent(100);
            HiveMindConfig.setAffinityPercent(50);

            // Alice and Carol are both near the Zombie and Cow; Bob is 200 blocks away.
            // A single sound must NEVER be duplicated to Bob across the two nearby listeners.
            alice.teleportTo(0.0, 64.0, 0.0);
            carol.teleportTo(2.0, 64.0, 0.0);
            bob.teleportTo(200.0, 64.0, 0.0);
            zombie.setPos(4.0, 64.0, 0.0);
            cow.setPos(4.0, 64.0, 0.0);
            level.addFreshEntity(zombie);
            level.addFreshEntity(cow);

            aliceHandle.channel().outboundMessages().clear();
            carolHandle.channel().outboundMessages().clear();
            bobHandle.channel().outboundMessages().clear();
            for (int i = 0; i < 40; i++) {
                zombie.playAmbientSound();
            }

            List<ClientboundSoundPacket> replicated = new java.util.ArrayList<>();
            Object msg;
            while ((msg = bobHandle.channel().outboundMessages().poll()) != null) {
                if (msg instanceof ClientboundSoundPacket sp && sp.getSource() == SoundSource.HOSTILE) {
                    replicated.add(sp);
                }
            }
            long carolTotal = 0;
            long carolReplicated = 0;
            while ((msg = carolHandle.channel().outboundMessages().poll()) != null) {
                if (msg instanceof ClientboundSoundPacket sp && sp.getSource() == SoundSource.HOSTILE) {
                    carolTotal++;
                    if (Math.abs(sp.getVolume() - 0.5F) < 0.01F) {
                        carolReplicated++;
                    }
                }
            }

            helper.assertTrue(!replicated.isEmpty() && replicated.size() <= 35,
                "With 1/3 chance over 40 zombie sounds and 2 nearby listeners, Bob must receive replicated sounds without per-listener duplication (got "
                    + replicated.size() + ")");
            helper.assertTrue(carolTotal == 40 && carolReplicated == 0,
                "Nearby teammate Carol inside native range must receive only the 40 native packets and 0 replicated packets (total="
                    + carolTotal + ", replicated=" + carolReplicated + ")");

            ClientboundSoundPacket sample = replicated.getFirst();
            Vec3 soundPos = new Vec3(sample.getX(), sample.getY(), sample.getZ());
            double distFromBob = soundPos.distanceTo(bob.position());
            helper.assertTrue(Math.abs(distFromBob - 2.0D) < 0.05D,
                "Replicated sound distance from Bob must equal closest listener (Carol) distance to mob (2.0), got " + distFromBob);
            helper.assertTrue(sample.getX() < bob.getX() && Math.abs(sample.getX() - 198.0D) < 0.05D,
                "Replicated sound orientation must point toward the mob (West of Bob at x=198), got x=" + sample.getX());
            helper.assertTrue(Math.abs(sample.getVolume() - 0.5F) < 0.05F,
                "Replicated sound volume must be scaled by 50% affinity (0.5), got " + sample.getVolume());

            // Pre-affinity volume reduction (50% volume * 50% affinity = 0.25) and neutral channel preservation
            HiveMindConfig.setSharedMobSoundVolumePercent(50);
            bobHandle.channel().outboundMessages().clear();
            for (int i = 0; i < 40; i++) {
                zombie.playAmbientSound();
                cow.playAmbientSound();
            }
            List<ClientboundSoundPacket> hostilePackets = new java.util.ArrayList<>();
            List<ClientboundSoundPacket> neutralPackets = new java.util.ArrayList<>();
            while ((msg = bobHandle.channel().outboundMessages().poll()) != null) {
                if (msg instanceof ClientboundSoundPacket sp) {
                    if (sp.getSource() == SoundSource.HOSTILE) {
                        hostilePackets.add(sp);
                    } else if (sp.getSource() == SoundSource.NEUTRAL) {
                        neutralPackets.add(sp);
                    }
                }
            }
            helper.assertTrue(!hostilePackets.isEmpty() && !neutralPackets.isEmpty(),
                "ALL filter must propagate both HOSTILE and NEUTRAL mob sounds on their original channels");
            helper.assertTrue(Math.abs(hostilePackets.getFirst().getVolume() - 0.25F) < 0.05F,
                "Pre-affinity 50% volume * 50% affinity must produce 0.25 volume, got " + hostilePackets.getFirst().getVolume());
            helper.assertTrue(Math.abs(neutralPackets.getFirst().getVolume() - 0.1F) < 0.02F,
                "Neutral cow ambient sound (base 0.4) with 50% volume * 50% affinity must produce 0.1 volume, got "
                    + neutralPackets.getFirst().getVolume());

            // HOSTILE-only filter blocks NEUTRAL and keeps HOSTILE on HOSTILE channel
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "hivemind settings sharedMobSoundFilter hostile");
            helper.assertTrue(HiveMindConfig.getSharedMobSoundFilter() == HiveMindConfig.MobSoundFilter.HOSTILE,
                "Command /hivemind settings sharedMobSoundFilter hostile must update config");
            bobHandle.channel().outboundMessages().clear();
            for (int i = 0; i < 40; i++) {
                zombie.playAmbientSound();
                cow.playAmbientSound();
            }
            int hostileOnlyHostileCount = 0;
            int hostileOnlyNeutralCount = 0;
            while ((msg = bobHandle.channel().outboundMessages().poll()) != null) {
                if (msg instanceof ClientboundSoundPacket sp) {
                    if (sp.getSource() == SoundSource.HOSTILE) {
                        hostileOnlyHostileCount++;
                    } else if (sp.getSource() == SoundSource.NEUTRAL) {
                        hostileOnlyNeutralCount++;
                    }
                }
            }
            helper.assertTrue(hostileOnlyHostileCount > 0 && hostileOnlyNeutralCount == 0,
                "HOSTILE filter must propagate only HOSTILE sounds (hostile=" + hostileOnlyHostileCount + ", neutral=" + hostileOnlyNeutralCount + ")");

            // NEUTRAL-only filter blocks HOSTILE and keeps NEUTRAL on NEUTRAL channel
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "hivemind settings sharedMobSoundFilter neutral");
            helper.assertTrue(HiveMindConfig.getSharedMobSoundFilter() == HiveMindConfig.MobSoundFilter.NEUTRAL,
                "Command /hivemind settings sharedMobSoundFilter neutral must update config");
            bobHandle.channel().outboundMessages().clear();
            for (int i = 0; i < 40; i++) {
                zombie.playAmbientSound();
                cow.playAmbientSound();
            }
            int neutralOnlyHostileCount = 0;
            int neutralOnlyNeutralCount = 0;
            while ((msg = bobHandle.channel().outboundMessages().poll()) != null) {
                if (msg instanceof ClientboundSoundPacket sp) {
                    if (sp.getSource() == SoundSource.HOSTILE) {
                        neutralOnlyHostileCount++;
                    } else if (sp.getSource() == SoundSource.NEUTRAL) {
                        neutralOnlyNeutralCount++;
                    }
                }
            }
            helper.assertTrue(neutralOnlyHostileCount == 0 && neutralOnlyNeutralCount > 0,
                "NEUTRAL filter must propagate only NEUTRAL sounds (hostile=" + neutralOnlyHostileCount + ", neutral=" + neutralOnlyNeutralCount + ")");

            // NONE filter and 0% volume command each block all replicated sounds
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "hivemind settings sharedMobSoundFilter none");
            bobHandle.channel().outboundMessages().clear();
            for (int i = 0; i < 30; i++) {
                zombie.playAmbientSound();
                cow.playAmbientSound();
            }
            int noneFilterCount = 0;
            while ((msg = bobHandle.channel().outboundMessages().poll()) != null) {
                if (msg instanceof ClientboundSoundPacket sp && (sp.getSource() == SoundSource.HOSTILE || sp.getSource() == SoundSource.NEUTRAL)) {
                    noneFilterCount++;
                }
            }
            helper.assertTrue(noneFilterCount == 0,
                "NONE filter must propagate 0 mob sounds (got " + noneFilterCount + ")");

            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "hivemind settings sharedMobSoundFilter all");
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "hivemind settings sharedMobSoundVolume 0");
            helper.assertTrue(HiveMindConfig.getSharedMobSoundVolumePercent() == 0,
                "Command /hivemind settings sharedMobSoundVolume 0 must update config");
            bobHandle.channel().outboundMessages().clear();
            for (int i = 0; i < 30; i++) {
                zombie.playAmbientSound();
                cow.playAmbientSound();
            }
            int zeroVolumeCount = 0;
            while ((msg = bobHandle.channel().outboundMessages().poll()) != null) {
                if (msg instanceof ClientboundSoundPacket sp && (sp.getSource() == SoundSource.HOSTILE || sp.getSource() == SoundSource.NEUTRAL)) {
                    zeroVolumeCount++;
                }
            }
            helper.assertTrue(zeroVolumeCount == 0,
                "0% replicated sound volume must propagate 0 mob sounds (got " + zeroVolumeCount + ")");
            HiveMindConfig.setSharedMobSoundVolumePercent(100);

            // Dead nearby player must NOT originate replicated sounds
            carol.teleportTo(500.0, 64.0, 0.0);
            alice.setHealth(0.0F);
            bobHandle.channel().outboundMessages().clear();
            for (int i = 0; i < 20; i++) {
                zombie.playAmbientSound();
            }
            int deadSourceCount = 0;
            while ((msg = bobHandle.channel().outboundMessages().poll()) != null) {
                if (msg instanceof ClientboundSoundPacket sp && sp.getSource() == SoundSource.HOSTILE) {
                    deadSourceCount++;
                }
            }
            helper.assertTrue(deadSourceCount == 0,
                "Dead teammate near mob must not originate replicated mob sounds (got " + deadSourceCount + ")");
            alice.setHealth(20.0F);

            // Toggle OFF -> 0 replicated sounds even when filter is ALL and volume is 100%
            HiveMindConfig.setSharedMobSounds(false);
            bobHandle.channel().outboundMessages().clear();
            for (int i = 0; i < 20; i++) {
                zombie.playAmbientSound();
                cow.playAmbientSound();
            }
            int offCount = 0;
            while ((msg = bobHandle.channel().outboundMessages().poll()) != null) {
                if (msg instanceof ClientboundSoundPacket sp && (sp.getSource() == SoundSource.HOSTILE || sp.getSource() == SoundSource.NEUTRAL)) {
                    offCount++;
                }
            }
            helper.assertTrue(offCount == 0,
                "When sharedMobSounds is OFF, Bob must receive 0 replicated mob sounds (got " + offCount + ")");

            helper.succeed();
        } finally {
            if (zombie != null) {
                zombie.discard();
            }
            if (cow != null) {
                cow.discard();
            }
            HiveMindConfig.setSharedMobSounds(prevMobSounds);
            HiveMindConfig.setSharedMobSoundFilter(prevFilter);
            HiveMindConfig.setSharedMobSoundVolumePercent(prevVolumePercent);
            HiveMindConfig.setAffinityPercent(prevAffinity);
            cleanupPlayers(server, alice, bob, carol);
        }
    }

    @GameTest
    public void testToolBreakSoundPropagationAcrossGroupIncludingNonMainHand(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel level = helper.getLevel();
        ServerScoreboard scoreboard = server.getScoreboard();
        PlayerTeam otherTeam = scoreboard.getPlayerTeam("breakother");
        if (otherTeam == null) {
            otherTeam = scoreboard.addPlayerTeam("breakother");
        }
        TestPlayerHandle aliceHandle = spawnTestPlayerWithChannel(server, level, "BreakAlice");
        TestPlayerHandle bobHandle = spawnTestPlayerWithChannel(server, level, "BreakBob");
        TestPlayerHandle carolHandle = spawnTestPlayerWithChannel(server, level, "BreakCarol");
        ServerPlayer alice = aliceHandle.player();
        ServerPlayer bob = bobHandle.player();
        ServerPlayer carol = carolHandle.player();
        try {
            scoreboard.addPlayerToTeam(carol.getScoreboardName(), otherTeam);

            // Place Bob 100 blocks away (outside vanilla entity-event range) holding a different slot
            alice.teleportTo(0.0, 64.0, 0.0);
            bob.teleportTo(100.0, 64.0, 0.0);
            carol.teleportTo(100.0, 64.0, 0.0);
            bob.getInventory().setSelectedSlot(1);

            // 1. Main-hand tool breaking (Bob is NOT holding it in his main hand and is far away)
            ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
            pick.setDamageValue(pick.getMaxDamage() - 1);
            alice.getInventory().setSelectedSlot(0);
            alice.getInventory().setItem(0, pick);
            bobHandle.channel().outboundMessages().clear();
            carolHandle.channel().outboundMessages().clear();
            pick.hurtAndBreak(1, alice, EquipmentSlot.MAINHAND);

            List<ClientboundSoundPacket> bobMainSounds = drainSoundPackets(bobHandle.channel(), SoundSource.PLAYERS);
            List<ClientboundSoundPacket> carolMainSounds = drainSoundPackets(carolHandle.channel(), SoundSource.PLAYERS);
            helper.assertTrue(
                bobMainSounds.size() == 1
                    && bobMainSounds.getFirst().getSound().value().equals(SoundEvents.ITEM_BREAK.value()),
                "Bob must hear ITEM_BREAK when Alice breaks mainhand pickaxe even though Bob is far away & on slot 1 (got "
                    + bobMainSounds.size() + ")"
            );
            helper.assertTrue(carolMainSounds.isEmpty(),
                "Player in another team must NOT hear Alice's propagated tool break sound");

            // 2. Off-hand item breaking (not in main hand for either player!)
            ItemStack shield = new ItemStack(Items.SHIELD);
            shield.setDamageValue(shield.getMaxDamage() - 1);
            alice.setItemSlot(EquipmentSlot.OFFHAND, shield);
            bobHandle.channel().outboundMessages().clear();
            shield.hurtAndBreak(1, alice, EquipmentSlot.OFFHAND);

            List<ClientboundSoundPacket> bobOffhandSounds = drainSoundPackets(bobHandle.channel(), SoundSource.PLAYERS);
            helper.assertTrue(
                bobOffhandSounds.size() == 1
                    && bobOffhandSounds.getFirst().getSound().value().equals(SoundEvents.SHIELD_BREAK.value()),
                "Bob must hear SHIELD_BREAK when Alice breaks offhand shield (got " + bobOffhandSounds.size() + ")"
            );

            // 3. Armor slot breaking
            ItemStack helmet = new ItemStack(Items.IRON_HELMET);
            helmet.setDamageValue(helmet.getMaxDamage() - 1);
            alice.setItemSlot(EquipmentSlot.HEAD, helmet);
            bobHandle.channel().outboundMessages().clear();
            helmet.hurtAndBreak(1, alice, EquipmentSlot.HEAD);

            List<ClientboundSoundPacket> bobArmorSounds = drainSoundPackets(bobHandle.channel(), SoundSource.PLAYERS);
            helper.assertTrue(
                bobArmorSounds.size() == 1
                    && bobArmorSounds.getFirst().getSound().value().equals(SoundEvents.ITEM_BREAK.value()),
                "Bob must hear ITEM_BREAK when Alice's helmet breaks (got " + bobArmorSounds.size() + ")"
            );

            // 4. Direct hurtAndBreak(amount, level, player, customLambda) without onEquippedItemBroken
            ItemStack shears = new ItemStack(Items.SHEARS);
            shears.setDamageValue(shears.getMaxDamage() - 1);
            aliceHandle.channel().outboundMessages().clear();
            bobHandle.channel().outboundMessages().clear();
            shears.hurtAndBreak(1, level, alice, broken -> {});

            List<ClientboundSoundPacket> aliceCustomSounds = drainSoundPackets(aliceHandle.channel(), SoundSource.PLAYERS);
            List<ClientboundSoundPacket> bobCustomSounds = drainSoundPackets(bobHandle.channel(), SoundSource.PLAYERS);
            helper.assertTrue(
                aliceCustomSounds.size() == 1 && bobCustomSounds.size() == 1
                    && bobCustomSounds.getFirst().getSound().value().equals(SoundEvents.ITEM_BREAK.value()),
                "Custom hurtAndBreak lambda must propagate ITEM_BREAK to both Alice and Bob"
            );

            helper.succeed();
        } finally {
            cleanupPlayers(server, alice, bob, carol);
            scoreboard.removePlayerTeam(otherTeam);
        }
    }

    @GameTest
    public void testCaveSoundPropagationAndToggle(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel level = helper.getLevel();
        boolean prevCaveSounds = HiveMindConfig.isSharedCaveSoundsEnabled();
        ServerScoreboard scoreboard = server.getScoreboard();
        PlayerTeam otherTeam = scoreboard.getPlayerTeam("caveother");
        if (otherTeam == null) {
            otherTeam = scoreboard.addPlayerTeam("caveother");
        }
        TestPlayerHandle aliceHandle = spawnTestPlayerWithChannel(server, level, "CaveAlice");
        TestPlayerHandle bobHandle = spawnTestPlayerWithChannel(server, level, "CaveBob");
        TestPlayerHandle carolHandle = spawnTestPlayerWithChannel(server, level, "CaveCarol");
        ServerPlayer alice = aliceHandle.player();
        ServerPlayer bob = bobHandle.player();
        ServerPlayer carol = carolHandle.player();
        try {
            scoreboard.addPlayerToTeam(carol.getScoreboardName(), otherTeam);

            // Codec round-trips for HiveMindCaveSoundPayload and HiveMindGroundSleepPayload
            HiveMindCaveSoundPayload caveSample = new HiveMindCaveSoundPayload(
                SoundEvents.AMBIENT_CAVE.value().location(), 2.5D, -1.0D, 3.0D, 987654L
            );
            FriendlyByteBuf caveBuf = new FriendlyByteBuf(Unpooled.buffer());
            HiveMindCaveSoundPayload.STREAM_CODEC.encode(caveBuf, caveSample);
            HiveMindCaveSoundPayload caveDecoded = HiveMindCaveSoundPayload.STREAM_CODEC.decode(caveBuf);
            helper.assertTrue(
                caveDecoded.soundId().equals(SoundEvents.AMBIENT_CAVE.value().location())
                    && Math.abs(caveDecoded.offsetX() - 2.5D) < 1.0E-6D
                    && caveDecoded.seed() == 987654L,
                "HiveMindCaveSoundPayload must round-trip cleanly"
            );

            HiveMindGroundSleepPayload sleepSample = new HiveMindGroundSleepPayload(42, true, Direction.EAST);
            FriendlyByteBuf sleepBuf = new FriendlyByteBuf(Unpooled.buffer());
            HiveMindGroundSleepPayload.STREAM_CODEC.encode(sleepBuf, sleepSample);
            HiveMindGroundSleepPayload sleepDecoded = HiveMindGroundSleepPayload.STREAM_CODEC.decode(sleepBuf);
            helper.assertTrue(
                sleepDecoded.entityId() == 42 && sleepDecoded.groundSleeping() && sleepDecoded.orientation() == Direction.EAST,
                "HiveMindGroundSleepPayload must round-trip cleanly"
            );

            HiveMindConfig.setSharedCaveSounds(true);
            alice.teleportTo(0.0, 64.0, 0.0);
            bob.teleportTo(120.0, 70.0, -40.0);
            carol.teleportTo(10.0, 64.0, 10.0);

            aliceHandle.channel().outboundMessages().clear();
            bobHandle.channel().outboundMessages().clear();
            carolHandle.channel().outboundMessages().clear();

            HiveMindManager.onCaveSoundEmitted(
                alice,
                SoundEvents.AMBIENT_CAVE.value().location(),
                2.0D,
                1.0D,
                -3.0D,
                54321L
            );

            List<ClientboundSoundPacket> aliceAmbient = drainSoundPackets(aliceHandle.channel(), SoundSource.AMBIENT);
            List<ClientboundSoundPacket> bobAmbient = drainSoundPackets(bobHandle.channel(), SoundSource.AMBIENT);
            List<ClientboundSoundPacket> carolAmbient = drainSoundPackets(carolHandle.channel(), SoundSource.AMBIENT);
            helper.assertTrue(aliceAmbient.isEmpty(), "Source player must not receive duplicate propagated cave sound");
            helper.assertTrue(carolAmbient.isEmpty(), "Player on another team must not receive propagated cave sound");
            helper.assertTrue(bobAmbient.size() == 1, "Bob must receive propagated cave sound (got " + bobAmbient.size() + ")");
            ClientboundSoundPacket packet = bobAmbient.getFirst();
            helper.assertTrue(
                packet.getSound().value().equals(SoundEvents.AMBIENT_CAVE.value())
                    && Math.abs(packet.getX() - (bob.getX() + 2.0D)) < 0.15D
                    && Math.abs(packet.getY() - (bob.getEyeY() + 1.0D)) < 0.15D
                    && Math.abs(packet.getZ() - (bob.getZ() - 3.0D)) < 0.15D
                    && packet.getSeed() == 54321L,
                "Propagated cave sound must play AMBIENT_CAVE relative to Bob with matching seed"
            );

            // Toggle OFF via command -> no cave sound propagation
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "hivemind settings sharedCaveSounds false");
            helper.assertFalse(HiveMindConfig.isSharedCaveSoundsEnabled(),
                "Command /hivemind settings sharedCaveSounds false must update config");
            bobHandle.channel().outboundMessages().clear();
            HiveMindManager.onCaveSoundEmitted(
                alice,
                SoundEvents.AMBIENT_CAVE.value().location(),
                1.0D,
                0.0D,
                1.0D,
                11111L
            );
            helper.assertTrue(drainSoundPackets(bobHandle.channel(), SoundSource.AMBIENT).isEmpty(),
                "When sharedCaveSounds is OFF, Bob must receive 0 cave sound packets");

            helper.succeed();
        } finally {
            HiveMindConfig.setSharedCaveSounds(prevCaveSounds);
            cleanupPlayers(server, alice, bob, carol);
            scoreboard.removePlayerTeam(otherTeam);
        }
    }

    private static List<ClientboundSoundPacket> drainSoundPackets(EmbeddedChannel channel, SoundSource source) {
        List<ClientboundSoundPacket> matches = new java.util.ArrayList<>();
        Object msg;
        while ((msg = channel.outboundMessages().poll()) != null) {
            if (msg instanceof ClientboundSoundPacket sp && sp.getSource() == source) {
                matches.add(sp);
            }
        }
        return matches;
    }
}
