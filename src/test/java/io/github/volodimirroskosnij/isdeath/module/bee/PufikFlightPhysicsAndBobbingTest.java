package io.github.volodimirroskosnij.isdeath.module.bee;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeController;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikFleeTinyBeesGoal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Exhaustive parameterized physics, spherical 3D flight, sub-tick bobbing phase-lock,
 * migration altitude clamp, flower taming RNG distribution, and action-flag bitmask tests
 * for {@link PufikBeeModule} and {@link PufikBeeController}.
 */
class PufikFlightPhysicsAndBobbingTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @TestFactory
    Stream<DynamicTest> spherical3DLookGridForwardAndReverseFlight() {
        List<DynamicTest> tests = new ArrayList<>();
        int[] pitches = {-90, -60, -30, 0, 30, 60, 90};
        for (int yaw = 0; yaw < 360; yaw += 30) {
            for (int pitch : pitches) {
                final int y = yaw;
                final int p = pitch;
                tests.add(DynamicTest.dynamicTest("yaw=" + y + "_pitch=" + p, () -> {
                    Vec3 fwd = PufikBeeController.computeFlightVelocity(y, p, 1.0f, 0.0f, false, Vec3.ZERO);
                    Vec3 rev = PufikBeeController.computeFlightVelocity(y, p, -1.0f, 0.0f, false, Vec3.ZERO);
                    assertFinite(fwd);
                    assertFinite(rev);

                    // Reverse from rest must be exact opposite of forward
                    assertEquals(-fwd.x, rev.x, 1e-6);
                    assertEquals(-fwd.y, rev.y, 1e-6);
                    assertEquals(-fwd.z, rev.z, 1e-6);

                    double yawRad = Math.toRadians(y);
                    double pitchRad = Math.toRadians(p);
                    Vec3 expectedDir = new Vec3(
                            -Math.sin(yawRad) * Math.cos(pitchRad),
                            -Math.sin(pitchRad),
                            Math.cos(yawRad) * Math.cos(pitchRad)
                    );
                    double speed = fwd.length();
                    assertTrue(speed > 0.15 && speed <= PufikBeeController.FLIGHT_CRUISE_SPEED + 1e-6,
                            "Forward speed out of range: " + speed);
                    double cosAngle = fwd.normalize().dot(expectedDir);
                    assertEquals(1.0, cosAngle, 1e-5, "Flight vector must align with 3D look direction");

                    if (p < 0) {
                        assertTrue(fwd.y > 0.0, "Looking up must produce positive vy");
                    } else if (p > 0) {
                        assertTrue(fwd.y < 0.0, "Looking down must produce negative vy");
                    } else {
                        assertEquals(0.0, fwd.y, 1e-6, "Horizontal look must produce zero vy");
                    }
                }));
            }
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> all18InputCombinationsRespectSpeedCapAndHoverStability() {
        List<DynamicTest> tests = new ArrayList<>();
        float[] inputs = {-1.0f, 0.0f, 1.0f};
        boolean[] bools = {false, true};
        for (float fwd : inputs) {
            for (float strafe : inputs) {
                for (boolean ascend : bools) {
                    String label = String.format("fwd=%.0f_strafe=%.0f_ascend=%b", fwd, strafe, ascend);
                    tests.add(DynamicTest.dynamicTest(label, () -> {
                        Vec3 vel = Vec3.ZERO;
                        for (int tick = 0; tick < 50; tick++) {
                            vel = PufikBeeController.computeFlightVelocity(
                                    127.5f, -22.5f, fwd, strafe, ascend, vel);
                            assertFinite(vel);
                            assertTrue(vel.length() <= PufikBeeController.FLIGHT_CRUISE_SPEED + 1e-5,
                                    "Speed cap exceeded for " + label + ": " + vel.length());
                        }
                        boolean anyKey = fwd != 0.0f || strafe != 0.0f || ascend;
                        if (anyKey) {
                            assertTrue(vel.length() > 0.25, "Expected steady-state movement for " + label);
                        } else {
                            assertEquals(Vec3.ZERO, vel, "Idle hover from zero must remain zero");
                        }

                        // Release keys and confirm monotonic decay to zero
                        double prev = vel.length();
                        for (int tick = 0; tick < 70; tick++) {
                            vel = PufikBeeController.computeFlightVelocity(127.5f, -22.5f, 0.0f, 0.0f, false, vel);
                            assertTrue(vel.length() <= prev + 1e-9);
                            prev = vel.length();
                        }
                        assertEquals(Vec3.ZERO, vel, "Releasing keys must damp completely to zero");
                    }));
                }
            }
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> subTickBobbingPhaseLockMatchesBeeModelWithinTwoMilliblocks() {
        List<DynamicTest> tests = new ArrayList<>();
        double modelScaleToBlocks = PufikBeeModule.SCALE / 16.0;
        for (int tick = 1; tick <= 60; tick++) {
            final int t = tick;
            tests.add(DynamicTest.dynamicTest("bob_phase_tick=" + t, () -> {
                // EntityRenderer lerps between previous tick's stored offset (t-1) and current tick's offset (t)
                double prevOffset = PufikBeeController.computeModelBobOffsetBlocks(t - 1, false);
                double currOffset = PufikBeeController.computeModelBobOffsetBlocks(t, false);
                for (int step = 0; step <= 10; step++) {
                    float partialTick = step / 10.0f;
                    double riderVisualBob = Mth.lerp(partialTick, prevOffset, currOffset);
                    // BeeModel.setupAnim uses ageInTicks = tickCount + partialTick -> delta = +cos(age * 0.18) * 0.9px
                    double beeVisualBob = Mth.cos((t + partialTick) * 0.18f) * 0.9f * modelScaleToBlocks;
                    double errorBlocks = Math.abs(riderVisualBob - beeVisualBob);
                    assertTrue(errorBlocks < 0.002,
                            "Rider bob desync at tick=" + t + " p=" + partialTick
                                    + ": rider=" + riderVisualBob + " bee=" + beeVisualBob
                                    + " err=" + errorBlocks);
                }

                // Verify sitting player's thighs sit ON TOP of Pufik's bare back (2.25) and 3D saddle (2.4375)
                // Player.getMyRidingOffset() = -0.35; PlayerRenderer (0.9375 scale) seated thigh bottom = +0.586
                double bareThighY = PufikBeeController.getBaseSeatOffsetBlocks(false) + currOffset - 0.35 + 0.586;
                double saddledThighY = PufikBeeController.getBaseSeatOffsetBlocks(true) + currOffset - 0.35 + 0.586;
                double beeBackY = 2.25 + currOffset;
                double saddleTopY = 2.4375 + currOffset;
                assertTrue(bareThighY >= beeBackY && bareThighY <= beeBackY + 0.08,
                        "Unsaddled rider thighs must rest on top of bare back: thigh=" + bareThighY
                                + " back=" + beeBackY);
                assertTrue(saddledThighY >= saddleTopY && saddledThighY <= saddleTopY + 0.08,
                        "Saddled rider thighs must rest on top of saddle cushion: thigh=" + saddledThighY
                                + " saddleTop=" + saddleTopY);
            }));
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> migrationAltitudeClampAcrossEntireWorldHeightRange() {
        List<DynamicTest> tests = new ArrayList<>();
        double prevAlt = Double.NEGATIVE_INFINITY;
        for (int surfaceY = -64; surfaceY <= 320; surfaceY += 8) {
            final int sy = surfaceY;
            double alt = PufikBeeController.computeMigrationAltitude(sy);
            final double previous = prevAlt;
            prevAlt = alt;
            tests.add(DynamicTest.dynamicTest("surfaceY=" + sy, () -> {
                assertTrue(alt >= PufikBeeController.MIGRATION_MIN_ALTITUDE - 1e-9
                                && alt <= PufikBeeController.MIGRATION_MAX_ALTITUDE + 1e-9,
                        "Migration altitude out of bounds: " + alt);
                assertTrue(alt >= previous - 1e-9, "Migration altitude must be monotonically non-decreasing");
            }));
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> actionFlagBitmask8StateTruthTable() {
        List<DynamicTest> tests = new ArrayList<>();
        boolean[] bools = {false, true};
        for (boolean tamed : bools) {
            for (boolean saddled : bools) {
                for (boolean staying : bools) {
                    String label = String.format("tamed=%b_saddled=%b_staying=%b", tamed, saddled, staying);
                    tests.add(DynamicTest.dynamicTest(label, () -> {
                        byte packed = PufikBeeController.packActionFlags(tamed, saddled, staying);
                        assertEquals(tamed, (packed & PufikBeeModule.ACTION_FLAG_TAMED) != 0);
                        assertEquals(saddled, (packed & PufikBeeModule.ACTION_FLAG_SADDLED) != 0);
                        assertEquals(staying, (packed & PufikBeeModule.ACTION_FLAG_STAYING) != 0);
                        // Ensure no upper bits leak
                        assertEquals(0, packed & ~(PufikBeeModule.ACTION_FLAG_TAMED
                                | PufikBeeModule.ACTION_FLAG_SADDLED
                                | PufikBeeModule.ACTION_FLAG_STAYING));
                    }));
                }
            }
        }
        return tests.stream();
    }

    @Test
    void flowerTamingDistributionCoversAllValues1Through10Uniformly() {
        int[] counts = new int[11];
        RandomSource random = RandomSource.create(20261226L);
        int samples = 2000;
        for (int i = 0; i < samples; i++) {
            int req = PufikBeeController.rollFlowersRequired(random);
            assertTrue(req >= 1 && req <= 10, "Out-of-range taming flower roll: " + req);
            counts[req]++;
        }
        for (int value = 1; value <= 10; value++) {
            assertTrue(counts[value] >= 120 && counts[value] <= 290,
                    "Unexpected skew for flower count " + value + ": " + counts[value] + " / " + samples);
        }
    }

    @TestFactory
    Stream<DynamicTest> fleeDirectionPushesDirectlyAwayAcross8DirectionsAndWeightsCloserThreats() {
        List<DynamicTest> tests = new ArrayList<>();
        double[][] offsets = {
                {5, 0}, {5, 5}, {0, 5}, {-5, 5},
                {-5, 0}, {-5, -5}, {0, -5}, {5, -5}
        };
        for (int i = 0; i < offsets.length; i++) {
            double ox = offsets[i][0];
            double oz = offsets[i][1];
            tests.add(DynamicTest.dynamicTest("flee_from_" + ox + "_" + oz, () -> {
                Vec3 pufik = new Vec3(10.0, 80.0, 10.0);
                Vec3 threat = new Vec3(10.0 + ox, 80.0, 10.0 + oz);
                Vec3 dir = PufikFleeTinyBeesGoal.computeFleeDirection(pufik, List.of(threat), 80.0);
                assertFinite(dir);
                assertEquals(1.0, dir.length(), 1e-5, "Flee direction must be unit vector");
                // Horizontal component must point strictly opposite the threat
                double dot = dir.x * (-ox) + dir.z * (-oz);
                assertTrue(dot > 0.5, "Must flee strictly away from threat: dir=" + dir);
                assertTrue(dir.y > 0.1, "Must gain gentle altitude below sky cap: dir=" + dir);
            }));
        }

        tests.add(DynamicTest.dynamicTest("flee_weights_closer_threat_and_clamps_at_sky_cap", () -> {
            Vec3 pufik = new Vec3(0.0, 190.0, 0.0);
            // Very close threat at +X (dist 1.5), far threat at -X (dist 15) -> must flee toward -X
            Vec3 dir = PufikFleeTinyBeesGoal.computeFleeDirection(
                    pufik,
                    List.of(new Vec3(1.5, 190.0, 0.0), new Vec3(-15.0, 190.0, 0.0)),
                    190.0
            );
            assertFinite(dir);
            assertTrue(dir.x < -0.5, "Closer threat on +X must dominate flee vector toward -X: " + dir);
            assertTrue(dir.y <= 0.01, "Above sky ceiling must not keep climbing: " + dir);
        }));

        tests.add(DynamicTest.dynamicTest("flee_degenerate_zero_distance_and_empty", () -> {
            assertEquals(Vec3.ZERO, PufikFleeTinyBeesGoal.computeFleeDirection(Vec3.ZERO, List.of(), 80.0));
            Vec3 samePos = PufikFleeTinyBeesGoal.computeFleeDirection(Vec3.ZERO, List.of(Vec3.ZERO), 80.0);
            assertFinite(samePos);
            assertEquals(1.0, samePos.length(), 1e-5);
        }));
        return tests.stream();
    }

    private static void assertFinite(Vec3 v) {
        assertTrue(Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z), "Non-finite Vec3: " + v);
    }
}
