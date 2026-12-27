package io.github.volodimirroskosnij.isdeath.module.bee;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeController;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikCargoHelper;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikChestSide;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Exhaustive unit tests for Pufik Bee's compact wing-safe side-chest geometry, lid open/close
 * animation physics, strict side-locked placement, 360-degree OBB raycasting, action-flag bitmasks,
 * 15%-per-chest flight speed scaling, vanilla titles, and NBT inventory persistence.
 */
class PufikCargoChestTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void bitPackingAndVanillaTitlesWorkAcrossAllValidChestCounts() {
        for (int left = 0; left <= 2; left++) {
            for (int right = 0; right <= 2; right++) {
                int packed = PufikCargoHelper.packChestCounts(left, right);
                assertEquals(left, PufikCargoHelper.unpackLeftChests(packed));
                assertEquals(right, PufikCargoHelper.unpackRightChests(packed));
            }
        }
        int clamped = PufikCargoHelper.packChestCounts(-4, 99);
        assertEquals(0, PufikCargoHelper.unpackLeftChests(clamped));
        assertEquals(2, PufikCargoHelper.unpackRightChests(clamped));

        assertEquals(0, PufikCargoHelper.computeSlotCount(0));
        assertEquals(27, PufikCargoHelper.computeSlotCount(1));
        assertEquals(54, PufikCargoHelper.computeSlotCount(2));
        assertEquals(54, PufikCargoHelper.computeSlotCount(5));

        // Clean vanilla Minecraft chest titles (no overflowing custom Pufik/side text)
        assertEquals("container.chest", PufikChestSide.LEFT.getTitleKey(1));
        assertEquals("container.chestDouble", PufikChestSide.LEFT.getTitleKey(2));
        assertEquals("container.chest", PufikChestSide.RIGHT.getTitleKey(1));
        assertEquals("container.chestDouble", PufikChestSide.RIGHT.getTitleKey(2));
    }

    @Test
    void all32ActionFlagCombinationsIncludingChestOpenStatesNeverCollide() {
        boolean[] bools = {false, true};
        for (boolean tamed : bools) {
            for (boolean saddled : bools) {
                for (boolean staying : bools) {
                    for (boolean leftOpen : bools) {
                        for (boolean rightOpen : bools) {
                            byte flags = PufikBeeController.packActionFlags(
                                    tamed, saddled, staying, leftOpen, rightOpen);
                            assertEquals(tamed, (flags & PufikBeeModule.ACTION_FLAG_TAMED) != 0);
                            assertEquals(saddled, (flags & PufikBeeModule.ACTION_FLAG_SADDLED) != 0);
                            assertEquals(staying, (flags & PufikBeeModule.ACTION_FLAG_STAYING) != 0);
                            assertEquals(leftOpen, (flags & PufikBeeModule.ACTION_FLAG_LEFT_CHEST_OPEN) != 0);
                            assertEquals(rightOpen, (flags & PufikBeeModule.ACTION_FLAG_RIGHT_CHEST_OPEN) != 0);
                        }
                    }
                }
            }
        }
    }

    @Test
    void compactSideChestsNeverIntersectFlappingBeeWingsWhenClosedOrWideOpen() {
        // Vanilla BeeModel wing pivot: x = ±1.5, y = -4.0 (Y points DOWN in EntityModel!), max flap = ±27°
        double wingPivotX = 1.5;
        double wingPivotY = -4.0;
        double maxWingRad = Math.PI * 0.15; // Exact BeeModel.setupAnim amplitude (27 deg)

        double innerX = PufikCargoHelper.MODEL_CHEST_INNER_X;
        double depthX = PufikCargoHelper.MODEL_CHEST_DEPTH_X;
        double hingeY = PufikCargoHelper.MODEL_CHEST_TOP_Y + PufikCargoHelper.MODEL_CHEST_LID_HEIGHT_Y;
        double lidHeight = PufikCargoHelper.MODEL_CHEST_LID_HEIGHT_Y;

        // Sweep every lid opening progress from 0.0 (closed) to 1.0 (75 deg open)
        for (int step = 0; step <= 20; step++) {
            float progress = step / 20.0f;
            float leftAngle = PufikCargoHelper.computeLidAngleRadians(progress, PufikChestSide.LEFT);
            double cos = Math.cos(leftAngle);
            double sin = Math.sin(leftAngle);

            // Check all 4 cross-section corners of the rotating lid in EntityModel (X, Y) space
            double[][] lidLocalCorners = {
                    {0.0, -lidHeight},
                    {depthX, -lidHeight},
                    {depthX, 0.0},
                    {0.0, 0.0}
            };
            for (double[] corner : lidLocalCorners) {
                double rx = innerX + corner[0] * cos - corner[1] * sin;
                double ry = hingeY + corner[0] * sin + corner[1] * cos;
                double distFromWingPivot = Math.max(0.0, rx - wingPivotX);
                double lowestWingYAtX = wingPivotY + distFromWingPivot * Math.sin(maxWingRad);

                // In EntityModel Y-down coordinates, ry > lowestWingYAtX means strictly BELOW the wing!
                assertTrue(ry > lowestWingYAtX + 0.5,
                        "Lid corner clipped wing sweep at progress=" + progress
                                + ": corner=(" + rx + "," + ry + ") lowestWingY=" + lowestWingYAtX);
            }
        }
    }

    @Test
    void lidAnimationOpensAndClosesSmoothlyOverTenTicksWithExactMirrorSymmetry() {
        // 1. Monotonic open 0.0 -> 1.0 over 10 ticks
        float p = 0.0f;
        float prevLeft = 0.0f;
        for (int tick = 1; tick <= 10; tick++) {
            float next = PufikCargoHelper.stepLidProgress(p, true, 1.0f);
            assertTrue(next > p, "Progress must strictly increase while opening at tick=" + tick);
            float leftRad = PufikCargoHelper.computeLidAngleRadians(next, PufikChestSide.LEFT);
            float rightRad = PufikCargoHelper.computeLidAngleRadians(next, PufikChestSide.RIGHT);
            assertTrue(leftRad < prevLeft, "Left lid must swing strictly more negative while opening");
            assertEquals(-leftRad, rightRad, 1e-6f, "Left and right lids must be exact mirror images");
            prevLeft = leftRad;
            p = next;
        }
        assertEquals(1.0f, p, 1e-6f);
        assertEquals(
                -Math.toRadians(PufikCargoHelper.MAX_LID_OPEN_ANGLE_DEG),
                PufikCargoHelper.computeLidAngleRadians(p, PufikChestSide.LEFT),
                1e-5
        );

        // 2. Mid-way reversal (close 4 ticks -> reopen 2 ticks -> close fully to 0.0)
        p = PufikCargoHelper.stepLidProgress(p, false, 2.0f);
        p = PufikCargoHelper.stepLidProgress(p, false, 2.0f);
        assertEquals(0.6f, p, 1e-5f);
        p = PufikCargoHelper.stepLidProgress(p, true, 1.5f);
        assertEquals(0.75f, p, 1e-5f);

        for (int tick = 0; tick < 10; tick++) {
            p = PufikCargoHelper.stepLidProgress(p, false, 1.0f);
        }
        assertEquals(0.0f, p, 1e-6f);
        assertEquals(0.0f, PufikCargoHelper.computeLidAngleRadians(0.0f, PufikChestSide.LEFT), 1e-6f);
        assertEquals(0.0f, PufikCargoHelper.computeLidAngleRadians(0.0f, PufikChestSide.RIGHT), 1e-6f);

        // 3. Large frame lag dt or negative dt stays safely bounded
        float lagStep = PufikCargoHelper.stepLidProgress(0.0f, true, 50.0f);
        assertTrue(lagStep > 0.0f && lagStep <= 0.25f, "Lag spike dt must be clamped smoothly: " + lagStep);
        assertEquals(0.4f, PufikCargoHelper.stepLidProgress(0.4f, true, -5.0f), 1e-6f);
    }

    @Test
    void cargoSpeedMultiplierScalesLinearlyMinus15PercentPerChestAndSlowsFlight() {
        assertEquals(1.00, PufikCargoHelper.computeChestSpeedMultiplier(0), 1e-6);
        assertEquals(0.85, PufikCargoHelper.computeChestSpeedMultiplier(1), 1e-6);
        assertEquals(0.70, PufikCargoHelper.computeChestSpeedMultiplier(2), 1e-6);
        assertEquals(0.55, PufikCargoHelper.computeChestSpeedMultiplier(3), 1e-6);
        assertEquals(0.40, PufikCargoHelper.computeChestSpeedMultiplier(4), 1e-6);
        assertEquals(0.40, PufikCargoHelper.computeChestSpeedMultiplier(10), 1e-6);
        assertEquals(1.00, PufikCargoHelper.computeChestSpeedMultiplier(-3), 1e-6);

        double prevSpeed = Double.MAX_VALUE;
        for (int chests = 0; chests <= 4; chests++) {
            double mult = PufikCargoHelper.computeChestSpeedMultiplier(chests);
            Vec3 vel = Vec3.ZERO;
            for (int tick = 0; tick < 60; tick++) {
                vel = PufikBeeController.computeFlightVelocity(45.0f, 0.0f, 1.0f, 0.0f, false, vel, mult);
            }
            double speed = vel.length();
            assertEquals(PufikBeeController.FLIGHT_CRUISE_SPEED * mult, speed, 1e-3,
                    "Steady flight speed mismatch for chests=" + chests);
            assertTrue(speed < prevSpeed, "Each additional chest must strictly slow Pufik down");
            prevSpeed = speed;
        }
    }

    @TestFactory
    Stream<DynamicTest> raycastAndStrictSideLockedPlacementAcrossAll360Degrees() {
        List<DynamicTest> tests = new ArrayList<>();
        Vec3 beePos = new Vec3(10.0, 70.0, -25.0);

        for (int yaw = 0; yaw < 360; yaw += 30) {
            final float bodyYaw = yaw;
            tests.add(DynamicTest.dynamicTest("obb_and_strict_side_yaw=" + yaw, () -> {
                double rad = Math.toRadians(bodyYaw);
                Vec3 leftDir = new Vec3(Math.cos(rad), 0.0, Math.sin(rad));
                Vec3 forwardDir = new Vec3(-Math.sin(rad), 0.0, Math.cos(rad));
                double bob = 0.12;
                double chestMidY = 1.05 + bob;

                // 1. Aiming at LEFT compact single chest -> hits LEFT
                Vec3 leftEye = beePos.add(leftDir.scale(3.2)).add(0.0, chestMidY, 0.0);
                Vec3 aimRightward = leftDir.scale(-1.0);
                assertEquals(
                        PufikChestSide.LEFT,
                        PufikCargoHelper.raycastInstalledChestSide(
                                beePos, bodyYaw, bob, 1, 1, leftEye, aimRightward, null),
                        "Aiming at left single chest must return LEFT"
                );

                // 2. Aiming at RIGHT compact single chest -> hits RIGHT
                Vec3 rightEye = beePos.add(leftDir.scale(-3.2)).add(0.0, chestMidY, 0.0);
                Vec3 aimLeftward = leftDir;
                assertEquals(
                        PufikChestSide.RIGHT,
                        PufikCargoHelper.raycastInstalledChestSide(
                                beePos, bodyYaw, bob, 1, 1, rightEye, aimLeftward, null),
                        "Aiming at right single chest must return RIGHT"
                );

                // 3. Outer forward end (z = +0.72) misses compact single chest (halfZ=0.52) but hits double (0.92)
                Vec3 leftFrontEye = beePos.add(leftDir.scale(3.0)).add(forwardDir.scale(0.72)).add(0.0, chestMidY, 0.0);
                assertNull(
                        PufikCargoHelper.raycastInstalledChestSide(
                                beePos, bodyYaw, bob, 1, 0, leftFrontEye, aimRightward, null),
                        "Single chest must stay compact & centered"
                );
                assertEquals(
                        PufikChestSide.LEFT,
                        PufikCargoHelper.raycastInstalledChestSide(
                                beePos, bodyYaw, bob, 2, 0, leftFrontEye, aimRightward, null),
                        "Double chest must extend cleanly across both flank halves"
                );

                // 4. Aiming at upper flank / wing zone (y = 2.05) misses lower chests so player mounts cleanly
                Vec3 upperFlankEye = beePos.add(leftDir.scale(3.2)).add(0.0, 2.05 + bob, 0.0);
                assertNull(
                        PufikCargoHelper.raycastInstalledChestSide(
                                beePos, bodyYaw, bob, 2, 2, upperFlankEye, aimRightward, null),
                        "Aiming at upper wing/saddle area must miss lower side chests"
                );

                // 5. Aiming at back/top or face -> misses both side chests
                Vec3 topEye = beePos.add(0.0, 4.0, 0.0);
                assertNull(PufikCargoHelper.raycastInstalledChestSide(
                        beePos, bodyYaw, bob, 2, 2, topEye, new Vec3(0.0, -1.0, 0.0), null));
                Vec3 frontEye = beePos.add(forwardDir.scale(3.5)).add(0.0, 1.3 + bob, 0.0);
                assertNull(PufikCargoHelper.raycastInstalledChestSide(
                        beePos, bodyYaw, bob, 2, 2, frontEye, forwardDir.scale(-1.0), null));

                // 5b. Body occlusion: aiming from empty LEFT side through bee must NEVER hit hidden RIGHT chest!
                assertNull(
                        PufikCargoHelper.raycastInstalledChestSide(
                                beePos, bodyYaw, bob, 0, 2, leftEye, aimRightward, null),
                        "Aiming through bee body from empty LEFT flank must NOT open occluded RIGHT chest"
                );
                assertNull(
                        PufikCargoHelper.raycastInstalledChestSide(
                                beePos, bodyYaw, bob, 2, 0, rightEye, aimLeftward, null),
                        "Aiming through bee body from empty RIGHT flank must NOT open occluded LEFT chest"
                );

                // 6. STRICT side-locked placement: clicking LEFT NEVER places on RIGHT and vice versa!
                assertEquals(PufikChestSide.LEFT, PufikCargoHelper.resolvePlacementSide(
                        beePos, bodyYaw, bob, 0, 0, leftEye, aimRightward, null, leftEye));
                assertEquals(PufikChestSide.LEFT, PufikCargoHelper.resolvePlacementSide(
                        beePos, bodyYaw, bob, 1, 0, leftEye, aimRightward, null, leftEye));
                assertNull(PufikCargoHelper.resolvePlacementSide(
                        beePos, bodyYaw, bob, 2, 0, leftEye, aimRightward, null, leftEye),
                        "Full LEFT flank must NEVER leak chest onto empty RIGHT flank");

                assertEquals(PufikChestSide.RIGHT, PufikCargoHelper.resolvePlacementSide(
                        beePos, bodyYaw, bob, 0, 0, rightEye, aimLeftward, null, rightEye));
                assertEquals(PufikChestSide.RIGHT, PufikCargoHelper.resolvePlacementSide(
                        beePos, bodyYaw, bob, 0, 1, rightEye, aimLeftward, null, rightEye));
                assertNull(PufikCargoHelper.resolvePlacementSide(
                        beePos, bodyYaw, bob, 0, 2, rightEye, aimLeftward, null, rightEye),
                        "Full RIGHT flank must NEVER leak chest onto empty LEFT flank");
            }));
        }
        return tests.stream();
    }

    @Test
    void nbtSerializationPreservesArbitraryItemsAcrossAll54DoubleChestSlots() {
        CompoundTag state = new CompoundTag();
        SimpleContainer src = new SimpleContainer(PufikCargoHelper.DOUBLE_CHEST_SLOTS);
        src.setItem(0, new ItemStack(Items.DIAMOND_SWORD, 1));
        src.setItem(13, new ItemStack(Items.SHULKER_BOX, 1));
        src.setItem(26, new ItemStack(Items.GOLDEN_APPLE, 16));
        src.setItem(53, new ItemStack(Items.NETHERITE_INGOT, 7));

        PufikCargoHelper.saveContainerToNbt(state, PufikChestSide.LEFT, src);

        SimpleContainer loaded = new SimpleContainer(PufikCargoHelper.DOUBLE_CHEST_SLOTS);
        PufikCargoHelper.loadContainerFromNbt(state, PufikChestSide.LEFT, loaded);

        assertEquals(Items.DIAMOND_SWORD, loaded.getItem(0).getItem());
        assertEquals(Items.SHULKER_BOX, loaded.getItem(13).getItem());
        assertEquals(16, loaded.getItem(26).getCount());
        assertEquals(Items.NETHERITE_INGOT, loaded.getItem(53).getItem());
        assertEquals(7, loaded.getItem(53).getCount());
        assertTrue(loaded.getItem(1).isEmpty());
        assertFalse(loaded.isEmpty());
    }
}
