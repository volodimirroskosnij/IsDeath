package io.github.volodimirroskosnij.isdeath.gametest.camel.kamikaze;

import io.github.volodimirroskosnij.isdeath.command.IsDeathCommand;
import io.github.volodimirroskosnij.isdeath.gametest.camel.CamelTestHelper;
import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.camel.CamelStubModule;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeController;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeExplosionHelper;
import io.github.volodimirroskosnij.isdeath.module.camel.kamikaze.KamikazeModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BehaviorSpec;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import io.github.volodimirroskosnij.playersim.api.NetworkProfile;
import io.github.volodimirroskosnij.playersim.api.PlayerSimApi;
import io.github.volodimirroskosnij.playersim.api.SpawnLayoutType;
import io.github.volodimirroskosnij.playersim.core.behavior.PatrolRoute;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Heavy load & MSPT/RAM stress simulations for Camel & Kamikaze (executed via {@code ./scripts/stress.sh}).
 * Kept empty during standard {@code ./scripts/build.sh} runs unless {@code -Disdeath.stress=true} is active.
 */
public final class KamikazeStressGameTest {

    public KamikazeStressGameTest() {
    }

    @GameTestGenerator
    public Collection<TestFunction> generateCamelStressTests() {
        if (!Boolean.getBoolean("isdeath.stress")) {
            return List.of();
        }
        return List.of(
                new TestFunction(
                        "camel_stress_herd",
                        "kamikazestressgametest.sleeping_herd_and_multi_cluster_mspt",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        360,
                        0L,
                        true,
                        this::runSleepingHerdAndMultiClusterMsptStress
                ),
                new TestFunction(
                        "camel_stress_volley",
                        "kamikazestressgametest.simultaneous_volley_and_leap_detonations",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        240,
                        0L,
                        true,
                        this::runSimultaneousVolleyAndLeapDetonationStress
                ),
                new TestFunction(
                        "camel_stress_spawn",
                        "kamikazestressgametest.mass_camel_spawn_roll_and_mixed_herd_stability",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        240,
                        0L,
                        true,
                        this::runMassCamelSpawnRollAndMixedHerdStress
                )
        );
    }

    private void runSleepingHerdAndMultiClusterMsptStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        List<BlockPos> placed = new ArrayList<>();
        List<Camel> camels = new ArrayList<>();
        List<BotHandle> bots = new ArrayList<>();
        AtomicInteger detonationCount = new AtomicInteger();
        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> detonationCount.incrementAndGet());

        BlockPos[] clusters = {
                new BlockPos(-1600, 64, -1600),
                new BlockPos(1600, 96, -1600),
                new BlockPos(-1600, 32, 1600),
                new BlockPos(1600, 64, 1600)
        };
        long heapBefore = CamelTestHelper.usedHeapBytes();

        for (int c = 0; c < clusters.length; c++) {
            BlockPos o = clusters[c];
            CamelTestHelper.setChunkForceBox(level, o, 1, true);
            CamelTestHelper.buildFloor(level, placed, o, -14, 14, -1, -14, 14, Blocks.BEDROCK.defaultBlockState());
            // Solid dividing bedrock wall at dx=0 so occluded camels sleep while open-side camels leap
            for (int dy = 0; dy <= 5; dy++) {
                for (int dz = -14; dz <= 14; dz++) {
                    CamelTestHelper.setTrackedBlock(
                            level, placed, o.offset(0, dy, dz), Blocks.BEDROCK.defaultBlockState());
                }
            }

            List<BotHandle> clusterBots = PlayerSimApi.spawnBatch(
                    level, "KamiHerdC" + c + "Bot", 2, SpawnLayoutType.LINE, 3.0,
                    new Vec3(o.getX() + 11.5, o.getY(), o.getZ() + 0.5),
                    90.0f, GameType.SURVIVAL, NetworkProfile.ideal());
            for (int b = 0; b < clusterBots.size(); b++) {
                BotHandle bot = clusterBots.get(b);
                CamelTestHelper.protectBot(bot);
                if (b == 0) {
                    bot.setBehavior(BehaviorSpec.patrol(List.of(
                            new PatrolRoute.Waypoint(o.getX() + 11.5, o.getY(), o.getZ() - 5.0),
                            new PatrolRoute.Waypoint(o.getX() + 11.5, o.getY(), o.getZ() + 5.0)
                    ), PatrolRoute.TraversalMode.PING_PONG));
                }
                bots.add(bot);
            }

            // 12 occluded sleeping camels on -X side + 3 open-sight camels on +X side (60 total)
            for (int i = 0; i < 12; i++) {
                camels.add(CamelTestHelper.spawnKamikaze(
                        level, o.getX() - 4.0 - (i % 4) * 2.0, o.getY(), o.getZ() - 6.0 + (i / 4) * 6.0));
            }
            for (int i = 0; i < 3; i++) {
                camels.add(CamelTestHelper.spawnKamikaze(
                        level, o.getX() + 3.0, o.getY(), o.getZ() - 4.0 + i * 4.0));
            }
        }

        Runnable doCleanup = () -> {
            for (BlockPos o : clusters) {
                CamelTestHelper.discardLooseEntitiesInBox(level, new AABB(o).inflate(20.0));
            }
            CamelTestHelper.cleanup(level, placed, prevDiff, camels, server, null);
            for (BlockPos o : clusters) {
                CamelTestHelper.setChunkForceBox(level, o, 1, false);
            }
        };

        final int warmupTicks = 25;
        final int measureTicks = 120;
        final long[] steadyNanos = new long[measureTicks];
        final int[] tick = new int[1];

        helper.onEachTick(() -> {
            int idx = tick[0]++;
            if (idx < warmupTicks) {
                return;
            }
            int mIdx = idx - warmupTicks;
            if (mIdx < measureTicks) {
                steadyNanos[mIdx] = CamelTestHelper.latestServerTickNanos(server);
                return;
            }

            IsDeathTestHelper.StressTickMetrics stats = CamelTestHelper.computeTickMetrics(steadyNanos, measureTicks);
            long aliveSleeping = camels.stream().filter(c -> c.isAlive() && KamikazeController.isSleeping(c)).count();
            long aliveBots = bots.stream().filter(BotHandle::isAlive).count();
            long heapDelta = CamelTestHelper.usedHeapBytes() - heapBefore;

            System.out.printf(
                    Locale.ROOT,
                    "[STRESS-CAMEL-HERD] totalCamels=%d sleepingAlive=%d detonated=%d bots=%d/%d"
                            + " | avg=%.2f ms p95=%.2f ms max=%.2f ms | heapDelta=%.2f MB%n",
                    camels.size(), aliveSleeping, detonationCount.get(), aliveBots, bots.size(),
                    stats.avgMspt(), stats.p95Mspt(), stats.maxMspt(), heapDelta / (1024.0 * 1024.0));

            CamelTestHelper.assertTrueWithCleanup(helper, aliveBots == bots.size(),
                    "Expected all 8 protected bots alive", doCleanup);
            CamelTestHelper.assertTrueWithCleanup(helper, detonationCount.get() == 12 && aliveSleeping == 48,
                    "Expected 12 open-side detonations and 48 occluded sleeping camels, got dets="
                            + detonationCount.get() + " sleeping=" + aliveSleeping,
                    doCleanup);
            CamelTestHelper.assertTrueWithCleanup(helper, stats.avgMspt() <= 50.0,
                    String.format(Locale.ROOT, "Camel herd avg MSPT exceeded 50.0 ms: %.2f ms", stats.avgMspt()),
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    private void runSimultaneousVolleyAndLeapDetonationStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos anchor = helper.absolutePos(new BlockPos(4, 0, 4));
        List<BlockPos> placed = new ArrayList<>();
        List<Camel> allCamels = new ArrayList<>();
        Map<UUID, AtomicInteger> detCountByMob = new ConcurrentHashMap<>();
        AtomicInteger activeDets = new AtomicInteger();
        AtomicInteger sleepDets = new AtomicInteger();

        KamikazeExplosionHelper.setDetonationObserverForTests((mob, summary) -> {
            detCountByMob.computeIfAbsent(mob.getUUID(), ignored -> new AtomicInteger()).incrementAndGet();
            if (summary.activeState()) {
                activeDets.incrementAndGet();
            } else {
                sleepDets.incrementAndGet();
            }
        });

        // Arena 1 (Y=20): 16 Kamikazes leaping simultaneously toward a protected Survival bot (16 * 10 = 160 explosions!)
        // Sealed bedrock box prevents 150 concurrent End-Crystal blasts from flinging a leaping camel into unloaded chunks.
        BlockPos leapBase = new BlockPos(anchor.getX(), 20, anchor.getZ());
        BlockPos volleyBase = new BlockPos(anchor.getX(), 80, anchor.getZ());
        CamelTestHelper.setChunkForceBox(level, volleyBase, 2, true);
        IsDeathTestHelper.buildSealedTunnelSegment(
                level, placed, leapBase, -12, 16, -1, 10, -12, 12, Blocks.BEDROCK.defaultBlockState());
        for (int i = 0; i < 16; i++) {
            double angle = (Math.PI * 2.0 * i) / 16.0;
            Camel c = CamelTestHelper.spawnKamikaze(
                    level, leapBase.getX() + 0.5 + Math.cos(angle) * 9.0, leapBase.getY(),
                    leapBase.getZ() + 0.5 + Math.sin(angle) * 9.0);
            allCamels.add(c);
        }
        CamelTestHelper.spawnBot(level, "KamiVolleyTargetBot",
                new Vec3(leapBase.getX() + 0.5, leapBase.getY(), leapBase.getZ() + 0.5),
                GameType.SURVIVAL, true);

        // Arena 2 (Y=80): 16 sleeping Kamikazes spaced 12m apart so blasts cannot deflect neighbor snowballs (16 * 5 = 80 explosions!)
        CamelTestHelper.buildFloor(level, placed, volleyBase, -22, 22, -1, -22, 22, Blocks.BEDROCK.defaultBlockState());
        BotHandle shooterBot = CamelTestHelper.spawnBot(level, "KamiVolleyShooterBot",
                new Vec3(volleyBase.getX() - 20.0, volleyBase.getY(), volleyBase.getZ() + 0.5),
                GameType.CREATIVE, false);
        ServerPlayer shooter = shooterBot.asServerPlayer();
        for (int i = 0; i < 16; i++) {
            double cx = volleyBase.getX() - 18.0 + (i % 4) * 12.0;
            double cz = volleyBase.getZ() - 18.0 + (i / 4) * 12.0;
            Camel c = CamelTestHelper.spawnKamikaze(level, cx, volleyBase.getY(), cz);
            allCamels.add(c);

            Snowball sb = new Snowball(level, shooter);
            sb.setPos(cx - 1.2, volleyBase.getY() + 0.55, cz);
            sb.shoot(1.0, 0.0, 0.0, 1.8f, 0.0f);
            level.addFreshEntity(sb);
        }

        AABB cleanupBox = new AABB(
                anchor.getX() - 28, 10, anchor.getZ() - 28,
                anchor.getX() + 28, 100, anchor.getZ() + 28);
        Runnable doCleanup = () -> {
            CamelTestHelper.cleanup(level, placed, prevDiff, allCamels, server, cleanupBox);
            CamelTestHelper.setChunkForceBox(level, volleyBase, 2, false);
        };

        final int[] ticks = new int[1];
        final long[] nanos = new long[120];
        helper.onEachTick(() -> {
            int t = ticks[0]++;
            if (t < nanos.length) {
                nanos[t] = CamelTestHelper.latestServerTickNanos(server);
            }
            if (detCountByMob.size() == 32 && t >= 20) {
                boolean noDoubleDetonations = detCountByMob.values().stream().allMatch(v -> v.get() == 1);
                boolean allRemoved = allCamels.stream().allMatch(Entity::isRemoved);
                IsDeathTestHelper.StressTickMetrics stats =
                        CamelTestHelper.computeTickMetrics(nanos, Math.min(t + 1, nanos.length));

                System.out.printf(
                        Locale.ROOT,
                        "[STRESS-CAMEL-VOLLEY] camels=32 activeDets=%d sleepDets=%d totalExplosions=%d ticks=%d"
                                + " | avg=%.2f ms max=%.2f ms%n",
                        activeDets.get(), sleepDets.get(),
                        activeDets.get() * 10 + sleepDets.get() * 5, t,
                        stats.avgMspt(), stats.maxMspt());

                CamelTestHelper.assertTrueWithCleanup(helper,
                        noDoubleDetonations && allRemoved && activeDets.get() == 16 && sleepDets.get() == 16,
                        "Volley detonation invariant failed: active=" + activeDets.get()
                                + " sleep=" + sleepDets.get() + " noDouble=" + noDoubleDetonations
                                + " allRemoved=" + allRemoved,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
                return;
            }
            if (t == 180) {
                CamelTestHelper.assertTrueWithCleanup(helper, false,
                        "Volley stress timed out: dets=" + detCountByMob.size() + "/32 (active="
                                + activeDets.get() + ", sleep=" + sleepDets.get() + ")",
                        doCleanup);
            }
        });
    }

    private void runMassCamelSpawnRollAndMixedHerdStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();
        List<Entity> spawned = new ArrayList<>();
        CamelTestHelper.buildFloor(level, placed, base, -12, 12, -1, -12, 12, Blocks.BEDROCK.defaultBlockState());

        // Sheltered Creative bots 36m away so rolled kamikazes stay sleeping under dispenser flood
        BlockPos botOrigin = base.offset(36, 0, 0);
        CamelTestHelper.buildSealedArena(
                level, placed, botOrigin, -3, 3, -1, 3, -3, 3, Blocks.BEDROCK.defaultBlockState());
        List<BotHandle> bots = PlayerSimApi.spawnBatch(
                level, "CamelSpawnStressBot", 6, SpawnLayoutType.CIRCLE, 1.5,
                new Vec3(botOrigin.getX() + 0.5, botOrigin.getY(), botOrigin.getZ() + 0.5),
                0.0f, GameType.CREATIVE, NetworkProfile.ideal());

        // 4 Dispensers firing non-player snowballs, eggs, arrows, saddles into the mixed herd
        ItemStack[] dispItems = {
                new ItemStack(Items.SNOWBALL, 16),
                new ItemStack(Items.EGG, 16),
                new ItemStack(Items.ARROW, 16),
                new ItemStack(Items.SADDLE, 4)
        };
        for (int d = 0; d < 4; d++) {
            BlockPos dp = base.offset(-8, 1, -3 + d * 2);
            CamelTestHelper.setTrackedBlock(level, placed, dp,
                    Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
            if (level.getBlockEntity(dp) instanceof DispenserBlockEntity dbe) {
                dbe.setItem(0, dispItems[d]);
            }
            CamelTestHelper.setTrackedBlock(level, placed, dp.above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        }

        Path tempPngDir;
        try {
            tempPngDir = Files.createTempDirectory("isdeath_camel_stress_png_");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        IsDeathCommand.setPngOutputDirForTests(tempPngDir);

        long evenMillis = LocalDateTime.of(2026, 12, 25, 10, 20, 30, 40_000_000)
                .toInstant(ZoneOffset.UTC)
                .toEpochMilli();
        List<Camel> adults = new ArrayList<>();
        List<Camel> babies = new ArrayList<>();
        int kamiCount = 0;
        int stub1Count = 0;
        int stub2Count = 0;
        int noneCount = 0;
        int tieCount = 0;

        for (int i = 0; i < 120; i++) {
            Camel c = EntityType.CAMEL.create(level);
            helper.assertTrue(c != null, "Failed to create Camel");
            c.moveTo(base.getX() - 5.0 + (i % 10) * 1.1, base.getY(), base.getZ() - 5.0 + (i / 10) * 1.1, 0.0f, 0.0f);
            c.setBaby(false);
            MobModuleSpawnService.SpawnRollResult res =
                    MobModuleSpawnService.onEntityLoad(c, level, evenMillis + i * 7919L);
            if (res == MobModuleSpawnService.SpawnRollResult.LUCKY_TIE_DISCARDED) {
                tieCount++;
            } else {
                level.addFreshEntity(c);
                spawned.add(c);
                adults.add(c);
                String id = ((IsDeathMobData) c).isdeath$getModuleId();
                if (id == null) {
                    noneCount++;
                } else {
                    switch (id) {
                        case KamikazeModule.ID -> kamiCount++;
                        case CamelStubModule.STUB_1_ID -> stub1Count++;
                        case CamelStubModule.STUB_2_ID -> stub2Count++;
                        default -> helper.assertTrue(false, "Unexpected camel module id: " + id);
                    }
                }
            }
        }
        for (int i = 0; i < 20; i++) {
            Camel baby = EntityType.CAMEL.create(level);
            helper.assertTrue(baby != null, "Failed to create Baby Camel");
            baby.moveTo(base.getX() + 7.0, base.getY(), base.getZ() - 4.0 + (i % 8), 0.0f, 0.0f);
            baby.setBaby(true);
            level.addFreshEntity(baby);
            MobModuleSpawnService.onEntityLoad(baby, level, evenMillis + i);
            spawned.add(baby);
            babies.add(baby);
        }

        ServerPlayer cmdRunner = bots.get(0).asServerPlayer();
        for (int i = 0; i < 20; i++) {
            server.getCommands().performPrefixedCommand(
                    cmdRunner.createCommandSourceStack(),
                    "isdeath spawn minecraft:camel random");
        }
        spawned.addAll(level.getEntitiesOfClass(Camel.class, new AABB(botOrigin).inflate(10.0)));

        Runnable doCleanup = () -> {
            IsDeathCommand.setPngOutputDirForTests(null);
            CamelTestHelper.deleteTreeQuietly(tempPngDir);
            CamelTestHelper.cleanup(level, placed, prevDiff, spawned, server, new AABB(base).inflate(50.0));
        };

        final int fKami = kamiCount;
        final int fS1 = stub1Count;
        final int fS2 = stub2Count;
        final int fNone = noneCount;
        final int fTie = tieCount;
        final int warmupTicks = 10;
        final int sampleTicks = 60;
        final int[] ticks = new int[1];
        final long[] nanos = new long[sampleTicks];

        helper.onEachTick(() -> {
            int t = ticks[0]++;
            if (t < warmupTicks) {
                return;
            }
            int sampleIdx = t - warmupTicks;
            if (sampleIdx < sampleTicks) {
                nanos[sampleIdx] = CamelTestHelper.latestServerTickNanos(server);
                return;
            }

            IsDeathTestHelper.StressTickMetrics stats = CamelTestHelper.computeTickMetrics(nanos, sampleTicks);
            for (Camel baby : babies) {
                CamelTestHelper.assertTrueWithCleanup(helper,
                        ((IsDeathMobData) baby).isdeath$getModuleId() == null,
                        "Baby camel must never receive a module", doCleanup);
            }
            for (Camel adult : adults) {
                if (KamikazeModule.ID.equals(((IsDeathMobData) adult).isdeath$getModuleId())) {
                    CamelTestHelper.assertTrueWithCleanup(helper,
                            adult.isAlive()
                                    && Math.abs(adult.getHealth() - 1.0f) < 0.01f
                                    && !adult.isSaddled()
                                    && KamikazeController.isSleeping(adult),
                            "Kamikaze in mixed herd broke invariants under dispenser flood", doCleanup);
                }
            }

            System.out.printf(
                    Locale.ROOT,
                    "[STRESS-CAMEL-SPAWN] rolled=120 (kamikaze=%d stub1=%d stub2=%d none=%d tie=%d) babies=%d | avg=%.2f ms max=%.2f ms%n",
                    fKami, fS1, fS2, fNone, fTie, babies.size(), stats.avgMspt(), stats.maxMspt());

            CamelTestHelper.assertTrueWithCleanup(helper,
                    (fKami + fS1 + fS2 + fNone + fTie) == 120 && stats.avgMspt() <= 50.0,
                    String.format(Locale.ROOT, "Mass camel spawn stress failed: avgMspt=%.2f", stats.avgMspt()),
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }
}
