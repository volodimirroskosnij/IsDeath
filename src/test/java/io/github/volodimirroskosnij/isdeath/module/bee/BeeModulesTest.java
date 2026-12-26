package io.github.volodimirroskosnij.isdeath.module.bee;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeController;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeController;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinySwarmHiveManager;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link TinyBeeModule}, {@link TinyBeeController}, {@link TinySwarmHiveManager},
 * {@link PufikBeeModule}, and {@link PufikBeeController} (3D flight, synced bobbing, taming,
 * sky migration altitude, and action flags).
 */
class BeeModulesTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void tinyBeeConstantsHiveLimitsAndModuleContractMatchSpec() {
        TinyBeeModule tiny = new TinyBeeModule();
        assertEquals("tiny", tiny.getId());
        assertEquals(0.35f, TinyBeeModule.SCALE, 1e-6f);
        assertEquals(2.0, TinyBeeModule.MAX_HEALTH, 1e-6);
        assertEquals(1.0, TinyBeeModule.SPEED_MULTIPLIER_BONUS, 1e-6);
        assertEquals(25, TinySwarmHiveManager.MAX_SWARM_SIZE);
        assertEquals(28.0, TinySwarmHiveManager.HIVE_LEASH_RADIUS, 1e-6);
        assertTrue(tiny.supportsEntityType(EntityType.BEE));
        assertFalse(tiny.supportsEntityType(EntityType.ZOMBIE));
        assertTrue(tiny.preventsBeeStingLoss(null));
        assertTrue(tiny.preventsBeeHiveEntry(null));
        assertFalse(tiny.blocksTargetAcquisition(null));
        assertFalse(tiny.isImmuneToTinyBeeConversion(null));
        assertEquals(0.35f, tiny.getWidthScale(null), 1e-6f);
        assertEquals(0.35f, tiny.getHeightScale(null), 1e-6f);
        assertEquals(0.35f, tiny.getShadowScale(null), 1e-6f);

        assertEquals(0, TinyBeeController.computePoisonDurationTicks(Difficulty.PEACEFUL));
        assertEquals(TinyBeeController.POISON_DURATION_TICKS_DEFAULT,
                TinyBeeController.computePoisonDurationTicks(Difficulty.EASY));
        assertEquals(TinyBeeController.POISON_DURATION_TICKS_DEFAULT,
                TinyBeeController.computePoisonDurationTicks(Difficulty.NORMAL));
        assertEquals(TinyBeeController.POISON_DURATION_TICKS_HARD,
                TinyBeeController.computePoisonDurationTicks(Difficulty.HARD));
        assertFalse(TinyBeeController.isBypassingUndeadPoisonImmunity());

        UUID swarmId = UUID.fromString("12345678-1234-5678-9abc-def012345678");
        Vec3 driftA = TinySwarmHiveManager.computePackDriftDirection(swarmId, 0L);
        Vec3 driftB = TinySwarmHiveManager.computePackDriftDirection(swarmId, 50L);
        assertEquals(driftA, driftB, "Pack drift should stay coherent within one phase window");
        assertEquals(0.0, driftA.y, 1e-6);
        assertEquals(1.0, driftA.horizontalDistance(), 1e-6);
    }

    @Test
    void pufikBeeConstantsAndModuleContractMatchSpec() {
        PufikBeeModule pufik = new PufikBeeModule();
        assertEquals("pufik", pufik.getId());
        assertEquals(4.0f, PufikBeeModule.SCALE, 1e-6f);
        assertEquals(300.0, PufikBeeModule.MAX_HEALTH, 1e-6);
        assertTrue(pufik.supportsEntityType(EntityType.BEE));
        assertFalse(pufik.supportsEntityType(EntityType.CAMEL));
        assertTrue(pufik.blocksTargetAcquisition(null));
        assertTrue(pufik.preventsBeeHiveEntry(null));
        assertTrue(pufik.preventsFallDamage(null));
        assertTrue(pufik.isImmuneToTinyBeeConversion(null));
        assertEquals(4.0f, pufik.getWidthScale(null), 1e-6f);
        assertEquals(4.0f, pufik.getHeightScale(null), 1e-6f);
        assertEquals(4.0f, pufik.getShadowScale(null), 1e-6f);
    }

    @Test
    void pufikModelBobOffsetMatchesBeeModelAndZeroesWhenGrounded() {
        assertEquals(0.0, PufikBeeController.computeModelBobOffsetBlocks(15, true), 1e-9);
        double minObserved = Double.POSITIVE_INFINITY;
        double maxObserved = Double.NEGATIVE_INFINITY;
        for (int tick = 0; tick < 120; tick++) {
            double actual = PufikBeeController.computeModelBobOffsetBlocks(tick, false);
            double expected = Mth.cos((tick + 1) * 0.18f) * 0.9f * (4.0 / 16.0);
            assertEquals(expected, actual, 1e-6, "Bob offset mismatch at tick=" + tick);
            minObserved = Math.min(minObserved, actual);
            maxObserved = Math.max(maxObserved, actual);
        }
        assertTrue(minObserved < -0.21 && maxObserved > 0.21,
                "Expected full +/-0.225 block oscillation, got [" + minObserved + ", " + maxObserved + "]");
    }

    @Test
    void pufikTamingFlowerRangeMigrationAltitudeAndActionFlagsAreValid() {
        RandomSource random = RandomSource.create(42L);
        int minRolled = Integer.MAX_VALUE;
        int maxRolled = Integer.MIN_VALUE;
        for (int i = 0; i < 400; i++) {
            int req = PufikBeeController.rollFlowersRequired(random);
            assertTrue(req >= 1 && req <= 10, "Flowers required out of [1, 10]: " + req);
            minRolled = Math.min(minRolled, req);
            maxRolled = Math.max(maxRolled, req);
        }
        assertEquals(1, minRolled, "Expected minimum 1 flower to be rollable");
        assertEquals(10, maxRolled, "Expected maximum 10 flowers to be rollable");

        assertEquals(PufikBeeController.MIGRATION_MIN_ALTITUDE,
                PufikBeeController.computeMigrationAltitude(40), 1e-6);
        assertEquals(142.0, PufikBeeController.computeMigrationAltitude(100), 1e-6);
        assertEquals(PufikBeeController.MIGRATION_MAX_ALTITUDE,
                PufikBeeController.computeMigrationAltitude(220), 1e-6);

        byte flagsNone = PufikBeeController.packActionFlags(false, false, false);
        byte flagsTamedOnly = PufikBeeController.packActionFlags(true, false, false);
        byte flagsAll = PufikBeeController.packActionFlags(true, true, true);
        assertEquals(0, flagsNone);
        assertEquals(PufikBeeModule.ACTION_FLAG_TAMED, flagsTamedOnly);
        assertTrue((flagsAll & PufikBeeModule.ACTION_FLAG_TAMED) != 0);
        assertTrue((flagsAll & PufikBeeModule.ACTION_FLAG_SADDLED) != 0);
        assertTrue((flagsAll & PufikBeeModule.ACTION_FLAG_STAYING) != 0);
        assertEquals(0, flagsTamedOnly & PufikBeeModule.ACTION_FLAG_SADDLED);
    }

    @Test
    void pufikFlightFollows3DLookPitchAndSpaceAscentAndHoversSmoothly() {
        // Horizontal forward flight across 360-degree yaw sweep
        for (int deg = 0; deg < 360; deg += 30) {
            Vec3 vel = PufikBeeController.computeFlightVelocity(deg, 0.0f, 1.0f, 0.0f, false, Vec3.ZERO);
            assertFinite(vel);
            assertEquals(0.0, vel.y, 1e-6, "Level look must keep vy=0 at yaw=" + deg);
            double expectedX = -Math.sin(Math.toRadians(deg));
            double expectedZ = Math.cos(Math.toRadians(deg));
            double dot = (vel.x * expectedX + vel.z * expectedZ) / vel.horizontalDistance();
            assertEquals(1.0, dot, 1e-5, "Forward velocity must align with yaw=" + deg);
        }

        // Looking upward (-60 deg pitch) + W ascends
        Vec3 climb = PufikBeeController.computeFlightVelocity(0.0f, -60.0f, 1.0f, 0.0f, false, Vec3.ZERO);
        assertTrue(climb.y > 0.15 && climb.z > 0.05, "Looking up + W must climb forward: " + climb);

        // Looking downward (+60 deg pitch) + W descends
        Vec3 dive = PufikBeeController.computeFlightVelocity(0.0f, 60.0f, 1.0f, 0.0f, false, Vec3.ZERO);
        assertTrue(dive.y < -0.15 && dive.z > 0.05, "Looking down + W must dive forward: " + dive);

        // Space while hovering lifts purely vertically
        Vec3 lift = PufikBeeController.computeFlightVelocity(45.0f, 0.0f, 0.0f, 0.0f, true, Vec3.ZERO);
        assertEquals(0.0, lift.x, 1e-6);
        assertEquals(0.0, lift.z, 1e-6);
        assertTrue(lift.y > 0.15, "Space while hovering must lift purely upward: " + lift);

        // Strafe left (A: xxa = +1) stays horizontal perpendicular to facing
        Vec3 strafeLeft = PufikBeeController.computeFlightVelocity(0.0f, 35.0f, 0.0f, 1.0f, false, Vec3.ZERO);
        assertEquals(0.0, strafeLeft.y, 1e-6, "Strafe must remain horizontal");
        assertTrue(strafeLeft.x > 0.1 && Math.abs(strafeLeft.z) < 1e-6, "Strafe left at yaw=0 must go +X");

        // Combined W + A + Space speed never exceeds cruise cap even at steady state
        Vec3 vel = Vec3.ZERO;
        for (int tick = 0; tick < 40; tick++) {
            vel = PufikBeeController.computeFlightVelocity(37.0f, -30.0f, 1.0f, 1.0f, true, vel);
            assertFinite(vel);
            assertTrue(vel.length() <= PufikBeeController.FLIGHT_CRUISE_SPEED + 1e-5,
                    "Combined inputs exceeded cruise cap: " + vel.length());
        }

        // Releasing all keys smoothly damps to zero hover
        double prevSpeed = vel.length();
        for (int tick = 0; tick < 60; tick++) {
            vel = PufikBeeController.computeFlightVelocity(37.0f, -30.0f, 0.0f, 0.0f, false, vel);
            assertTrue(vel.length() <= prevSpeed + 1e-9, "Hover damping must decrease speed monotonically");
            prevSpeed = vel.length();
        }
        assertEquals(Vec3.ZERO, vel, "Releasing keys must settle to zero hover");
    }

    private static void assertFinite(Vec3 v) {
        assertTrue(Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z), "Non-finite Vec3: " + v);
    }
}
