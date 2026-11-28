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

public class GroundSleepGameTests {

    @GameTest
    public void testSharedGroupGroundSleepWallAvoidanceAndRespawn(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel level = helper.getLevel();
        TestPlayerHandle aliceHandle = spawnTestPlayerWithChannel(server, level, "SleepAlice");
        TestPlayerHandle bobHandle = spawnTestPlayerWithChannel(server, level, "SleepBob");
        ServerPlayer alice = aliceHandle.player();
        ServerPlayer bob = bobHandle.player();
        BlockPos bedHead = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos bedFoot = bedHead.south();
        BlockPos bobFloor = helper.absolutePos(new BlockPos(8, 2, 8));
        var defaultClock = level.dimensionType().defaultClock().orElseThrow();
        long prevTime = server.clockManager().getInstance(defaultClock).totalTicks();
        try {
            helper.setTime(14000L);
            level.environmentAttributes().invalidateTickCache();
            level.updateSkyBrightness();

            // Build solid floor and bed for Alice
            level.setBlockAndUpdate(bedHead.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(bedFoot.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(
                bedFoot,
                Blocks.BED.red().defaultBlockState()
                    .setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.NORTH)
                    .setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT)
            );
            level.setBlockAndUpdate(
                bedHead,
                Blocks.BED.red().defaultBlockState()
                    .setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.NORTH)
                    .setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD)
            );

            // Build floor for Bob + walls on North, South, and West so only East is open for his feet!
            for (int dx = -1; dx <= 2; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    level.setBlockAndUpdate(bobFloor.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
                    level.setBlockAndUpdate(bobFloor.offset(dx, 0, dz), Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(bobFloor.offset(dx, 1, dz), Blocks.AIR.defaultBlockState());
                }
            }
            level.setBlockAndUpdate(bobFloor.north(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(bobFloor.south(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(bobFloor.west(), Blocks.STONE.defaultBlockState());

            alice.teleportTo(bedHead.getX() + 0.5, bedHead.getY() + 0.5625, bedHead.getZ() + 0.5);
            bob.teleportTo(bobFloor.getX() + 0.5, bobFloor.getY(), bobFloor.getZ() + 0.5);
            bob.setOnGround(true);
            // Bob is facing East; if he stretched backward (West), his feet would end up in the West wall!
            bob.setYRot(-90.0F);

            var hit = new BlockHitResult(Vec3.atCenterOf(bedHead), Direction.UP, bedHead, false);
            level.getBlockState(bedHead).useWithoutItem(level, alice, hit);

            helper.assertTrue(alice.isSleeping(), "Alice must be sleeping in the bed");
            helper.assertTrue(bob.isSleeping(), "Bob must automatically sleep on the ground when Alice sleeps");
            helper.assertTrue(bob.getPose() == net.minecraft.world.entity.Pose.SLEEPING,
                "Bob must enter Pose.SLEEPING");
            helper.assertTrue(((HiveLivingEntityAccess) bob).hivemind$isGroundSleeping(),
                "Bob must be flagged as ground sleeping");
            helper.assertTrue(bob.getBedOrientation() == Direction.WEST,
                "Bob's ground sleep orientation must point head West so feet extend East away from walls, got "
                    + bob.getBedOrientation());

            // Verify respawn point remains on Alice's bed, NOT Bob's ground position
            ServerPlayer.RespawnConfig aliceRespawn = alice.getRespawnConfig();
            ServerPlayer.RespawnConfig bobRespawn = bob.getRespawnConfig();
            helper.assertTrue(
                aliceRespawn != null && aliceRespawn.respawnData().pos().equals(bedHead)
                    && bobRespawn != null && bobRespawn.respawnData().pos().equals(bedHead),
                "Group respawn point must remain set to Alice's original bed (" + bedHead + "), got bob="
                    + (bobRespawn != null ? bobRespawn.respawnData().pos() : null)
            );

            // Verify Bob stays asleep when ticked (checkBedExists doesn't kick ground sleepers out)
            bob.tick();
            helper.assertTrue(bob.isSleeping(), "Bob must remain asleep on the ground across ticks");

            // Any member (including ground-sleeping Bob) cancelling sleep wakes everyone and sends chat notice
            aliceHandle.channel().outboundMessages().clear();
            bobHandle.channel().outboundMessages().clear();
            bob.stopSleepInBed(false, true);
            helper.assertFalse(bob.isSleeping(), "Bob must wake up");
            helper.assertFalse(alice.isSleeping(), "Alice must also wake up when Bob cancels sleep");
            helper.assertFalse(((HiveLivingEntityAccess) bob).hivemind$isGroundSleeping(),
                "Bob's ground sleeping flag must clear after waking up");

            String aliceChat = drainLastSystemChat(aliceHandle.channel());
            String bobChat = drainLastSystemChat(bobHandle.channel());
            helper.assertTrue(
                aliceChat != null && aliceChat.contains("SleepAlice") && aliceChat.contains("SleepBob"),
                "Alice must receive wake-up reason chat mentioning SleepAlice and SleepBob, got: " + aliceChat
            );
            helper.assertTrue(
                bobChat != null && bobChat.contains("SleepAlice") && bobChat.contains("SleepBob"),
                "Bob must also receive wake-up reason chat mentioning SleepAlice and SleepBob, got: " + bobChat
            );

            // Re-sleep, then taking damage wakes Bob AND cancels sleep for Alice too
            level.getBlockState(bedHead).useWithoutItem(level, alice, hit);
            helper.assertTrue(alice.isSleeping() && bob.isSleeping(), "Both must sleep again before damage test");
            aliceHandle.channel().outboundMessages().clear();
            bob.hurtServer(level, level.damageSources().generic(), 2.0F);
            helper.assertFalse(bob.isSleeping(), "Damage must wake Bob up");
            helper.assertFalse(alice.isSleeping(), "Damage waking Bob must also wake Alice up");
            String damageWakeChat = drainLastSystemChat(aliceHandle.channel());
            helper.assertTrue(
                damageWakeChat != null && damageWakeChat.contains("SleepAlice") && damageWakeChat.contains("SleepBob"),
                "Damage wake-up must notify Alice in chat, got: " + damageWakeChat
            );

            helper.succeed();
        } finally {
            if (alice.isSleeping()) {
                alice.stopSleepInBed(true, false);
            }
            if (bob.isSleeping()) {
                bob.stopSleepInBed(true, false);
            }
            level.setBlockAndUpdate(bedHead, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(bedFoot, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(bedHead.below(), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(bedFoot.below(), Blocks.AIR.defaultBlockState());
            for (int dx = -1; dx <= 2; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    level.setBlockAndUpdate(bobFloor.offset(dx, 0, dz), Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(bobFloor.offset(dx, 1, dz), Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(bobFloor.offset(dx, -1, dz), Blocks.AIR.defaultBlockState());
                }
            }
            helper.setTime(prevTime);
            level.environmentAttributes().invalidateTickCache();
            level.updateSkyBrightness();
            cleanupPlayers(server, alice, bob);
        }
    }

    @GameTest
    public void testGroundSleepPreservesFallDamageMovementAndMobAggro(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel level = helper.getLevel();
        TestPlayerHandle aliceHandle = spawnTestPlayerWithChannel(server, level, "SleepFallAlice");
        TestPlayerHandle bobHandle = spawnTestPlayerWithChannel(server, level, "SleepFallBob");
        ServerPlayer alice = aliceHandle.player();
        ServerPlayer bob = bobHandle.player();
        BlockPos bedHead = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos bedFoot = bedHead.south();
        BlockPos bobFloor = helper.absolutePos(new BlockPos(8, 2, 8));
        Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
        var defaultClock = level.dimensionType().defaultClock().orElseThrow();
        long prevTime = server.clockManager().getInstance(defaultClock).totalTicks();
        try {
            helper.assertTrue(zombie != null, "Expected Zombie to spawn");
            helper.setTime(14000L);
            level.environmentAttributes().invalidateTickCache();
            level.updateSkyBrightness();

            level.setBlockAndUpdate(bedHead.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(bedFoot.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(
                bedFoot,
                Blocks.BED.red().defaultBlockState()
                    .setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.NORTH)
                    .setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT)
            );
            level.setBlockAndUpdate(
                bedHead,
                Blocks.BED.red().defaultBlockState()
                    .setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.NORTH)
                    .setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD)
            );
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    level.setBlockAndUpdate(bobFloor.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
                    for (int dy = 0; dy <= 14; dy++) {
                        level.setBlockAndUpdate(bobFloor.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                    }
                }
            }

            alice.teleportTo(bedHead.getX() + 0.5, bedHead.getY() + 0.5625, bedHead.getZ() + 0.5);
            double startY = bobFloor.getY() + 12.0;
            bob.teleportTo(bobFloor.getX() + 0.5, startY, bobFloor.getZ() + 0.5);
            acknowledgePendingTeleports(bob, bobHandle.channel());
            bob.setOnGround(false);
            bob.fallDistance = 4.0F;
            bob.setDeltaMovement(0.0, -0.5, 0.0);

            var hit = new BlockHitResult(Vec3.atCenterOf(bedHead), Direction.UP, bedHead, false);
            level.getBlockState(bedHead).useWithoutItem(level, alice, hit);

            helper.assertTrue(alice.isSleeping() && bob.isSleeping(), "Both players must enter sleep");
            helper.assertTrue(bob.getY() >= startY - 0.1,
                "Ground sleep must not snap mid-air player to floor (got y=" + bob.getY() + ")");
            helper.assertTrue(bob.fallDistance >= 4.0F,
                "Ground sleep must not reset accumulated fallDistance (got " + bob.fallDistance + ")");
            helper.assertTrue(bob.getDeltaMovement().y < -0.1,
                "Ground sleep must not zero vertical velocity (got " + bob.getDeltaMovement().y + ")");

            // Mid-air movement packet must NOT be rejected or teleported back while ground-sleeping
            double midY = bobFloor.getY() + 6.0;
            bob.connection.tick();
            bob.connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);
            bob.connection.handleMovePlayer(
                new ServerboundMovePlayerPacket.Pos(bobFloor.getX() + 0.5, midY, bobFloor.getZ() + 0.5, false, false)
            );
            helper.assertTrue(Math.abs(bob.getY() - midY) < 0.1,
                "Ground-sleeping player must fall freely instead of being frozen at startY (got y=" + bob.getY() + ")");
            helper.assertTrue(bob.isSleeping(), "Player must remain sleeping while falling before impact");

            // Landing on ground must apply normal fall damage and wake both players
            float healthBeforeImpact = bob.getHealth();
            bob.connection.tick();
            bob.connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);
            bob.connection.handleMovePlayer(
                new ServerboundMovePlayerPacket.Pos(bobFloor.getX() + 0.5, bobFloor.getY(), bobFloor.getZ() + 0.5, true, false)
            );
            helper.assertTrue(bob.getHealth() < healthBeforeImpact,
                "Ground-sleeping player must take normal fall damage on impact (before="
                    + healthBeforeImpact + ", after=" + bob.getHealth() + ")");
            helper.assertFalse(bob.isSleeping(), "Fall damage on landing must wake Bob");
            helper.assertFalse(alice.isSleeping(), "Fall damage waking Bob must also wake Alice");

            // Re-sleep on the ground and verify hostile mob targeting and attack work normally
            bob.setHealth(bob.getMaxHealth());
            alice.setHealth(alice.getMaxHealth());
            bob.damageCooldownTime = 0;
            alice.damageCooldownTime = 0;
            bob.setOnGround(true);
            level.getBlockState(bedHead).useWithoutItem(level, alice, hit);
            helper.assertTrue(bob.isSleeping(), "Bob must enter ground sleep for mob aggro check");

            zombie.setPos(bobFloor.getX() + 1.0, bobFloor.getY(), bobFloor.getZ() + 0.5);
            level.addFreshEntity(zombie);
            TargetingConditions combat = TargetingConditions.forCombat().range(16.0);
            helper.assertTrue(combat.test(level, zombie, bob),
                "Hostile mob must be able to target ground-sleeping player");
            helper.assertTrue(zombie.isWithinMeleeAttackRange(bob),
                "Hostile mob must be within melee attack range of ground-sleeping player");
            helper.assertTrue(zombie.doHurtTarget(level, bob),
                "Hostile mob must be able to melee-attack ground-sleeping player");
            helper.assertFalse(bob.isSleeping(), "Zombie hit must wake ground-sleeping player");
            helper.assertFalse(alice.isSleeping(), "Zombie hit waking Bob must also wake Alice");

            helper.succeed();
        } finally {
            if (zombie != null && !zombie.isRemoved()) {
                zombie.discard();
            }
            if (alice.isSleeping()) {
                alice.stopSleepInBed(true, false);
            }
            if (bob.isSleeping()) {
                bob.stopSleepInBed(true, false);
            }
            level.setBlockAndUpdate(bedHead, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(bedFoot, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(bedHead.below(), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(bedFoot.below(), Blocks.AIR.defaultBlockState());
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    for (int dy = -1; dy <= 14; dy++) {
                        level.setBlockAndUpdate(bobFloor.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            helper.setTime(prevTime);
            level.environmentAttributes().invalidateTickCache();
            level.updateSkyBrightness();
            cleanupPlayers(server, alice, bob);
        }
    }

    private static String drainLastSystemChat(EmbeddedChannel channel) {
        String last = null;
        Object msg;
        while ((msg = channel.outboundMessages().poll()) != null) {
            if (msg instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket chat && !chat.overlay()) {
                last = chat.content().getString();
            }
        }
        return last;
    }

    private static void acknowledgePendingTeleports(ServerPlayer player, EmbeddedChannel channel) {
        ClientboundPlayerPositionPacket latest = null;
        Object msg;
        while ((msg = channel.outboundMessages().poll()) != null) {
            if (msg instanceof ClientboundPlayerPositionPacket pkt) {
                latest = pkt;
            }
        }
        if (latest != null) {
            player.connection.resetPosition();
            player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(
                latest.id(),
                latest.change().position().x,
                latest.change().position().y,
                latest.change().position().z,
                latest.change().yRot(),
                latest.change().xRot()
            ));
            channel.outboundMessages().clear();
        }
    }
}
