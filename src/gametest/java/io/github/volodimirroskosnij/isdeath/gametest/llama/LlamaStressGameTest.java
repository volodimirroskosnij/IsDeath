package io.github.volodimirroskosnij.isdeath.gametest.llama;

import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.llama.LlamaStubModule;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaController;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaController;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.animal.horse.TraderLlama;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;

/**
 * Heavy load &amp; MSPT stress simulations for Minigun Llama and Surprise Llama
 * (executed via {@code ./scripts/stress.sh} when {@code -Disdeath.stress=true} is active).
 */
public final class LlamaStressGameTest {

    public LlamaStressGameTest() {
    }

    @GameTestGenerator
    public Collection<TestFunction> generateLlamaStressTests() {
        if (!Boolean.getBoolean("isdeath.stress")) {
            return List.of();
        }
        return List.of(
                new TestFunction(
                        "llama_stress_12_miniguns",
                        "llamastressgametest.twelve_minigun_llamas_simultaneous_barrage_mspt",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        160,
                        0L,
                        true,
                        this::run12MinigunsSimultaneousBarrage
                ),
                new TestFunction(
                        "llama_stress_12_surprises",
                        "llamastressgametest.twelve_surprise_llamas_combat_and_flask_drops_mspt",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        140,
                        0L,
                        true,
                        this::run12SurprisesCombatAndFlaskDrops
                ),
                new TestFunction(
                        "llama_stress_mixed_nbt_reload",
                        "llamastressgametest.mixed_16_llama_arena_nbt_chunk_reload_stress",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        100,
                        0L,
                        true,
                        this::runMixed16LlamaNbtReloadStress
                ),
                new TestFunction(
                        "llama_stress_100_spawn_rolls",
                        "llamastressgametest.hundred_random_llama_spawn_rolls_and_trader_isolation",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        100,
                        0L,
                        true,
                        this::run100RandomLlamaSpawnRolls
                )
        );
    }

    private void run12MinigunsSimultaneousBarrage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -10, 14, -1, 7, -10, 10, Blocks.STONE.defaultBlockState());

        List<Llama> miniguns = new ArrayList<>();
        List<Zombie> targets = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            double zOff = -5.5 + i;
            Llama llama = EntityType.LLAMA.create(level);
            Zombie target = EntityType.ZOMBIE.create(level);
            if (llama == null || target == null) {
                throw new IllegalStateException("Failed to create stress entities");
            }
            llama.moveTo(base.getX() - 4.0, base.getY(), base.getZ() + zOff, 0.0f, 0.0f);
            target.moveTo(base.getX() + 6.0, base.getY(), base.getZ() + zOff, 0.0f, 0.0f);
            target.setNoAi(true);
            if (target.getAttribute(Attributes.MAX_HEALTH) != null) {
                target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0);
            }
            target.setHealth(200.0f);
            MobModuleSpawnService.spawnWithExplicitModule(llama, level, new MinigunLlamaModule());
            MobModuleSpawnService.spawnWithExplicitModule(target, level, null);
            llama.hurt(level.damageSources().mobAttack(target), 1.0f);
            miniguns.add(llama);
            targets.add(target);
        }

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>();
            all.addAll(miniguns);
            all.addAll(targets);
            all.addAll(level.getEntitiesOfClass(LlamaSpit.class, new AABB(base).inflate(26.0)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(26.0));
        };

        final int[] ticks = new int[1];
        final int[] peakSpits = new int[1];
        final long startNanos = System.nanoTime();

        helper.onEachTick(() -> {
            ticks[0]++;
            int liveSpits = level.getEntitiesOfClass(LlamaSpit.class, new AABB(base).inflate(24.0)).size();
            peakSpits[0] = Math.max(peakSpits[0], liveSpits);
            if (ticks[0] == 90) {
                double elapsedMs = (System.nanoTime() - startNanos) / 1_000_000.0;
                double avgMspt = elapsedMs / ticks[0];
                long damagedTargets = targets.stream().filter(t -> t.getHealth() < 190.0f).count();
                long totalShots = miniguns.stream()
                        .mapToLong(l -> MinigunLlamaController.getShotsFired(
                                ((IsDeathMobData) l).isdeath$getModuleState()))
                        .sum();
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        damagedTargets >= 10 && totalShots >= 200 && peakSpits[0] >= 12 && avgMspt < 150.0,
                        "12-Minigun barrage stress failed: damagedTargets=" + damagedTargets
                                + " totalShots=" + totalShots + " peakSpits=" + peakSpits[0]
                                + " avgMspt=" + avgMspt,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    private void run12SurprisesCombatAndFlaskDrops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -10, 14, -1, 7, -10, 10, Blocks.STONE.defaultBlockState());

        List<Llama> surprises = new ArrayList<>();
        List<Zombie> foes = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            double zOff = -5.5 + i;
            Llama llama = EntityType.LLAMA.create(level);
            Zombie foe = EntityType.ZOMBIE.create(level);
            if (llama == null || foe == null) {
                throw new IllegalStateException("Failed to create Surprise stress entities");
            }
            llama.moveTo(base.getX() - 3.0, base.getY(), base.getZ() + zOff, 0.0f, 0.0f);
            foe.moveTo(base.getX() + 4.5, base.getY(), base.getZ() + zOff, 0.0f, 0.0f);
            foe.setNoAi(true);
            MobModuleSpawnService.spawnWithExplicitModule(llama, level, new SurpriseLlamaModule());
            MobModuleSpawnService.spawnWithExplicitModule(foe, level, null);
            llama.hurt(level.damageSources().mobAttack(foe), 1.0f);
            // Trigger rapid flask drop within first few ticks while standing in combat
            ((IsDeathMobData) llama).isdeath$getModuleState().putInt("flaskCooldown", 5 + i);
            surprises.add(llama);
            foes.add(foe);
        }

        Runnable doCleanup = () -> {
            List<Entity> all = new ArrayList<>();
            all.addAll(surprises);
            all.addAll(foes);
            all.addAll(level.getEntitiesOfClass(LlamaSpit.class, new AABB(base).inflate(26.0)));
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(26.0));
        };

        final int[] ticks = new int[1];
        helper.onEachTick(() -> {
            ticks[0]++;
            if (ticks[0] == 75) {
                long llamasDroppedFlask = surprises.stream()
                        .filter(l -> SurpriseLlamaModule.getFlasksRemaining(l) < 4)
                        .count();
                long llamasSelfBuffed = surprises.stream()
                        .filter(l -> !l.getActiveEffects().isEmpty()
                                && l.getActiveEffects().stream().allMatch(e -> e.getEffect().isBeneficial()))
                        .count();
                long foesHitWithChaos = foes.stream()
                        .filter(z -> !z.getActiveEffects().isEmpty() || z.getHealth() < z.getMaxHealth())
                        .count();
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        llamasDroppedFlask >= 8 && llamasSelfBuffed >= 8 && foesHitWithChaos >= 8,
                        "12-Surprise stress failed: dropped=" + llamasDroppedFlask
                                + " selfBuffed=" + llamasSelfBuffed + " foesHit=" + foesHitWithChaos,
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    private void runMixed16LlamaNbtReloadStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildSealedArena(level, placed, base, -8, 8, -1, 6, -8, 8, Blocks.STONE.defaultBlockState());

        List<Entity> tracked = new ArrayList<>();
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, tracked, server, new AABB(base).inflate(20.0));

        List<CompoundTag> savedTags = new ArrayList<>();
        List<String> expectedTypes = new ArrayList<>();

        // Spawn 4 Minigun (with partial shots/exhaustion), 4 Surprise (with 1..4 flasks), 4 Stub, 2 Trader, 2 Baby
        for (int i = 0; i < 12; i++) {
            Llama llama = EntityType.LLAMA.create(level);
            if (llama == null) {
                throw new IllegalStateException("Failed to create Llama");
            }
            llama.moveTo(base.getX() - 4 + (i % 4) * 2.0, base.getY(), base.getZ() - 3 + (i / 4) * 2.0, 0.0f, 0.0f);
            MobModule mod = (i < 4) ? new MinigunLlamaModule()
                    : (i < 8) ? new SurpriseLlamaModule()
                    : new LlamaStubModule(LlamaStubModule.STUB_1_ID);
            MobModuleSpawnService.spawnWithExplicitModule(llama, level, mod);
            CompoundTag state = ((IsDeathMobData) llama).isdeath$getModuleState();
            if (i < 4) {
                state.putInt("shotsFired", 20 * (i + 1));
                expectedTypes.add(MinigunLlamaModule.ID);
            } else if (i < 8) {
                int remaining = i - 3; // 1, 2, 3, 4
                state.putInt("flasksRemaining", remaining);
                SurpriseLlamaController.syncFlaskState(llama, remaining, false);
                expectedTypes.add(SurpriseLlamaModule.ID);
            } else {
                expectedTypes.add(LlamaStubModule.STUB_1_ID);
            }
            CompoundTag nbt = new CompoundTag();
            llama.saveWithoutId(nbt);
            savedTags.add(nbt);
            llama.discard();
        }

        // Reload all 12 regular llamas and verify exact module, HP, shotsFired, and flasksRemaining!
        for (int i = 0; i < savedTags.size(); i++) {
            Llama reloaded = EntityType.LLAMA.create(level);
            if (reloaded == null) {
                throw new IllegalStateException("Failed to create reloaded Llama");
            }
            reloaded.load(savedTags.get(i));
            level.addFreshEntity(reloaded);
            MobModuleSpawnService.onEntityLoad(reloaded, level);
            tracked.add(reloaded);

            String expectedId = expectedTypes.get(i);
            String actualId = ((IsDeathMobData) reloaded).isdeath$getModuleId();
            CompoundTag rState = ((IsDeathMobData) reloaded).isdeath$getModuleState();
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    expectedId.equals(actualId),
                    "Reloaded Llama #" + i + " expected module " + expectedId + " got " + actualId,
                    doCleanup);
            if (MinigunLlamaModule.ID.equals(expectedId)) {
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        Math.abs(reloaded.getMaxHealth() - 100.0f) < 1e-4f
                                && MinigunLlamaController.getShotsFired(rState) == 20 * (i + 1),
                        "Reloaded Minigun #" + i + " lost HP or shotsFired state", doCleanup);
            } else if (SurpriseLlamaModule.ID.equals(expectedId)) {
                int expectedFlasks = i - 3;
                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        SurpriseLlamaModule.getFlasksRemaining(reloaded) == expectedFlasks,
                        "Reloaded Surprise #" + i + " expected flasks=" + expectedFlasks
                                + " got " + SurpriseLlamaModule.getFlasksRemaining(reloaded),
                        doCleanup);
            }
        }

        // Also confirm 2 Trader Llamas and 2 Baby Llamas stay untouched
        for (int i = 0; i < 2; i++) {
            TraderLlama trader = EntityType.TRADER_LLAMA.create(level);
            Llama baby = EntityType.LLAMA.create(level);
            if (trader == null || baby == null) {
                throw new IllegalStateException("Failed to create Trader/Baby Llama");
            }
            baby.setBaby(true);
            trader.moveTo(base.getX() + 4.0, base.getY(), base.getZ() + i * 2.0, 0.0f, 0.0f);
            baby.moveTo(base.getX() + 6.0, base.getY(), base.getZ() + i * 2.0, 0.0f, 0.0f);
            level.addFreshEntity(trader);
            level.addFreshEntity(baby);
            tracked.add(trader);
            tracked.add(baby);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    MobModuleSpawnService.onEntityLoad(trader, level) == MobModuleSpawnService.SpawnRollResult.NOT_ELIGIBLE
                            && MobModuleSpawnService.onEntityLoad(baby, level)
                            == MobModuleSpawnService.SpawnRollResult.NOT_ELIGIBLE,
                    "Trader and Baby Llamas must always return NOT_ELIGIBLE", doCleanup);
        }

        doCleanup.run();
        helper.succeed();
    }

    private void run100RandomLlamaSpawnRolls(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.buildFloor(level, placed, base, -4, 4, -1, -4, 4, Blocks.STONE.defaultBlockState());

        List<Entity> spawned = new ArrayList<>();
        Runnable doCleanup = () -> IsDeathTestHelper.cleanup(
                level, placed, prevDiff, spawned, server, new AABB(base).inflate(16.0));

        Set<String> seenModules = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            Llama llama = EntityType.LLAMA.create(level);
            if (llama == null) {
                throw new IllegalStateException("Failed to create Llama");
            }
            llama.moveTo(base.getX() + (i % 5) - 2.0, base.getY(), base.getZ() + ((i / 5) % 5) - 2.0, 0.0f, 0.0f);
            level.addFreshEntity(llama);
            MobModuleSpawnService.onEntityLoad(llama, level, 1_750_000_000_000L + i * 7919L);
            if (llama.isAlive() && llama instanceof IsDeathMobData data && data.isdeath$getModuleId() != null) {
                seenModules.add(data.isdeath$getModuleId());
            }
            llama.discard();
        }

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                seenModules.contains(MinigunLlamaModule.ID)
                        && seenModules.contains(SurpriseLlamaModule.ID)
                        && seenModules.contains(LlamaStubModule.STUB_1_ID),
                "100 random Llama spawn rolls must produce all 3 Llama modules cleanly: seen=" + seenModules,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }
}
