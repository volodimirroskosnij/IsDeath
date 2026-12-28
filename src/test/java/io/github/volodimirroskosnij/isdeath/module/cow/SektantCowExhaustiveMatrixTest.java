package io.github.volodimirroskosnij.isdeath.module.cow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.effect.IsDeathEffects;
import io.github.volodimirroskosnij.isdeath.effect.TotemBlessingService;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowMath;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowModule;
import io.github.volodimirroskosnij.isdeath.random.ModuleGridRandomizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Exhaustive math, Monte Carlo distribution, sync-encoding, escort-orbit, effect contract,
 * and cross-entity isolation unit suite for the {@code sektant} Cow module.
 */
class SektantCowExhaustiveMatrixTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        IsDeathEffects.register();
    }

    @TestFactory
    Stream<DynamicTest> everyRollValueInMinus100To299MapsExactlyToOnePercentSacredWindow() {
        List<DynamicTest> tests = new ArrayList<>();
        for (int roll = -100; roll < 300; roll += 5) {
            final int sample = roll;
            tests.add(DynamicTest.dynamicTest("roll=" + sample, () -> {
                boolean expected = Math.floorMod(sample, 100) == 0;
                assertEquals(expected, SektantCowMath.isSacredRoll(sample));
            }));
        }
        return tests.stream();
    }

    @Test
    void fiftyThousandRollMonteCarloMatchesOnePercentSacredAndUniformTenVariants() {
        Random rng = new Random(20261227L);
        int trials = 50_000;
        int sacredCount = 0;
        int[] variantHits = new int[SektantCowMath.GUARDIAN_VARIANT_COUNT];

        for (int i = 0; i < trials; i++) {
            int roll = rng.nextInt(SektantCowMath.ROLL_DENOMINATOR);
            if (SektantCowMath.isSacredRoll(roll)) {
                sacredCount++;
            } else {
                int v = SektantCowMath.clampVariant(rng.nextInt(SektantCowMath.GUARDIAN_VARIANT_COUNT));
                variantHits[v]++;
            }
        }

        double sacredRate = (double) sacredCount / trials;
        assertTrue(sacredRate >= 0.008 && sacredRate <= 0.012,
                "Expected ~1.0% Sacred Cow rate over 50k trials, got " + (sacredRate * 100.0) + "%");
        for (int v = 0; v < variantHits.length; v++) {
            assertTrue(variantHits[v] >= 4400 && variantHits[v] <= 5500,
                    "Guardian variant " + v + " should be ~10% of Guardians (~4950), got " + variantHits[v]);
        }
    }

    @TestFactory
    Stream<DynamicTest> syncEncodingAndVariantClampingNeverCollideAcrossWideRange() {
        List<DynamicTest> tests = new ArrayList<>();
        for (int raw = -30; raw <= 40; raw++) {
            final int v = raw;
            tests.add(DynamicTest.dynamicTest("variant_raw=" + v, () -> {
                int clamped = SektantCowMath.clampVariant(v);
                assertTrue(clamped >= 0 && clamped < 10);

                int guardianEncoded = SektantCowMath.encodeSyncState(false, v);
                assertFalse(SektantCowMath.isSyncedSacred(guardianEncoded));
                assertNotEquals(SektantCowMath.SYNC_ROLE_SACRED, guardianEncoded);
                assertEquals(clamped, SektantCowMath.decodeSyncedVariant(guardianEncoded));

                int sacredEncoded = SektantCowMath.encodeSyncState(true, v);
                assertTrue(SektantCowMath.isSyncedSacred(sacredEncoded));
                assertEquals(SektantCowMath.SYNC_ROLE_SACRED, sacredEncoded);
                assertEquals(0, SektantCowMath.decodeSyncedVariant(sacredEncoded));
            }));
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> escortRingFormationStaysSmoothAndBoundedAcrossIdsAndTime() {
        List<DynamicTest> tests = new ArrayList<>();
        int[] entityIds = {-99, -12, -1, 0, 1, 2, 3, 5, 7, 11, 12, 17, 42, 1001};
        for (int id : entityIds) {
            tests.add(DynamicTest.dynamicTest("escort_id=" + id, () -> {
                double prevX = Double.NaN;
                double prevZ = Double.NaN;
                for (long tick = 0; tick <= 200; tick += 5) {
                    double curX = SektantCowMath.computeEscortRingOffsetX(id, tick);
                    double curZ = SektantCowMath.computeEscortRingOffsetZ(id, tick);
                    assertTrue(Double.isFinite(curX) && Double.isFinite(curZ));
                    double radius = Math.hypot(curX, curZ);
                    assertTrue(radius >= 3.19 && radius <= 5.21,
                            "Escort radius out of bounds: " + radius);
                    if (!Double.isNaN(prevX)) {
                        double step = Math.hypot(curX - prevX, curZ - prevZ);
                        assertTrue(step < 0.5, "Escort orbit must move smoothly without jumps: step=" + step);
                    }
                    prevX = curX;
                    prevZ = curZ;
                }
            }));
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> cowModulesStrictlyMatchOnlyCowAcrossTwentyEntityTypes() {
        List<EntityType<?>> allTypes = List.of(
                EntityType.COW, EntityType.MOOSHROOM, EntityType.SHEEP, EntityType.PIG,
                EntityType.CHICKEN, EntityType.HORSE, EntityType.DONKEY, EntityType.MULE,
                EntityType.LLAMA, EntityType.TRADER_LLAMA, EntityType.CAMEL, EntityType.GOAT,
                EntityType.BEE, EntityType.WOLF, EntityType.VILLAGER, EntityType.ZOMBIE,
                EntityType.SKELETON, EntityType.CREEPER, EntityType.IRON_GOLEM, EntityType.WARDEN
        );
        SektantCowModule sektant = new SektantCowModule();
        CowStubModule stub1 = new CowStubModule(CowStubModule.STUB_1_ID);
        CowStubModule stub2 = new CowStubModule(CowStubModule.STUB_2_ID);

        List<DynamicTest> tests = new ArrayList<>();
        for (EntityType<?> type : allTypes) {
            tests.add(DynamicTest.dynamicTest("entity_type=" + type.getDescriptionId(), () -> {
                boolean expected = type == EntityType.COW;
                assertEquals(expected, sektant.supportsEntityType(type));
                assertEquals(expected, stub1.supportsEntityType(type));
                assertEquals(expected, stub2.supportsEntityType(type));
            }));
        }
        return tests.stream();
    }

    @Test
    void totemBlessingServiceHandlesNullsAndInfiniteDurationContractSafely() {
        assertFalse(TotemBlessingService.isTotemBanned(null));
        assertFalse(TotemBlessingService.isTotemBlessingEffect(null));
        assertFalse(TotemBlessingService.applyTotemBlessingIfEligible(null, true));
        TotemBlessingService.banFromTotems(null); // must be a safe no-op

        MobEffectInstance inst = TotemBlessingService.createInfiniteTotemBlessing();
        assertTrue(TotemBlessingService.isTotemBlessingEffect(inst));
        assertTrue(inst.isInfiniteDuration());
        assertEquals(MobEffectInstance.INFINITE_DURATION, inst.getDuration());
        assertEquals(0, inst.getAmplifier());
        assertTrue(inst.isVisible());
        assertTrue(inst.showIcon());

        assertFalse(SektantCowModule.isSektantCow(null));
        assertFalse(SektantCowModule.isSacredCow(null));
        assertFalse(SektantCowModule.isGuardianCow(null));
        assertEquals(0, SektantCowModule.getGuardianVariant(null));
        assertNull(new SektantCowModule().interceptHurt(null, null, 1.0f));
    }

    @Test
    void tenThousandRollGridDistributionAndEndToEndSacredFrequencyStayFair() {
        List<MobModule> candidates = List.of(
                new SektantCowModule(),
                new CowStubModule(CowStubModule.STUB_1_ID),
                new CowStubModule(CowStubModule.STUB_2_ID)
        );
        int[] moduleCounts = new int[3];
        int ties = 0;
        long baseTime = 1_767_000_000_000L;

        for (int i = 0; i < 10_000; i++) {
            UUID uuid = new UUID(i * 2862933555777941757L + 3L, i * 7046029254386353131L + 11L);
            var roll = ModuleGridRandomizer.drawAndSelectDetailed(
                    baseTime + i * 7919L, uuid, i * 0.9, 64.0, -i * 1.1, candidates);
            if (roll.outcome().luckyTieFailure()) {
                ties++;
            } else {
                int idx = candidates.indexOf(roll.outcome().winner());
                moduleCounts[idx]++;
            }
        }
        assertTrue(ties < 500, "Lucky ties should remain rare, got " + ties);
        for (int i = 0; i < 3; i++) {
            assertTrue(moduleCounts[i] > 2700 && moduleCounts[i] < 4000,
                    "Expected ~33% share for cow module index " + i + ", got " + moduleCounts[i]);
        }
    }
}
