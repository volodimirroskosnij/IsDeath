package io.github.volodimirroskosnij.isdeath.gametest.zombie.mole;

import io.github.volodimirroskosnij.isdeath.command.IsDeathCommand;
import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.IsDeathPlayerData;
import io.github.volodimirroskosnij.isdeath.module.zombie.ZombieStubModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleMiningController;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleSharedBreakPool;
import io.github.volodimirroskosnij.isdeath.random.NoneChanceService;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BehaviorSpec;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import io.github.volodimirroskosnij.playersim.api.NetworkProfile;
import io.github.volodimirroskosnij.playersim.api.PlayerSimApi;
import io.github.volodimirroskosnij.playersim.api.SpawnLayoutType;
import io.github.volodimirroskosnij.playersim.core.behavior.PatrolRoute;
import io.github.volodimirroskosnij.playersim.core.config.ModConfig;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Heavy load & MSPT/RAM telemetry stress suite (executed via {@code ./scripts/stress.sh}).
 * Kept empty during standard {@code ./scripts/build.sh} runs unless {@code -Disdeath.stress=true} is active.
 */
public final class MoleStressGameTest {

    public MoleStressGameTest() {
    }

    @GameTestGenerator
    public Collection<TestFunction> generateStressTests() {
        if (!Boolean.getBoolean("isdeath.stress")) {
            return List.of();
        }
        return List.of(
                new TestFunction(
                        "mole_stress_chunks",
                        "molestressgametest.chunks_and_max_view_distance",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        600,
                        0L,
                        true,
                        this::runMaxViewDistanceBotsAndMultiClusterHordeStress
                ),
                new TestFunction(
                        "mole_stress_horde",
                        "molestressgametest.multi_coord_horde_and_512_ring",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        500,
                        0L,
                        true,
                        this::runMultiCoordinateHordeAndCarvedRingStress
                ),
                new TestFunction(
                        "mole_stress_spawn",
                        "molestressgametest.mass_spawn_randomizer_boats_armor",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        360,
                        0L,
                        true,
                        this::runMassSpawnRandomizerNoneBoatsAndArmorStress
                )
        );
    }

    private void runMaxViewDistanceBotsAndMultiClusterHordeStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        int prevViewDist = server.getPlayerList().getViewDistance();
        int prevSimDist = server.getPlayerList().getSimulationDistance();
        ModConfig prevSimConfig = PlayerSimApi.getConfig().copy();

        server.setDifficulty(Difficulty.NORMAL, true);
        PlayerSimApi.getConfig().setBotViewDistance(ModConfig.MAX_VIEW_DISTANCE);
        PlayerSimApi.getConfig().setLightweightIdleTick(false);
        server.getPlayerList().setViewDistance(32);
        server.getPlayerList().setSimulationDistance(32);

        List<BlockPos> placed = new ArrayList<>();
        List<Entity> spawned = new ArrayList<>();
        List<BotHandle> bots = new ArrayList<>();
        List<Zombie> moles = new ArrayList<>();

        BlockPos[] clusters = new BlockPos[] {
                new BlockPos(-2000, 64, -2000),
                new BlockPos(2000, 120, -2000),
                new BlockPos(-2000, -40, 2000),
                new BlockPos(2000, 64, 2000)
        };

        long heapBefore = usedHeapBytes();
        for (int c = 0; c < clusters.length; c++) {
            BlockPos center = clusters[c];
            BlockState wallMat = c == 2 ? Blocks.DEEPSLATE.defaultBlockState() : Blocks.STONE.defaultBlockState();
            buildStressClusterArena(level, placed, center, wallMat, c == 2, c == 3);

            Vec3 batchOrigin = new Vec3(center.getX() + 0.5, center.getY(), center.getZ() + 0.5);
            NetworkProfile netProfile = (c % 2 == 0)
                    ? NetworkProfile.ideal()
                    : NetworkProfile.unstable(120, 40, 0.15);
            List<BotHandle> clusterBots = PlayerSimApi.spawnBatch(
                    level, "StressC" + c + "Bot", 4, SpawnLayoutType.CIRCLE, 4.0, batchOrigin, 0.0f,
                    GameType.SURVIVAL, netProfile);
            for (int b = 0; b < clusterBots.size(); b++) {
                BotHandle bot = clusterBots.get(b);
                MoleTestHelper.protectBot(bot);
                if (b == 0) {
                    bot.setBehavior(BehaviorSpec.wander(6.0));
                } else if (b == 1) {
                    bot.setBehavior(BehaviorSpec.patrol(List.of(
                            new PatrolRoute.Waypoint(center.getX() - 4.0, center.getY(), center.getZ() - 4.0),
                            new PatrolRoute.Waypoint(center.getX() + 4.0, center.getY(), center.getZ() + 4.0)
                    ), PatrolRoute.TraversalMode.PING_PONG));
                } else if (b == 2) {
                    bot.setBehavior(BehaviorSpec.minePlace(true, 20));
                }
                bots.add(bot);
            }

            // 4 close Moles (<32m: full mining feedback, shared break, combat)
            for (int m = 0; m < 4; m++) {
                int ox = (m % 2 == 0) ? -7 : 7;
                int oz = (m < 2) ? -7 : 7;
                Zombie mole = MoleTestHelper.spawnMole(
                        level, center.getX() + ox + 0.5, center.getY(), center.getZ() + oz + 0.5);
                spawned.add(mole);
                moles.add(mole);
            }

            // 5 mid-far Moles (48-85m: bypass jumpless A*, silent >32m tunneling)
            for (int m = 0; m < 5; m++) {
                BlockPos remoteBase = center.offset(48 + m * 8, 0, (m % 2 == 0 ? 1 : -1) * 16);
                MoleTestHelper.buildSealedTunnelSegment(
                        level, placed, remoteBase, -1, 5, -1, 3, -1, 1, wallMat);
                MoleTestHelper.setTrackedBlock(level, placed, remoteBase.offset(2, 0, 0), wallMat);
                MoleTestHelper.setTrackedBlock(level, placed, remoteBase.offset(2, 1, 0), wallMat);
                Zombie mole = MoleTestHelper.spawnMole(
                        level, remoteBase.getX() + 0.5, remoteBase.getY(), remoteBase.getZ() + 0.5);
                spawned.add(mole);
                moles.add(mole);
            }

            // 5 distant idle/ore Moles (105-125m: >96m aggro range, 16x16x16 ore scanning + wander)
            for (int m = 0; m < 5; m++) {
                BlockPos oreBase = center.offset(-105 - m * 4, 0, (m - 2) * 10);
                MoleTestHelper.buildSealedTunnelSegment(
                        level, placed, oreBase, -1, 5, -1, 3, -1, 1, Blocks.STONE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(
                        level, placed, oreBase.offset(3, 1, 0), Blocks.COAL_ORE.defaultBlockState());
                MoleTestHelper.setTrackedBlock(
                        level, placed, oreBase.offset(4, 1, 0), Blocks.IRON_ORE.defaultBlockState());
                Zombie mole = MoleTestHelper.spawnMole(
                        level, oreBase.getX() + 0.5, oreBase.getY(), oreBase.getZ() + 0.5);
                spawned.add(mole);
                moles.add(mole);
            }
        }

        Runnable doCleanup = () -> {
            server.getPlayerList().setViewDistance(prevViewDist);
            server.getPlayerList().setSimulationDistance(prevSimDist);
            PlayerSimApi.getConfig().setBotViewDistance(prevSimConfig.getBotViewDistance());
            PlayerSimApi.getConfig().setLightweightIdleTick(prevSimConfig.isLightweightIdleTick());
            for (Entity e : spawned) {
                if (!e.isRemoved()) {
                    e.discard();
                }
            }
            for (int i = placed.size() - 1; i >= 0; i--) {
                level.setBlockAndUpdate(placed.get(i), Blocks.AIR.defaultBlockState());
            }
            PlayerSimApi.despawnAll(server);
            server.setDifficulty(prevDiff, true);
        };

        final int warmupTicks = 30;
        final int measureTicks = 150;
        final long[] warmupNanos = new long[warmupTicks];
        final long[] steadyNanos = new long[measureTicks];
        final int[] tick = new int[1];

        helper.onEachTick(() -> {
            int idx = tick[0]++;
            long lastServerTickNs = latestServerTickNanos(server);
            if (idx < warmupTicks) {
                warmupNanos[idx] = lastServerTickNs;
                return;
            }
            int steadyIdx = idx - warmupTicks;
            if (steadyIdx < measureTicks) {
                steadyNanos[steadyIdx] = lastServerTickNs;
                return;
            }

            IsDeathTestHelper.StressTickMetrics warmup = MoleTestHelper.computeTickMetrics(warmupNanos, warmupTicks);
            IsDeathTestHelper.StressTickMetrics steady = MoleTestHelper.computeTickMetrics(steadyNanos, measureTicks);
            int loadedChunks = level.getChunkSource().getLoadedChunksCount();
            long aliveBots = bots.stream().filter(BotHandle::isAlive).count();
            long aliveMoles = moles.stream().filter(Zombie::isAlive).count();
            int totalBroken = moles.stream()
                    .mapToInt(m -> ((IsDeathMobData) m).isdeath$getModuleState()
                            .getInt(MoleMiningController.NBT_BLOCKS_BROKEN))
                    .sum();
            long heapAfterRun = usedHeapBytes();

            System.out.printf(
                    Locale.ROOT,
                    "[STRESS-CHUNKS] bots=%d/%d moles=%d/%d viewDist=%d simDist=%d loadedChunks=%d blocksBroken=%d"
                            + " | warmupAvg=%.2f ms max=%.2f ms | steadyAvg=%.2f ms p95=%.2f ms max=%.2f ms"
                            + " | heapDelta=%.2f MB%n",
                    aliveBots, bots.size(), aliveMoles, moles.size(),
                    server.getPlayerList().getViewDistance(),
                    server.getPlayerList().getSimulationDistance(),
                    loadedChunks, totalBroken,
                    warmup.avgMspt(), warmup.maxMspt(),
                    steady.avgMspt(), steady.p95Mspt(), steady.maxMspt(),
                    (heapAfterRun - heapBefore) / (1024.0 * 1024.0)
            );

            MoleTestHelper.assertTrueWithCleanup(helper,
                    server.getPlayerList().getViewDistance() == 32
                            && server.getPlayerList().getSimulationDistance() == 32,
                    "Expected max viewDistance=32 and simulationDistance=32", doCleanup);
            MoleTestHelper.assertTrueWithCleanup(helper, loadedChunks >= 4000,
                    "Expected >= 4000 loaded chunks across 4 vd=32 clusters, got " + loadedChunks, doCleanup);
            MoleTestHelper.assertTrueWithCleanup(helper, aliveBots == bots.size(),
                    "Expected all 16 bots alive, got " + aliveBots, doCleanup);
            MoleTestHelper.assertTrueWithCleanup(helper, totalBroken > 0,
                    "Expected Mole horde to break blocks across clusters", doCleanup);
            MoleTestHelper.assertTrueWithCleanup(helper, steady.avgMspt() <= 50.0,
                    String.format(Locale.ROOT,
                            "Steady-state avg MSPT exceeded 50.0 ms (20 TPS budget): %.2f ms",
                            steady.avgMspt()),
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    private void runMultiCoordinateHordeAndCarvedRingStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        List<BlockPos> placed = new ArrayList<>();
        List<Zombie> moles = new ArrayList<>();
        List<BlockPos> ringSteps = new ArrayList<>(650);

        // 1. Verify CARVED_STEPS ring buffer bounds (> 512 entries -> oldest 138 evicted)
        BlockPos ringAnchor = new BlockPos(-600, 40, -600);
        for (int i = 0; i < 650; i++) {
            BlockPos step = ringAnchor.offset(i, 0, i % 13);
            ringSteps.add(step);
            MoleSharedBreakPool.markCarvedUpStep(level, step);
        }
        for (int i = 0; i < 138; i++) {
            helper.assertFalse(MoleSharedBreakPool.isCarvedUpStep(level, ringSteps.get(i)),
                    "Oldest carved step #" + i + " should be evicted past 512 capacity");
        }
        for (int i = 138; i < 650; i++) {
            helper.assertTrue(MoleSharedBreakPool.isCarvedUpStep(level, ringSteps.get(i)),
                    "Recent carved step #" + i + " must remain in ring buffer");
        }

        // 2. Three height/coordinate zones: bedrock deep (-58), chunk-border (64), sky cliff (+220)
        BlockPos deepOrigin = new BlockPos(-500, -58, 500);
        BlockPos borderOrigin = new BlockPos(15, 64, 15); // straddles local chunk x=15->16, z=15->16
        BlockPos skyOrigin = new BlockPos(1200, 220, -1200);
        BlockPos[] origins = new BlockPos[] {deepOrigin, borderOrigin, skyOrigin};

        List<BotHandle> bots = new ArrayList<>();
        for (int z = 0; z < origins.length; z++) {
            BlockPos o = origins[z];
            MoleTestHelper.buildSealedArena(level, placed, o, -10, 10, -1, 5, -10, 10,
                    z == 0 ? Blocks.DEEPSLATE.defaultBlockState() : Blocks.STONE.defaultBlockState());
            for (int dx = -6; dx <= 6; dx += 3) {
                for (int dz = -6; dz <= 6; dz += 3) {
                    MoleTestHelper.setTrackedBlock(level, placed, o.offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
                    MoleTestHelper.setTrackedBlock(level, placed, o.offset(dx, 1, dz), Blocks.STONE.defaultBlockState());
                }
            }
            if (z == 1) {
                // Place water/lava trench right across chunk border x=16
                for (int dz = -4; dz <= 4; dz++) {
                    MoleTestHelper.setTrackedBlock(level, placed, o.offset(1, 0, dz), Blocks.WATER.defaultBlockState());
                }
            }
            if (z == 2) {
                // Isolated 1x1 pillar at sky origin
                for (int dy = 0; dy <= 3; dy++) {
                    MoleTestHelper.setTrackedBlock(level, placed, o.offset(6, dy, 0), Blocks.COBBLESTONE.defaultBlockState());
                }
            }

            List<BotHandle> zBots = PlayerSimApi.spawnBatch(
                    level, "HordeBotZ" + z, z == 1 ? 4 : 2, SpawnLayoutType.LINE, 3.0,
                    new Vec3(o.getX() + 6.5, o.getY() + (z == 2 ? 4.0 : 0.0), o.getZ() + 0.5),
                    90.0f, GameType.SURVIVAL, NetworkProfile.unstable(180, 60, 0.25));
            for (BotHandle bot : zBots) {
                MoleTestHelper.protectBot(bot);
                if (z != 2) {
                    bot.setBehavior(BehaviorSpec.wander(4.0));
                }
                bots.add(bot);
            }

            for (int m = 0; m < 20; m++) {
                double mx = o.getX() - 7.5 + (m % 5) * 1.2;
                double mz = o.getZ() - 7.5 + (m / 5) * 3.5;
                moles.add(MoleTestHelper.spawnMole(level, mx, o.getY(), mz));
            }
        }

        Runnable doCleanup = () -> {
            for (BlockPos step : ringSteps) {
                MoleSharedBreakPool.removeCarvedUpStep(level, step);
            }
            MoleTestHelper.cleanup(level, placed, prevDiff, moles, List.of(), server);
        };

        final int warmupTicks = 20;
        final int measureTicks = 120;
        final long[] nanos = new long[measureTicks];
        final int[] tick = new int[1];

        helper.onEachTick(() -> {
            int idx = tick[0]++;
            if (idx < warmupTicks) {
                return;
            }
            int sIdx = idx - warmupTicks;
            if (sIdx < measureTicks) {
                nanos[sIdx] = latestServerTickNanos(server);
                return;
            }

            IsDeathTestHelper.StressTickMetrics stats = MoleTestHelper.computeTickMetrics(nanos, measureTicks);
            long aliveBots = bots.stream().filter(BotHandle::isAlive).count();
            int totalBroken = moles.stream()
                    .mapToInt(m -> ((IsDeathMobData) m).isdeath$getModuleState()
                            .getInt(MoleMiningController.NBT_BLOCKS_BROKEN))
                    .sum();

            System.out.printf(
                    Locale.ROOT,
                    "[STRESS-HORDE] moles=%d bots=%d/%d blocksBroken=%d | avg=%.2f ms p95=%.2f ms max=%.2f ms%n",
                    moles.size(), aliveBots, bots.size(), totalBroken,
                    stats.avgMspt(), stats.p95Mspt(), stats.maxMspt()
            );

            MoleTestHelper.assertTrueWithCleanup(helper, aliveBots == bots.size(),
                    "Expected all 8 bots alive in horde stress", doCleanup);
            MoleTestHelper.assertTrueWithCleanup(helper, totalBroken > 0,
                    "Expected 60-mole horde to mine blocks across height zones", doCleanup);
            MoleTestHelper.assertTrueWithCleanup(helper, stats.avgMspt() <= 50.0,
                    String.format(Locale.ROOT, "60-Mole horde avg MSPT exceeded 50.0 ms: %.2f ms", stats.avgMspt()),
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    private void runMassSpawnRandomizerNoneBoatsAndArmorStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 30, 4));
        List<BlockPos> placed = new ArrayList<>();
        List<Entity> spawned = new ArrayList<>();
        MoleTestHelper.buildSealedArena(
                level, placed, base, -10, 10, -1, 4, -10, 10, Blocks.STONE.defaultBlockState());

        // 12 players with distinct none% + even-timestamp join increments & death reset check
        List<BotHandle> bots = PlayerSimApi.spawnBatch(
                level, "SpawnStressBot", 12, SpawnLayoutType.CIRCLE, 5.0,
                new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 0.5),
                0.0f, GameType.SURVIVAL, NetworkProfile.ideal());
        long evenMillis = LocalDateTime.of(2026, 12, 4, 10, 20, 30, 40_000_000)
                .toInstant(ZoneOffset.UTC)
                .toEpochMilli();
        for (int i = 0; i < bots.size(); i++) {
            BotHandle bot = bots.get(i);
            MoleTestHelper.protectBot(bot);
            ServerPlayer sp = bot.asServerPlayer();
            IsDeathPlayerData pd = (IsDeathPlayerData) sp;
            pd.isdeath$setNonePercent(1 + (i % NoneChanceService.MAX_PERCENT));
            NoneChanceService.onPlayerJoin(sp, evenMillis, ZoneOffset.UTC);
        }

        // Boats, dropped armor/shields & dispensers
        for (int i = 0; i < 12; i++) {
            double bx = base.getX() - 4.0 + (i % 6) * 1.5;
            double bz = base.getZ() - 3.0 + (i / 6) * 5.0;
            Boat boat = new Boat(level, bx, base.getY(), bz);
            level.addFreshEntity(boat);
            spawned.add(boat);
            ChestBoat cboat = new ChestBoat(level, bx, base.getY(), bz + 1.5);
            level.addFreshEntity(cboat);
            spawned.add(cboat);
        }
        ItemStack[] armorFlood = {
                new ItemStack(Items.NETHERITE_HELMET),
                new ItemStack(Items.DIAMOND_CHESTPLATE),
                new ItemStack(Items.IRON_LEGGINGS),
                new ItemStack(Items.SHIELD)
        };
        for (int i = 0; i < 40; i++) {
            ItemEntity drop = new ItemEntity(
                    level, base.getX() - 3.0 + (i % 7), base.getY() + 0.5, base.getZ() - 3.0 + (i / 7),
                    armorFlood[i % armorFlood.length].copy());
            drop.setNoPickUpDelay();
            level.addFreshEntity(drop);
            spawned.add(drop);
        }
        for (int d = 0; d < 4; d++) {
            BlockPos dispPos = base.offset(-2 + d * 2, 1, -2);
            MoleTestHelper.setTrackedBlock(level, placed, dispPos,
                    Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.SOUTH));
            if (level.getBlockEntity(dispPos) instanceof DispenserBlockEntity dbe) {
                dbe.setItem(0, armorFlood[d].copy());
            }
            MoleTestHelper.setTrackedBlock(level, placed, dispPos.above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        }

        // Spawn 120 adult Zombies (explicit load roll), 20 Baby Zombies, 20 Husks, 20 explicit command random rolls
        List<Zombie> adultRolled = new ArrayList<>();
        List<Zombie> babies = new ArrayList<>();
        List<Husk> husks = new ArrayList<>();
        Path tempPngDir;
        try {
            tempPngDir = Files.createTempDirectory("isdeath_stress_png_");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        IsDeathCommand.setPngOutputDirForTests(tempPngDir);

        int moleCount = 0;
        int stub1Count = 0;
        int stub2Count = 0;
        int noneCount = 0;
        int luckyTieCount = 0;

        for (int i = 0; i < 120; i++) {
            Zombie z = EntityType.ZOMBIE.create(level);
            helper.assertTrue(z != null, "Failed to create Zombie");
            z.moveTo(base.getX() - 4.0 + (i % 9), base.getY(), base.getZ() - 4.0 + ((i / 9) % 9), 0.0f, 0.0f);
            z.setBaby(false);
            MobModuleSpawnService.SpawnRollResult res =
                    MobModuleSpawnService.onEntityLoad(z, level, evenMillis + i * 7919L);
            if (res == MobModuleSpawnService.SpawnRollResult.LUCKY_TIE_DISCARDED) {
                luckyTieCount++;
            } else {
                level.addFreshEntity(z);
                spawned.add(z);
                adultRolled.add(z);
                String modId = ((IsDeathMobData) z).isdeath$getModuleId();
                if (modId == null) {
                    noneCount++;
                } else {
                    switch (modId) {
                        case MoleModule.ID -> moleCount++;
                        case ZombieStubModule.STUB_1_ID -> stub1Count++;
                        case ZombieStubModule.STUB_2_ID -> stub2Count++;
                        default -> helper.assertTrue(false, "Unexpected module id: " + modId);
                    }
                }
            }
        }
        for (int i = 0; i < 20; i++) {
            Zombie baby = EntityType.ZOMBIE.create(level);
            helper.assertTrue(baby != null, "Failed to create Baby Zombie");
            baby.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            baby.setBaby(true);
            level.addFreshEntity(baby);
            MobModuleSpawnService.onEntityLoad(baby, level, evenMillis + i);
            spawned.add(baby);
            babies.add(baby);

            Husk husk = EntityType.HUSK.create(level);
            helper.assertTrue(husk != null, "Failed to create Husk");
            husk.moveTo(base.getX() + 1.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            level.addFreshEntity(husk);
            MobModuleSpawnService.onEntityLoad(husk, level, evenMillis + i);
            spawned.add(husk);
            husks.add(husk);
        }
        ServerPlayer cmdRunner = bots.get(0).asServerPlayer();
        for (int i = 0; i < 20; i++) {
            server.getCommands().performPrefixedCommand(
                    cmdRunner.createCommandSourceStack(),
                    "isdeath spawn minecraft:zombie random");
        }

        // Capture any command-spawned zombies for cleanup
        spawned.addAll(level.getEntitiesOfClass(Zombie.class, new AABB(base).inflate(16.0)));

        Runnable doCleanup = () -> {
            IsDeathCommand.setPngOutputDirForTests(null);
            MoleTestHelper.deleteTreeQuietly(tempPngDir);
            level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(16.0)).forEach(Entity::discard);
            for (Entity e : spawned) {
                if (!e.isRemoved()) {
                    e.discard();
                }
            }
            for (int i = placed.size() - 1; i >= 0; i--) {
                level.setBlockAndUpdate(placed.get(i), Blocks.AIR.defaultBlockState());
            }
            PlayerSimApi.despawnAll(server);
            server.setDifficulty(prevDiff, true);
        };

        final int totalStatsSnapshot = moleCount + stub1Count + stub2Count + noneCount + luckyTieCount;
        final int fMole = moleCount;
        final int fStub1 = stub1Count;
        final int fStub2 = stub2Count;
        final int fNone = noneCount;
        final int fTie = luckyTieCount;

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
                nanos[sampleIdx] = latestServerTickNanos(server);
                return;
            }

            IsDeathTestHelper.StressTickMetrics stats = MoleTestHelper.computeTickMetrics(nanos, sampleTicks);
            for (Zombie baby : babies) {
                MoleTestHelper.assertTrueWithCleanup(helper,
                        ((IsDeathMobData) baby).isdeath$getModuleId() == null,
                        "Baby zombie must never receive a module", doCleanup);
            }
            for (Husk husk : husks) {
                MoleTestHelper.assertTrueWithCleanup(helper,
                        ((IsDeathMobData) husk).isdeath$getModuleId() == null,
                        "Husk must never receive a module", doCleanup);
            }
            for (Zombie z : adultRolled) {
                if (MoleModule.ID.equals(((IsDeathMobData) z).isdeath$getModuleId())) {
                    for (EquipmentSlot slot : new EquipmentSlot[] {
                            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                            EquipmentSlot.FEET, EquipmentSlot.OFFHAND}) {
                        MoleTestHelper.assertTrueWithCleanup(helper, z.getItemBySlot(slot).isEmpty(),
                                "Mole equipped forbidden slot " + slot + " under armor flood", doCleanup);
                    }
                    MoleTestHelper.assertTrueWithCleanup(helper, z.getVehicle() == null,
                            "Mole remained in boat during boat flood", doCleanup);
                }
            }
            List<Boat> remainingBoats = level.getEntitiesOfClass(Boat.class, new AABB(base).inflate(16.0));
            List<ItemEntity> boatDrops = level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(16.0),
                    e -> e.getItem().is(Items.OAK_BOAT) || e.getItem().is(Items.OAK_CHEST_BOAT));

            System.out.printf(
                    Locale.ROOT,
                    "[STRESS-SPAWN] rolled=%d (mole=%d stub1=%d stub2=%d none=%d tie=%d) remainingBoats=%d"
                            + " boatDrops=%d | avg=%.2f ms max=%.2f ms%n",
                    totalStatsSnapshot, fMole, fStub1, fStub2, fNone, fTie,
                    remainingBoats.size(), boatDrops.size(),
                    stats.avgMspt(), stats.maxMspt()
            );

            MoleTestHelper.assertTrueWithCleanup(helper, totalStatsSnapshot == 120,
                    "Expected all 120 roll outcomes accounted for", doCleanup);
            MoleTestHelper.assertTrueWithCleanup(helper, boatDrops.isEmpty(),
                    "Boats broken by Moles must leave 0 drops, got " + boatDrops.size(), doCleanup);
            MoleTestHelper.assertTrueWithCleanup(helper, stats.avgMspt() <= 50.0,
                    String.format(Locale.ROOT, "Mass spawn avg MSPT exceeded 50.0 ms: %.2f ms", stats.avgMspt()),
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    private static void buildStressClusterArena(
            ServerLevel level,
            List<BlockPos> placed,
            BlockPos center,
            BlockState wallMat,
            boolean roofed,
            boolean withFluidsAndOres
    ) {
        BlockState floor = Blocks.STONE.defaultBlockState();
        for (int dx = -10; dx <= 10; dx++) {
            for (int dz = -10; dz <= 10; dz++) {
                MoleTestHelper.setTrackedBlock(level, placed, center.offset(dx, -1, dz), floor);
                if (roofed) {
                    MoleTestHelper.setTrackedBlock(level, placed, center.offset(dx, 4, dz), floor);
                }
                boolean edge = dx == -10 || dx == 10 || dz == -10 || dz == 10;
                if (edge) {
                    for (int dy = 0; dy <= 3; dy++) {
                        MoleTestHelper.setTrackedBlock(level, placed, center.offset(dx, dy, dz), wallMat);
                    }
                }
            }
        }
        // Internal obstacles for Moles to carve around/through
        for (int dy = 0; dy <= 2; dy++) {
            for (int d = -3; d <= 3; d++) {
                MoleTestHelper.setTrackedBlock(level, placed, center.offset(d, dy, 0), wallMat);
            }
        }
        if (withFluidsAndOres) {
            MoleTestHelper.setTrackedBlock(level, placed, center.offset(2, 0, 3), Blocks.WATER.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, center.offset(-2, 0, -3), Blocks.LAVA.defaultBlockState());
            MoleTestHelper.setTrackedBlock(level, placed, center.offset(0, 1, 5), Blocks.IRON_ORE.defaultBlockState());
        }
    }

    private static long latestServerTickNanos(MinecraftServer server) {
        int prevTickIdx = Math.floorMod(server.getTickCount() - 1, server.tickTimes.length);
        return Math.max(0L, server.tickTimes[prevTickIdx]);
    }

    private static long usedHeapBytes() {
        Runtime rt = Runtime.getRuntime();
        return rt.totalMemory() - rt.freeMemory();
    }
}
