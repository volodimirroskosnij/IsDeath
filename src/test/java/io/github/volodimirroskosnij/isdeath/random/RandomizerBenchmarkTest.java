package io.github.volodimirroskosnij.isdeath.random;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Permanent repeatable performance and distribution benchmark for the global randomizer.
 * Executed via {@code ./scripts/bench.sh} and excluded from regular fast test runs.
 */
@Tag("benchmark")
class RandomizerBenchmarkTest {

    @Test
    void benchmarkRandomizerCpuMemoryAndDistribution() {
        List<String> threeModules = List.of("mole", "zombie.stub.1", "zombie.stub.2");
        ThreadMXBean threadBean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();

        long baseTime = 1_796_150_000_000L;
        int sink = 0;

        // Warmup JIT
        for (int i = 0; i < 20_000; i++) {
            UUID uuid = new UUID(i * 31L + 7L, i * 17L + 13L);
            long t = baseTime + i * 97L;
            if (!NoneChanceService.shouldRollNone(t, uuid, i, 64, -i, NoneChanceService.BASE_PERCENT)) {
                ModuleGridRandomizer.RollOutcome<String> out =
                        ModuleGridRandomizer.drawAndSelect(t, uuid, i, 64, -i, threeModules);
                sink += out.luckyTieFailure() ? 1 : out.winner().length();
            }
        }

        for (int count : new int[] {1_000, 10_000, 100_000}) {
            long allocBefore = threadBean.getThreadAllocatedBytes(tid);
            long startNs = System.nanoTime();

            int[] counts = new int[5]; // 0=mole, 1=zombie.stub.1, 2=zombie.stub.2, 3=none, 4=luckyTie
            for (int i = 0; i < count; i++) {
                UUID uuid = new UUID(i * 6364136223846793005L + 1L, i * 1442695040888963407L + 3L);
                long t = baseTime + i * 131L;
                double x = (i & 1023) - 512;
                double z = ((i >>> 10) & 1023) - 512;
                if (NoneChanceService.shouldRollNone(t, uuid, x, 64.0, z, NoneChanceService.BASE_PERCENT)) {
                    counts[3]++;
                } else {
                    ModuleGridRandomizer.RollOutcome<String> outcome =
                            ModuleGridRandomizer.drawAndSelect(t, uuid, x, 64.0, z, threeModules);
                    if (outcome.luckyTieFailure()) {
                        counts[4]++;
                    } else {
                        String winner = outcome.winner();
                        sink += winner.length();
                        switch (winner) {
                            case "mole" -> counts[0]++;
                            case "zombie.stub.1" -> counts[1]++;
                            case "zombie.stub.2" -> counts[2]++;
                            default -> throw new IllegalStateException("Unexpected winner: " + winner);
                        }
                    }
                }
            }

            long elapsedNs = System.nanoTime() - startNs;
            long allocBytes = threadBean.getThreadAllocatedBytes(tid) - allocBefore;
            double totalMs = elapsedNs / 1_000_000.0;
            double avgNs = (double) elapsedNs / count;
            double avgBytes = (double) allocBytes / count;
            double hundredSpawnsMs = (avgNs * 100.0) / 1_000_000.0;
            double tickPct = (hundredSpawnsMs / 50.0) * 100.0;

            System.out.printf(
                    Locale.ROOT,
                    "[BENCH] N=%d | total=%.3f ms | avg=%.1f ns (%.4f us) | 100 spawns=%.4f ms (%.2f%% of 50ms tick)"
                            + " | alloc=%.1f B/roll | mole=%d stub1=%d stub2=%d none=%d luckyTie=%d%n",
                    count, totalMs, avgNs, avgNs / 1000.0, hundredSpawnsMs, tickPct,
                    avgBytes, counts[0], counts[1], counts[2], counts[3], counts[4]
            );

            assertTrue(totalMs >= 0.0);
            assertTrue(avgBytes < 8192.0, "Unexpected allocation spike: " + avgBytes);
        }

        // Verify scaling for future 10-module mob
        List<String> tenModules = List.of("m0", "m1", "m2", "m3", "m4", "m5", "m6", "m7", "m8", "m9");
        long allocBefore10 = threadBean.getThreadAllocatedBytes(tid);
        long start10 = System.nanoTime();
        for (int i = 0; i < 100_000; i++) {
            UUID uuid = new UUID(i * 31L + 7L, i * 17L + 13L);
            ModuleGridRandomizer.RollOutcome<String> out =
                    ModuleGridRandomizer.drawAndSelect(baseTime + i * 17L, uuid, i, 64, -i, tenModules);
            sink += out.luckyTieFailure() ? 0 : out.winner().length();
        }
        long elapsed10 = System.nanoTime() - start10;
        long alloc10 = threadBean.getThreadAllocatedBytes(tid) - allocBefore10;
        System.out.printf(
                Locale.ROOT,
                "[BENCH] Scale 10 modules N=100000 | total=%.3f ms | avg=%.1f ns | alloc=%.1f B/roll | sink=%d%n",
                elapsed10 / 1_000_000.0, elapsed10 / 100_000.0, alloc10 / 100_000.0, sink
        );

        assertTrue(sink > 0);
    }
}
