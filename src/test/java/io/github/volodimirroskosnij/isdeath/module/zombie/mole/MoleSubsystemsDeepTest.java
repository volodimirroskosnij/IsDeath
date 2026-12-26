package io.github.volodimirroskosnij.isdeath.module.zombie.mole;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Deep unit, property, and truth-table tests across all pure Mole Zombie subsystems:
 * {@link MoleNavigationHelper}, {@link MoleLadderHelper}, {@link MoleTunnelPlanner},
 * {@link MoleBreakExecutor}, {@link MolePathingController}, and {@link MoleModule} damage/loot math.
 */
class MoleSubsystemsDeepTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void cardinalHysteresisPreventsDiagonalZigzagAndSwitchesCleanlyOnReversalOrAlignment() {
        // Without lock, chooses dominant horizontal axis across 360 degrees
        assertEquals(Direction.EAST, MoleNavigationHelper.chooseCardinalWithHysteresis(5.0, 2.0, null));
        assertEquals(Direction.WEST, MoleNavigationHelper.chooseCardinalWithHysteresis(-5.0, 2.0, null));
        assertEquals(Direction.SOUTH, MoleNavigationHelper.chooseCardinalWithHysteresis(2.0, 5.0, null));
        assertEquals(Direction.NORTH, MoleNavigationHelper.chooseCardinalWithHysteresis(2.0, -5.0, null));
        // Non-horizontal lock (UP/DOWN) treated as unlocked
        assertEquals(Direction.SOUTH, MoleNavigationHelper.chooseCardinalWithHysteresis(1.0, 4.0, Direction.UP));

        // While locked EAST, small Z dominance (< hysteresis 2.0) keeps EAST instead of zigzagging!
        assertEquals(Direction.EAST, MoleNavigationHelper.chooseCardinalWithHysteresis(4.0, 5.5, Direction.EAST));
        // Once Z exceeds X + 2.0, switches cleanly to SOUTH
        assertEquals(Direction.SOUTH, MoleNavigationHelper.chooseCardinalWithHysteresis(4.0, 6.2, Direction.EAST));
        // Once X is nearly aligned (< 0.65) and Z >= 0.65, switches cleanly to NORTH/SOUTH
        assertEquals(Direction.NORTH, MoleNavigationHelper.chooseCardinalWithHysteresis(0.4, -3.0, Direction.EAST));
        // Reversal along locked axis immediately flips
        assertEquals(Direction.WEST, MoleNavigationHelper.chooseCardinalWithHysteresis(-2.0, 0.5, Direction.EAST));

        // Symmetric check for Z-axis lock (SOUTH)
        assertEquals(Direction.SOUTH, MoleNavigationHelper.chooseCardinalWithHysteresis(5.5, 4.0, Direction.SOUTH));
        assertEquals(Direction.EAST, MoleNavigationHelper.chooseCardinalWithHysteresis(6.2, 4.0, Direction.SOUTH));
        assertEquals(Direction.WEST, MoleNavigationHelper.chooseCardinalWithHysteresis(-3.0, 0.3, Direction.SOUTH));
        assertEquals(Direction.NORTH, MoleNavigationHelper.chooseCardinalWithHysteresis(0.2, -2.0, Direction.SOUTH));
    }

    @Test
    void centeredStepTargetAndOverheadHoldBoundariesAreExact() {
        BlockPos origin = new BlockPos(10, 64, -20);
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            Vec3 target = MoleNavigationHelper.computeCenteredStepTarget(origin, dir, 65.0);
            assertEquals(origin.getX() + 0.5 + dir.getStepX(), target.x, 1e-9);
            assertEquals(65.0, target.y, 1e-9);
            assertEquals(origin.getZ() + 0.5 + dir.getStepZ(), target.z, 1e-9);
        }

        assertTrue(MoleNavigationHelper.shouldHoldUnderOverheadTarget(0.0, 2.0));
        assertTrue(MoleNavigationHelper.shouldHoldUnderOverheadTarget(1.44, 5.0));
        assertFalse(MoleNavigationHelper.shouldHoldUnderOverheadTarget(1.45, 5.0));
        assertFalse(MoleNavigationHelper.shouldHoldUnderOverheadTarget(0.0, 1.99));
    }

    @Test
    void ladderClimbUpAndDescendThresholdsSeparateCleanlyWithoutOverlap() {
        for (double delta = -5.0; delta <= 5.0; delta += 0.1) {
            boolean up = MoleLadderHelper.shouldClimbUp(64.0, 64.0 + delta);
            boolean down = MoleLadderHelper.shouldDescendLadder(64.0, 64.0 + delta);
            assertFalse(up && down, "Climb up and descend must never be true simultaneously at delta=" + delta);
            if (delta > 0.36) {
                assertTrue(up);
            } else if (delta < -1.01) {
                assertTrue(down);
            }
        }
    }

    @TestFactory
    Stream<DynamicTest> wallSeekRetentionFull16CaseTruthTable() {
        List<DynamicTest> tests = new ArrayList<>(16);
        double[] deltas = {0.5, 1.49, 1.5, 4.0};
        boolean[] bools = {false, true};
        for (double dy : deltas) {
            for (boolean hasWall : bools) {
                for (boolean progress : bools) {
                    for (boolean grace : bools) {
                        String label = String.format("dy=%.2f_wall=%b_prog=%b_grace=%b",
                                dy, hasWall, progress, grace);
                        tests.add(DynamicTest.dynamicTest(label, () -> {
                            boolean expected = dy >= 1.5 && hasWall && (progress || grace);
                            assertEquals(expected,
                                    MoleMiningController.shouldKeepWallSeek(dy, hasWall, progress, grace));
                        }));
                    }
                }
            }
        }
        return tests.stream();
    }

    @Test
    void tunnelCandidateOrderCoversAllCardinalDirectionsAndVerticalModes() {
        BlockPos mobPos = new BlockPos(5, 20, -3);
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            int sx = dir.getStepX();
            int sz = dir.getStepZ();

            // 1. Flat 1x2: head then feet
            List<BlockPos> flat = MoleMiningController.buildTargetTunnelCandidates(
                    mobPos, sx, sz, 0.0, 16.0, false, true);
            assertEquals(List.of(mobPos.offset(sx, 1, sz), mobPos.offset(sx, 0, sz)), flat);

            // 2. Upward rock carve mode: ceiling overhead, front+2, front+1 (keeps solid step at front+0!)
            List<BlockPos> carve = MoleMiningController.buildTargetTunnelCandidates(
                    mobPos, sx, sz, 2.5, 9.0, true, true);
            assertEquals(List.of(
                    mobPos.offset(0, 2, 0),
                    mobPos.offset(sx, 2, sz),
                    mobPos.offset(sx, 1, sz)
            ), carve);

            // 3. Steep uphill without rock carve: 1x3 front column
            List<BlockPos> uphill = MoleMiningController.buildTargetTunnelCandidates(
                    mobPos, sx, sz, 1.5, 9.0, false, true);
            assertEquals(List.of(
                    mobPos.offset(sx, 2, sz),
                    mobPos.offset(sx, 1, sz),
                    mobPos.offset(sx, 0, sz)
            ), uphill);

            // 4. Directly underneath (<= 1.44 distSqr, dy <= -1.5): digs floor straight beneath feet FIRST
            List<BlockPos> straightDown = MoleMiningController.buildTargetTunnelCandidates(
                    mobPos, sx, sz, -2.5, 1.0, false, true);
            assertEquals(mobPos.below(), straightDown.get(0));
            assertEquals(4, straightDown.size());

            // 5. Downhill step floor allowed vs disallowed
            List<BlockPos> downhill = MoleMiningController.buildTargetTunnelCandidates(
                    mobPos, sx, sz, -2.0, 25.0, false, true);
            assertEquals(List.of(
                    mobPos.offset(sx, 1, sz),
                    mobPos.offset(sx, 0, sz),
                    mobPos.offset(sx, -1, sz)
            ), downhill);
            List<BlockPos> downhillNoFloor = MoleMiningController.buildTargetTunnelCandidates(
                    mobPos, sx, sz, -2.0, 25.0, false, false);
            assertEquals(flat, downhillNoFloor);
        }
    }

    @Test
    void protectedMovementBlocksExcludeStairsSlabsLaddersAndIncludeSolidTerrain() {
        assertTrue(MoleMiningController.isProtectedMovementBlock(Blocks.LADDER.defaultBlockState()));
        assertTrue(MoleMiningController.isProtectedMovementBlock(Blocks.OAK_STAIRS.defaultBlockState()));
        assertTrue(MoleMiningController.isProtectedMovementBlock(Blocks.STONE_BRICK_SLAB.defaultBlockState()));
        assertTrue(MoleMiningController.isProtectedMovementBlock(Blocks.SCAFFOLDING.defaultBlockState()));

        assertFalse(MoleMiningController.isProtectedMovementBlock(Blocks.STONE.defaultBlockState()));
        assertFalse(MoleMiningController.isProtectedMovementBlock(Blocks.DEEPSLATE.defaultBlockState()));
        assertFalse(MoleMiningController.isProtectedMovementBlock(Blocks.OBSIDIAN.defaultBlockState()));
        assertFalse(MoleMiningController.isProtectedMovementBlock(Blocks.DIRT.defaultBlockState()));
    }

    @Test
    void miningSpeedProgressCrackStagesAndBackoffAreMonotonicAndBounded() {
        // Negative inputs clamped safely
        assertEquals(1.0, MoleMiningController.computeSpeedMultiplier(-50, -1000L), 1e-9);
        // Strictly capped at MAX_SPEED_MULTIPLIER even at huge lifetime/block counts
        assertEquals(MoleMiningController.MAX_SPEED_MULTIPLIER,
                MoleMiningController.computeSpeedMultiplier(100_000, 10_000_000L), 1e-9);

        // Unbreakable block (hardness < 0) always yields 0 progress; instant block (hardness == 0) yields MAX
        assertEquals(0.0f, MoleMiningController.computeDestroyProgressPerTick(-1.0f, 500, 60_000L), 1e-9f);
        assertEquals(MoleMiningController.MAX_PROGRESS_PER_TICK,
                MoleMiningController.computeDestroyProgressPerTick(0.0f, 0, 0L), 1e-9f);

        // Monotonic progress increase as blocksBroken grows
        float prev = 0.0f;
        for (int broken = 0; broken <= 4000; broken += 200) {
            float progress = MoleMiningController.computeDestroyProgressPerTick(1.5f, broken, 0L);
            assertTrue(progress >= prev && progress <= MoleMiningController.MAX_PROGRESS_PER_TICK);
            prev = progress;
        }

        // Crack stages stay in [-1, 9]
        assertEquals(-1, MoleMiningController.computeCrackStage(-0.5f));
        assertEquals(-1, MoleMiningController.computeCrackStage(0.0f));
        for (int i = 1; i <= 1000; i++) {
            float p = i / 500.0f;
            int stage = MoleMiningController.computeCrackStage(p);
            assertTrue(stage >= 0 && stage <= 9, "Crack stage out of bounds for p=" + p + ": " + stage);
        }

        // Exponential probe backoff grows monotonically and caps at 40 ticks
        int prevBackoff = 0;
        for (int attempt = 1; attempt <= 20; attempt++) {
            int backoff = MoleMiningController.computePathProbeBackoffTicks(attempt);
            assertTrue(backoff >= prevBackoff && backoff <= 40);
            prevBackoff = backoff;
        }
        assertEquals(40, MoleMiningController.computePathProbeBackoffTicks(10));

        // Reprobe after break accelerates long backoff to tick + REPROBE_AFTER_BREAK_TICKS
        assertEquals(108L, MoleMiningController.computePathProbeTickAfterBreak(140L, 100L));
        assertEquals(105L, MoleMiningController.computePathProbeTickAfterBreak(105L, 100L));
        assertEquals(-1L, MoleMiningController.computePathProbeTickAfterBreak(95L, 100L));
    }

    @Test
    void moleDifficultyDamageInversionRoundTripsAndLootingMonotonicallyBoostsDrops() {
        for (Difficulty diff : Difficulty.values()) {
            for (boolean pickaxe : new boolean[] {false, true}) {
                float expectedFinal = MoleModule.computeExpectedFinalDamageToPlayer(diff, pickaxe);
                float preScale = MoleModule.computePlayerDamagePreScale(diff, pickaxe);
                float simulatedFinal = applyVanillaPlayerDifficultyScale(diff, preScale);
                assertEquals(expectedFinal, simulatedFinal, 1e-4f,
                        "Difficulty round-trip mismatch for " + diff + " pickaxe=" + pickaxe);
            }
        }
        assertEquals(0.0f, MoleModule.computePlayerDamagePreScale(Difficulty.NORMAL, true, 0.0f), 1e-6f);
        assertEquals(0.0f, MoleModule.computePlayerDamagePreScale(Difficulty.PEACEFUL, true, 9.0f), 1e-6f);

        // Monte Carlo check across Looting 0..5: higher looting never lowers drop rates
        Random rng = new Random(0x5EED1234L);
        int samples = 20_000;
        int prevPick = -1;
        int prevCoal = -1;
        int prevKelp = -1;
        for (int looting = 0; looting <= 5; looting++) {
            int picks = 0;
            int coals = 0;
            int kelps = 0;
            for (int i = 0; i < samples; i++) {
                MoleModule.DropRollResult res = MoleModule.rollExtraDropFlags(
                        rng.nextDouble(), rng.nextDouble(), rng.nextDouble(), looting);
                if (res.ironPickaxe()) {
                    picks++;
                }
                if (res.coalBlock()) {
                    coals++;
                }
                if (res.driedKelpStack()) {
                    kelps++;
                }
            }
            assertTrue(picks > prevPick, "Looting " + looting + " must raise iron pickaxe drops");
            assertTrue(coals > prevCoal, "Looting " + looting + " must raise coal block drops");
            assertTrue(kelps > prevKelp, "Looting " + looting + " must raise kelp stack drops");
            prevPick = picks;
            prevCoal = coals;
            prevKelp = kelps;
        }
    }

    private static float applyVanillaPlayerDifficultyScale(Difficulty difficulty, float amount) {
        return switch (difficulty) {
            case PEACEFUL -> 0.0f;
            case EASY -> Math.min(amount / 2.0f + 1.0f, amount);
            case NORMAL -> amount;
            case HARD -> amount * 1.5f;
        };
    }
}
