package net.iakee.hivemind;

import jdk.jfr.Configuration;
import jdk.jfr.Recording;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordingFile;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.iakee.hivemind.core.HiveLivingEntityAccess;
import net.iakee.hivemind.core.HiveMind;
import net.iakee.hivemind.core.HiveMindCoordinator;
import net.iakee.hivemind.core.HiveMindData;
import net.iakee.hivemind.core.HiveMindManager;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.scores.PlayerTeam;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Smoke verification and opt-in JFR/microbenchmark profiling for {@code TD-008}
 * ({@code broadcastChanges}, {@code detectEquipmentUpdates}, {@code flushDirty},
 * and {@code lastSentInventoryStacks} with 10–50 concurrent players).
 *
 * <p>Full 10/25/50-player profiling and {@code .jfr} capture run when
 * {@code HIVEMIND_PROFILE_TICK_DIR} is set.
 */
public class TickProfilingGameTests {
    private static final String PROFILE_DIR_ENV = "HIVEMIND_PROFILE_TICK_DIR";
    /** 36 main inventory slots + 4 armor slots + offhand: every slot that can carry a last-sent stack. */
    private static final int MAX_TRACKED_SLOTS_PER_PLAYER = 41;

    @GameTest
    public void testTickSyncScalabilityAndOptionalJfrProfile(GameTestHelper helper) throws Exception {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel level = helper.getLevel();
        String outputDirRaw = System.getenv(PROFILE_DIR_ENV);
        if (outputDirRaw == null || outputDirRaw.isBlank()) {
            // Always run a fast 10-player churn smoke in CI. Timing is not asserted (machine-dependent);
            // instead it gates the deterministic TD-008 invariants: churn must reach clients, and the
            // last-sent slot cache must stay bounded per player instead of growing with ticks.
            ProfileMetrics smoke = runScenario(server, level, 10, 5, 10, true);
            helper.assertTrue(smoke.avgTickNanos > 0L, "Smoke tick profile must record positive duration");
            helper.assertTrue(smoke.outboundPackets > 0L, "Inventory churn must produce outbound slot packets");
            helper.assertTrue(
                smoke.scenarioMaxSlotEntriesPerPlayer > 0,
                "Inventory churn must populate the last-sent slot cache for scenario players"
            );
            helper.assertTrue(
                smoke.scenarioMaxSlotEntriesPerPlayer <= MAX_TRACKED_SLOTS_PER_PLAYER,
                "lastSentInventoryStacks must stay bounded per player (got "
                    + smoke.scenarioMaxSlotEntriesPerPlayer + " > " + MAX_TRACKED_SLOTS_PER_PLAYER + ")"
            );
            helper.succeed();
            return;
        }

        Path outputDir = Path.of(outputDirRaw).toAbsolutePath();
        Files.createDirectories(outputDir);
        Path jfrPath = outputDir.resolve("td008-tick-profile.jfr");

        // Warmup JVM JIT before recording.
        runScenario(server, level, 10, 20, 40, false);

        List<String> reportLines = new ArrayList<>();
        try (Recording recording = new Recording(Configuration.getConfiguration("profile"))) {
            recording.setName("TD-008 HiveMind Tick Profile");
            recording.start();

            for (int players : new int[]{10, 25, 50}) {
                ProfileMetrics steady = runScenario(server, level, players, 20, 120, false);
                ProfileMetrics churn = runScenario(server, level, players, 20, 120, true);
                reportLines.add(steady.format("steady", players));
                reportLines.add(churn.format("churn ", players));
                HiveMindMod.LOGGER.info("[TD-008] {}", steady.format("steady", players));
                HiveMindMod.LOGGER.info("[TD-008] {}", churn.format("churn ", players));
            }

            recording.stop();
            recording.dump(jfrPath);
        }

        Map<String, Integer> topHotspotMethods = new LinkedHashMap<>();
        try (RecordingFile jfrFile = new RecordingFile(jfrPath)) {
            while (jfrFile.hasMoreEvents()) {
                RecordedEvent event = jfrFile.readEvent();
                if ("jdk.ExecutionSample".equals(event.getEventType().getName()) && event.getStackTrace() != null) {
                    event.getStackTrace().getFrames().stream()
                        .map(frame -> frame.getMethod().getType().getName() + "#" + frame.getMethod().getName())
                        .filter(name -> name.startsWith("net.iakee.hivemind.")
                            || name.contains("AbstractContainerMenu#broadcastChanges")
                            || name.contains("LivingEntity#detectEquipmentUpdates")
                            || name.contains("PlayerAdvancements#flushDirty"))
                        .findFirst()
                        .ifPresent(method -> topHotspotMethods.merge(method, 1, Integer::sum));
                }
            }
        }

        reportLines.add("");
        reportLines.add("Top JFR ExecutionSample hits (filtered to HiveMind & sync calls):");
        topHotspotMethods.entrySet().stream()
            .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
            .limit(20)
            .forEach(entry -> reportLines.add(String.format(Locale.ROOT, "  %4d  %s", entry.getValue(), entry.getKey())));

        Path summaryPath = outputDir.resolve("td008-summary.txt");
        Files.write(summaryPath, reportLines);
        HiveMindMod.LOGGER.info("[TD-008] Wrote JFR to {} and summary to {}", jfrPath, summaryPath);

        helper.succeed();
    }

    private record ProfileMetrics(
        long avgTickNanos,
        long p95TickNanos,
        long avgBroadcastNanos,
        long avgEquipDetectNanos,
        long avgAdvFlushNanos,
        long avgCoordinatorRemainderNanos,
        int lastSentPlayerEntries,
        int lastSentSlotEntries,
        long outboundPackets,
        int scenarioMaxSlotEntriesPerPlayer
    ) {
        String format(String mode, int players) {
            return String.format(
                Locale.ROOT,
                "mode=%s players=%2d total=%.3fms/tick (p95=%.3fms) | broadcast=%.3fms equip=%.3fms adv=%.3fms coordRem=%.3fms | lastSent=%d/%d pkts=%d",
                mode,
                players,
                this.avgTickNanos / 1_000_000.0D,
                this.p95TickNanos / 1_000_000.0D,
                this.avgBroadcastNanos / 1_000_000.0D,
                this.avgEquipDetectNanos / 1_000_000.0D,
                this.avgAdvFlushNanos / 1_000_000.0D,
                this.avgCoordinatorRemainderNanos / 1_000_000.0D,
                this.lastSentPlayerEntries,
                this.lastSentSlotEntries,
                this.outboundPackets
            );
        }
    }

    private static ProfileMetrics runScenario(
        MinecraftServer server,
        ServerLevel level,
        int playerCount,
        int warmupTicks,
        int measuredTicks,
        boolean inventoryChurn
    ) {
        ServerScoreboard scoreboard = server.getScoreboard();
        int teamCount = 5;
        List<PlayerTeam> teams = new ArrayList<>(teamCount);
        for (int t = 0; t < teamCount; t++) {
            String teamName = "td008_" + t;
            PlayerTeam existing = scoreboard.getPlayerTeam(teamName);
            if (existing != null) {
                scoreboard.removePlayerTeam(existing);
            }
            teams.add(scoreboard.addPlayerTeam(teamName));
        }

        List<HiveMindTestSupport.TestPlayerHandle> handles = new ArrayList<>(playerCount);
        ServerPlayer[] spawned = new ServerPlayer[playerCount];
        try {
            for (int i = 0; i < playerCount; i++) {
                HiveMindTestSupport.TestPlayerHandle handle = HiveMindTestSupport.spawnTestPlayerWithChannel(
                    server,
                    level,
                    "PerfP" + i
                );
                handles.add(handle);
                spawned[i] = handle.player();
                if (i % teamCount != 0) {
                    scoreboard.addPlayerToTeam(handle.player().getScoreboardName(), teams.get(i % teamCount));
                }
                handle.player().getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
                handle.player().getInventory().setItem(1, new ItemStack(Items.BREAD, 16));
            }
            HiveMindManager.syncAllPlayerTeams(server);
            for (HiveMindTestSupport.TestPlayerHandle handle : handles) {
                handle.channel().outboundMessages().clear();
            }

            for (int w = 0; w < warmupTicks; w++) {
                if (inventoryChurn) {
                    spawned[0].getInventory().setItem(2, new ItemStack(Items.COBBLESTONE, (w % 64) + 1));
                }
                HiveMindManager.onEndServerTick(server);
                drainOutbound(handles);
            }

            long[] tickDurations = new long[measuredTicks];
            long totalBroadcast = 0L;
            long totalEquip = 0L;
            long totalAdv = 0L;
            long totalPackets = 0L;

            for (int t = 0; t < measuredTicks; t++) {
                if (inventoryChurn) {
                    ServerPlayer actor = spawned[t % playerCount];
                    actor.getInventory().setItem(2, new ItemStack(Items.COBBLESTONE, (t % 64) + 1));
                }

                long start = System.nanoTime();
                HiveMindManager.onEndServerTick(server);
                long end = System.nanoTime();
                tickDurations[t] = end - start;

                // Measure the three per-member vanilla sync calls individually on the same player set.
                long bStart = System.nanoTime();
                for (ServerPlayer member : spawned) {
                    member.containerMenu.broadcastChanges();
                }
                long bEnd = System.nanoTime();
                totalBroadcast += (bEnd - bStart);

                long eStart = System.nanoTime();
                for (ServerPlayer member : spawned) {
                    ((HiveLivingEntityAccess) member).hivemind$detectEquipmentUpdates();
                }
                long eEnd = System.nanoTime();
                totalEquip += (eEnd - eStart);

                long aStart = System.nanoTime();
                for (ServerPlayer member : spawned) {
                    member.getAdvancements().flushDirty(member, true);
                }
                long aEnd = System.nanoTime();
                totalAdv += (aEnd - aStart);

                totalPackets += drainOutbound(handles);
            }

            long sumTick = 0L;
            for (long d : tickDurations) {
                sumTick += d;
            }
            Arrays.sort(tickDurations);
            long avgTick = sumTick / measuredTicks;
            long p95Tick = tickDurations[(int) Math.min(measuredTicks - 1, Math.floor(measuredTicks * 0.95D))];
            long avgBroadcast = totalBroadcast / measuredTicks;
            long avgEquip = totalEquip / measuredTicks;
            long avgAdv = totalAdv / measuredTicks;
            long avgCoordinatorRem = Math.max(0L, avgTick - (avgBroadcast + avgEquip + avgAdv));

            HiveMindCoordinator coordinator = HiveMindCoordinator.getIfPresent(server);
            int lastSentPlayers = coordinator != null ? coordinator.lastSentInventoryStacks().size() : 0;
            int lastSentSlots = 0;
            int scenarioMaxSlots = 0;
            if (coordinator != null) {
                for (Map<?, ?> map : coordinator.lastSentInventoryStacks().values()) {
                    lastSentSlots += map.size();
                }
                // Restrict the bound check to this scenario's players: other tests may share the server.
                for (ServerPlayer player : spawned) {
                    Map<?, ?> slots = coordinator.lastSentInventoryStacks().get(player.getUUID());
                    if (slots != null) {
                        scenarioMaxSlots = Math.max(scenarioMaxSlots, slots.size());
                    }
                }
            }

            return new ProfileMetrics(
                avgTick,
                p95Tick,
                avgBroadcast,
                avgEquip,
                avgAdv,
                avgCoordinatorRem,
                lastSentPlayers,
                lastSentSlots,
                totalPackets,
                scenarioMaxSlots
            );
        } finally {
            HiveMindTestSupport.cleanupPlayers(server, spawned);
            HiveMindData data = HiveMindData.get(server);
            for (PlayerTeam team : teams) {
                scoreboard.removePlayerTeam(team);
                data.removeHive(HiveMindData.TEAM_HIVE_PREFIX + team.getName());
            }
        }
    }

    private static long drainOutbound(List<HiveMindTestSupport.TestPlayerHandle> handles) {
        long count = 0L;
        for (HiveMindTestSupport.TestPlayerHandle handle : handles) {
            var q = handle.channel().outboundMessages();
            count += q.size();
            q.clear();
        }
        return count;
    }
}
