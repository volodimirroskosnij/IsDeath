package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.Difficulty;
import org.junit.jupiter.api.Test;

class MoleModuleTest {

    @Test
    void expectedDamageMatches2xBasePlusPickaxeAcrossDifficulties() {
        assertEquals(0.0f, MoleModule.computeExpectedFinalDamageToPlayer(Difficulty.PEACEFUL, true));
        assertEquals(8.0f, MoleModule.computeExpectedFinalDamageToPlayer(Difficulty.EASY, true));
        assertEquals(9.0f, MoleModule.computeExpectedFinalDamageToPlayer(Difficulty.NORMAL, true));
        assertEquals(12.0f, MoleModule.computeExpectedFinalDamageToPlayer(Difficulty.HARD, true));

        // Without Iron Pickaxe: pure 2x vanilla zombie damage
        assertEquals(5.0f, MoleModule.computeExpectedFinalDamageToPlayer(Difficulty.EASY, false));
        assertEquals(6.0f, MoleModule.computeExpectedFinalDamageToPlayer(Difficulty.NORMAL, false));
        assertEquals(9.0f, MoleModule.computeExpectedFinalDamageToPlayer(Difficulty.HARD, false));
    }

    @Test
    void playerDamagePreScaleCompensatesVanillaDifficultyScalingExactly() {
        float easyPre = MoleModule.computePlayerDamagePreScale(Difficulty.EASY, true);
        float easyAfterPlayerHurt = Math.min(easyPre / 2.0f + 1.0f, easyPre);
        assertEquals(8.0f, easyAfterPlayerHurt, 0.001f);

        float normalPre = MoleModule.computePlayerDamagePreScale(Difficulty.NORMAL, true);
        assertEquals(9.0f, normalPre, 0.001f);

        float hardPre = MoleModule.computePlayerDamagePreScale(Difficulty.HARD, true);
        float hardAfterPlayerHurt = hardPre * 1.5f;
        assertEquals(12.0f, hardAfterPlayerHurt, 0.001f);
    }

    @Test
    void playerDamageScalesWithStrengthWeaknessAndZeroAttackAcrossDifficulties() {
        // Strength I (+3 => incoming 12.0 with Iron Pickaxe): Easy 10.67 < Normal 12.0 < Hard 16.0
        for (Difficulty difficulty : Difficulty.values()) {
            float strengthPre = MoleModule.computePlayerDamagePreScale(difficulty, true, 12.0f);
            float strengthFinal = simulateVanillaPlayerHurtScaling(difficulty, strengthPre);
            float expectedStrength = MoleModule.computeExpectedFinalDamageToPlayer(difficulty, true, 12.0f);
            assertEquals(expectedStrength, strengthFinal, 0.001f);

            // Weakness I (-4 => incoming 5.0 with Iron Pickaxe)
            float weak1Pre = MoleModule.computePlayerDamagePreScale(difficulty, true, 5.0f);
            float weak1Final = simulateVanillaPlayerHurtScaling(difficulty, weak1Pre);
            float expectedWeak1 = MoleModule.computeExpectedFinalDamageToPlayer(difficulty, true, 5.0f);
            assertEquals(expectedWeak1, weak1Final, 0.001f);

            // Weakness II (-8 => incoming 1.0, exercises Easy <= 2.0 branch)
            float weak2Pre = MoleModule.computePlayerDamagePreScale(difficulty, true, 1.0f);
            float weak2Final = simulateVanillaPlayerHurtScaling(difficulty, weak2Pre);
            float expectedWeak2 = MoleModule.computeExpectedFinalDamageToPlayer(difficulty, true, 1.0f);
            assertEquals(expectedWeak2, weak2Final, 0.001f);

            // Weakness III (<= 0 incoming damage => zero damage)
            assertEquals(0.0f, MoleModule.computePlayerDamagePreScale(difficulty, true, 0.0f), 0.001f);
            assertEquals(0.0f, MoleModule.computePlayerDamagePreScale(difficulty, true, -2.0f), 0.001f);
        }

        // Strict ordering: Weakness II < Weakness I < Base < Strength I on Easy, Normal, Hard
        for (Difficulty difficulty : new Difficulty[] {Difficulty.EASY, Difficulty.NORMAL, Difficulty.HARD}) {
            float w2 = MoleModule.computeExpectedFinalDamageToPlayer(difficulty, true, 1.0f);
            float w1 = MoleModule.computeExpectedFinalDamageToPlayer(difficulty, true, 5.0f);
            float base = MoleModule.computeExpectedFinalDamageToPlayer(difficulty, true, 9.0f);
            float str1 = MoleModule.computeExpectedFinalDamageToPlayer(difficulty, true, 12.0f);
            assertTrue(w2 > 0.0f && w2 < w1 && w1 < base && base < str1,
                    "Expected strict monotonic ordering on " + difficulty);
        }
    }

    private static float simulateVanillaPlayerHurtScaling(Difficulty difficulty, float amount) {
        return switch (difficulty) {
            case PEACEFUL -> 0.0f;
            case EASY -> Math.min(amount / 2.0f + 1.0f, amount);
            case NORMAL -> amount;
            case HARD -> amount * 1.5f;
        };
    }

    @Test
    void customDropsRespectBaseChancesAndLootingLevels() {
        // Without Looting: 1% pickaxe, 5% coal block, 5% dried kelp stack
        MoleModule.DropRollResult justUnderBase = MoleModule.rollExtraDropFlags(0.0099, 0.0499, 0.0499, 0);
        assertTrue(justUnderBase.ironPickaxe());
        assertTrue(justUnderBase.coalBlock());
        assertTrue(justUnderBase.driedKelpStack());

        MoleModule.DropRollResult justOverBase = MoleModule.rollExtraDropFlags(0.0101, 0.0501, 0.0501, 0);
        assertFalse(justOverBase.ironPickaxe());
        assertFalse(justOverBase.coalBlock());
        assertFalse(justOverBase.driedKelpStack());

        // Negative looting treated safely as 0
        MoleModule.DropRollResult negativeLooting = MoleModule.rollExtraDropFlags(0.0101, 0.0501, 0.0501, -2);
        assertFalse(negativeLooting.ironPickaxe());
        assertFalse(negativeLooting.coalBlock());
        assertFalse(negativeLooting.driedKelpStack());

        // With Looting III (+3%): 4% pickaxe, 8% coal block, 8% dried kelp stack
        MoleModule.DropRollResult withLooting3 = MoleModule.rollExtraDropFlags(0.0399, 0.0799, 0.0799, 3);
        assertTrue(withLooting3.ironPickaxe());
        assertTrue(withLooting3.coalBlock());
        assertTrue(withLooting3.driedKelpStack());

        MoleModule.DropRollResult overLooting3 = MoleModule.rollExtraDropFlags(0.0401, 0.0801, 0.0801, 3);
        assertFalse(overLooting3.ironPickaxe());
        assertFalse(overLooting3.coalBlock());
        assertFalse(overLooting3.driedKelpStack());
    }

    @Test
    void targetSelectionStrictlyPrioritizesPlayersAndStaggersScans() {
        assertEquals(96.0, MoleTargetGoal.TARGET_RANGE, 0.0001);
        assertEquals(256, MoleModule.MAX_FALL_DISTANCE);

        // Player always wins even when non-player target is present
        assertEquals("player", MoleTargetGoal.selectTargetWithPlayerPriority("player", "villager"));
        assertEquals("player", MoleTargetGoal.selectTargetWithPlayerPriority("player", null));
        assertEquals("villager", MoleTargetGoal.selectTargetWithPlayerPriority(null, "villager"));

        // Deadline-based scheduling avoids GoalSelector newGoalRate skipping modulo ticks
        assertTrue(MoleTargetGoal.isScanDue(0L, -1L));
        assertFalse(MoleTargetGoal.isScanDue(14L, 15L));
        assertTrue(MoleTargetGoal.isScanDue(15L, 15L));
        assertTrue(MoleTargetGoal.isScanDue(17L, 15L));
        assertEquals(15, MoleTargetGoal.PLAYER_SCAN_INTERVAL_TICKS);
        assertEquals(35, MoleTargetGoal.MOB_SCAN_INTERVAL_TICKS);
    }

    @Test
    void ladderDirectionDecisionDetectsUpwardClimbVsDescent() {
        assertTrue(MoleLadderHelper.shouldClimbUp(10.0, 12.0));
        assertFalse(MoleLadderHelper.shouldClimbUp(10.0, 10.2));
        assertFalse(MoleLadderHelper.shouldClimbUp(10.0, 8.0));

        assertTrue(MoleLadderHelper.shouldDescendLadder(12.0, 10.0));
        assertFalse(MoleLadderHelper.shouldDescendLadder(10.0, 10.0));
        assertFalse(MoleLadderHelper.shouldDescendLadder(10.0, 14.0));
    }

    @Test
    void miningSpeedProgressionFollowsIronPickaxeBaseBlockAndTimeBonusesAnd4xCap() {
        // Fresh mole: 1.0x multiplier, stone hardness 1.5 -> 6.0 / (1.5 * 30) = 0.1333.../tick -> ~8 ticks
        assertEquals(1.0, MoleMiningController.computeSpeedMultiplier(0, 0), 0.0001);
        float stoneFresh = MoleMiningController.computeDestroyProgressPerTick(1.5f, 0, 0);
        assertEquals(6.0f / 45.0f, stoneFresh, 0.0001f);

        // +0.1% per block broken (500 blocks => +50%) + 1% per minute alive (20 min = 24_000 ticks => +20%) => 1.70x
        assertEquals(1.70, MoleMiningController.computeSpeedMultiplier(500, 24_000L), 0.0001);

        // Ceiling at 4.0x
        assertEquals(4.0, MoleMiningController.computeSpeedMultiplier(10_000, 1_000_000L), 0.0001);

        // Never faster than 2 ticks/block (<= 0.50 progress/tick) even at 4.0x on soft/instant blocks
        assertEquals(0.5f, MoleMiningController.computeDestroyProgressPerTick(1.5f, 5000, 0), 0.0001f);
        assertEquals(0.5f, MoleMiningController.computeDestroyProgressPerTick(0.0f, 0, 0), 0.0001f);
        assertEquals(0.0f, MoleMiningController.computeDestroyProgressPerTick(-1.0f, 5000, 100_000L), 0.0001f);
    }

    @Test
    void miningTunnelCandidatesSelect1x2HorizontalAnd1x3VerticalGeometries() {
        net.minecraft.core.BlockPos origin = new net.minecraft.core.BlockPos(10, 20, 30);

        // Same height / wander: strict 1x2 front column (head + feet)
        java.util.List<net.minecraft.core.BlockPos> flat =
                MoleMiningController.buildTargetTunnelCandidates(origin, 1, 0, 0.0, 25.0, false);
        assertEquals(2, flat.size());
        assertEquals(origin.offset(1, 1, 0), flat.get(0));
        assertEquals(origin.offset(1, 0, 0), flat.get(1));

        // Higher target: 1x3 upward staircase (overhead clearance + front head + front torso)
        java.util.List<net.minecraft.core.BlockPos> up =
                MoleMiningController.buildTargetTunnelCandidates(origin, 1, 0, 3.0, 16.0, true);
        assertEquals(3, up.size());
        assertTrue(up.contains(origin.offset(0, 2, 0)));
        assertTrue(up.contains(origin.offset(1, 2, 0)));
        assertTrue(up.contains(origin.offset(1, 1, 0)));

        // Slightly higher (+1 block ledge, no jump!) -> feet-level 1x3 cut including floor step block y+0
        java.util.List<net.minecraft.core.BlockPos> ledgeCut =
                MoleMiningController.buildTargetTunnelCandidates(origin, 1, 0, 1.0, 9.0, false);
        assertEquals(3, ledgeCut.size());
        assertEquals(origin.offset(1, 2, 0), ledgeCut.get(0));
        assertEquals(origin.offset(1, 1, 0), ledgeCut.get(1));
        assertEquals(origin.offset(1, 0, 0), ledgeCut.get(2));

        // Lower target at horizontal offset: 1x3 downward staircase
        java.util.List<net.minecraft.core.BlockPos> down =
                MoleMiningController.buildTargetTunnelCandidates(origin, 0, 1, -3.0, 16.0, false);
        assertEquals(3, down.size());
        assertEquals(origin.offset(0, 1, 1), down.get(0));
        assertEquals(origin.offset(0, 0, 1), down.get(1));
        assertEquals(origin.offset(0, -1, 1), down.get(2));
    }

    @Test
    void sharedBreakPoolAndOreScanSchedulesEnforceMinTicksAndIntervals() {
        // Minimum 2-tick block lifetime even if pooled progress hits >= 1.0 on tick 0 (elapsedTicks == 0)
        assertFalse(MoleSharedBreakPool.isReadyToBreak(1.5f, 0));
        assertFalse(MoleSharedBreakPool.isReadyToBreak(0.99f, 1));
        assertTrue(MoleSharedBreakPool.isReadyToBreak(1.0f, 1));

        // Ore scan spreads across 40-tick cycles
        int oreScans = 0;
        for (int tick = 0; tick < 120; tick++) {
            if (MoleOreHelper.isOreScanTick(tick, 11)) {
                oreScans++;
            }
        }
        assertEquals(3, oreScans);
        assertEquals(16, MoleOreHelper.ORE_SCAN_HORIZONTAL_RADIUS);
        assertEquals(8, MoleOreHelper.ORE_SCAN_VERTICAL_RADIUS);

        // Verify shell bound shrinks to floor(sqrt(bestDistSqr)) without clipping closer orthogonal candidates
        assertEquals(9, MoleOreHelper.computeMaxShellBound(9.0 * 9.0, 16));
        assertEquals(11, MoleOreHelper.computeMaxShellBound(8.0 * 8.0 + 8.0 * 8.0, 16));
    }

    @Test
    void closerTargetRetargetAdvantageAccurateAcross1000RandomizedCoordinates() {
        net.minecraft.util.RandomSource random = net.minecraft.util.RandomSource.create(20261202L);
        assertEquals(2.0, MoleTargetGoal.RETARGET_ADVANTAGE_BLOCKS, 0.0001);
        assertEquals(20, MoleTargetGoal.MOB_RETARGET_INTERVAL_TICKS);

        long nextRetarget = -1L;
        int retargetHits = 0;
        for (int t = 0; t < 100; t++) {
            if (MoleTargetGoal.isScanDue(t, nextRetarget)) {
                retargetHits++;
                nextRetarget = t + MoleTargetGoal.MOB_RETARGET_INTERVAL_TICKS;
            }
        }
        assertEquals(5, retargetHits);

        for (int i = 0; i < 1000; i++) {
            double mx = (random.nextDouble() - 0.5) * 20000.0;
            double my = -64.0 + random.nextDouble() * 384.0;
            double mz = (random.nextDouble() - 0.5) * 20000.0;

            double theta1 = random.nextDouble() * Math.PI * 2.0;
            double phi1 = (random.nextDouble() - 0.5) * 0.6;
            double distCur = 3.0 + random.nextDouble() * 93.0;
            double cx = mx + distCur * Math.cos(phi1) * Math.cos(theta1);
            double cy = my + distCur * Math.sin(phi1);
            double cz = mz + distCur * Math.cos(phi1) * Math.sin(theta1);
            double curDistSqr = (cx - mx) * (cx - mx) + (cy - my) * (cy - my) + (cz - mz) * (cz - mz);

            double delta = -4.0 + random.nextDouble() * 6.0;
            double distNew = Math.max(0.1, distCur + delta);
            double theta2 = random.nextDouble() * Math.PI * 2.0;
            double phi2 = (random.nextDouble() - 0.5) * 0.6;
            double nx = mx + distNew * Math.cos(phi2) * Math.cos(theta2);
            double ny = my + distNew * Math.sin(phi2);
            double nz = mz + distNew * Math.cos(phi2) * Math.sin(theta2);
            double newDistSqr = (nx - mx) * (nx - mx) + (ny - my) * (ny - my) + (nz - mz) * (nz - mz);

            boolean actual = MoleTargetGoal.isStrictlyCloserByBlocks(newDistSqr, curDistSqr, 2.0);
            if (distNew <= distCur - 2.0 - 1e-6) {
                assertTrue(actual, "Expected switch for distNew=" + distNew + " vs distCur=" + distCur);
            } else if (distNew >= distCur - 2.0 + 1e-6) {
                assertFalse(actual, "Must NOT switch when advantage < 2.0 blocks");
            }
        }
        assertFalse(MoleTargetGoal.isStrictlyCloserByBlocks(0.0, 0.0, 2.0));
        assertFalse(MoleTargetGoal.isStrictlyCloserByBlocks(10.0, 9.0, 2.0));
    }

    @Test
    void cardinalHysteresisPreventsDiagonalZigzagAcrossAnglesAndCoordinates() {
        net.minecraft.util.RandomSource random = net.minecraft.util.RandomSource.create(777160L);
        for (int trial = 0; trial < 200; trial++) {
            double startX = (random.nextDouble() - 0.5) * 100000.0;
            double startZ = (random.nextDouble() - 0.5) * 100000.0;
            double signX = random.nextBoolean() ? 1.0 : -1.0;
            double signZ = random.nextBoolean() ? 1.0 : -1.0;
            double destX = startX + signX * (10.0 + random.nextDouble() * 10.0);
            double destZ = startZ + signZ * (10.0 + random.nextDouble() * 10.0);

            double curX = Math.floor(startX) + 0.5;
            double curZ = Math.floor(startZ) + 0.5;
            net.minecraft.core.Direction locked = null;
            int flips = 0;

            for (int step = 0; step < 48; step++) {
                double dx = destX - curX;
                double dz = destZ - curZ;
                if (dx * dx + dz * dz < 1.5) {
                    break;
                }
                net.minecraft.core.Direction next =
                        MoleNavigationHelper.chooseCardinalWithHysteresis(dx, dz, locked);
                if (locked != null && next != locked) {
                    flips++;
                }
                locked = next;
                net.minecraft.core.BlockPos mobPos = net.minecraft.core.BlockPos.containing(curX, 64.0, curZ);
                net.minecraft.world.phys.Vec3 centered =
                        MoleNavigationHelper.computeCenteredStepTarget(mobPos, locked, 64.0);
                if (locked.getAxis() == net.minecraft.core.Direction.Axis.X) {
                    assertEquals(mobPos.getZ() + 0.5, centered.z, 1e-6);
                } else {
                    assertEquals(mobPos.getX() + 0.5, centered.x, 1e-6);
                }
                curX = centered.x;
                curZ = centered.z;
            }
            assertTrue(flips <= 14, "Diagonal hysteresis flipped too often (" + flips + " times)");
            assertTrue((destX - curX) * (destX - curX) + (destZ - curZ) * (destZ - curZ) < 2.0);
        }
    }

    @Test
    void postVeinOreCooldownStaysWithin20To40SecondWindowAndSpeedCapsCleanly() {
        assertEquals(400, MoleOreHelper.ORE_COOLDOWN_MIN_TICKS);
        assertEquals(800, MoleOreHelper.ORE_COOLDOWN_MAX_TICKS);
        assertEquals(32, MoleOreHelper.MAX_VEIN_BLOCKS);

        net.minecraft.util.RandomSource random = net.minecraft.util.RandomSource.create(998811L);
        int minSeen = Integer.MAX_VALUE;
        int maxSeen = Integer.MIN_VALUE;
        for (int i = 0; i < 500; i++) {
            int cd = MoleOreHelper.computePostVeinCooldownTicks(random);
            assertTrue(cd >= 400 && cd <= 800, "Cooldown out of bounds: " + cd);
            minSeen = Math.min(minSeen, cd);
            maxSeen = Math.max(maxSeen, cd);
        }
        assertTrue(minSeen <= 430 && maxSeen >= 770, "Distribution too narrow: " + minSeen + ".." + maxSeen);

        double prevRate = 0.0;
        for (int broken = 0; broken <= 4000; broken += 400) {
            double mult = MoleMiningController.computeSpeedMultiplier(broken, broken * 10L);
            assertTrue(mult >= prevRate && mult <= 4.0);
            prevRate = mult;
        }
        assertEquals(4.0, MoleMiningController.computeSpeedMultiplier(10000, 100000L), 0.0001);
    }

    @Test
    void overheadHoldAndOreIgnoreSchedulingWorkCleanly() {
        assertTrue(MoleNavigationHelper.shouldHoldUnderOverheadTarget(0.0, 2.0));
        assertTrue(MoleNavigationHelper.shouldHoldUnderOverheadTarget(1.44, 3.5));
        assertFalse(MoleNavigationHelper.shouldHoldUnderOverheadTarget(1.45, 3.5));
        assertFalse(MoleNavigationHelper.shouldHoldUnderOverheadTarget(0.25, 1.99));
        assertEquals(600L, MoleOreHelper.ORE_IGNORE_DURATION_TICKS);
    }

    @Test
    void pillarIsolationWallSeekRangeAndOpenSkyDownCandidatesWorkCleanly() {
        net.minecraft.core.BlockPos column = new net.minecraft.core.BlockPos(10, 20, 30);
        assertTrue(MolePillarHelper.isTargetOnPillarColumn(column, 25, 10.5, 26.0, 30.5));
        // Edge-sneaking player slightly offset from column center still triggers pillar settling
        assertTrue(MolePillarHelper.isTargetOnPillarColumn(column, 25, 9.6, 26.0, 30.8));
        assertFalse(MolePillarHelper.isTargetOnPillarColumn(column, 25, 12.0, 26.0, 30.5));
        assertTrue(MolePillarHelper.isTargetOnPillarColumn(column, 25, 10.5, 28.0, 30.5));
        assertFalse(MolePillarHelper.isTargetOnPillarColumn(column, 25, 10.5, 29.0, 30.5));

        assertEquals(20, MoleNavigationHelper.MAX_WALL_SEEK_RANGE);
        assertEquals(49.0, MoleNavigationHelper.WALL_SEEK_START_MAX_DIST_SQR);
        assertEquals(200, MoleOreHelper.ORE_HARD_NO_PROGRESS_TIMEOUT_TICKS);

        // Continuous wall climb stays locked past the initial 80-tick window as long as carving/movement progresses
        assertTrue(MoleMiningController.shouldKeepWallSeek(5.0, true, true, false));
        assertFalse(MoleMiningController.shouldKeepWallSeek(1.2, true, true, true));
        assertFalse(MoleMiningController.shouldKeepWallSeek(5.0, false, true, true));
        assertFalse(MoleMiningController.shouldKeepWallSeek(5.0, true, false, false));

        // Open-sky downhill chase skips floor-block gouging at y-1, preserving 1x2 front clearance only
        java.util.List<net.minecraft.core.BlockPos> openDown =
                MoleMiningController.buildTargetTunnelCandidates(column, 1, 0, -2.0, 25.0, false, false);
        assertEquals(2, openDown.size());
        assertEquals(column.offset(1, 1, 0), openDown.get(0));
        assertEquals(column.offset(1, 0, 0), openDown.get(1));
    }

    @Test
    void pathProbeCapBackoffWallCacheAndFeedbackRadiusConfiguredCleanly() {
        assertEquals(1.15f, MoleModule.PATH_VISITED_NODES_MULTIPLIER, 1e-6f);
        assertEquals(40.0, MoleMiningController.JUMPLESS_PATH_PROBE_MAX_DIST, 1e-6);
        assertEquals(1600.0, MoleMiningController.JUMPLESS_PATH_PROBE_MAX_DIST_SQR, 1e-6);
        assertEquals(8, MoleMiningController.WALL_SCAN_CACHE_TTL_TICKS);
        assertEquals(12, MoleMiningController.computePathProbeBackoffTicks(1));
        assertEquals(24, MoleMiningController.computePathProbeBackoffTicks(2));
        assertEquals(40, MoleMiningController.computePathProbeBackoffTicks(3));
        assertEquals(40, MoleMiningController.computePathProbeBackoffTicks(10));
        assertEquals(32.0, MoleSharedBreakPool.MINING_FEEDBACK_PLAYER_RANGE, 1e-6);
        assertEquals(1024.0, MoleSharedBreakPool.MINING_FEEDBACK_PLAYER_RANGE_SQR, 1e-6);
        assertEquals(8L, MoleMiningController.REPROBE_AFTER_BREAK_TICKS);
        assertEquals(-1L, MoleMiningController.computePathProbeTickAfterBreak(-1L, 100L));
        assertEquals(-1L, MoleMiningController.computePathProbeTickAfterBreak(50L, 100L));
        assertEquals(108L, MoleMiningController.computePathProbeTickAfterBreak(140L, 100L));
        assertEquals(103L, MoleMiningController.computePathProbeTickAfterBreak(103L, 100L));
    }
}
