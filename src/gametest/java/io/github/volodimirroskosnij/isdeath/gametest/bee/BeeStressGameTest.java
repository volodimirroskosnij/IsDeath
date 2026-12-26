package io.github.volodimirroskosnij.isdeath.gametest.bee;

import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinySwarmHiveManager;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;

/**
 * Heavy load &amp; MSPT stress simulations for Tiny Bee swarms and Pufik sky flocks
 * (executed via {@code ./scripts/stress.sh} when {@code -Disdeath.stress=true} is active).
 */
public final class BeeStressGameTest {

    public BeeStressGameTest() {
    }

    @GameTestGenerator
    public Collection<TestFunction> generateBeeStressTests() {
        if (!Boolean.getBoolean("isdeath.stress")) {
            return List.of();
        }
        return List.of(
                new TestFunction(
                        "bee_stress_dual_swarms",
                        "beestressgametest.dual_full_25_tiny_hives_and_contagion_mspt",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        200,
                        0L,
                        true,
                        this::runDualFull25TinyHivesStress
                ),
                new TestFunction(
                        "bee_stress_pufik_flock",
                        "beestressgametest.wild_pufik_sky_flock_and_meadow_mspt",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        200,
                        0L,
                        true,
                        this::runPufikSkyFlockStress
                )
        );
    }

    private void runDualFull25TinyHivesStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -4, 14, -1, 7, -5, 5, Blocks.STONE.defaultBlockState());

        BlockPos hiveA = base.offset(0, 1, 0);
        BlockPos hiveB = base.offset(10, 1, 0);
        level.setBlock(hiveA, Blocks.BEEHIVE.defaultBlockState(), 3);
        level.setBlock(hiveB, Blocks.BEE_NEST.defaultBlockState(), 3);
        placed.add(hiveA);
        placed.add(hiveB);

        Bee founderA = BeeTestHelper.spawnTiny(level, hiveA.getX() + 1.5, hiveA.getY() + 0.5, hiveA.getZ() + 0.5);
        Bee founderB = BeeTestHelper.spawnTiny(level, hiveB.getX() - 1.5, hiveB.getY() + 0.5, hiveB.getZ() + 0.5);
        CompoundTag stateA = ((IsDeathMobData) founderA).isdeath$getModuleState();
        CompoundTag stateB = ((IsDeathMobData) founderB).isdeath$getModuleState();

        for (int i = 0; i < 30; i++) {
            TinySwarmHiveManager.resetHiveCooldownForTests(level, hiveA);
            TinySwarmHiveManager.tryReplenishAtHive(level, founderA, hiveA, stateA);
            TinySwarmHiveManager.resetHiveCooldownForTests(level, hiveB);
            TinySwarmHiveManager.tryReplenishAtHive(level, founderB, hiveB, stateB);
        }

        Runnable doCleanup = () -> {
            List<Bee> allBees = level.getEntitiesOfClass(Bee.class, new AABB(base).inflate(40.0));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, new ArrayList<>(allBees),
                    server, new AABB(base).inflate(40.0));
        };

        final int[] ticks = new int[1];
        final long startNanos = System.nanoTime();
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 120) {
                double avgMspt = (System.nanoTime() - startNanos) / 1_000_000.0 / ticks[0];
                int countA = TinySwarmHiveManager.countLiveBeesForHive(level, hiveA);
                int countB = TinySwarmHiveManager.countLiveBeesForHive(level, hiveB);
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        countA == 25 && countB == 25 && avgMspt < 50.0,
                        "50 Tiny Bees across 2 hives must stay at exact 25/25 cap and <50mspt: a="
                                + countA + " b=" + countB + " mspt=" + avgMspt,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    private void runPufikSkyFlockStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 40, 4));
        List<BlockPos> placed = new ArrayList<>();
        List<Entity> flock = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            flock.add(BeeTestHelper.spawnPufik(
                    level,
                    base.getX() + (i % 4) * 5.0,
                    base.getY() + 10.0,
                    base.getZ() + (i / 4) * 5.0
            ));
        }

        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, flock, server, new AABB(base).inflate(60.0));

        final int[] ticks = new int[1];
        final long startNanos = System.nanoTime();
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 120) {
                double avgMspt = (System.nanoTime() - startNanos) / 1_000_000.0 / ticks[0];
                long alive = flock.stream().filter(e -> e.isAlive() && PufikBeeModule.isPufikBee(e)).count();
                long tinyCount = flock.stream().filter(TinyBeeModule::isTinyBee).count();
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        alive == 12 && tinyCount == 0 && avgMspt < 50.0,
                        "12-Pufik sky flock must remain alive and fast (<50mspt): alive=" + alive
                                + " mspt=" + avgMspt,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }
}
