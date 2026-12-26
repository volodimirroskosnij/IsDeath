package io.github.volodimirroskosnij.isdeath.random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.ZombieStubModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Exhaustive edge-case, tie-breaker cascade, statistical fairness, PNG chunk CRC32 &amp; pixel
 * fidelity, and multi-timezone tests for {@link ModuleGridRandomizer}, {@link NoneChanceService},
 * and {@link GridPngExporter}.
 */
class CoreRandomizerAndSpawnMathTest {

    @Test
    void gridEvaluatorEnforcesExact3StageTieBreakerCascadeAndLuckyTieFailure() {
        List<String> two = List.of("A", "B");

        // 1. Total count win: 129 vs 127
        int[] totalWin = new int[256];
        Arrays.fill(totalWin, 0, 129, 0);
        Arrays.fill(totalWin, 129, 256, 1);
        var out1 = ModuleGridRandomizer.evaluateGrid(totalWin, two);
        assertFalse(out1.luckyTieFailure());
        assertEquals("A", out1.winner());

        // 2. Equal total (128 each), A owns ALL even checkerboard cells -> wins tie-breaker #1
        int[] evenWin = new int[256];
        for (int idx = 0; idx < 256; idx++) {
            int x = idx & 15;
            int y = idx >>> 4;
            evenWin[idx] = ((x + y) & 1) == 0 ? 0 : 1;
        }
        var out2 = ModuleGridRandomizer.evaluateGrid(evenWin, two);
        assertFalse(out2.luckyTieFailure());
        assertEquals("A", out2.winner());

        // 3. Equal total (128 each) AND equal even cells (64 each), B owns rows 0..2 & 13..15 (edge3) -> wins TB #2
        int[] edgeWin = new int[256];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                // Rows 0..2 and 13..15 (6 rows = 96 cells) + rows 3..4 (32 cells) = 128 cells for B
                boolean isB = y < 3 || y >= 13 || y == 3 || y == 4;
                edgeWin[(y << 4) | x] = isB ? 1 : 0;
            }
        }
        var out3 = ModuleGridRandomizer.evaluateGrid(edgeWin, two);
        assertFalse(out3.luckyTieFailure());
        assertEquals("B", out3.winner());

        // 4. Exact 3-way tie: left half (x < 8) is A, right half (x >= 8) is B -> identical total, even, AND edge3!
        int[] fullTie = new int[256];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                fullTie[(y << 4) | x] = x < 8 ? 0 : 1;
            }
        }
        var out4 = ModuleGridRandomizer.evaluateGrid(fullTie, two);
        assertTrue(out4.luckyTieFailure());
        assertNull(out4.winner());
    }

    @Test
    void gridRandomizerValidatesInputsAndExhibitsStrongAvalancheAcrossCoordinatesAndTime() {
        UUID uuid = new UUID(0x1122334455667788L, 0x99AABBCCDDEEFF00L);
        assertThrows(IllegalArgumentException.class,
                () -> ModuleGridRandomizer.renderGrid(1000L, uuid, 0, 64, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> ModuleGridRandomizer.drawAndSelect(1000L, uuid, 0, 64, 0, List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> ModuleGridRandomizer.evaluateGrid(new int[100], List.of("A")));
        assertThrows(IllegalArgumentException.class, () -> {
            int[] bad = new int[256];
            bad[42] = 5;
            ModuleGridRandomizer.evaluateGrid(bad, List.of("A", "B"));
        });

        int[] base = ModuleGridRandomizer.renderGrid(1_700_000_000_000L, uuid, 10.0, 64.0, -5.0, 3);
        int[] same = ModuleGridRandomizer.renderGrid(1_700_000_000_000L, uuid, 10.0, 64.0, -5.0, 3);
        assertArrayEquals(base, same, "Identical inputs must produce bit-identical grids");

        int[] diffTime = ModuleGridRandomizer.renderGrid(1_700_000_000_001L, uuid, 10.0, 64.0, -5.0, 3);
        int[] diffX = ModuleGridRandomizer.renderGrid(1_700_000_000_000L, uuid, 11.0, 64.0, -5.0, 3);
        int[] diffUuid = ModuleGridRandomizer.renderGrid(1_700_000_000_000L,
                new UUID(0x1122334455667789L, 0x99AABBCCDDEEFF00L), 10.0, 64.0, -5.0, 3);
        assertFalse(Arrays.equals(base, diffTime));
        assertFalse(Arrays.equals(base, diffX));
        assertFalse(Arrays.equals(base, diffUuid));
    }

    @Test
    void gridRandomizerStaysBalancedAcross1To5Candidates() {
        for (int n = 1; n <= 5; n++) {
            List<Integer> candidates = new java.util.ArrayList<>(n);
            for (int c = 0; c < n; c++) {
                candidates.add(c);
            }
            int[] wins = new int[n];
            int samples = 4_000;
            for (int i = 0; i < samples; i++) {
                UUID id = new UUID(i * 0x9E3779B97F4A7C15L, i * 0xBF58476D1CE4E5B9L ^ n);
                var outcome = ModuleGridRandomizer.drawAndSelect(
                        1_700_000_000_000L + i * 37L, id, i * 0.5, 64.0, -i * 0.25, candidates);
                if (!outcome.luckyTieFailure() && outcome.winner() != null) {
                    wins[outcome.winner()]++;
                }
            }
            double expected = 1.0 / n;
            for (int c = 0; c < n; c++) {
                double share = (double) wins[c] / samples;
                assertTrue(share >= expected * 0.72 && share <= expected * 1.28,
                        "Unbalanced win share for n=" + n + " c=" + c + ": share=" + share);
            }
        }
    }

    @Test
    void noneChanceServiceParityAndStatisticalAccuracyAcross1To10Percent() {
        assertEquals(1, NoneChanceService.clampPercent(Integer.MIN_VALUE));
        assertEquals(1, NoneChanceService.clampPercent(0));
        assertEquals(5, NoneChanceService.clampPercent(5));
        assertEquals(10, NoneChanceService.clampPercent(11));
        assertEquals(10, NoneChanceService.clampPercent(Integer.MAX_VALUE));

        // Exhaustive 16-case parity check over (hour, minute, second, millis)
        for (int h = 0; h <= 1; h++) {
            for (int m = 0; m <= 1; m++) {
                for (int s = 0; s <= 1; s++) {
                    for (int ms = 0; ms <= 1; ms++) {
                        LocalDateTime dt = LocalDateTime.of(2026, 12, 26, 10 + h, 20 + m, 30 + s, (400 + ms) * 1_000_000);
                        boolean expectedEven = h == 0 && m == 0 && s == 0 && ms == 0;
                        assertEquals(expectedEven, NoneChanceService.isEvenJoinTimestamp(dt));
                    }
                }
            }
        }

        // Statistical accuracy for EVERY nonePercent 1..10
        int samples = 15_000;
        for (int pct = 1; pct <= 10; pct++) {
            int hits = 0;
            for (int i = 0; i < samples; i++) {
                UUID id = new UUID(i * 6364136223846793005L + pct, i * 1442695040888963407L);
                if (NoneChanceService.shouldRollNone(1_700_000_000_000L + i * 13L, id, i, 64.0, -i, pct)) {
                    hits++;
                }
            }
            double rate = (double) hits / samples;
            double expected = pct / 100.0;
            assertTrue(Math.abs(rate - expected) < 0.008,
                    "None roll rate drift at " + pct + "%: actual=" + rate);
        }
    }

    @Test
    void gridPngExporterWritesValidCrc32ChunksPixelExactBlocksAndDeduplicatesCollisions(@TempDir Path tempDir)
            throws IOException {
        List<MobModule> candidates = List.of(
                new MoleModule(),
                new ZombieStubModule(ZombieStubModule.STUB_1_ID),
                new ZombieStubModule(ZombieStubModule.STUB_2_ID)
        );
        int[] grid = new int[256];
        for (int i = 0; i < 256; i++) {
            grid[i] = i % 3;
        }
        int[] palette = {
                GridPngExporter.colorForModuleId(candidates.get(0).getId()),
                GridPngExporter.colorForModuleId(candidates.get(1).getId()),
                GridPngExporter.colorForModuleId(candidates.get(2).getId())
        };
        assertEquals(0x8B5A2B, palette[0], "Mole color must stay earthy brown");
        assertNotEquals(palette[1], palette[2], "Distinct module IDs should hash to distinct colors");

        byte[] png = GridPngExporter.encodePng256Rgb(grid, palette);
        verifyPngChunkCrc32Integrity(png);

        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
        assertEquals(256, img.getWidth());
        assertEquals(256, img.getHeight());
        // Verify every 16x16 grid cell renders pixel-exact RGB
        for (int gy = 0; gy < 16; gy++) {
            for (int gx = 0; gx < 16; gx++) {
                int expectedRgb = palette[grid[(gy << 4) | gx]];
                int cornerRgb = img.getRGB(gx * 16, gy * 16) & 0xFFFFFF;
                int centerRgb = img.getRGB(gx * 16 + 8, gy * 16 + 8) & 0xFFFFFF;
                assertEquals(expectedRgb, cornerRgb);
                assertEquals(expectedRgb, centerRgb);
            }
        }

        // Export twice with identical timestamp -> unique collision-safe filenames + sanitization
        var details = ModuleGridRandomizer.evaluateGridDetailed(grid, candidates);
        Path first = GridPngExporter.exportGrid(
                tempDir, 1_700_000_000_000L, ZoneId.of("UTC"), "zombie/bad:name", candidates, details);
        Path second = GridPngExporter.exportGrid(
                tempDir, 1_700_000_000_000L, ZoneId.of("UTC"), "zombie/bad:name", candidates, details);
        assertTrue(Files.isRegularFile(first));
        assertTrue(Files.isRegularFile(second));
        assertNotEquals(first, second);
        assertTrue(first.getFileName().toString().contains("zombie_bad_name"));
        assertTrue(second.getFileName().toString().endsWith("_1.png"));
    }

    private static void verifyPngChunkCrc32Integrity(byte[] png) {
        assertTrue(png.length > 33);
        int pos = 8; // skip 8-byte PNG signature
        boolean sawIhdr = false;
        boolean sawIdat = false;
        boolean sawIend = false;
        while (pos < png.length) {
            int length = ByteBuffer.wrap(png, pos, 4).getInt();
            String type = new String(png, pos + 4, 4, StandardCharsets.US_ASCII);
            int expectedCrc = ByteBuffer.wrap(png, pos + 8 + length, 4).getInt();
            CRC32 crc = new CRC32();
            crc.update(png, pos + 4, 4 + length);
            assertEquals(expectedCrc, (int) crc.getValue(), "CRC32 mismatch in PNG chunk " + type);
            if ("IHDR".equals(type)) {
                sawIhdr = true;
            } else if ("IDAT".equals(type)) {
                sawIdat = true;
            } else if ("IEND".equals(type)) {
                sawIend = true;
            }
            pos += 12 + length;
        }
        assertEquals(png.length, pos);
        assertTrue(sawIhdr && sawIdat && sawIend, "PNG must contain IHDR, IDAT, and IEND chunks");
    }
}
