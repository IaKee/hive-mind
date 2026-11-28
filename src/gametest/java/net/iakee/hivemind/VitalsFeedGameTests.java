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

public class VitalsFeedGameTests {

    @GameTest
    public void testDamageAndFoodKillfeedPayloadsAndOriginTracking(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel level = helper.getLevel();
        int prevAffinity = HiveMindConfig.getAffinityPercent();
        ServerPlayer alice = spawnTestPlayer(server, level, "FeedAlice");
        ServerPlayer bob = spawnTestPlayer(server, level, "FeedBob");
        record ObservedFeed(UUID recipientId, Object payload) {}
        java.util.List<ObservedFeed> observed = new java.util.ArrayList<>();
        BlockPos cakePos = new BlockPos(0, 65, 0);
        try {
            HiveMindNetworking.setTestFeedObserver((recipient, payload) -> observed.add(new ObservedFeed(recipient.getUUID(), payload)));

            // 1. Payload codec round-trips
            HiveMindDamageFeedPayload dmgSample = new HiveMindDamageFeedPayload("FeedAlice", DamageIconType.EXPLOSION, 7.5F);
            FriendlyByteBuf dmgBuf = new FriendlyByteBuf(Unpooled.buffer());
            HiveMindDamageFeedPayload.STREAM_CODEC.encode(dmgBuf, dmgSample);
            HiveMindDamageFeedPayload dmgDecoded = HiveMindDamageFeedPayload.STREAM_CODEC.decode(dmgBuf);
            helper.assertTrue("FeedAlice".equals(dmgDecoded.playerName())
                    && dmgDecoded.iconType() == DamageIconType.EXPLOSION
                    && Math.abs(dmgDecoded.amount() - 7.5F) < 0.001F,
                "Damage feed payload must round-trip cleanly");

            HiveMindFoodFeedPayload foodSample = new HiveMindFoodFeedPayload("FeedBob", new ItemStack(Items.COOKED_BEEF), 6);
            RegistryFriendlyByteBuf foodBuf = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess());
            HiveMindFoodFeedPayload.STREAM_CODEC.encode(foodBuf, foodSample);
            HiveMindFoodFeedPayload foodDecoded = HiveMindFoodFeedPayload.STREAM_CODEC.decode(foodBuf);
            helper.assertTrue("FeedBob".equals(foodDecoded.playerName())
                    && foodDecoded.foodItem().is(Items.COOKED_BEEF)
                    && foodDecoded.recoveredFoodPoints() == 6,
                "Food feed payload must round-trip cleanly");

            // 2. Full affinity (100%): original fall damage on Alice notifies both Alice & Bob once with FALL + 4.0F
            HiveMindConfig.setAffinityPercent(100);
            HiveMindManager.onConfigChanged(server);
            alice.setHealth(20.0F);
            observed.clear();
            alice.hurtServer(level, level.damageSources().fall(), 4.0F);

            long aliceDmgCount = observed.stream()
                .filter(e -> e.payload() instanceof HiveMindDamageFeedPayload p
                    && e.recipientId().equals(alice.getUUID())
                    && "FeedAlice".equals(p.playerName())
                    && p.iconType() == DamageIconType.FALL
                    && Math.abs(p.amount() - 4.0F) < 0.01F)
                .count();
            long bobDmgCount = observed.stream()
                .filter(e -> e.payload() instanceof HiveMindDamageFeedPayload p
                    && e.recipientId().equals(bob.getUUID())
                    && "FeedAlice".equals(p.playerName())
                    && p.iconType() == DamageIconType.FALL
                    && Math.abs(p.amount() - 4.0F) < 0.01F)
                .count();
            helper.assertTrue(aliceDmgCount == 1 && bobDmgCount == 1 && observed.size() == 2,
                "100% affinity original hit must emit exactly 1 damage feed event per online group member (size=" + observed.size() + ")");

            // 3. Partial affinity (50%): arrow hit on Alice emits ONE original PROJECTILE feed event, not Bob's shared damage
            HiveMindConfig.setAffinityPercent(50);
            HiveMindManager.onConfigChanged(server);
            alice.setHealth(20.0F);
            bob.setHealth(20.0F);
            alice.damageCooldownTime = 0;
            bob.damageCooldownTime = 0;
            observed.clear();
            Arrow arrow = EntityTypes.ARROW.create(level, EntitySpawnReason.COMMAND);
            helper.assertTrue(arrow != null, "Arrow must spawn");
            alice.hurtServer(level, level.damageSources().arrow(arrow, null), 6.0F);
            helper.assertTrue(bob.getHealth() == 17.0F, "Bob must take 3.0 shared damage at 50% affinity");
            long projectileEvents = observed.stream()
                .filter(e -> e.payload() instanceof HiveMindDamageFeedPayload p
                    && "FeedAlice".equals(p.playerName())
                    && p.iconType() == DamageIconType.PROJECTILE
                    && Math.abs(p.amount() - 6.0F) < 0.01F)
                .count();
            helper.assertTrue(projectileEvents == 2 && observed.size() == 2,
                "Partial affinity must only emit feed for original hit on Alice (observed=" + observed.size() + ")");

            // 4. Food consumption via Consumable (partial hunger recovery + full hunger 0 recovery)
            HiveMindConfig.setAffinityPercent(100);
            HiveMindManager.onConfigChanged(server);
            alice.getFoodData().setFoodLevel(14);
            alice.getFoodData().setSaturation(0.0F);
            observed.clear();

            ItemStack beef = new ItemStack(Items.COOKED_BEEF, 2);
            var consumable = beef.get(DataComponents.CONSUMABLE);
            helper.assertTrue(consumable != null, "Cooked beef must have Consumable component");
            consumable.onConsume(level, alice, beef);

            long foodEvents = observed.stream()
                .filter(e -> e.payload() instanceof HiveMindFoodFeedPayload p
                    && "FeedAlice".equals(p.playerName())
                    && p.foodItem().is(Items.COOKED_BEEF)
                    && p.recoveredFoodPoints() == 6)
                .count();
            helper.assertTrue(foodEvents == 2 && observed.size() == 2,
                "Eating cooked beef from 14->20 must emit recoveredFoodPoints=6 (3 carninhas) for both members");

            // Eating golden apple at full hunger (20/20) emits 0 recovered food points with golden apple icon
            observed.clear();
            ItemStack gapple = new ItemStack(Items.GOLDEN_APPLE, 1);
            var gappleConsumable = gapple.get(DataComponents.CONSUMABLE);
            helper.assertTrue(gappleConsumable != null, "Golden apple must have Consumable component");
            gappleConsumable.onConsume(level, alice, gapple);
            long gappleEvents = observed.stream()
                .filter(e -> e.payload() instanceof HiveMindFoodFeedPayload p
                    && "FeedAlice".equals(p.playerName())
                    && p.foodItem().is(Items.GOLDEN_APPLE)
                    && p.recoveredFoodPoints() == 0)
                .count();
            helper.assertTrue(gappleEvents == 2 && observed.size() == 2,
                "Eating golden apple at full hunger must emit recoveredFoodPoints=0 with GOLDEN_APPLE item");

            // 5. Cake slice consumption emits Items.CAKE with recoveredFoodPoints=2 (1 carninha)
            alice.getFoodData().setFoodLevel(16);
            level.setBlock(cakePos, Blocks.CAKE.defaultBlockState(), 3);
            observed.clear();
            var hit = new BlockHitResult(Vec3.atCenterOf(cakePos), Direction.UP, cakePos, false);
            level.getBlockState(cakePos).useWithoutItem(level, alice, hit);
            long cakeEvents = observed.stream()
                .filter(e -> e.payload() instanceof HiveMindFoodFeedPayload p
                    && "FeedAlice".equals(p.playerName())
                    && p.foodItem().is(Items.CAKE)
                    && p.recoveredFoodPoints() == 2)
                .count();
            helper.assertTrue(cakeEvents == 2 && observed.size() == 2,
                "Eating a cake slice must emit Items.CAKE and recoveredFoodPoints=2 (1 carninha)");

            // 6. Air bubble drain feed: codec round-trip + submerged Alice emits -1 bubble for both members when 1st bubble pops
            HiveMindAirFeedPayload airSample = new HiveMindAirFeedPayload("FeedAlice", 1);
            FriendlyByteBuf airBuf = new FriendlyByteBuf(Unpooled.buffer());
            HiveMindAirFeedPayload.STREAM_CODEC.encode(airBuf, airSample);
            HiveMindAirFeedPayload airDecoded = HiveMindAirFeedPayload.STREAM_CODEC.decode(airBuf);
            helper.assertTrue("FeedAlice".equals(airDecoded.playerName()) && airDecoded.drainedBubbles() == 1,
                "Air feed payload must round-trip cleanly");

            BlockPos airFeet = new BlockPos(3, 65, 3);
            BlockPos airEye = airFeet.above();
            level.setBlock(airFeet, Blocks.WATER.defaultBlockState(), 3);
            level.setBlock(airEye, Blocks.WATER.defaultBlockState(), 3);
            try {
                alice.teleportTo(airFeet.getX() + 0.5, airFeet.getY(), airFeet.getZ() + 0.5);
                bob.teleportTo(10.5, 65.0, 10.5);
                alice.baseTick();
                HiveMind hive = HiveMindManager.getHiveForPlayer(alice);
                helper.assertTrue(hive != null, "Alice must belong to a hive");
                hive.setAirSupply(300);
                observed.clear();

                // 27 ticks (300 -> 273) do not pop a bubble yet
                for (int t = 0; t < 27; t++) {
                    alice.baseTick();
                    bob.baseTick();
                    HiveMindManager.onEndServerTick(server);
                    server.getPlayerList().getPlayers().forEach(p -> p.tickCount++);
                    // Advance overworld game time via tick is not needed if we reset tick claim or step world;
                    // use tryClaimEnvironmentTick indirectly by resetting tick claims each simulated tick:
                    hive.resetTickClaims();
                }
                helper.assertTrue(hive.getAirSupply() == 273 && observed.isEmpty(),
                    "Before reaching 272 air, no bubble should have popped yet (air=" + hive.getAirSupply() + ", observed=" + observed.size() + ")");

                // 28th tick (273 -> 272) pops the first bubble!
                HiveMindManager.onEndServerTick(server);
                long airEvents = observed.stream()
                    .filter(e -> e.payload() instanceof HiveMindAirFeedPayload p
                        && "FeedAlice".equals(p.playerName())
                        && p.drainedBubbles() == 1)
                    .count();
                helper.assertTrue(hive.getAirSupply() == 272 && airEvents == 2 && observed.size() == 2,
                    "Popping the first shared air bubble (273->272) must emit HiveMindAirFeedPayload(-1, FeedAlice) to both members (air="
                        + hive.getAirSupply() + ", airEvents=" + airEvents + ")");
            } finally {
                level.setBlock(airFeet, Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(airEye, Blocks.AIR.defaultBlockState(), 3);
            }

            helper.succeed();
        } finally {
            HiveMindNetworking.setTestFeedObserver(null);
            level.setBlock(cakePos, Blocks.AIR.defaultBlockState(), 3);
            HiveMindConfig.setAffinityPercent(prevAffinity);
            cleanupPlayers(server, alice, bob);
        }
    }
}
