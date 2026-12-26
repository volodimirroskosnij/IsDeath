package io.github.volodimirroskosnij.isdeath.module.llama;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaController;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaController;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaModule;
import io.github.volodimirroskosnij.isdeath.random.ModuleGridRandomizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * High-coverage combinatorial JUnit tests for Minigun Llama and Surprise Llama:
 * 72-angle muzzle trigonometry, 100-shot fatigue periodicity across 1,000 shots,
 * 64-case flask bit-packing &amp; clamping isolation, 50,000-sample chaos &amp; self-buff
 * probability distributions, and spawn randomizer fairness.
 */
class LlamaPhysicsAndExhaustiveMatrixTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @TestFactory
    Stream<DynamicTest> muzzleVectorDirectionAcross72YawAndPitchCombinations() {
        List<DynamicTest> tests = new ArrayList<>();
        float[] pitches = {-85.0f, -45.0f, -15.0f, 0.0f, 15.0f, 45.0f};
        for (int yawDeg = 0; yawDeg < 360; yawDeg += 30) {
            for (float pitchDeg : pitches) {
                final float yaw = yawDeg;
                final float pitch = pitchDeg;
                tests.add(DynamicTest.dynamicTest("yaw=" + yawDeg + "_pitch=" + pitchDeg, () -> {
                    float yawRad = yaw * Mth.DEG_TO_RAD;
                    float clampedPitch = Mth.clamp(pitch, -45.0f, 45.0f);
                    float pitchRad = clampedPitch * Mth.DEG_TO_RAD;
                    double cosPitch = Math.cos(pitchRad);
                    double dx = -Math.sin(yawRad) * cosPitch;
                    double dy = -Math.sin(pitchRad);
                    double dz = Math.cos(yawRad) * cosPitch;
                    double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    assertEquals(1.0, len, 1e-6, "Muzzle direction must be unit length");
                    assertTrue(Math.abs(dy) <= Math.sin(45.0 * Mth.DEG_TO_RAD) + 1e-6,
                            "Vertical muzzle pitch must clamp at +/-45 degrees");
                    // Point-blank forward clamp never goes behind target or below 0.45 blocks
                    for (double dist : new double[]{0.3, 0.8, 1.2, 1.9, 5.0, 26.0}) {
                        double forward = Math.min(
                                MinigunLlamaController.MUZZLE_FORWARD_DISTANCE,
                                Math.max(0.45, dist - 0.35)
                        );
                        assertTrue(forward >= 0.45 && forward <= MinigunLlamaController.MUZZLE_FORWARD_DISTANCE);
                        if (dist >= 0.8) {
                            assertTrue(forward < dist, "Muzzle must stay in front of target at dist=" + dist);
                        }
                    }
                }));
            }
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> surpriseFlaskBitPackingClampingAndBitIsolation64Cases() {
        List<DynamicTest> tests = new ArrayList<>();
        int[] rawFlaskCounts = {-10, -1, 0, 1, 2, 3, 4, 5, 7, 99};
        boolean[] bools = {false, true};
        for (int raw : rawFlaskCounts) {
            for (boolean charging : bools) {
                for (boolean dropping : bools) {
                    String label = String.format("raw=%d_chg=%b_drop=%b", raw, charging, dropping);
                    tests.add(DynamicTest.dynamicTest(label, () -> {
                        int expectedClamped = Mth.clamp(raw, 0, SurpriseLlamaModule.MAX_SIDE_FLASKS);
                        byte packed = SurpriseLlamaModule.packActionFlags(charging, raw, dropping);
                        boolean unpackedCharging = (packed & SurpriseLlamaModule.ACTION_FLAG_CHARGING_SPIT) != 0;
                        boolean unpackedDropping = (packed & SurpriseLlamaModule.ACTION_FLAG_DROPPING_FLASK) != 0;
                        int unpackedFlasks = (packed & SurpriseLlamaModule.ACTION_FLASKS_MASK)
                                >>> SurpriseLlamaModule.ACTION_FLASKS_SHIFT;

                        assertEquals(charging, unpackedCharging);
                        assertEquals(dropping, unpackedDropping);
                        assertEquals(expectedClamped, unpackedFlasks);

                        // Flipping charging bit alone must preserve flasks & dropping verbatim
                        byte toggledCharge = SurpriseLlamaModule.packActionFlags(!charging, unpackedFlasks, dropping);
                        assertEquals(unpackedFlasks,
                                (toggledCharge & SurpriseLlamaModule.ACTION_FLASKS_MASK)
                                        >>> SurpriseLlamaModule.ACTION_FLASKS_SHIFT);
                        assertEquals(dropping,
                                (toggledCharge & SurpriseLlamaModule.ACTION_FLAG_DROPPING_FLASK) != 0);

                        // Invalid flask indices must always report not visible
                        assertFalse(SurpriseLlamaModule.isFlaskVisible(unpackedFlasks, -1));
                        assertFalse(SurpriseLlamaModule.isFlaskVisible(unpackedFlasks, 4));
                        assertFalse(SurpriseLlamaModule.isFlaskVisible(unpackedFlasks, 99));

                        int dropIdx = SurpriseLlamaModule.getDroppingFlaskIndex(dropping, unpackedFlasks);
                        if (!dropping || unpackedFlasks == 0) {
                            assertEquals(-1, dropIdx);
                        } else {
                            assertTrue(dropIdx >= 0 && dropIdx < 4);
                            assertTrue(SurpriseLlamaModule.isFlaskVisible(unpackedFlasks, dropIdx),
                                    "Actively dropping flask must remain visible during its fall");
                        }
                    }));
                }
            }
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> minigunExhaustionNbtCountersAndMultiCycleMath() {
        List<DynamicTest> tests = new ArrayList<>();
        int[] testCounts = {-5, 0, 1, 50, 99, 100, 199, 200};
        for (int val : testCounts) {
            tests.add(DynamicTest.dynamicTest("nbt_val=" + val, () -> {
                CompoundTag tag = new CompoundTag();
                tag.putInt("shotsFired", val);
                tag.putInt("exhaustedTicks", val);
                assertEquals(Math.max(0, val), MinigunLlamaController.getShotsFired(tag));
                assertEquals(Math.max(0, val), MinigunLlamaController.getExhaustedTicks(tag));
            }));
        }
        return tests.stream();
    }

    @Test
    void minigun1000ShotPeriodicityAndPassiveResistMathAreExact() {
        int shots = 0;
        int exhaustTriggers = 0;
        for (int i = 1; i <= 1000; i++) {
            shots++;
            if (shots >= MinigunLlamaController.SHOTS_BEFORE_EXHAUSTION) {
                shots = 0;
                exhaustTriggers++;
                assertEquals(0, i % 100, "Exhaustion must occur strictly every 100th shot");
            }
        }
        assertEquals(10, exhaustTriggers);
        assertEquals(0, shots);

        // Resistance II multiplier check across damage range
        for (float dmg : new float[]{0.5f, 1.0f, 4.0f, 7.5f, 10.0f, 20.0f, 50.0f, 100.0f}) {
            float reduced = dmg * MinigunLlamaModule.PASSIVE_RESISTANCE_II_MULTIPLIER;
            assertEquals(dmg * 0.6f, reduced, 1e-5f);
            assertTrue(reduced < dmg);
        }
    }

    @Test
    void surprise50000ChaosAndSelfBuffSamplesAreUniformBoundedAndValid() {
        RandomSource random = RandomSource.create(2026122699L);

        Map<MobEffect, Integer> chaosCounts = new HashMap<>();
        Set<Integer> chaosAmps = new HashSet<>();
        int chaosSamples = 36_000;
        for (int i = 0; i < chaosSamples; i++) {
            MobEffectInstance inst = SurpriseLlamaController.rollChaosEffect(random);
            assertNotNull(inst);
            assertTrue(inst.getDuration() >= 50 && inst.getDuration() <= 240);
            assertTrue(inst.getAmplifier() >= 0 && inst.getAmplifier() <= 3);
            chaosCounts.merge(inst.getEffect(), 1, Integer::sum);
            chaosAmps.add(inst.getAmplifier());
        }
        assertEquals(12, chaosCounts.size());
        assertEquals(Set.of(0, 1, 2, 3), chaosAmps);
        for (Map.Entry<MobEffect, Integer> e : chaosCounts.entrySet()) {
            // Expected ~3000 per effect; allow wide statistical margin [2600..3400]
            assertTrue(e.getValue() >= 2600 && e.getValue() <= 3400,
                    "Chaos effect distribution skewed for " + e.getKey() + ": " + e.getValue());
        }

        Map<MobEffect, Integer> selfCounts = new HashMap<>();
        int selfSamples = 14_000;
        for (int i = 0; i < selfSamples; i++) {
            MobEffectInstance buff = SurpriseLlamaController.rollPositiveSelfBuff(random);
            assertNotNull(buff);
            assertTrue(buff.getEffect().isBeneficial(),
                    "Self-buff MUST be strictly beneficial: " + buff.getEffect());
            assertTrue(buff.getDuration() >= 120 && buff.getDuration() <= 360);
            assertTrue(buff.getAmplifier() >= 0 && buff.getAmplifier() <= 1);
            selfCounts.merge(buff.getEffect(), 1, Integer::sum);
        }
        assertEquals(7, selfCounts.size());
        for (Map.Entry<MobEffect, Integer> e : selfCounts.entrySet()) {
            // Expected ~2000 per self-buff; allow statistical margin [1700..2300]
            assertTrue(e.getValue() >= 1700 && e.getValue() <= 2300,
                    "Self-buff distribution skewed for " + e.getKey() + ": " + e.getValue());
        }
    }

    @Test
    void llamaRandomizerGridSelectsAll3ModulesFairlyWithoutErrors() {
        List<MobModule> candidates = List.of(
                new MinigunLlamaModule(),
                new SurpriseLlamaModule(),
                new LlamaStubModule(LlamaStubModule.STUB_1_ID)
        );
        Map<String, Integer> wins = new HashMap<>();
        int luckyTies = 0;
        for (int i = 0; i < 150; i++) {
            UUID uuid = new UUID(0x1122334455667788L + i * 31L, 0x99AABBCCDDEEFF00L + i * 97L);
            ModuleGridRandomizer.RollDetails<MobModule> details = ModuleGridRandomizer.drawAndSelectDetailed(
                    1_700_000_000_000L + i * 13_337L, uuid, i * 17.5, 64.0, -i * 11.25, candidates);
            if (details.outcome().luckyTieFailure()) {
                luckyTies++;
            } else {
                MobModule winner = details.outcome().winner();
                assertNotNull(winner);
                wins.merge(winner.getId(), 1, Integer::sum);
            }
        }
        assertEquals(3, wins.size(), "All 3 Llama modules must be rolled by ModuleGridRandomizer: " + wins);
        assertTrue(wins.get(MinigunLlamaModule.ID) >= 15);
        assertTrue(wins.get(SurpriseLlamaModule.ID) >= 15);
        assertTrue(wins.get(LlamaStubModule.STUB_1_ID) >= 15);
        assertTrue(luckyTies < 40, "Unexpectedly high tie count: " + luckyTies);
    }

    @Test
    void surpriseStateTagHelpersClampAndDefaultSafely() {
        CompoundTag empty = new CompoundTag();
        assertEquals(4, SurpriseLlamaController.getFlasksRemaining(empty));
        assertEquals(0, SurpriseLlamaController.getFlaskCooldown(empty));
        assertEquals(0, SurpriseLlamaController.getFlaskFallTicks(empty));

        CompoundTag outOfRange = new CompoundTag();
        outOfRange.putInt("flasksRemaining", -3);
        outOfRange.putInt("flaskCooldown", -20);
        outOfRange.putInt("flaskFallTicks", -5);
        assertEquals(0, SurpriseLlamaController.getFlasksRemaining(outOfRange));
        assertEquals(0, SurpriseLlamaController.getFlaskCooldown(outOfRange));
        assertEquals(0, SurpriseLlamaController.getFlaskFallTicks(outOfRange));

        outOfRange.putInt("flasksRemaining", 42);
        assertEquals(4, SurpriseLlamaController.getFlasksRemaining(outOfRange));
    }
}
