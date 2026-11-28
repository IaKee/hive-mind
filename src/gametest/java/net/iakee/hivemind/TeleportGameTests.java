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

public class TeleportGameTests {

    @GameTest
    public void testSharedEnderPearlTeleportAndToggle(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel level = helper.getLevel();
        boolean prevPearl = HiveMindConfig.isSharedEnderPearlEnabled();
        int prevAffinity = HiveMindConfig.getAffinityPercent();
        ServerPlayer alice = spawnTestPlayer(server, level, "HiveAlice40");
        ServerPlayer bob = spawnTestPlayer(server, level, "HiveBob40");
        ServerPlayer spectator = spawnTestPlayer(server, level, "HiveSpec40");
        BlockPos padCenter = helper.absolutePos(new BlockPos(2, 2, 2));
        try {
            HiveMindConfig.setAffinityPercent(100);
            HiveMindConfig.setSharedEnderPearl(true);
            spectator.setGameMode(GameType.SPECTATOR);

            level.setBlockAndUpdate(padCenter.below(), Blocks.STONE.defaultBlockState());
            alice.teleportTo(padCenter.getX() + 0.5, padCenter.getY() + 10.0, padCenter.getZ() + 0.5);
            bob.teleportTo(padCenter.getX() + 40.5, padCenter.getY() + 2.0, padCenter.getZ() + 40.5);
            Vec3 specPos = new Vec3(padCenter.getX() + 80.5, padCenter.getY() + 5.0, padCenter.getZ() + 80.5);
            spectator.teleportTo(specPos.x, specPos.y, specPos.z);

            ThrownEnderpearl pearl = new ThrownEnderpearl(level, alice, new ItemStack(Items.ENDER_PEARL));
            pearl.setPos(padCenter.getX() + 0.5, padCenter.getY() + 0.5, padCenter.getZ() + 0.5);
            pearl.setDeltaMovement(0.0, -1.0, 0.0);
            level.addFreshEntity(pearl);
            for (int i = 0; i < 5 && !pearl.isRemoved(); i++) {
                pearl.tick();
            }

            helper.assertTrue(pearl.isRemoved(), "Ender pearl must have impacted and been discarded");
            helper.assertTrue(alice.position().distanceTo(bob.position()) < 1.0D,
                "Bob must teleport to the same landing position as Alice (dist=" + alice.position().distanceTo(bob.position()) + ")");
            helper.assertTrue(spectator.position().distanceTo(specPos) < 0.5D,
                "Spectator teammate must NOT be teleported by shared Ender Pearl");
            helper.assertTrue(Math.abs(alice.getHealth() - 15.0F) < 0.01F && Math.abs(bob.getHealth() - 15.0F) < 0.01F,
                "Ender pearl must deal 1x 5.0 damage shared across hive (15.0 HP), got alice="
                    + alice.getHealth() + ", bob=" + bob.getHealth());

            // Toggle OFF -> Bob stays put
            HiveMindConfig.setSharedEnderPearl(false);
            Vec3 bobStayPos = new Vec3(padCenter.getX() + 40.5, padCenter.getY() + 2.0, padCenter.getZ() + 40.5);
            bob.teleportTo(bobStayPos.x, bobStayPos.y, bobStayPos.z);

            ThrownEnderpearl pearl2 = new ThrownEnderpearl(level, alice, new ItemStack(Items.ENDER_PEARL));
            pearl2.setPos(padCenter.getX() + 0.5, padCenter.getY() + 0.5, padCenter.getZ() + 0.5);
            pearl2.setDeltaMovement(0.0, -1.0, 0.0);
            level.addFreshEntity(pearl2);
            for (int i = 0; i < 5 && !pearl2.isRemoved(); i++) {
                pearl2.tick();
            }
            helper.assertTrue(bob.position().distanceTo(bobStayPos) < 0.5D,
                "When sharedEnderPearl is OFF, Bob must not teleport with Alice");

            helper.succeed();
        } finally {
            level.setBlockAndUpdate(padCenter.below(), Blocks.AIR.defaultBlockState());
            HiveMindConfig.setSharedEnderPearl(prevPearl);
            HiveMindConfig.setAffinityPercent(prevAffinity);
            cleanupPlayers(server, alice, bob, spectator);
        }
    }

    @GameTest
    public void testSharedPortalTeleportAndToggle(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel overworld = server.overworld();
        ServerLevel endLevel = server.getLevel(Level.END);
        boolean prevPortals = HiveMindConfig.isSharedPortalsEnabled();
        ServerPlayer alice = spawnTestPlayer(server, overworld, "HiveAlice41");
        ServerPlayer bob = spawnTestPlayer(server, overworld, "HiveBob41");
        try {
            helper.assertTrue(endLevel != null, "End dimension must exist");
            HiveMindConfig.setSharedPortals(true);

            alice.setPos(10.0, 70.0, 10.0);
            bob.setPos(200.0, 70.0, 200.0);
            alice.setPortalCooldown(0);
            bob.setPortalCooldown(0);
            alice.setAsInsidePortal((Portal) Blocks.END_PORTAL, alice.blockPosition());
            alice.baseTick();

            helper.assertTrue(alice.level().dimension() == Level.END,
                "Alice must enter The End via End Portal");
            helper.assertTrue(bob.level().dimension() == Level.END,
                "Bob must teleport into The End together with Alice");
            helper.assertTrue(alice.position().distanceTo(bob.position()) < 1.0D,
                "Alice and Bob must land at the same End portal destination");
            helper.assertTrue(bob.isOnPortalCooldown(),
                "Bob must receive portal cooldown to prevent portal bounce loops");

            // Toggle OFF -> only Alice teleports
            HiveMindConfig.setSharedPortals(false);
            alice.teleportTo(overworld, 10.0, 70.0, 10.0, java.util.Set.of(), 0.0F, 0.0F, false);
            bob.teleportTo(overworld, 200.0, 70.0, 200.0, java.util.Set.of(), 0.0F, 0.0F, false);
            alice.setPortalCooldown(0);
            bob.setPortalCooldown(0);
            alice.setAsInsidePortal((Portal) Blocks.END_PORTAL, alice.blockPosition());
            alice.baseTick();

            helper.assertTrue(alice.level().dimension() == Level.END, "Alice must enter The End");
            helper.assertTrue(bob.level().dimension() == Level.OVERWORLD,
                "When sharedPortals is OFF, Bob must stay in Overworld");

            helper.succeed();
        } finally {
            HiveMindConfig.setSharedPortals(prevPortals);
            cleanupPlayers(server, alice, bob);
        }
    }
}
