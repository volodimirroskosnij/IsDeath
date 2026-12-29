package io.github.volodimirroskosnij.isdeath.random;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Pure-Java 256x256 pixel-art PNG renderer and exporter for rolled 16x16 module grids.
 */
public final class GridPngExporter {

    public static final String OUTPUT_DIR_NAME = "random_png";
    public static final int SCALE = 16;
    public static final int IMAGE_SIZE = ModuleGridRandomizer.GRID_WIDTH * SCALE;

    private static final DateTimeFormatter FILE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS", Locale.ROOT);

    private static final byte[] PNG_SIGNATURE = new byte[] {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    private GridPngExporter() {
    }

    public static Path getDefaultOutputDir() {
        return FabricLoader.getInstance().getGameDir().resolve(OUTPUT_DIR_NAME);
    }

    public static int colorForModuleId(String moduleId) {
        if (MoleModule.ID.equals(moduleId)) {
            return 0x8B5A2B;
        }
        // Deterministic bright HSV -> RGB fallback for all other modules
        int h = moduleId == null ? 0 : moduleId.hashCode();
        float hue = Math.floorMod(h, 360) / 360.0f;
        return hsvToRgb(hue, 0.78f, 0.92f);
    }

    public static String buildBaseFilename(
            long timeMillis,
            ZoneId zoneId,
            String mobPath,
            ModuleGridRandomizer.RollDetails<? extends MobModule> details
    ) {
        String timestamp = FILE_TIME_FORMAT.format(Instant.ofEpochMilli(timeMillis).atZone(zoneId));
        String safeMob = sanitizeSegment(mobPath);
        String result = details.outcome().luckyTieFailure()
                ? "lucky_tie"
                : sanitizeSegment(Objects.requireNonNull(details.outcome().winner()).getId());

        int[] counts = details.totalCounts();
        StringBuilder countBuilder = new StringBuilder();
        for (int i = 0; i < counts.length; i++) {
            if (i > 0) {
                countBuilder.append('-');
            }
            countBuilder.append(counts[i]);
        }
        return timestamp + "_" + safeMob + "_" + result + "_" + countBuilder;
    }

    public static Path exportGrid(
            Path outputDir,
            long timeMillis,
            ZoneId zoneId,
            String mobPath,
            List<? extends MobModule> candidates,
            ModuleGridRandomizer.RollDetails<? extends MobModule> details
    ) throws IOException {
        Objects.requireNonNull(outputDir, "outputDir");
        Objects.requireNonNull(zoneId, "zoneId");
        Objects.requireNonNull(candidates, "candidates");
        Objects.requireNonNull(details, "details");

        Files.createDirectories(outputDir);
        String baseName = buildBaseFilename(timeMillis, zoneId, mobPath, details);
        Path target = resolveUniquePath(outputDir, baseName);

        int[] paletteRgb = new int[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) {
            paletteRgb[i] = colorForModuleId(candidates.get(i).getId());
        }

        byte[] pngBytes = encodePng256Rgb(details.grid(), paletteRgb);
        Files.write(target, pngBytes);
        return target;
    }

    public static byte[] encodePng256Rgb(int[] grid, int[] paletteRgb) throws IOException {
        if (grid.length != ModuleGridRandomizer.CELL_COUNT) {
            throw new IllegalArgumentException("Expected grid length " + ModuleGridRandomizer.CELL_COUNT);
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream(8192);
        out.write(PNG_SIGNATURE);

        // IHDR chunk (256x256, 8-bit RGB)
        byte[] ihdr = new byte[13];
        writeIntBe(ihdr, 0, IMAGE_SIZE);
        writeIntBe(ihdr, 4, IMAGE_SIZE);
        ihdr[8] = 8; // bit depth
        ihdr[9] = 2; // color type: Truecolor RGB
        ihdr[10] = 0;
        ihdr[11] = 0;
        ihdr[12] = 0;
        writeChunk(out, "IHDR", ihdr);

        // IDAT chunk: build one scanline per grid row (16) and emit it SCALE (16) times
        ByteArrayOutputStream idatRaw = new ByteArrayOutputStream(8192);
        try (DeflaterOutputStream deflater = new DeflaterOutputStream(idatRaw)) {
            byte[] scanline = new byte[1 + IMAGE_SIZE * 3];
            scanline[0] = 0; // filter: None
            for (int gy = 0; gy < ModuleGridRandomizer.GRID_HEIGHT; gy++) {
                int rowOffset = gy << 4;
                for (int gx = 0; gx < ModuleGridRandomizer.GRID_WIDTH; gx++) {
                    int colorIdx = grid[rowOffset | gx];
                    if (colorIdx < 0 || colorIdx >= paletteRgb.length) {
                        throw new IllegalArgumentException("Invalid color index: " + colorIdx);
                    }
                    int rgb = paletteRgb[colorIdx];
                    byte r = (byte) ((rgb >>> 16) & 0xFF);
                    byte g = (byte) ((rgb >>> 8) & 0xFF);
                    byte b = (byte) (rgb & 0xFF);

                    int pxStart = gx * SCALE;
                    for (int sx = 0; sx < SCALE; sx++) {
                        int base = 1 + (pxStart + sx) * 3;
                        scanline[base] = r;
                        scanline[base + 1] = g;
                        scanline[base + 2] = b;
                    }
                }
                for (int sy = 0; sy < SCALE; sy++) {
                    deflater.write(scanline);
                }
            }
        }
        writeChunk(out, "IDAT", idatRaw.toByteArray());
        writeChunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static Path resolveUniquePath(Path outputDir, String baseName) {
        Path normalizedDir = outputDir.toAbsolutePath().normalize();
        Path candidate = normalizedDir.resolve(baseName + ".png").normalize();
        if (!candidate.startsWith(normalizedDir)) {
            throw new IllegalArgumentException("Refusing to write PNG outside outputDir: " + candidate);
        }
        int suffix = 1;
        while (Files.exists(candidate)) {
            candidate = normalizedDir.resolve(baseName + "_" + suffix + ".png").normalize();
            suffix++;
        }
        return candidate;
    }

    private static String sanitizeSegment(String value) {
        if (value == null || value.isEmpty()) {
            return "unknown";
        }
        return value.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private static void writeChunk(ByteArrayOutputStream out, String type, byte[] data) throws IOException {
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        byte[] lenBytes = new byte[4];
        writeIntBe(lenBytes, 0, data.length);
        out.write(lenBytes);
        out.write(typeBytes);
        out.write(data);

        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        byte[] crcBytes = new byte[4];
        writeIntBe(crcBytes, 0, (int) crc.getValue());
        out.write(crcBytes);
    }

    private static void writeIntBe(byte[] buf, int offset, int value) {
        buf[offset] = (byte) ((value >>> 24) & 0xFF);
        buf[offset + 1] = (byte) ((value >>> 16) & 0xFF);
        buf[offset + 2] = (byte) ((value >>> 8) & 0xFF);
        buf[offset + 3] = (byte) (value & 0xFF);
    }

    private static int hsvToRgb(float hue, float saturation, float value) {
        float h = (hue - (float) Math.floor(hue)) * 6.0f;
        int sector = (int) Math.floor(h);
        float f = h - sector;
        float p = value * (1.0f - saturation);
        float q = value * (1.0f - f * saturation);
        float t = value * (1.0f - (1.0f - f) * saturation);
        float r;
        float g;
        float b;
        switch (sector % 6) {
            case 0 -> {
                r = value;
                g = t;
                b = p;
            }
            case 1 -> {
                r = q;
                g = value;
                b = p;
            }
            case 2 -> {
                r = p;
                g = value;
                b = t;
            }
            case 3 -> {
                r = p;
                g = q;
                b = value;
            }
            case 4 -> {
                r = t;
                g = p;
                b = value;
            }
            default -> {
                r = value;
                g = p;
                b = q;
            }
        }
        return ((Math.round(r * 255.0f) & 0xFF) << 16)
                | ((Math.round(g * 255.0f) & 0xFF) << 8)
                | (Math.round(b * 255.0f) & 0xFF);
    }
}
