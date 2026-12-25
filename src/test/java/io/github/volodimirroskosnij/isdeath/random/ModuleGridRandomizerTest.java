package io.github.volodimirroskosnij.isdeath.random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ModuleGridRandomizerTest {

    private static final List<String> THREE_MODULES = List.of("mole", "zombie.stub.1", "zombie.stub.2");

    @Test
    void renderGridSupportsArbitraryCandidateCountsAndBounds() {
        UUID uuid = UUID.fromString("12345678-1234-5678-1234-567812345678");
        long now = 1_796_155_200_123L;

        for (int candidateCount : List.of(2, 3, 5, 7)) {
            int[] grid = ModuleGridRandomizer.renderGrid(now, uuid, 10.5, 64.0, -22.25, candidateCount);
            assertEquals(ModuleGridRandomizer.CELL_COUNT, grid.length);
            for (int cell : grid) {
                assertTrue(cell >= 0 && cell < candidateCount, "Cell out of bounds: " + cell);
            }
        }
    }

    @Test
    void drawAndSelectIsDeterministicForIdenticalInputs() {
        UUID uuid = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
        long now = 1_796_155_321_456L;

        int[] grid1 = ModuleGridRandomizer.renderGrid(now, uuid, 1.0, 64.0, 2.0, THREE_MODULES.size());
        int[] grid2 = ModuleGridRandomizer.renderGrid(now, uuid, 1.0, 64.0, 2.0, THREE_MODULES.size());
        assertArrayEquals(grid1, grid2);

        ModuleGridRandomizer.RollOutcome<String> o1 =
                ModuleGridRandomizer.drawAndSelect(now, uuid, 1.0, 64.0, 2.0, THREE_MODULES);
        ModuleGridRandomizer.RollOutcome<String> o2 =
                ModuleGridRandomizer.drawAndSelect(now, uuid, 1.0, 64.0, 2.0, THREE_MODULES);
        assertEquals(o1, o2);
    }

    @Test
    void singleCandidateShortCircuitsToWinner() {
        UUID uuid = UUID.randomUUID();
        ModuleGridRandomizer.RollOutcome<String> outcome =
                ModuleGridRandomizer.drawAndSelect(1000L, uuid, 0, 64, 0, List.of("mole"));
        assertFalse(outcome.luckyTieFailure());
        assertEquals("mole", outcome.winner());
    }

    @Test
    void emptyCandidatesRejected() {
        assertThrows(IllegalArgumentException.class, () ->
                ModuleGridRandomizer.drawAndSelect(1000L, UUID.randomUUID(), 0, 64, 0, List.of()));
    }

    @Test
    void uniformDistributionAcrossCandidatesOverTime() {
        int[] wins = new int[3];
        long baseTime = 1_796_150_000_000L;
        for (int i = 0; i < 3000; i++) {
            UUID uuid = new UUID(i * 31L + 7L, i * 17L + 13L);
            long t = baseTime + (i * 123_457L);
            ModuleGridRandomizer.RollOutcome<String> outcome =
                    ModuleGridRandomizer.drawAndSelect(t, uuid, i * 0.5, 64.0, -i * 0.25, THREE_MODULES);
            if (!outcome.luckyTieFailure()) {
                int idx = THREE_MODULES.indexOf(outcome.winner());
                assertTrue(idx >= 0);
                wins[idx]++;
            }
        }
        for (int w : wins) {
            assertTrue(w >= 750 && w <= 1250, "Expected roughly uniform ~1000 wins, got " + w);
        }
    }

    @Test
    void evaluateGridSelectsStrictTotalWinner() {
        int[] grid = new int[ModuleGridRandomizer.CELL_COUNT];
        // Index 0 has 130 cells, Index 1 has 70, Index 2 has 56
        for (int i = 0; i < grid.length; i++) {
            if (i < 130) {
                grid[i] = 0;
            } else if (i < 200) {
                grid[i] = 1;
            } else {
                grid[i] = 2;
            }
        }
        ModuleGridRandomizer.RollOutcome<String> outcome = ModuleGridRandomizer.evaluateGrid(grid, THREE_MODULES);
        assertFalse(outcome.luckyTieFailure());
        assertEquals("mole", outcome.winner());
    }

    @Test
    void evaluateGridTieBreaker1UsesCheckerboardEvenPositionsOnlyAmongTopLeaders() {
        int[] grid = new int[ModuleGridRandomizer.CELL_COUNT];
        // Give candidate 2 (zombie.stub.2) only 16 cells (eliminated in stage 1)
        // Give candidates 0 (mole) and 1 (zombie.stub.1) 120 cells each (tied on total)
        // Make zombie.stub.1 (1) own more checkerboard-even positions ((x + y) % 2 == 0) than mole (0).
        int evenRemainingForStub1 = 70;
        int oddRemainingForStub1 = 50;
        int count0 = 0;
        int count1 = 0;
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int idx = (y << 4) | x;
                if (y == 15) {
                    grid[idx] = 2; // 16 cells -> eliminated in stage 1
                    continue;
                }
                boolean isEven = ((x + y) & 1) == 0;
                if (isEven) {
                    if (evenRemainingForStub1 > 0) {
                        grid[idx] = 1;
                        evenRemainingForStub1--;
                        count1++;
                    } else {
                        grid[idx] = 0;
                        count0++;
                    }
                } else {
                    if (oddRemainingForStub1 > 0) {
                        grid[idx] = 1;
                        oddRemainingForStub1--;
                        count1++;
                    } else {
                        grid[idx] = 0;
                        count0++;
                    }
                }
            }
        }
        assertEquals(120, count0);
        assertEquals(120, count1);

        ModuleGridRandomizer.RollOutcome<String> outcome = ModuleGridRandomizer.evaluateGrid(grid, THREE_MODULES);
        assertFalse(outcome.luckyTieFailure());
        assertEquals("zombie.stub.1", outcome.winner());
    }

    @Test
    void evaluateGridTieBreaker2UsesFirstAndLastThreeRowsWhenTotalAndEvenTied() {
        int[] grid = new int[ModuleGridRandomizer.CELL_COUNT];
        // Construct exact 2-candidate 128/128 grid with identical 64/64 even counts,
        // while candidate 1 (zombie.stub.1) dominates first 3 rows (y=0..2) and last 3 rows (y=13..15).
        // Start with pure 50/50 split across rows:
        // Rows 0..2 (48 cells) + Rows 13..15 (48 cells) = 96 edge cells.
        // Swap pairs with SAME parity ((x+y)%2): put candidate 1 in row 0 even/odd, candidate 0 in middle row 6 even/odd.
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int idx = (y << 4) | x;
                grid[idx] = ((x + y) & 1) == 0 ? 0 : 1; // 128 zero (64 even? wait: all 0s are even! Instead alternate by row pairs)
            }
        }
        // Reset cleanly: alternate columns paired vertically so both have equal even (64/64) and total (128/128):
        // y%2==0 -> 0 in x<8, 1 in x>=8; that's symmetric per row (equal totals, equal even, equal edge rows!).
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                grid[(y << 4) | x] = (x < 8) ? 0 : 1;
            }
        }
        // Verify: swap one even cell in row 0 (0 -> 1 at (0,0)) with one even cell in row 6 (1 -> 0 at (8,6)).
        // Both (0,0) and (8,6) have (x+y)%2 == 0, so totals remain 128/128 and evenCounts remain 64/64,
        // while candidate 1 gains +1 in edge rows (y < 3) and candidate 0 loses -1!
        assertEquals(0, grid[0]);
        assertEquals(1, grid[(6 << 4) | 8]);
        grid[0] = 1;
        grid[(6 << 4) | 8] = 0;

        ModuleGridRandomizer.RollOutcome<String> outcome = ModuleGridRandomizer.evaluateGrid(grid, List.of("mole", "zombie.stub.1"));
        assertFalse(outcome.luckyTieFailure());
        assertEquals("zombie.stub.1", outcome.winner());
    }

    @Test
    void evaluateGridTripleTieTriggersLuckyTieFailure() {
        int[] grid = new int[ModuleGridRandomizer.CELL_COUNT];
        // Every row splits 8 cols for candidate 0 and 8 cols for candidate 1:
        // totals = 128 vs 128, evenPos = 64 vs 64, edge3Rows = 48 vs 48 -> total triple tie!
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                grid[(y << 4) | x] = (x < 8) ? 0 : 1;
            }
        }

        ModuleGridRandomizer.RollOutcome<String> outcome = ModuleGridRandomizer.evaluateGrid(grid, List.of("mole", "zombie.stub.1"));
        assertTrue(outcome.luckyTieFailure());
        assertNull(outcome.winner());
        assertNotNull(outcome);
    }
}
