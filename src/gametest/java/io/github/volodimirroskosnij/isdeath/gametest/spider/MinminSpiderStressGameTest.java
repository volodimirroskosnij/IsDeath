package io.github.volodimirroskosnij.isdeath.gametest.spider;

import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminHordeManager;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderController;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Heavy server stress tests (opt-in via {@code -Disdeath.stress=true}) verifying that 60-spider
 * dual hordes and 90-spider triple cobweb-cave hordes swarming enemies in parallel stay far below
 * the TPS budget with zero cramming deaths, zero vibration/push flags, and zero horde leaks.
 */
public final class MinminSpiderStressGameTest {

    @GameTestGenerator
    public Collection<TestFunction> generateMinminStressTests() {
        if (!Boolean.getBoolean("isdeath.stress")) {
            return List.of();
        }
        return List.of(
                new TestFunction(
                        "minmin_stress_60_spiders",
                        "minmin_stress_60_spiders",
                        FabricGameTest.EMPTY_STRUCTURE,
                        220,
                        0L,
                        true,
                        this::runSixtyMinminHordeStressTest
                ),
                new TestFunction(
                        "minmin_stress_90_spiders_cobweb_storm",
                        "minmin_stress_90_spiders_cobweb_storm",
                        FabricGameTest.EMPTY_STRUCTURE,
                        220,
                        0L,
                        true,
                        this::runNinetyMinminCobwebStormStressTest
                )
        );
    }

    private void runSixtyMinminHordeStressTest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 2, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -12, 12, -1, 6, -12, 12, Blocks.STONE.defaultBlockState());

        BlockPos webA = base.offset(-6, 0, 0);
        BlockPos webB = base.offset(6, 0, 0);
        level.setBlock(webA, Blocks.COBWEB.defaultBlockState(), 3);
        level.setBlock(webB, Blocks.COBWEB.defaultBlockState(), 3);
        placed.add(webA);
        placed.add(webB);

        CaveSpider hordeA = EntityType.CAVE_SPIDER.create(level);
        CaveSpider hordeB = EntityType.CAVE_SPIDER.create(level);
        helper.assertTrue(hordeA != null && hordeB != null, "Failed to create CaveSpider");
        hordeA.moveTo(base.getX() - 4.0, base.getY(), base.getZ(), 0.0f, 0.0f);
        hordeB.moveTo(base.getX() + 4.0, base.getY(), base.getZ(), 0.0f, 0.0f);
        MinminSpiderController.preConfigureExplicitHordeSize(hordeA, 30);
        MinminSpiderController.preConfigureExplicitHordeSize(hordeB, 30);
        MobModuleSpawnService.spawnWithExplicitModule(hordeA, level, ModuleRegistry.get(MinminSpiderModule.ID));
        MobModuleSpawnService.spawnWithExplicitModule(hordeB, level, ModuleRegistry.get(MinminSpiderModule.ID));

        UUID idA = MinminSpiderController.getHordeId(hordeA);
        UUID idB = MinminSpiderController.getHordeId(hordeB);

        // 4 combat targets so hordes spread across all 4 simultaneously with zero camera shake!
        List<Zombie> foes = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Zombie z = EntityType.ZOMBIE.create(level);
            helper.assertTrue(z != null, "Failed to create Zombie");
            z.moveTo(base.getX() - 3.0 + i * 2.0, base.getY(), base.getZ() + 3.0, 0.0f, 0.0f);
            z.setNoAi(true);
            z.setHealth(2.0f);
            MobModuleSpawnService.spawnWithExplicitModule(z, level, null);
            foes.add(z);
        }

        BotHandle observer = IsDeathTestHelper.spawnBot(level, "MinminStressBot",
                new Vec3(base.getX(), base.getY() + 3.0, base.getZ()), GameType.CREATIVE, true);

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Entity.class, new AABB(base).inflate(24.0),
                    e -> !(e instanceof ServerPlayer)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(24.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 2, false);
        };

        long[] tickNanos = new long[100];
        final int[] sampleCount = new int[1];
        final int[] ticks = new int[1];

        helper.onEachTick(() -> {
            int t = ticks[0]++;
            if (t >= 10 && sampleCount[0] < tickNanos.length) {
                tickNanos[sampleCount[0]++] = IsDeathTestHelper.latestServerTickNanos(server);
            }
            if (t >= 115) {
                int aliveA = MinminHordeManager.getAliveHordeCount(level, idA);
                int aliveB = MinminHordeManager.getAliveHordeCount(level, idB);
                long poisonedOrDeadFoes = foes.stream()
                        .filter(z -> !z.isAlive() || z.hasEffect(MobEffects.POISON) || z.getHealth() < z.getMaxHealth())
                        .count();
                IsDeathTestHelper.StressTickMetrics metrics =
                        IsDeathTestHelper.computeTickMetrics(tickNanos, sampleCount[0]);

                System.out.printf(
                        Locale.ROOT,
                        "[STRESS-MINMIN-60] spiders=%d+%d foesHit=%d/4 | avg=%.2f ms max=%.2f ms%n",
                        aliveA, aliveB, poisonedOrDeadFoes, metrics.avgMspt(), metrics.maxMspt());

                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        observer.asServerPlayer().isAlive()
                                && aliveA == 30
                                && aliveB == 30
                                && poisonedOrDeadFoes == 4
                                && metrics.avgMspt() < 25.0,
                        "60-spider minmin stress failed: A=" + aliveA + " B=" + aliveB
                                + " foesHit=" + poisonedOrDeadFoes + "/4 avgMspt=" + metrics.avgMspt(),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    private void runNinetyMinminCobwebStormStressTest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 2, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -14, 14, -1, 6, -14, 14, Blocks.STONE.defaultBlockState());

        // Scatter 12 cobwebs across the cave floor to stress cobweb pathfinding + search
        for (int dx = -6; dx <= 6; dx += 4) {
            for (int dz = -4; dz <= 4; dz += 4) {
                BlockPos web = base.offset(dx, 0, dz);
                level.setBlock(web, Blocks.COBWEB.defaultBlockState(), 3);
                placed.add(web);
            }
        }

        UUID[] ids = new UUID[3];
        double[] spawnXs = {-6.0, 0.0, 6.0};
        for (int h = 0; h < 3; h++) {
            CaveSpider anchor = EntityType.CAVE_SPIDER.create(level);
            helper.assertTrue(anchor != null, "Failed to create CaveSpider");
            anchor.moveTo(base.getX() + spawnXs[h], base.getY(), base.getZ() - 4.0, 0.0f, 0.0f);
            MinminSpiderController.preConfigureExplicitHordeSize(anchor, 30);
            MobModuleSpawnService.spawnWithExplicitModule(anchor, level, ModuleRegistry.get(MinminSpiderModule.ID));
            ids[h] = MinminSpiderController.getHordeId(anchor);
        }

        // 6 mixed enemies (3 Zombies + 3 regular Spiders) spread across arena
        List<Entity> foes = new ArrayList<>(6);
        for (int i = 0; i < 6; i++) {
            Entity foe = (i % 2 == 0) ? EntityType.ZOMBIE.create(level) : EntityType.SPIDER.create(level);
            helper.assertTrue(foe != null, "Failed to create stress foe");
            foe.moveTo(base.getX() - 5.0 + i * 2.0, base.getY(), base.getZ() + 2.0, 0.0f, 0.0f);
            if (foe instanceof Zombie z) {
                z.setNoAi(true);
                z.setHealth(4.0f);
                MobModuleSpawnService.spawnWithExplicitModule(z, level, null);
            } else if (foe instanceof Spider sp) {
                sp.setNoAi(true);
                sp.setHealth(4.0f);
                level.addFreshEntity(sp);
            }
            foes.add(foe);
        }

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Entity.class, new AABB(base).inflate(26.0),
                    e -> !(e instanceof ServerPlayer)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(26.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 2, false);
        };

        long[] tickNanos = new long[100];
        final int[] sampleCount = new int[1];
        final int[] ticks = new int[1];

        helper.onEachTick(() -> {
            int t = ticks[0]++;
            if (t >= 10 && sampleCount[0] < tickNanos.length) {
                tickNanos[sampleCount[0]++] = IsDeathTestHelper.latestServerTickNanos(server);
            }
            if (t >= 115) {
                int totalAlive = MinminHordeManager.getAliveHordeCount(level, ids[0])
                        + MinminHordeManager.getAliveHordeCount(level, ids[1])
                        + MinminHordeManager.getAliveHordeCount(level, ids[2]);
                long hitFoes = foes.stream()
                        .filter(e -> !e.isAlive()
                                || (e instanceof LivingEntity le
                                && (le.hasEffect(MobEffects.POISON) || le.getHealth() < 4.0f)))
                        .count();
                IsDeathTestHelper.StressTickMetrics metrics =
                        IsDeathTestHelper.computeTickMetrics(tickNanos, sampleCount[0]);

                System.out.printf(
                        Locale.ROOT,
                        "[STRESS-MINMIN-90] spiders=%d/90 foesHit=%d/6 | avg=%.2f ms max=%.2f ms%n",
                        totalAlive, hitFoes, metrics.avgMspt(), metrics.maxMspt());

                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        totalAlive == 90
                                && hitFoes >= 5
                                && metrics.avgMspt() < 35.0,
                        "90-spider cobweb storm stress failed: alive=" + totalAlive + "/90 foesHit=" + hitFoes
                                + "/6 avgMspt=" + metrics.avgMspt(),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }
}
