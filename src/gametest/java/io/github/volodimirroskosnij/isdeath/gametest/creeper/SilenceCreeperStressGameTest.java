package io.github.volodimirroskosnij.isdeath.gametest.creeper;

import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import io.github.volodimirroskosnij.playersim.api.BotHandle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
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
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.SpectralArrow;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Opt-in server stress tests ({@code -Disdeath.stress=true}) verifying all 4 performance budgets
 * for the {@code silence} Creeper module: 60 idle LOD patrollers, 40 active obstacle stalkers,
 * 60-projectile barrage pass-through, and 20-creeper chain silent detonation.
 */
public final class SilenceCreeperStressGameTest {

    @GameTestGenerator
    public Collection<TestFunction> generateSilenceStressTests() {
        if (!Boolean.getBoolean("isdeath.stress")) {
            return List.of();
        }
        return List.of(
                new TestFunction(
                        "silence_stress_60_idle_patrol",
                        "silence_stress_60_idle_patrol",
                        FabricGameTest.EMPTY_STRUCTURE,
                        160,
                        0L,
                        true,
                        this::runSixtyIdlePatrolStressTest
                ),
                new TestFunction(
                        "silence_stress_40_active_stalking",
                        "silence_stress_40_active_stalking",
                        FabricGameTest.EMPTY_STRUCTURE,
                        140,
                        0L,
                        true,
                        this::runFortyActiveStalkingStressTest
                ),
                new TestFunction(
                        "silence_stress_projectile_barrage",
                        "silence_stress_projectile_barrage",
                        FabricGameTest.EMPTY_STRUCTURE,
                        100,
                        0L,
                        true,
                        this::runProjectileBarrageStressTest
                ),
                new TestFunction(
                        "silence_stress_20_chain_detonation",
                        "silence_stress_20_chain_detonation",
                        FabricGameTest.EMPTY_STRUCTURE,
                        100,
                        0L,
                        true,
                        this::runTwentyChainDetonationStressTest
                )
        );
    }

    private static Creeper spawnSilence(ServerLevel level, double x, double y, double z) {
        Creeper creeper = EntityType.CREEPER.create(level);
        if (creeper == null) {
            throw new IllegalStateException("Failed to create Creeper");
        }
        creeper.moveTo(x, y, z, 0.0f, 0.0f);
        MobModuleSpawnService.spawnWithExplicitModule(creeper, level, ModuleRegistry.get(SilenceCreeperModule.ID));
        return creeper;
    }

    private void runSixtyIdlePatrolStressTest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 2, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -10, 10, -1, 5, -10, 10, Blocks.STONE.defaultBlockState());

        List<Creeper> creepers = new ArrayList<>(60);
        for (int i = 0; i < 60; i++) {
            double ox = -8.0 + (i % 10) * 1.7;
            double oz = -6.0 + (i / 10) * 2.2;
            creepers.add(spawnSilence(level, base.getX() + ox, base.getY(), base.getZ() + oz));
        }

        // Distant observer (>24 blocks away so all 60 enter LOD far scan interval = 10 ticks)
        BotHandle observer = IsDeathTestHelper.spawnBot(
                level, "SilenceIdleBot",
                new Vec3(base.getX() + 30.0, base.getY() + 2.0, base.getZ()),
                GameType.SURVIVAL, true);

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Entity.class, new AABB(base).inflate(40.0),
                    e -> !(e instanceof ServerPlayer)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(40.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 2, false);
        };

        long[] prevNs = {System.nanoTime()};
        double[] sumMs = {0.0};
        double[] maxMs = {0.0};
        int[] samples = {0};

        for (int t = 10; t <= 110; t++) {
            int tick = t;
            helper.runAtTickTime(tick, () -> {
                long now = System.nanoTime();
                if (tick > 10) {
                    double ms = (now - prevNs[0]) / 1_000_000.0;
                    sumMs[0] += ms;
                    if (ms > maxMs[0]) {
                        maxMs[0] = ms;
                    }
                    samples[0]++;
                }
                prevNs[0] = now;
            });
        }

        helper.runAtTickTime(115, () -> {
            double avg = samples[0] > 0 ? sumMs[0] / samples[0] : 0.0;
            System.out.printf(Locale.ROOT,
                    "[SilenceStress] 60 idle LOD creepers: avg=%.2f ms, max=%.2f ms, alive=%d%n",
                    avg, maxMs[0], creepers.stream().filter(Entity::isAlive).count());
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    creepers.stream().allMatch(Entity::isAlive),
                    "All 60 distant Silence creepers must remain alive", doCleanup);
            IsDeathTestHelper.assertTrueWithCleanup(helper, avg < 30.0 && observer.asServerPlayer().isAlive(),
                    "Average tick exceeded budget under 60 idle Silence creepers: avg=" + avg, doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    private void runFortyActiveStalkingStressTest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 2, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -10, 10, -1, 6, -10, 10, Blocks.STONE.defaultBlockState());

        // Raised unreachable pillar in center so all 40 stalk & trigger backoff cleanly without detonating
        for (int y = 0; y <= 3; y++) {
            BlockPos p = base.offset(0, y, 0);
            level.setBlock(p, Blocks.OBSIDIAN.defaultBlockState(), 3);
            placed.add(p);
        }

        List<Creeper> creepers = new ArrayList<>(40);
        for (int i = 0; i < 40; i++) {
            double angle = (Math.PI * 2.0 * i) / 40.0;
            double r = 7.0 + (i % 2) * 1.5;
            creepers.add(spawnSilence(
                    level,
                    base.getX() + 0.5 + Math.cos(angle) * r,
                    base.getY(),
                    base.getZ() + 0.5 + Math.sin(angle) * r));
        }

        BotHandle targetBot = IsDeathTestHelper.spawnBot(
                level, "SilenceStalkBot",
                new Vec3(base.getX() + 0.5, base.getY() + 4.0, base.getZ() + 0.5),
                GameType.SURVIVAL, true);

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Entity.class, new AABB(base).inflate(24.0),
                    e -> !(e instanceof ServerPlayer)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(24.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 2, false);
        };

        long[] prevNs = {System.nanoTime()};
        double[] sumMs = {0.0};
        double[] maxMs = {0.0};
        int[] samples = {0};

        for (int t = 10; t <= 90; t++) {
            int tick = t;
            helper.runAtTickTime(tick, () -> {
                long now = System.nanoTime();
                if (tick > 10) {
                    double ms = (now - prevNs[0]) / 1_000_000.0;
                    sumMs[0] += ms;
                    if (ms > maxMs[0]) {
                        maxMs[0] = ms;
                    }
                    samples[0]++;
                }
                prevNs[0] = now;
            });
        }

        helper.runAtTickTime(95, () -> {
            double avg = samples[0] > 0 ? sumMs[0] / samples[0] : 0.0;
            System.out.printf(Locale.ROOT,
                    "[SilenceStress] 40 active stalking creepers: avg=%.2f ms, max=%.2f ms, alive=%d%n",
                    avg, maxMs[0], creepers.stream().filter(Entity::isAlive).count());
            IsDeathTestHelper.assertTrueWithCleanup(helper, avg < 35.0 && targetBot.asServerPlayer().isAlive(),
                    "Average tick exceeded budget under 40 stalking Silence creepers: avg=" + avg, doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }

    private void runProjectileBarrageStressTest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -8, 8, -1, 5, -6, 6, Blocks.STONE.defaultBlockState());

        List<Creeper> creepers = new ArrayList<>(20);
        for (int i = 0; i < 20; i++) {
            Creeper c = spawnSilence(level, base.getX() - 2.0 + (i % 5) * 1.0, base.getY(),
                    base.getZ() - 1.5 + (i / 5) * 1.0);
            c.setNoAi(true);
            creepers.add(c);
        }

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Entity.class, new AABB(base).inflate(18.0),
                    e -> !(e instanceof ServerPlayer)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(18.0));
        };

        // Fire 60 mixed projectiles (arrows, spectral arrows, splash potions) straight through the 20 creepers
        for (int i = 0; i < 20; i++) {
            double z = base.getZ() - 1.5 + (i % 4) * 1.0;
            Arrow a = new Arrow(level, base.getX() - 6.0, base.getY() + 1.0, z);
            a.shoot(1.0, 0.0, 0.0, 2.5f, 0.0f);
            level.addFreshEntity(a);

            SpectralArrow sa = new SpectralArrow(level, base.getX() - 6.0, base.getY() + 1.2, z);
            sa.shoot(1.0, 0.0, 0.0, 2.5f, 0.0f);
            level.addFreshEntity(sa);

            ThrownPotion tp = new ThrownPotion(EntityType.POTION, level);
            tp.setPos(base.getX() - 5.5, base.getY() + 1.1, z);
            tp.setItem(PotionUtils.setPotion(new ItemStack(Items.SPLASH_POTION), Potions.STRONG_HARMING));
            tp.shoot(1.0, 0.0, 0.0, 1.8f, 0.0f);
            level.addFreshEntity(tp);
        }

        helper.runAtTickTime(40, () -> {
            for (Creeper c : creepers) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        c.isAlive()
                                && c.getHealth() == c.getMaxHealth()
                                && !c.isCurrentlyGlowing()
                                && !c.hasEffect(MobEffects.GLOWING)
                                && c.getActiveEffects().isEmpty()
                                && c.getArrowCount() == 0,
                        "Every Silence creeper must remain untouched by 60-projectile barrage", doCleanup);
            }
            doCleanup.run();
            helper.succeed();
        });
    }

    private void runTwentyChainDetonationStressTest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(8, 15, 8));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -6, 6, -1, 5, -6, 6, Blocks.STONE.defaultBlockState());

        List<Creeper> creepers = new ArrayList<>(20);
        for (int i = 0; i < 20; i++) {
            double ox = (i % 5 - 2) * 0.4;
            double oz = (i / 5 - 1.5) * 0.4;
            creepers.add(spawnSilence(level, base.getX() + 0.5 + ox, base.getY(), base.getZ() + 0.5 + oz));
        }

        BotHandle triggerBot = IsDeathTestHelper.spawnBot(
                level, "SilenceChainBot",
                new Vec3(base.getX() + 0.5, base.getY(), base.getZ() + 0.5),
                GameType.SURVIVAL, true);

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>(level.getEntitiesOfClass(Entity.class, new AABB(base).inflate(16.0),
                    e -> !(e instanceof ServerPlayer)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(16.0));
        };

        helper.runAtTickTime(10, () -> {
            long removed = creepers.stream().filter(Entity::isRemoved).count();
            AABB scan = new AABB(base).inflate(10.0);
            List<ItemEntity> gunpowder = level.getEntitiesOfClass(ItemEntity.class, scan,
                    item -> item.getItem().is(Items.GUNPOWDER));
            List<ExperienceOrb> xp = level.getEntitiesOfClass(ExperienceOrb.class, scan);
            List<AreaEffectCloud> clouds = level.getEntitiesOfClass(AreaEffectCloud.class, scan);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    removed == 20 && gunpowder.isEmpty() && xp.isEmpty() && clouds.isEmpty()
                            && triggerBot.asServerPlayer() != null,
                    "Expected all 20 chain-detonating Silence creepers cleanly discarded with 0 drops/clouds: removed="
                            + removed,
                    doCleanup);
            doCleanup.run();
            helper.succeed();
        });
    }
}
