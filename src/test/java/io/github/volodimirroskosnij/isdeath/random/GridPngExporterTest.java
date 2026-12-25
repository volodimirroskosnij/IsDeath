package io.github.volodimirroskosnij.isdeath.random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.ZombieStubModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.zip.InflaterInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GridPngExporterTest {

    private static final List<MobModule> ZOMBIE_MODULES = List.of(
            new MoleModule(),
            new ZombieStubModule(ZombieStubModule.STUB_1_ID),
            new ZombieStubModule(ZombieStubModule.STUB_2_ID)
    );

    @Test
    void exportsReadable256x256RgbPngMatchingGridColorsAndFilename(@TempDir Path tempDir) throws Exception {
        long timeMillis = LocalDateTime.of(2026, 12, 1, 22, 55, 12, 420_000_000)
                .toInstant(ZoneOffset.UTC)
                .toEpochMilli();

        int[] grid = new int[ModuleGridRandomizer.CELL_COUNT];
        // Make zombie.stub.1 (index 1) win cleanly: 100 zombie.stub.1, 80 mole, 76 zombie.stub.2
        for (int i = 0; i < grid.length; i++) {
            if (i < 100) {
                grid[i] = 1; // zombie.stub.1
            } else if (i < 180) {
                grid[i] = 0; // mole
            } else {
                grid[i] = 2; // zombie.stub.2
            }
        }
        ModuleGridRandomizer.RollDetails<MobModule> details =
                ModuleGridRandomizer.evaluateGridDetailed(grid, ZOMBIE_MODULES);

        Path outFile = GridPngExporter.exportGrid(
                tempDir, timeMillis, ZoneOffset.UTC, "zombie", ZOMBIE_MODULES, details);

        assertEquals("2026-12-01_22-55-12-420_zombie_zombie.stub.1_80-100-76.png", outFile.getFileName().toString());
        assertTrue(Files.exists(outFile));

        byte[] bytes = Files.readAllBytes(outFile);
        // Verify PNG magic signature + IHDR dimensions 256x256
        assertEquals((byte) 0x89, bytes[0]);
        assertEquals((byte) 'P', bytes[1]);
        assertEquals((byte) 'N', bytes[2]);
        assertEquals((byte) 'G', bytes[3]);
        int width = readIntBe(bytes, 16);
        int height = readIntBe(bytes, 20);
        assertEquals(256, width);
        assertEquals(256, height);

        // Decompress IDAT payload and check top-left (0,0 -> zombie.stub.1) and bottom-right (15,15 -> zombie.stub.2) pixel blocks
        byte[] idat = extractChunk(bytes, "IDAT");
        ByteArrayOutputStream rawScanlines = new ByteArrayOutputStream();
        try (InflaterInputStream inflater = new InflaterInputStream(new ByteArrayInputStream(idat))) {
            inflater.transferTo(rawScanlines);
        }
        byte[] scanlines = rawScanlines.toByteArray();
        int stride = 1 + 256 * 3;
        assertEquals(256 * stride, scanlines.length);

        // Top-left 16x16 block should be zombie.stub.1
        int topLeftRgb = GridPngExporter.colorForModuleId(ZombieStubModule.STUB_1_ID);
        assertPixelRgb(scanlines, stride, 0, 0, topLeftRgb);
        assertPixelRgb(scanlines, stride, 15, 15, topLeftRgb);

        // Bottom-right 16x16 block (grid idx 255) should be zombie.stub.2
        int bottomRightRgb = GridPngExporter.colorForModuleId(ZombieStubModule.STUB_2_ID);
        assertPixelRgb(scanlines, stride, 255, 255, bottomRightRgb);
    }

    @Test
    void collisionWithinSameMillisecondAppendsIncrementingSuffixAndFormatsLuckyTie(@TempDir Path tempDir) throws Exception {
        long timeMillis = LocalDateTime.of(2026, 12, 1, 22, 55, 12, 420_000_000)
                .toInstant(ZoneOffset.UTC)
                .toEpochMilli();

        int[] tieGrid = new int[ModuleGridRandomizer.CELL_COUNT];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                tieGrid[(y << 4) | x] = (x < 8) ? 0 : 1; // 128 mole, 128 zombie.stub.1, 0 zombie.stub.2 -> luckyTie
            }
        }
        ModuleGridRandomizer.RollDetails<MobModule> details =
                ModuleGridRandomizer.evaluateGridDetailed(tieGrid, ZOMBIE_MODULES);
        assertTrue(details.outcome().luckyTieFailure());

        Path first = GridPngExporter.exportGrid(tempDir, timeMillis, ZoneOffset.UTC, "zombie", ZOMBIE_MODULES, details);
        Path second = GridPngExporter.exportGrid(tempDir, timeMillis, ZoneOffset.UTC, "zombie", ZOMBIE_MODULES, details);
        Path third = GridPngExporter.exportGrid(tempDir, timeMillis, ZoneOffset.UTC, "zombie", ZOMBIE_MODULES, details);

        assertEquals("2026-12-01_22-55-12-420_zombie_lucky_tie_128-128-0.png", first.getFileName().toString());
        assertEquals("2026-12-01_22-55-12-420_zombie_lucky_tie_128-128-0_1.png", second.getFileName().toString());
        assertEquals("2026-12-01_22-55-12-420_zombie_lucky_tie_128-128-0_2.png", third.getFileName().toString());
    }

    @Test
    void futureModuleIdsReceiveDeterministicValidRgbColors() {
        int c1 = GridPngExporter.colorForModuleId("skeleton_sniper");
        int c2 = GridPngExporter.colorForModuleId("skeleton_sniper");
        int c3 = GridPngExporter.colorForModuleId("creeper_phantom");
        assertEquals(c1, c2);
        assertTrue(c1 != 0);
        assertTrue(c1 != c3);
    }

    private static int readIntBe(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 24)
                | ((data[offset + 1] & 0xFF) << 16)
                | ((data[offset + 2] & 0xFF) << 8)
                | (data[offset + 3] & 0xFF);
    }

    private static byte[] extractChunk(byte[] png, String targetType) {
        int pos = 8;
        while (pos + 12 <= png.length) {
            int len = readIntBe(png, pos);
            String type = new String(png, pos + 4, 4);
            if (targetType.equals(type)) {
                byte[] out = new byte[len];
                System.arraycopy(png, pos + 8, out, 0, len);
                return out;
            }
            pos += 12 + len;
        }
        throw new AssertionError("Missing PNG chunk: " + targetType);
    }

    private static void assertPixelRgb(byte[] scanlines, int stride, int px, int py, int expectedRgb) {
        int offset = py * stride + 1 + px * 3;
        int actualRgb = ((scanlines[offset] & 0xFF) << 16)
                | ((scanlines[offset + 1] & 0xFF) << 8)
                | (scanlines[offset + 2] & 0xFF);
        assertEquals(expectedRgb, actualRgb);
    }
}
