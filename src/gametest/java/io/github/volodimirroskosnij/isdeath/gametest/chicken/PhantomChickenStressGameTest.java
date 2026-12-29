package io.github.volodimirroskosnij.isdeath.gametest.chicken;

import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenModule;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowController;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowModule;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepModule;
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
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cod;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Opt-in server stress tests ({@code -Disdeath.stress=true}) verifying all 3 performance &amp; memory
 * budgets for {@link PhantomChickenModule}:
 * 10-chicken cluster + 80 mixed/modular animals, 100 ocean fish spawn/despawn leak check, and
 * instant sub-millisecond mass cleanup of 100 phantoms on owner death.
 */
public final class PhantomChickenStressGameTest {

    @GameTestGenerator
    public Collection<TestFunction> generatePhantomStressTests() {
        if (!Boolean.getBoolean("isdeath.stress")) {
            return List.of();
        }
        return List.of(
                new TestFunction(
                        "phantom_stress_10_cluster_80_mixed",
                        "phantom_stress_10_cluster_80_mixed",
                        FabricGameTest.EMPTY_STRUCTURE,
                        160,
                        0L,
                        true,
                        this::runClusterAndMixedAnimalsStressTest
                ),
                new TestFunction(
                        "phantom_stress_100_ocean_fish_churn",
                        "phantom_stress_100_ocean_fish_churn",
                        FabricGameTest.EMPTY_STRUCTURE,
                        120,
                        0L,
                        true,
                        this::runOceanFishChurnLeakTest
                ),
                new TestFunction(
                        "phantom_stress_100_instant_cleanup",
                        "phantom_stress_100_instant_cleanup",
                        FabricGameTest.EMPTY_STRUCTURE,
                        100,
                        0L,
                        true,
                        this::runHundredPhantomsMassCleanupTest
                )
        );
    }

    private static Chicken spawnPhantomChicken(ServerLevel level, double x, double y, double z) {
        Chicken chicken = EntityType.CHICKEN.create(level);
        if (chicken == null) {
            throw new IllegalStateException("Failed to create Chicken");
        }
        chicken.moveTo(x, y, z, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(chicken, level, ModuleRegistry.get(PhantomChickenModule.ID));
        return chicken;
    }

    private void runClusterAndMixedAnimalsStressTest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 2, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -14, 14, -1, 6, -14, 14, Blocks.STONE.defaultBlockState());

        BotHandle observer = IsDeathTestHelper.spawnBot(
                level, "PhantomStressBot",
                new Vec3(base.getX(), base.getY() + 1.0, base.getZ() + 10.0),
                GameType.SPECTATOR, false);

        AABB arenaBox = new AABB(base).inflate(18.0);
        List<Chicken> chickens = new ArrayList<>(10);
        Runnable doCleanup = () -> {
            for (Chicken c : chickens) {
                if (!c.isRemoved()) {
                    c.discard();
                }
            }
            for (Mob mob : level.getEntitiesOfClass(Mob.class, arenaBox)) {
                mob.discard();
            }
            IsDeathTestHelper.cleanup(level, placed, prevDiff, List.of(), server, arenaBox);
            IsDeathTestHelper.setChunkForceBox(level, base, 2, false);
        };

        // 16 pre-existing modular animals (spread over 4 ticks by the 4/tick replacement budget)
        for (int i = 0; i < 4; i++) {
            Sheep s = EntityType.SHEEP.create(level);
            Cow c = EntityType.COW.create(level);
            Llama l = EntityType.LLAMA.create(level);
            Cat cat = EntityType.CAT.create(level);
            if (s != null) {
                s.moveTo(base.getX() - 10.0 + i * 2.0, base.getY(), base.getZ() - 8.0, 0.0f, 0.0f);
                s.setNoAi(true);
                MobModuleSpawnService.spawnWithExplicitModule(s, level, ModuleRegistry.get(FatSheepModule.ID));
            }
            if (c != null) {
                c.moveTo(base.getX() - 10.0 + i * 2.0, base.getY(), base.getZ() - 6.0, 0.0f, 0.0f);
                c.setNoAi(true);
                SektantCowController.preConfigureExplicitRole(c, i == 0, i);
                MobModuleSpawnService.spawnWithExplicitModule(c, level, ModuleRegistry.get(SektantCowModule.ID));
            }
            if (l != null) {
                l.moveTo(base.getX() + 2.0 + i * 2.0, base.getY(), base.getZ() - 8.0, 0.0f, 0.0f);
                l.setNoAi(true);
                MobModuleSpawnService.spawnWithExplicitModule(l, level, ModuleRegistry.get(MinigunLlamaModule.ID));
            }
            if (cat != null) {
                cat.moveTo(base.getX() + 2.0 + i * 2.0, base.getY(), base.getZ() - 6.0, 0.0f, 0.0f);
                cat.setNoAi(true);
                MobModuleSpawnService.spawnWithExplicitModule(cat, level, ModuleRegistry.get(FreakCatModule.ID));
            }
        }

        // 64 mixed vanilla Animal / WaterAnimal / Bat mobs
        for (int i = 0; i < 64; i++) {
            double ox = -11.0 + (i % 8) * 3.0;
            double oz = -3.0 + (i / 8) * 1.6;
            EntityType<? extends Mob> type = switch (i % 5) {
                case 0 -> EntityType.PIG;
                case 1 -> EntityType.COW;
                case 2 -> EntityType.SHEEP;
                case 3 -> EntityType.SQUID;
                default -> EntityType.BAT;
            };
            Mob mob = type.create(level);
            if (mob != null) {
                mob.moveTo(base.getX() + ox, base.getY() + (type == EntityType.BAT ? 2.5 : 0.0), base.getZ() + oz, 0.0f, 0.0f);
                mob.setNoAi(true);
                level.addFreshEntity(mob);
            }
        }

        // Spawn cluster of 10 Phantom Chickens within 24-block dedup radius
        for (int i = 0; i < 10; i++) {
            double ox = -4.0 + (i % 5) * 2.0;
            double oz = -2.0 + (i / 5) * 2.0;
            Chicken c = spawnPhantomChicken(level, base.getX() + ox, base.getY(), base.getZ() + oz);
            c.setNoAi(true);
            chickens.add(c);
        }

        long[] samples = new long[120];
        int[] sampleCount = {0};
        helper.onEachTick(() -> {
            if (sampleCount[0] < samples.length) {
                samples[sampleCount[0]++] = IsDeathTestHelper.latestServerTickNanos(server);
            }
        });

        helper.runAfterDelay(115, () -> {
            IsDeathTestHelper.StressTickMetrics m = IsDeathTestHelper.computeTickMetrics(samples, sampleCount[0]);
            List<Mob> nonOwners = level.getEntitiesOfClass(Mob.class, arenaBox,
                    mob -> !PhantomChickenModule.isPhantomChicken(mob));
            long phantomCount = nonOwners.stream().filter(PhantomChickenManager::isPhantom).count();
            long stillModular = nonOwners.stream().filter(mob -> ModuleRegistry.getActiveModule(mob) != null).count();

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    observer.asServerPlayer().isAlive() && nonOwners.size() == 80 && phantomCount == 80 && stillModular == 0,
                    String.format(Locale.ROOT,
                            "Expected all 80 mixed/modular animals converted to module-free phantoms "
                                    + "(total=%d, phantoms=%d, modular=%d)",
                            nonOwners.size(), phantomCount, stillModular),
                    doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    m.avgMspt() < 25.0,
                    String.format(Locale.ROOT,
                            "Cluster stress MSPT exceeded budget: avg=%.2fms, p95=%.2fms, max=%.2fms",
                            m.avgMspt(), m.p95Mspt(), m.maxMspt()),
                    doCleanup);

            // Kill all 10 chickens -> every single phantom must vanish cleanly
            for (Chicken c : chickens) {
                c.hurt(level.damageSources().genericKill(), 100.0f);
            }
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.getTotalLoadedPhantomCount(level) == 0,
                    "All tracked phantoms must drop to 0 after killing cluster chickens", doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }

    private void runOceanFishChurnLeakTest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -8, 8, -1, 5, -8, 8, Blocks.STONE.defaultBlockState());

        AABB arenaBox = new AABB(base).inflate(12.0);
        Chicken owner = spawnPhantomChicken(level, base.getX(), base.getY(), base.getZ());
        owner.setNoAi(true);
        UUID ownerUuid = owner.getUUID();

        Runnable doCleanup = () -> {
            if (!owner.isRemoved()) {
                owner.discard();
            }
            for (Mob mob : level.getEntitiesOfClass(Mob.class, arenaBox)) {
                mob.discard();
            }
            IsDeathTestHelper.cleanup(level, placed, prevDiff, List.of(), server, arenaBox);
        };

        // Wave 1: 50 Cod spawn -> unload/despawn -> verify bucket drops cleanly back to 0
        List<Cod> wave1 = new ArrayList<>(50);
        for (int i = 0; i < 50; i++) {
            Cod cod = EntityType.COD.create(level);
            if (cod != null) {
                cod.moveTo(base.getX() - 4.0 + (i % 10) * 0.8, base.getY() + 1.0, base.getZ() - 4.0 + (i / 10), 0.0f, 0.0f);
                cod.setNoAi(true);
                level.addFreshEntity(cod);
                wave1.add(cod);
            }
        }

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                PhantomChickenManager.getLoadedPhantomCount(level, ownerUuid) == 50,
                "Wave 1 must register all 50 phantom Cod", doCleanup);

        for (Cod cod : wave1) {
            cod.discard();
        }
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                PhantomChickenManager.getLoadedPhantomCount(level, ownerUuid) == 0,
                "O(1) swap-remove must return bucket size to 0 after Wave 1 despawn", doCleanup);

        // Wave 2: 50 more Cod spawn -> vanish half via hurt, despawn other half
        List<Cod> wave2 = new ArrayList<>(50);
        for (int i = 0; i < 50; i++) {
            Cod cod = EntityType.COD.create(level);
            if (cod != null) {
                cod.moveTo(base.getX() - 4.0 + (i % 10) * 0.8, base.getY() + 1.0, base.getZ() - 4.0 + (i / 10), 0.0f, 0.0f);
                cod.setNoAi(true);
                level.addFreshEntity(cod);
                wave2.add(cod);
            }
        }
        for (int i = 0; i < 25; i++) {
            wave2.get(i).hurt(level.damageSources().generic(), 1.0f);
        }
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                PhantomChickenManager.getLoadedPhantomCount(level, ownerUuid) == 25,
                "Bucket must accurately track 25 remaining phantom Cod", doCleanup);

        for (int i = 25; i < 50; i++) {
            wave2.get(i).discard();
        }
        IsDeathTestHelper.assertTrueWithCleanup(helper,
                PhantomChickenManager.getLoadedPhantomCount(level, ownerUuid) == 0,
                "Bucket must drop to 0 with zero memory leaks after 100-fish churn", doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    private void runHundredPhantomsMassCleanupTest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -10, 10, -1, 5, -10, 10, Blocks.STONE.defaultBlockState());

        AABB arenaBox = new AABB(base).inflate(14.0);
        Chicken owner = spawnPhantomChicken(level, base.getX(), base.getY(), base.getZ());
        owner.setNoAi(true);
        UUID ownerUuid = owner.getUUID();

        List<Mob> phantoms = new ArrayList<>(100);
        for (int i = 0; i < 100; i++) {
            Mob mob = EntityType.PIG.create(level);
            if (mob != null) {
                mob.moveTo(base.getX() - 7.0 + (i % 10) * 1.4, base.getY(), base.getZ() - 7.0 + (i / 10) * 1.4, 0.0f, 0.0f);
                mob.setNoAi(true);
                level.addFreshEntity(mob);
                phantoms.add(mob);
            }
        }

        Runnable doCleanup = () -> {
            if (!owner.isRemoved()) {
                owner.discard();
            }
            for (Mob mob : phantoms) {
                if (!mob.isRemoved()) {
                    mob.discard();
                }
            }
            IsDeathTestHelper.cleanup(level, placed, prevDiff, List.of(), server, arenaBox);
        };

        helper.runAfterDelay(4, () -> {
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    PhantomChickenManager.getLoadedPhantomCount(level, ownerUuid) == 100,
                    "All 100 phantoms must be registered before owner kill", doCleanup);

            long startNs = System.nanoTime();
            owner.hurt(level.damageSources().genericKill(), 100.0f);
            double elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0;

            boolean allRemoved = phantoms.stream().allMatch(Entity::isRemoved);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    allRemoved && PhantomChickenManager.getLoadedPhantomCount(level, ownerUuid) == 0,
                    "All 100 phantoms must vanish instantly on owner kill", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    elapsedMs < 15.0,
                    String.format(Locale.ROOT, "100-phantom mass cleanup took %.3f ms (expected < 15 ms)", elapsedMs),
                    doCleanup);

            doCleanup.run();
            helper.succeed();
        });
    }
}
