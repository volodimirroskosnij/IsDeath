package io.github.volodimirroskosnij.isdeath.gametest.cow;

import io.github.volodimirroskosnij.isdeath.effect.IsDeathEffects;
import io.github.volodimirroskosnij.isdeath.effect.TotemBlessingService;
import io.github.volodimirroskosnij.isdeath.gametest.common.IsDeathTestHelper;
import io.github.volodimirroskosnij.isdeath.module.IsDeathLivingData;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SacredCowTracker;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowController;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowMath;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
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
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.MushroomCow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;

/**
 * Heavy load &amp; MSPT stress simulations for the {@code sektant} Cow module
 * (executed via {@code ./scripts/stress.sh} when {@code -Disdeath.stress=true} is active).
 */
public final class CowStressGameTest {

    public CowStressGameTest() {
    }

    @GameTestGenerator
    public Collection<TestFunction> generateCowStressTests() {
        if (!Boolean.getBoolean("isdeath.stress")) {
            return List.of();
        }
        return List.of(
                new TestFunction(
                        "cow_stress_30_guardian_pilgrimage",
                        "cowstressgametest.thirty_guardians_surrounding_sacred_cow_and_fighting_horde_mspt",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        160,
                        0L,
                        true,
                        this::run30GuardiansPilgrimageStress
                ),
                new TestFunction(
                        "cow_stress_mass_conversion_chain",
                        "cowstressgametest.three_guardians_converting_forty_plain_cows_with_zero_sacred_mspt",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        160,
                        0L,
                        true,
                        this::runMassConversionChainStress
                ),
                new TestFunction(
                        "cow_stress_200_natural_sektant_rolls",
                        "cowstressgametest.two_hundred_sektant_rolls_all_ten_variants_and_baby_isolation",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        100,
                        0L,
                        true,
                        this::run200NaturalSektantRollsStress
                ),
                new TestFunction(
                        "cow_stress_30_nbt_and_ban_reload",
                        "cowstressgametest.thirty_cows_and_twenty_cursed_mobs_nbt_reload_stress",
                        FabricGameTest.EMPTY_STRUCTURE,
                        Rotation.NONE,
                        100,
                        0L,
                        true,
                        this::run30CowsAnd20BannedMobsNbtReloadStress
                )
        );
    }

    private void run30GuardiansPilgrimageStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 2, true);
        IsDeathTestHelper.buildSealedArena(
                level, placed, base, -12, 12, -1, 7, -12, 12, Blocks.STONE.defaultBlockState());

        List<Entity> all = new ArrayList<>();
        Cow sacred = EntityType.COW.create(level);
        if (sacred == null) {
            throw new IllegalStateException("Failed to create Sacred Cow");
        }
        sacred.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
        SektantCowController.spawnWithExplicitRole(sacred, level, true, 0);
        all.add(sacred);

        List<Cow> guardians = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            double angle = (Math.PI * 2.0 * i) / 30.0;
            Cow g = EntityType.COW.create(level);
            if (g == null) {
                throw new IllegalStateException("Failed to create Guardian Cow");
            }
            g.moveTo(base.getX() + 0.5 + Math.cos(angle) * 8.0, base.getY(),
                    base.getZ() + 0.5 + Math.sin(angle) * 8.0, 0.0f, 0.0f);
            SektantCowController.spawnWithExplicitRole(g, level, false, i % SektantCowMath.GUARDIAN_VARIANT_COUNT);
            guardians.add(g);
            all.add(g);
        }

        List<Pig> targets = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            Pig pig = EntityType.PIG.create(level);
            if (pig == null) {
                throw new IllegalStateException("Failed to create Pig");
            }
            pig.moveTo(base.getX() - 4.0 + (i % 5) * 2.0, base.getY(),
                    base.getZ() - 2.0 + (i / 5) * 4.0, 0.0f, 0.0f);
            level.addFreshEntity(pig);
            targets.add(pig);
            all.add(pig);
        }

        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(20.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 2, false);
        };

        long[] tickNanos = new long[90];
        final int[] sampleCount = new int[1];
        final int[] ticks = new int[1];

        helper.onEachTick(() -> {
            int t = ticks[0]++;
            if (t >= 5 && sampleCount[0] < tickNanos.length) {
                tickNanos[sampleCount[0]++] = IsDeathTestHelper.latestServerTickNanos(server);
            }
            if (t == 30) {
                // Attempt lethal damage on Sacred Cow mid-chaos -> must survive with permanent Totem!
                sacred.hurt(level.damageSources().fall(), 250.0f);
            }
            if (t >= 85) {
                long blessedGuardians = guardians.stream()
                        .filter(g -> g.hasEffect(IsDeathEffects.TOTEM_BLESSING)).count();
                long injuredTargets = targets.stream()
                        .filter(p -> !p.isAlive() || p.getHealth() < p.getMaxHealth()).count();
                IsDeathTestHelper.StressTickMetrics metrics =
                        IsDeathTestHelper.computeTickMetrics(tickNanos, sampleCount[0]);

                System.out.printf(
                        Locale.ROOT,
                        "[STRESS-COW-PILGRIMAGE] guardians=30 blessed=%d injuredTargets=%d/10"
                                + " | avg=%.2f ms max=%.2f ms%n",
                        blessedGuardians, injuredTargets, metrics.avgMspt(), metrics.maxMspt());

                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        sacred.isAlive()
                                && sacred.hasEffect(IsDeathEffects.TOTEM_BLESSING)
                                && blessedGuardians >= 20
                                && injuredTargets >= 4
                                && metrics.avgMspt() < 35.0,
                        "30-Guardian pilgrimage stress failed: sacredAlive=" + sacred.isAlive()
                                + " blessed=" + blessedGuardians + " injured=" + injuredTargets
                                + " avgMspt=" + metrics.avgMspt(),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    private void runMassConversionChainStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 2, true);
        IsDeathTestHelper.buildSealedArena(
                level, placed, base, -10, 10, -1, 6, -10, 10, Blocks.STONE.defaultBlockState());

        List<Entity> all = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Cow g = EntityType.COW.create(level);
            if (g == null) {
                throw new IllegalStateException("Failed to create Guardian Cow");
            }
            g.moveTo(base.getX() - 4.0 + i * 4.0, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            SektantCowController.spawnWithExplicitRole(g, level, false, i);
            all.add(g);
        }

        List<Cow> plainAdults = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            Cow c = EntityType.COW.create(level);
            if (c == null) {
                throw new IllegalStateException("Failed to create plain Cow");
            }
            c.moveTo(base.getX() - 6.0 + (i % 8) * 1.7, base.getY(),
                    base.getZ() - 5.0 + (i / 8) * 2.2, 0.0f, 0.0f);
            MobModuleSpawnService.spawnWithExplicitModule(c, level, null);
            plainAdults.add(c);
            all.add(c);
        }

        List<Cow> babies = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            Cow baby = EntityType.COW.create(level);
            if (baby == null) {
                throw new IllegalStateException("Failed to create baby Cow");
            }
            baby.setBaby(true);
            baby.moveTo(base.getX() - 4.0 + i * 0.9, base.getY(), base.getZ() + 6.0, 0.0f, 0.0f);
            level.addFreshEntity(baby);
            babies.add(baby);
            all.add(baby);
        }

        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(18.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 2, false);
        };

        long[] tickNanos = new long[90];
        final int[] sampleCount = new int[1];
        final int[] ticks = new int[1];

        helper.onEachTick(() -> {
            int t = ticks[0]++;
            if (t >= 5 && sampleCount[0] < tickNanos.length) {
                tickNanos[sampleCount[0]++] = IsDeathTestHelper.latestServerTickNanos(server);
            }
            if (t >= 85) {
                long convertedGuardians = plainAdults.stream().filter(SektantCowModule::isGuardianCow).count();
                long illegalSacred = plainAdults.stream().filter(SektantCowModule::isSacredCow).count();
                long convertedBabies = babies.stream().filter(SektantCowModule::isSektantCow).count();
                IsDeathTestHelper.StressTickMetrics metrics =
                        IsDeathTestHelper.computeTickMetrics(tickNanos, sampleCount[0]);

                System.out.printf(
                        Locale.ROOT,
                        "[STRESS-COW-CONVERT] converted=%d/40 illegalSacred=%d babies=%d | avg=%.2f ms max=%.2f ms%n",
                        convertedGuardians, illegalSacred, convertedBabies, metrics.avgMspt(), metrics.maxMspt());

                IsDeathTestHelper.assertTrueWithCleanup(helper,
                        convertedGuardians >= 25
                                && illegalSacred == 0
                                && convertedBabies == 0
                                && metrics.avgMspt() < 35.0,
                        "Mass cow conversion stress failed: converted=" + convertedGuardians
                                + " sacred=" + illegalSacred + " babies=" + convertedBabies
                                + " avgMspt=" + metrics.avgMspt(),
                        doCleanup);
                doCleanup.run();
                helper.succeed();
            }
        });
    }

    private void run200NaturalSektantRollsStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 5, -1, 6, -5, 5, Blocks.STONE.defaultBlockState());

        List<Entity> all = new ArrayList<>();
        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(16.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        SektantCowModule module = new SektantCowModule();
        Set<Integer> seenVariants = new HashSet<>();
        int sacredCount = 0;
        int guardianCount = 0;
        for (int i = 0; i < 200; i++) {
            Cow c = EntityType.COW.create(level);
            if (c == null) {
                throw new IllegalStateException("Failed to create Cow");
            }
            c.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            MobModuleSpawnService.spawnWithExplicitModule(c, level, module);
            if (SektantCowModule.isSacredCow(c)) {
                sacredCount++;
            } else if (SektantCowModule.isGuardianCow(c)) {
                guardianCount++;
                seenVariants.add(SektantCowModule.getGuardianVariant(c));
            }
            c.discard();
        }

        // 30 baby calves + 10 Mooshrooms must stay 100% untouched
        int babyMisfires = 0;
        for (int i = 0; i < 30; i++) {
            Cow baby = EntityType.COW.create(level);
            if (baby != null) {
                baby.setBaby(true);
                MobModuleSpawnService.onEntityLoad(baby, level, 1_767_000_000_000L + i * 97L);
                if (SektantCowModule.isSektantCow(baby)) {
                    babyMisfires++;
                }
            }
        }
        int mooshroomMisfires = 0;
        for (int i = 0; i < 10; i++) {
            MushroomCow m = EntityType.MOOSHROOM.create(level);
            if (m != null) {
                MobModuleSpawnService.onEntityLoad(m, level, 1_767_000_000_000L + i * 131L);
                if (SektantCowModule.isSektantCow(m)) {
                    mooshroomMisfires++;
                }
            }
        }

        System.out.printf(
                Locale.ROOT,
                "[STRESS-COW-ROLLS] rolled=200 sacred=%d guardians=%d distinctSkins=%d/10 trackerAfter=%d%n",
                sacredCount, guardianCount, seenVariants.size(), SacredCowTracker.countTracked(level));

        IsDeathTestHelper.assertTrueWithCleanup(helper,
                (sacredCount + guardianCount) == 200
                        && guardianCount >= 180
                        && seenVariants.size() == 10
                        && babyMisfires == 0
                        && mooshroomMisfires == 0,
                "200-roll Sektant stress failed: sacred=" + sacredCount + " guardians=" + guardianCount
                        + " skins=" + seenVariants.size() + " babies=" + babyMisfires
                        + " mooshrooms=" + mooshroomMisfires,
                doCleanup);

        doCleanup.run();
        helper.succeed();
    }

    private void run30CowsAnd20BannedMobsNbtReloadStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Difficulty prevDiff = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);

        BlockPos base = helper.absolutePos(new BlockPos(4, 15, 4));
        List<BlockPos> placed = new ArrayList<>();
        IsDeathTestHelper.setChunkForceBox(level, base, 1, true);
        IsDeathTestHelper.buildSealedArena(level, placed, base, -5, 5, -1, 6, -5, 5, Blocks.STONE.defaultBlockState());

        List<Entity> all = new ArrayList<>();
        Runnable doCleanup = () -> {
            IsDeathTestHelper.cleanup(level, placed, prevDiff, all, server, new AABB(base).inflate(16.0));
            IsDeathTestHelper.setChunkForceBox(level, base, 1, false);
        };

        // 30 Cows: 3 Sacred + 27 Guardians cycling through all 10 village skins
        for (int i = 0; i < 30; i++) {
            boolean expectSacred = (i % 10 == 0);
            int expectVariant = i % SektantCowMath.GUARDIAN_VARIANT_COUNT;

            Cow orig = EntityType.COW.create(level);
            if (orig == null) {
                throw new IllegalStateException("Failed to create Cow");
            }
            orig.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0.0f, 0.0f);
            SektantCowController.spawnWithExplicitRole(orig, level, expectSacred, expectVariant);

            CompoundTag tag = new CompoundTag();
            orig.saveWithoutId(tag);
            orig.discard();

            Cow reloaded = EntityType.COW.create(level);
            reloaded.load(tag);
            level.addFreshEntity(reloaded);
            all.add(reloaded);
            MobModuleSpawnService.onEntityLoad(reloaded, level);

            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    SektantCowModule.isSacredCow(reloaded) == expectSacred
                            && (expectSacred || SektantCowModule.getGuardianVariant(reloaded) == expectVariant),
                    "Cow NBT reload mismatch at i=" + i, doCleanup);
        }

        // 20 Totem-banned mobs full NBT reload check
        for (int i = 0; i < 20; i++) {
            Zombie z = EntityType.ZOMBIE.create(level);
            if (z == null) {
                throw new IllegalStateException("Failed to create Zombie");
            }
            TotemBlessingService.banFromTotems(z);
            CompoundTag tag = new CompoundTag();
            z.addAdditionalSaveData(tag);

            Zombie reloadedZ = EntityType.ZOMBIE.create(level);
            reloadedZ.readAdditionalSaveData(tag);
            IsDeathTestHelper.assertTrueWithCleanup(helper,
                    ((IsDeathLivingData) reloadedZ).isdeath$isTotemBanned()
                            && !TotemBlessingService.applyTotemBlessingIfEligible(reloadedZ, false),
                    "Banned mob lost Totem ban after NBT reload at i=" + i, doCleanup);
        }

        doCleanup.run();
        helper.succeed();
    }
}
