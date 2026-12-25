package io.github.volodimirroskosnij.isdeath.module.camel.kamikaze;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class KamikazeModuleTest {

    @Test
    void constantsMatchSpecification() {
        assertEquals(1.0, KamikazeController.KAMIKAZE_MAX_HEALTH, 1e-6);
        assertEquals(20.0, KamikazeController.DETECTION_RANGE, 1e-6);
        assertEquals(2.5, KamikazeController.DETONATE_CONTACT_RANGE, 1e-6);
        assertEquals(5, KamikazeExplosionHelper.SLEEPING_EXPLOSION_COUNT);
        assertEquals(4.0f, KamikazeExplosionHelper.SLEEPING_EXPLOSION_POWER, 1e-6f);
        assertEquals(10, KamikazeExplosionHelper.ACTIVE_EXPLOSION_COUNT);
        assertEquals(6.0f, KamikazeExplosionHelper.ACTIVE_EXPLOSION_POWER, 1e-6f);
    }

    @Test
    void clusterOffsetsProduceExactCountsCenteredAtOriginWithFiniteValues() {
        List<Vec3> sleeping = KamikazeExplosionHelper.computeClusterOffsets(false);
        assertEquals(5, sleeping.size());
        assertEquals(Vec3.ZERO, sleeping.get(0));
        for (int i = 1; i < sleeping.size(); i++) {
            Vec3 v = sleeping.get(i);
            assertFinite(v);
            double horiz = Math.hypot(v.x, v.z);
            assertEquals(KamikazeExplosionHelper.SLEEPING_CLUSTER_RADIUS, horiz, 1e-4);
        }

        List<Vec3> active = KamikazeExplosionHelper.computeClusterOffsets(true);
        assertEquals(10, active.size());
        assertEquals(Vec3.ZERO, active.get(0));
        for (int i = 1; i < active.size(); i++) {
            Vec3 v = active.get(i);
            assertFinite(v);
            double horiz = Math.hypot(v.x, v.z);
            assertTrue(horiz > 0.5 && horiz <= KamikazeExplosionHelper.ACTIVE_CLUSTER_RADIUS + 1e-4,
                    "Unexpected active cluster offset radius: " + horiz);
        }
    }

    @Test
    void ballisticLeapVelocityReachesTargetsAcrossDetectionRange() {
        Vec3 from = new Vec3(0.5, 64.0, 0.5);
        for (double dist : new double[] {2.0, 4.0, 8.0, 12.0, 16.0, 20.0}) {
            Vec3 to = new Vec3(0.5 + dist, 64.0, 0.5);
            Vec3 vel = KamikazeController.computeLeapVelocity(from, to);
            assertFinite(vel);
            assertTrue(vel.x > 0.0, "Expected forward horizontal velocity for dist=" + dist);
            assertTrue(vel.y >= 0.42, "Expected upward arc for dist=" + dist + ", got vy=" + vel.y);

            Vec3 landing = simulateDiscreteFlight(from, vel, to.y);
            double error = Math.abs(landing.x - to.x);
            assertTrue(error <= 1.5,
                    "Leap landing error too large for dist=" + dist + ": landedX=" + landing.x + ", error=" + error);
        }
    }

    @Test
    void ballisticLeapHandlesAll360DegreeAnglesAndZeroDistanceSafely() {
        Vec3 from = new Vec3(10.5, 70.0, -5.5);

        // Zero distance (same point) must never produce NaN/Infinity
        Vec3 samePoint = KamikazeController.computeLeapVelocity(from, from);
        assertFinite(samePoint);
        assertEquals(0.0, samePoint.x, 1e-9);
        assertEquals(0.0, samePoint.z, 1e-9);
        assertTrue(samePoint.y >= 0.42 && samePoint.y <= 1.25);

        // Full 360-degree sweep every 15 degrees at dist = 12.0
        double dist = 12.0;
        for (int deg = 0; deg < 360; deg += 15) {
            double rad = Math.toRadians(deg);
            Vec3 to = new Vec3(from.x + Math.cos(rad) * dist, from.y, from.z + Math.sin(rad) * dist);
            Vec3 vel = KamikazeController.computeLeapVelocity(from, to);
            assertFinite(vel);

            Vec3 landing = simulateDiscreteFlight(from, vel, to.y);
            double horizError = Math.hypot(landing.x - to.x, landing.z - to.z);
            assertTrue(horizError <= 1.5,
                    "360-degree sweep landing error too large at deg=" + deg + ": error=" + horizError);
        }
    }

    @Test
    void ballisticLeapHandlesUphillAndDownhillElevationChanges() {
        Vec3 from = new Vec3(0.5, 64.0, 0.5);

        // Uphill targets (+2, +4, +6 blocks higher at dist=9)
        for (double dy : new double[] {2.0, 4.0, 6.0}) {
            Vec3 to = new Vec3(from.x + 9.0, from.y + dy, from.z);
            Vec3 vel = KamikazeController.computeLeapVelocity(from, to);
            assertFinite(vel);
            assertTrue(vel.y > 0.55 && vel.y <= 1.25, "Expected boosted upward vy for uphill dy=" + dy + ", got " + vel.y);

            // Confirm apex clears target elevation
            double peakY = simulatePeakY(from, vel);
            assertTrue(peakY >= to.y - 0.5,
                    "Uphill leap apex too low for dy=" + dy + ": peakY=" + peakY + " targetY=" + to.y);
        }

        // Downhill targets (-3, -6, -10 blocks lower at dist=11)
        for (double dy : new double[] {-3.0, -6.0, -10.0}) {
            Vec3 to = new Vec3(from.x + 11.0, from.y + dy, from.z);
            Vec3 vel = KamikazeController.computeLeapVelocity(from, to);
            assertFinite(vel);
            assertTrue(vel.x > 0.0, "Expected forward velocity for downhill dy=" + dy);
            assertTrue(vel.y >= 0.42 && vel.y <= 1.25, "Expected bounded vy for downhill dy=" + dy + ", got " + vel.y);
        }
    }

    @Test
    void flatLeapActivatesOnSameYAndComputesStraightHorizontalVelocity() {
        Vec3 from = new Vec3(0.5, 64.0, 0.5);
        assertTrue(KamikazeController.isFlatLeap(from, new Vec3(16.5, 64.0, 0.5)));
        assertTrue(KamikazeController.isFlatLeap(from, new Vec3(10.5, 65.0, 0.5)));
        assertTrue(KamikazeController.isFlatLeap(from, new Vec3(10.5, 63.0, 0.5)));
        assertFalse(KamikazeController.isFlatLeap(from, new Vec3(10.5, 68.0, 0.5)));
        assertFalse(KamikazeController.isFlatLeap(from, new Vec3(10.5, 58.0, 0.5)));

        for (int deg = 0; deg < 360; deg += 30) {
            double rad = Math.toRadians(deg);
            Vec3 to = new Vec3(from.x + Math.cos(rad) * 16.0, from.y, from.z + Math.sin(rad) * 16.0);
            Vec3 vel = KamikazeController.computeFlatLeapVelocity(from, to);
            assertFinite(vel);
            assertEquals(0.0, vel.y, 1e-9, "Same-Y flat leap must have zero vertical arc velocity");
            assertEquals(KamikazeController.FLAT_LEAP_SPEED, Math.hypot(vel.x, vel.z), 1e-6);
        }
    }

    @Test
    void geckoLibKamikazeAssetsAndThreeAnimationsAreValid() throws IOException {
        Path clientRes = Path.of("src/client/resources/assets/isdeath");
        Path geoPath = clientRes.resolve("geo/entity/kamikaze_camel.geo.json");
        Path animPath = clientRes.resolve("animations/entity/kamikaze_camel.animation.json");
        Path texPath = clientRes.resolve("textures/entity/camel/kamikaze_camel.png");
        Path glowPath = clientRes.resolve("textures/entity/camel/kamikaze_camel_glowmask.png");

        assertTrue(Files.isRegularFile(geoPath), "Missing GeckoLib geo JSON: " + geoPath);
        assertTrue(Files.isRegularFile(animPath), "Missing GeckoLib animation JSON: " + animPath);
        assertTrue(Files.isRegularFile(texPath), "Missing diffuse texture: " + texPath);
        assertTrue(Files.isRegularFile(glowPath), "Missing AutoGlowing glowmask: " + glowPath);

        JsonObject geoRoot = JsonParser.parseString(Files.readString(geoPath, StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals("1.12.0", geoRoot.get("format_version").getAsString());
        assertTrue(geoRoot.getAsJsonArray("minecraft:geometry").size() >= 1);

        JsonObject animRoot = JsonParser.parseString(Files.readString(animPath, StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals("1.8.0", animRoot.get("format_version").getAsString());
        JsonObject animations = animRoot.getAsJsonObject("animations");
        assertNotNull(animations);
        assertTrue(animations.has("animation.kamikaze_camel.sleep"), "Missing sleep animation");
        assertTrue(animations.has("animation.kamikaze_camel.flight"), "Missing flight animation");
        assertTrue(animations.has("animation.kamikaze_camel.anger"), "Missing anger animation");

        BufferedImage diffuse = ImageIO.read(texPath.toFile());
        BufferedImage glow = ImageIO.read(glowPath.toFile());
        assertNotNull(diffuse);
        assertNotNull(glow);
        assertEquals(128, diffuse.getWidth());
        assertEquals(256, diffuse.getHeight());
        assertEquals(diffuse.getWidth(), glow.getWidth());
        assertEquals(diffuse.getHeight(), glow.getHeight());
    }

    private static Vec3 simulateDiscreteFlight(Vec3 from, Vec3 vel, double targetY) {
        double x = from.x;
        double y = from.y;
        double z = from.z;
        double vx = vel.x;
        double vy = vel.y;
        double vz = vel.z;
        for (int tick = 0; tick < 60; tick++) {
            x += vx;
            y += vy;
            z += vz;
            vx *= 0.91;
            vz *= 0.91;
            vy = (vy - 0.08) * 0.98;
            if (tick > 2 && y <= targetY) {
                break;
            }
        }
        return new Vec3(x, y, z);
    }

    private static double simulatePeakY(Vec3 from, Vec3 vel) {
        double y = from.y;
        double vy = vel.y;
        double peak = y;
        for (int tick = 0; tick < 60; tick++) {
            y += vy;
            peak = Math.max(peak, y);
            vy = (vy - 0.08) * 0.98;
            if (vy < 0.0) {
                break;
            }
        }
        return peak;
    }

    private static void assertFinite(Vec3 v) {
        assertFalse(Double.isNaN(v.x) || Double.isInfinite(v.x), "Non-finite x: " + v);
        assertFalse(Double.isNaN(v.y) || Double.isInfinite(v.y), "Non-finite y: " + v);
        assertFalse(Double.isNaN(v.z) || Double.isInfinite(v.z), "Non-finite z: " + v);
    }
}
