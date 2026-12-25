package io.github.volodimirroskosnij.isdeath.random;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Global, mob-agnostic 16x16 layered bit/color grid randomizer driven by wall-clock time and mob entropy.
 */
public final class ModuleGridRandomizer {

    public static final int GRID_WIDTH = 16;
    public static final int GRID_HEIGHT = 16;
    public static final int CELL_COUNT = GRID_WIDTH * GRID_HEIGHT;

    private ModuleGridRandomizer() {
    }

    public record RollOutcome<T>(@Nullable T winner, boolean luckyTieFailure) {
        public static <T> RollOutcome<T> won(T winner) {
            return new RollOutcome<>(Objects.requireNonNull(winner, "winner"), false);
        }

        public static <T> RollOutcome<T> tieFailure() {
            return new RollOutcome<>(null, true);
        }
    }

    public record RollDetails<T>(RollOutcome<T> outcome, int[] grid, int[] totalCounts) {
    }

    public static <T> RollOutcome<T> drawAndSelect(
            long timeMillis,
            UUID mobUuid,
            double x,
            double y,
            double z,
            List<T> candidates
    ) {
        return drawAndSelectDetailed(timeMillis, mobUuid, x, y, z, candidates).outcome();
    }

    public static <T> RollDetails<T> drawAndSelectDetailed(
            long timeMillis,
            UUID mobUuid,
            double x,
            double y,
            double z,
            List<T> candidates
    ) {
        Objects.requireNonNull(mobUuid, "mobUuid");
        Objects.requireNonNull(candidates, "candidates");
        if (candidates.isEmpty()) {
            throw new IllegalArgumentException("candidates must not be empty");
        }
        int[] grid = renderGrid(timeMillis, mobUuid, x, y, z, candidates.size());
        return evaluateGridDetailed(grid, candidates);
    }

    /**
     * Renders 4 overwriting geometric layers (days, hours, seconds, millis+mob) into a flat 16x16 grid.
     */
    public static int[] renderGrid(long timeMillis, UUID mobUuid, double x, double y, double z, int candidateCount) {
        if (candidateCount <= 0) {
            throw new IllegalArgumentException("candidateCount must be positive");
        }
        int[] grid = new int[CELL_COUNT];
        if (candidateCount == 1) {
            return grid;
        }

        long mobSeed = computeMobSeed(mobUuid, x, y, z);
        long combinedSeed = mix64(timeMillis ^ mobSeed);

        long epochDays = Math.floorDiv(timeMillis, 86_400_000L);
        long millisInDay = Math.floorMod(timeMillis, 86_400_000L);
        int hour = (int) (millisInDay / 3_600_000L);
        int second = (int) ((millisInDay / 1_000L) % 60L);
        int millis = (int) (millisInDay % 1_000L);

        int[] palette = buildShuffledPalette(candidateCount, combinedSeed);

        // Layer 1: Days (striped background across all candidate colors)
        int stripeWidth = 1 + (int) Math.floorMod(epochDays, 3L);
        int dayShift = (int) ((epochDays + (mobSeed & 15L)) & 15L);
        for (int py = 0; py < GRID_HEIGHT; py++) {
            int rowBase = py << 4;
            for (int px = 0; px < GRID_WIDTH; px++) {
                int band = ((px + dayShift) / stripeWidth + py) % candidateCount;
                grid[rowBase | px] = palette[band];
            }
        }

        // Layer 2: Hours (filled wrapped rectangle)
        int hourColor = palette[hour % candidateCount];
        int rx = (hour + (int) ((mobSeed >>> 8) & 15L)) & 15;
        int ry = (hour * 3 + (int) ((mobSeed >>> 12) & 15L)) & 15;
        int rw = 4 + ((hour + (int) ((mobSeed >>> 16) & 3L)) % 6);
        int rh = 3 + ((hour + (int) ((mobSeed >>> 18) & 3L)) % 5);
        for (int dy = 0; dy < rh; dy++) {
            int rowBase = ((ry + dy) & 15) << 4;
            for (int dx = 0; dx < rw; dx++) {
                grid[rowBase | ((rx + dx) & 15)] = hourColor;
            }
        }

        // Layer 3: Seconds (wrapped X-diagonals)
        int secColor = palette[(hour + 1) % candidateCount];
        int secOffset1 = (second + (int) ((mobSeed >>> 20) & 15L)) & 15;
        int secOffset2 = (second * 3 + (int) ((mobSeed >>> 24) & 15L)) & 15;
        for (int py = 0; py < GRID_HEIGHT; py++) {
            int rowBase = py << 4;
            grid[rowBase | ((py + secOffset1) & 15)] = secColor;
            grid[rowBase | ((15 - py + secOffset2) & 15)] = secColor;
        }

        // Layer 4: Millis + Mob entropy (5x5 wrapped stamp)
        int millisColor = palette[(hour + 2) % candidateCount];
        int cx = (millis + (int) ((mobSeed >>> 28) & 15L)) & 15;
        int cy = ((millis / 7) + (int) ((mobSeed >>> 32) & 15L)) & 15;
        for (int dy = -2; dy <= 2; dy++) {
            int rowBase = ((cy + dy) & 15) << 4;
            for (int dx = -2; dx <= 2; dx++) {
                grid[rowBase | ((cx + dx) & 15)] = millisColor;
            }
        }

        return grid;
    }

    /**
     * Evaluates a 16x16 grid in a single pass:
     * 1) highest total cell count;
     * 2) tie-breaker 1: checkerboard even positions ((x + y) % 2 == 0);
     * 3) tie-breaker 2: first 3 rows (y < 3) + last 3 rows (y >= 13);
     * 4) if still tied: lucky tie failure.
     */
    public static <T> RollOutcome<T> evaluateGrid(int[] grid, List<T> candidates) {
        return evaluateGridDetailed(grid, candidates).outcome();
    }

    public static <T> RollDetails<T> evaluateGridDetailed(int[] grid, List<T> candidates) {
        Objects.requireNonNull(grid, "grid");
        Objects.requireNonNull(candidates, "candidates");
        if (grid.length != CELL_COUNT) {
            throw new IllegalArgumentException("Expected grid length " + CELL_COUNT + ", got " + grid.length);
        }
        int n = candidates.size();
        if (n == 0) {
            throw new IllegalArgumentException("candidates must not be empty");
        }

        int[] total = new int[n];
        int[] evenPos = new int[n];
        int[] edge3Rows = new int[n];

        for (int idx = 0; idx < CELL_COUNT; idx++) {
            int c = grid[idx];
            if (c < 0 || c >= n) {
                throw new IllegalArgumentException("Grid cell value out of candidate range: " + c);
            }
            int x = idx & 15;
            int y = idx >>> 4;
            total[c]++;
            if (((x + y) & 1) == 0) {
                evenPos[c]++;
            }
            if (y < 3 || y >= GRID_HEIGHT - 3) {
                edge3Rows[c]++;
            }
        }

        if (n == 1) {
            return new RollDetails<>(RollOutcome.won(candidates.get(0)), grid, total);
        }

        boolean[] active = new boolean[n];
        Arrays.fill(active, true);

        int winner = narrowByMetric(total, active);
        if (winner >= 0) {
            return new RollDetails<>(RollOutcome.won(candidates.get(winner)), grid, total);
        }

        winner = narrowByMetric(evenPos, active);
        if (winner >= 0) {
            return new RollDetails<>(RollOutcome.won(candidates.get(winner)), grid, total);
        }

        winner = narrowByMetric(edge3Rows, active);
        if (winner >= 0) {
            return new RollDetails<>(RollOutcome.won(candidates.get(winner)), grid, total);
        }

        return new RollDetails<>(RollOutcome.tieFailure(), grid, total);
    }

    public static long computeRollSeed(long timeMillis, UUID mobUuid, double x, double y, double z) {
        return mix64(timeMillis ^ computeMobSeed(mobUuid, x, y, z));
    }

    private static long computeMobSeed(UUID mobUuid, double x, double y, double z) {
        return mix64(
                mobUuid.getMostSignificantBits()
                        ^ mix64(mobUuid.getLeastSignificantBits())
                        ^ mix64(Double.doubleToLongBits(x))
                        ^ mix64(Double.doubleToLongBits(y) + 0x9E3779B97F4A7C15L)
                        ^ mix64(Double.doubleToLongBits(z) + 0xBF58476D1CE4E5B9L)
        );
    }

    private static int[] buildShuffledPalette(int n, long seed) {
        int[] palette = new int[n];
        for (int i = 0; i < n; i++) {
            palette[i] = i;
        }
        long state = seed;
        for (int i = n - 1; i > 0; i--) {
            state = mix64(state + i);
            int j = Math.floorMod(state, i + 1);
            int tmp = palette[i];
            palette[i] = palette[j];
            palette[j] = tmp;
        }
        return palette;
    }

    /**
     * Eliminates active candidates below the maximum of {@code metric}.
     * Returns the unique surviving index, or {@code -1} if multiple remain tied.
     */
    private static int narrowByMetric(int[] metric, boolean[] active) {
        int max = Integer.MIN_VALUE;
        for (int i = 0; i < metric.length; i++) {
            if (active[i] && metric[i] > max) {
                max = metric[i];
            }
        }
        int remaining = 0;
        int lastWinner = -1;
        for (int i = 0; i < metric.length; i++) {
            if (active[i] && metric[i] == max) {
                remaining++;
                lastWinner = i;
            } else {
                active[i] = false;
            }
        }
        return remaining == 1 ? lastWinner : -1;
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
