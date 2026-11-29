package net.iakee.hivemind;

import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.iakee.hivemind.config.HiveMindConfig;
import net.iakee.hivemind.config.HivePrivacyMode;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HiveMindManager;
import net.iakee.hivemind.network.HiveMindNetworking;
import net.iakee.hivemind.network.HiveMindSharedStoragePayload;
import net.iakee.hivemind.network.HiveMindUpdateSettingsPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.HashedStack;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static net.iakee.hivemind.HiveMindTestSupport.cleanupPlayers;
import static net.iakee.hivemind.HiveMindTestSupport.spawnTestPlayer;
import static net.iakee.hivemind.HiveMindTestSupport.spawnTestPlayerWithChannel;
import static net.iakee.hivemind.HiveMindTestSupport.TestPlayerHandle;

public final class SharedStorageGameTests {

    @GameTest
    public void testSharedStorageDisabledByDefaultAndLeaderCanToggle(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer leader = spawnTestPlayer(server, level, "StorageLead");
        ServerPlayer member = spawnTestPlayer(server, level, "StoragePeer");
        BlockPos chestPos = helper.absolutePos(new BlockPos(2, 2, 2));
        boolean prevGlobal = HiveMindConfig.isSharedStorageEnabled();
        String hiveName = "StorageHive";
        String hiveId = HiveMindData.TEAM_HIVE_PREFIX + hiveName;
        try {
            HiveMindData.get(server).removeHive(hiveId);
            var staleTeam = server.getScoreboard().getPlayerTeam(hiveName);
            if (staleTeam != null) {
                server.getScoreboard().removePlayerTeam(staleTeam);
            }
            HiveMindManager.resetConfigToDefaults(server, leader);
            helper.assertFalse(HiveMindConfig.isSharedStorageEnabled(),
                "Shared Storage UI must default to disabled");

            HiveMindManager.handleCreateHive(leader, hiveName, HivePrivacyMode.OPEN, "");
            HiveMindManager.handleJoinHive(member, hiveId, "");
            HiveMind hive = HiveMindData.get(server).getIfPresent(hiveId);
            helper.assertTrue(hive != null, "StorageHive must be created by handleCreateHive (team="
                + server.getScoreboard().getPlayerTeam(hiveName) + ", leaderHive=" + HiveMindManager.getHiveId(leader) + ")");
            helper.assertFalse(hive.effectiveSettings().sharedStorage(),
                "New hive must inherit sharedStorage = false by default (custom=" + hive.isCustomSettings()
                    + ", global=" + HiveMindConfig.isSharedStorageEnabled()
                    + ", hiveSettings=" + hive.effectiveSettings()
                    + ", globalSettings=" + HiveMindConfig.toHiveSettings() + ")");

            level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
            leader.teleportTo(chestPos.getX() + 0.5, chestPos.getY(), chestPos.getZ() + 1.5);
            member.teleportTo(chestPos.getX() + 80.5, chestPos.getY(), chestPos.getZ() + 0.5);

            useBlock(leader, level, chestPos);
            helper.assertTrue(leader.containerMenu instanceof ChestMenu, "Leader must open the chest");
            helper.assertTrue(member.containerMenu == member.inventoryMenu,
                "Member must NOT get storage UI opened while sharedStorage is disabled");
            leader.closeContainer();

            // Non-leader cannot enable sharedStorage; leader CAN enable it.
            HiveMindManager.handleUpdateSettings(
                member,
                HiveMindUpdateSettingsPayload.booleanDelta(hiveId, HiveMindConfig.KEY_SHARED_STORAGE, true)
            );
            helper.assertFalse(hive.effectiveSettings().sharedStorage(),
                "Non-leader must not be able to enable sharedStorage");

            HiveMindManager.handleUpdateSettings(
                leader,
                HiveMindUpdateSettingsPayload.booleanDelta(hiveId, HiveMindConfig.KEY_SHARED_STORAGE, true)
            );
            helper.assertTrue(hive.effectiveSettings().sharedStorage(),
                "Hive leader must be able to enable sharedStorage");

            useBlock(leader, level, chestPos);
            helper.assertTrue(member.containerMenu instanceof ChestMenu,
                "Member must get ChestMenu opened remotely once leader enables sharedStorage");

            // Server command can toggle global setting too.
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "hivemind settings sharedStorage true");
            helper.assertTrue(HiveMindConfig.isSharedStorageEnabled(),
                "Server command must enable global sharedStorage");
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "hivemind settings sharedStorage false");
            helper.assertFalse(HiveMindConfig.isSharedStorageEnabled(),
                "Server command must disable global sharedStorage");

            helper.succeed();
        } finally {
            leader.closeContainer();
            member.closeContainer();
            level.setBlockAndUpdate(chestPos, Blocks.AIR.defaultBlockState());
            cleanupPlayers(server, leader, member);
            var storageTeam = server.getScoreboard().getPlayerTeam(hiveName);
            if (storageTeam != null) {
                server.getScoreboard().removePlayerTeam(storageTeam);
            }
            HiveMindData.get(server).removeHive(hiveId);
            HiveMindConfig.setSharedStorage(prevGlobal);
            HiveMindManager.onConfigChanged(server);
        }
    }

    @GameTest
    public void testSupportedStoragesOpenRemotelyAndNonStoragesAreExcluded(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        TestPlayerHandle aliceHandle = spawnTestPlayerWithChannel(server, level, "StorageAlice");
        TestPlayerHandle bobHandle = spawnTestPlayerWithChannel(server, level, "StorageBob");
        ServerPlayer alice = aliceHandle.player();
        ServerPlayer bob = bobHandle.player();
        boolean prevGlobal = HiveMindConfig.isSharedStorageEnabled();

        BlockPos base = helper.absolutePos(new BlockPos(3, 2, 3));
        BlockPos chestA = base;
        BlockPos chestB = base.east();
        BlockPos aliceStand = base.south();

        List<HiveMindSharedStoragePayload> observedPayloads = new ArrayList<>();
        HiveMindNetworking.setTestFeedObserver((recipient, payload) -> {
            if (payload instanceof HiveMindSharedStoragePayload storagePayload && recipient == bob) {
                observedPayloads.add(storagePayload);
            }
        });

        try {
            HiveMindManager.resetConfigToDefaults(server, alice);
            HiveMindManager.applyBooleanSetting(server, alice, HiveMindConfig.KEY_SHARED_STORAGE, true);

            // Ensure solid floor and unobstructed headroom strictly inside the 8x8x8 GameTest bounds.
            for (BlockPos floorPos : List.of(base.below(), chestB.below(), aliceStand.below())) {
                level.setBlockAndUpdate(floorPos, Blocks.STONE.defaultBlockState());
            }
            for (BlockPos clearPos : List.of(base, base.above(), chestB, chestB.above(), aliceStand, aliceStand.above())) {
                level.setBlockAndUpdate(clearPos, Blocks.AIR.defaultBlockState());
            }

            // Put Bob far away (or in the Nether on a safe stone platform) to verify distance/dimension independence.
            ServerLevel nether = server.getLevel(Level.NETHER);
            if (nether != null) {
                BlockPos netherPad = new BlockPos(128, 69, 128);
                nether.setBlockAndUpdate(netherPad, Blocks.OBSIDIAN.defaultBlockState());
                nether.setBlockAndUpdate(netherPad.above(), Blocks.AIR.defaultBlockState());
                nether.setBlockAndUpdate(netherPad.above(2), Blocks.AIR.defaultBlockState());
                bob.teleportTo(nether, 128.5, 70.0, 128.5, Set.of(), 0.0F, 0.0F, false);
                bob.setHealth(20.0F);
            } else {
                bob.teleportTo(base.getX() + 200.5, base.getY(), base.getZ() + 200.5);
            }

            // 1. Double Chest (facing NORTH: LEFT connects east to RIGHT; RIGHT is slots 0..26, LEFT is 27..53)
            level.setBlockAndUpdate(chestA, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.LEFT).setValue(ChestBlock.FACING, Direction.NORTH));
            level.setBlockAndUpdate(chestB, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.RIGHT).setValue(ChestBlock.FACING, Direction.NORTH));
            if (level.getBlockEntity(chestB) instanceof ChestBlockEntity cbe) {
                cbe.setItem(0, new ItemStack(Items.DIAMOND, 10));
            }
            alice.teleportTo(base.getX() + 0.5, base.getY(), base.getZ() + 1.5);
            observedPayloads.clear();
            useBlock(alice, level, chestA);
            helper.assertTrue(bob.containerMenu instanceof ChestMenu bobDoubleChest && bobDoubleChest.getRowCount() == 6,
                "Double Chest must open 6-row ChestMenu for distant hive member");
            helper.assertTrue(bob.containerMenu.getSlot(0).getItem().is(Items.DIAMOND) && bob.containerMenu.getSlot(0).getItem().getCount() == 10,
                "Remote member must see double chest contents directly");
            helper.assertTrue(observedPayloads.stream().anyMatch(p -> p.active() && "StorageAlice".equals(p.openerName()) && p.containerId() == bob.containerMenu.containerId),
                "Client must receive opener attribution payload matching Bob's containerId");
            alice.closeContainer();
            bob.closeContainer();
            level.setBlockAndUpdate(chestA, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(chestB, Blocks.AIR.defaultBlockState());

            // 2. Barrel
            level.setBlockAndUpdate(base, Blocks.BARREL.defaultBlockState());
            if (level.getBlockEntity(base) instanceof BarrelBlockEntity barrel) {
                barrel.setItem(0, new ItemStack(Items.EMERALD, 4));
            }
            useBlock(alice, level, base);
            helper.assertTrue(bob.containerMenu instanceof ChestMenu bobBarrel && bobBarrel.getRowCount() == 3,
                "Barrel must open 3-row ChestMenu for remote member");
            helper.assertTrue(bob.containerMenu.getSlot(0).getItem().is(Items.EMERALD), "Remote member must see barrel items");
            alice.closeContainer();
            bob.closeContainer();

            // 3. Ender Chest
            level.setBlockAndUpdate(base, Blocks.ENDER_CHEST.defaultBlockState());
            alice.getEnderChestInventory().setItem(0, new ItemStack(Items.ENDER_PEARL, 7));
            useBlock(alice, level, base);
            helper.assertTrue(bob.containerMenu instanceof ChestMenu bobEnder && bobEnder.getRowCount() == 3,
                "Ender Chest must open 3-row ChestMenu for remote member");
            helper.assertTrue(bob.containerMenu.getSlot(0).getItem().is(Items.ENDER_PEARL) && bob.containerMenu.getSlot(0).getItem().getCount() == 7,
                "Remote member must see hive Ender Chest items");
            // Breaking Ender Chest closes remote viewer's menu on tick even if opener already closed UI.
            alice.closeContainer();
            level.setBlockAndUpdate(base, Blocks.AIR.defaultBlockState());
            HiveMindManager.onEndServerTick(server);
            helper.assertTrue(bob.containerMenu == bob.inventoryMenu,
                "Breaking Ender Chest must close remote member's Ender Chest UI");

            // 4. Shulker Box
            level.setBlockAndUpdate(base, Blocks.SHULKER_BOX.defaultBlockState());
            if (level.getBlockEntity(base) instanceof ShulkerBoxBlockEntity shulker) {
                shulker.setItem(2, new ItemStack(Items.GOLD_INGOT, 12));
            }
            useBlock(alice, level, base);
            helper.assertTrue(alice.containerMenu instanceof ShulkerBoxMenu,
                "Alice must open ShulkerBoxMenu (aliceMenu=" + alice.containerMenu.getClass().getSimpleName() + ")");
            helper.assertTrue(bob.containerMenu instanceof ShulkerBoxMenu,
                "Shulker Box must open ShulkerBoxMenu for remote member (bobDead=" + bob.isDeadOrDying()
                    + ", bobMenu=" + bob.containerMenu.getClass().getSimpleName()
                    + ", bobHive=" + HiveMindManager.getHiveId(bob)
                    + ", bobAttached=" + HiveMindManager.isAttached(bob) + ")");
            helper.assertTrue(bob.containerMenu.getSlot(2).getItem().is(Items.GOLD_INGOT),
                "Remote member must see Shulker Box items");
            alice.closeContainer();
            bob.closeContainer();

            // 5. Hopper & Dispenser
            level.setBlockAndUpdate(base, Blocks.HOPPER.defaultBlockState());
            if (level.getBlockEntity(base) instanceof HopperBlockEntity hopper) {
                hopper.setItem(0, new ItemStack(Items.COAL, 5));
            }
            useBlock(alice, level, base);
            helper.assertTrue(bob.containerMenu instanceof HopperMenu,
                "Hopper must open HopperMenu for remote member");
            alice.closeContainer();
            bob.closeContainer();

            level.setBlockAndUpdate(base, Blocks.DISPENSER.defaultBlockState());
            if (level.getBlockEntity(base) instanceof DispenserBlockEntity dispenser) {
                dispenser.setItem(0, new ItemStack(Items.ARROW, 16));
            }
            useBlock(alice, level, base);
            helper.assertTrue(bob.containerMenu instanceof DispenserMenu,
                "Dispenser must open DispenserMenu for remote member");
            alice.closeContainer();
            bob.closeContainer();

            // 6. Excluded blocks: Furnace, Brewing Stand, Enchanting Table, Crafting Table
            for (BlockState excludedState : List.of(
                Blocks.FURNACE.defaultBlockState(),
                Blocks.BREWING_STAND.defaultBlockState(),
                Blocks.ENCHANTING_TABLE.defaultBlockState(),
                Blocks.CRAFTING_TABLE.defaultBlockState()
            )) {
                level.setBlockAndUpdate(base, excludedState);
                useBlock(alice, level, base);
                helper.assertTrue(alice.containerMenu != alice.inventoryMenu,
                    "Opener must still open excluded block normally: " + excludedState.getBlock());
                helper.assertTrue(bob.containerMenu == bob.inventoryMenu,
                    "Excluded workstation " + excludedState.getBlock() + " must NOT open for remote hive member");
                alice.closeContainer();
            }

            helper.succeed();
        } finally {
            HiveMindNetworking.setTestFeedObserver(null);
            alice.closeContainer();
            bob.closeContainer();
            level.setBlockAndUpdate(chestA, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(chestB, Blocks.AIR.defaultBlockState());
            HiveMindConfig.setSharedStorage(prevGlobal);
            HiveMindManager.onConfigChanged(server);
            cleanupPlayers(server, alice, bob);
        }
    }

    @GameTest
    public void testRemoteInteractionAntiDuplicationAndLifecycleClose(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        TestPlayerHandle aliceHandle = spawnTestPlayerWithChannel(server, level, "DupAlice");
        TestPlayerHandle bobHandle = spawnTestPlayerWithChannel(server, level, "DupBob");
        ServerPlayer alice = aliceHandle.player();
        ServerPlayer bob = bobHandle.player();
        boolean prevGlobal = HiveMindConfig.isSharedStorageEnabled();
        BlockPos chestPos = helper.absolutePos(new BlockPos(4, 2, 4));
        try {
            HiveMindManager.resetConfigToDefaults(server, alice);
            HiveMindManager.applyBooleanSetting(server, alice, HiveMindConfig.KEY_SHARED_STORAGE, true);

            level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
            ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(chestPos);
            helper.assertTrue(chest != null, "ChestBlockEntity must exist");
            chest.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
            chest.setItem(1, new ItemStack(Items.IRON_INGOT, 16));

            alice.teleportTo(chestPos.getX() + 0.5, chestPos.getY(), chestPos.getZ() + 1.5);
            bob.teleportTo(chestPos.getX() + 100.5, chestPos.getY(), chestPos.getZ() + 0.5);

            useBlock(alice, level, chestPos);
            helper.assertTrue(bob.containerMenu instanceof ChestMenu, "Bob must have remote ChestMenu open");

            // 1. Bob directly shift-clicks iron ingots (slot 1) from chest into shared inventory.
            bob.connection.handleContainerClick(new ServerboundContainerClickPacket(
                bob.containerMenu.containerId,
                bob.containerMenu.getStateId(),
                (short) 1,
                (byte) 0,
                ContainerInput.QUICK_MOVE,
                Int2ObjectMaps.emptyMap(),
                HashedStack.EMPTY
            ));
            helper.assertTrue(chest.getItem(1).isEmpty(), "Chest slot 1 must be empty after Bob's remote quick-move");
            int sharedIron = countItemInInventory(alice, Items.IRON_INGOT);
            helper.assertTrue(sharedIron == 16, "Alice must see 16 iron ingots moved by Bob (got " + sharedIron + ")");

            // 2. Race condition / anti-duplication: Bob captures stateId, Alice takes the sole Diamond Sword first.
            int staleBobStateId = bob.containerMenu.getStateId();
            alice.connection.handleContainerClick(new ServerboundContainerClickPacket(
                alice.containerMenu.containerId,
                alice.containerMenu.getStateId(),
                (short) 0,
                (byte) 0,
                ContainerInput.QUICK_MOVE,
                Int2ObjectMaps.emptyMap(),
                HashedStack.EMPTY
            ));
            helper.assertTrue(chest.getItem(0).isEmpty(), "Alice must take the diamond sword from chest slot 0");
            helper.assertTrue(bob.containerMenu.getStateId() != staleBobStateId,
                "Alice's click must immediately broadcast and advance Bob's stateId");

            // Bob's stale click arrives now; it MUST be deterministically rejected and resynced.
            bobHandle.channel().outboundMessages().clear();
            bob.connection.handleContainerClick(new ServerboundContainerClickPacket(
                bob.containerMenu.containerId,
                staleBobStateId,
                (short) 0,
                (byte) 0,
                ContainerInput.PICKUP,
                Int2ObjectMaps.emptyMap(),
                HashedStack.EMPTY
            ));
            helper.assertTrue(bob.containerMenu.getCarried().isEmpty(),
                "Stale click must be rejected without placing anything on Bob's cursor");
            boolean gotResync = drainChannelFor(bobHandle, ClientboundContainerSetContentPacket.class);
            helper.assertTrue(gotResync, "Rejected stale click must send full container resync to Bob");

            int totalSwords = countItemInInventory(alice, Items.DIAMOND_SWORD)
                + (chest.getItem(0).is(Items.DIAMOND_SWORD) ? 1 : 0)
                + (alice.containerMenu.getCarried().is(Items.DIAMOND_SWORD) ? 1 : 0)
                + (bob.containerMenu.getCarried().is(Items.DIAMOND_SWORD) ? 1 : 0);
            helper.assertTrue(totalSwords == 1,
                "Total Diamond Swords must remain strictly 1 across chest and players (got " + totalSwords + ")");

            // 3. Carried item return + clean remote close when chest is broken (or opener walks away).
            bob.containerMenu.setCarried(new ItemStack(Items.EMERALD, 3));
            bobHandle.channel().outboundMessages().clear();
            level.setBlockAndUpdate(chestPos, Blocks.AIR.defaultBlockState());
            HiveMindManager.onEndServerTick(server);

            helper.assertTrue(bob.containerMenu == bob.inventoryMenu,
                "Breaking chest must close Bob's remote menu");
            helper.assertTrue(drainChannelFor(bobHandle, ClientboundContainerClosePacket.class),
                "Breaking chest must send ClientboundContainerClosePacket to Bob");
            helper.assertTrue(countItemInInventory(alice, Items.EMERALD) == 3,
                "Bob's carried emerald stack must return cleanly to shared inventory without duplication");

            helper.succeed();
        } finally {
            alice.closeContainer();
            bob.closeContainer();
            level.setBlockAndUpdate(chestPos, Blocks.AIR.defaultBlockState());
            level.getEntitiesOfClass(ItemEntity.class, new AABB(chestPos).inflate(4.0D)).forEach(Entity::discard);
            HiveMindConfig.setSharedStorage(prevGlobal);
            HiveMindManager.onConfigChanged(server);
            cleanupPlayers(server, alice, bob);
        }
    }

    private static void useBlock(ServerPlayer player, ServerLevel level, BlockPos pos) {
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
        player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
    }

    private static int countItemInInventory(ServerPlayer player, net.minecraft.world.item.Item item) {
        int total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static boolean drainChannelFor(TestPlayerHandle handle, Class<?> packetClass) {
        boolean found = false;
        Object msg;
        while ((msg = handle.channel().outboundMessages().poll()) != null) {
            if (packetClass.isInstance(msg)) {
                found = true;
            }
        }
        return found;
    }
}
