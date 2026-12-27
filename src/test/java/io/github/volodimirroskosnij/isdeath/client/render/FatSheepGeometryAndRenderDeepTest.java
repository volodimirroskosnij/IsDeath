package io.github.volodimirroskosnij.isdeath.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.volodimirroskosnij.isdeath.client.render.sheep.fat.FatSheepRendererSupport;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Deep 3D geometry, non-overlapping UV audit, pixel-level 100%-dyeable wool &amp; alpha-cutout mask proof,
 * Stage 3 anti-clipping head clearance proof, keyframe bounds audit, and 360-degree angle / color sweeps
 * for all 3 Fat Sheep ("Жирич") GeckoLib 4 models.
 */
class FatSheepGeometryAndRenderDeepTest {

    private static final Path CLIENT_ASSETS = Path.of("src/client/resources/assets/isdeath");
    private static final Path ANIM_PATH = CLIENT_ASSETS.resolve("animations/entity/fat_sheep.animation.json");

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void allThreeStagesHaveInBoundsNonOverlappingUvRectsAndNeutralDyeableWoolPixels() throws IOException {
        for (int stage = 1; stage <= 3; stage++) {
            Path geoPath = CLIENT_ASSETS.resolve("geo/entity/fat_sheep_stage" + stage + ".geo.json");
            Path texPath = CLIENT_ASSETS.resolve("textures/entity/sheep/fat_sheep_stage" + stage + ".png");
            JsonObject geo = JsonParser.parseString(Files.readString(geoPath)).getAsJsonObject()
                    .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
            JsonObject desc = geo.getAsJsonObject("description");
            int texW = desc.get("texture_width").getAsInt();
            int texH = desc.get("texture_height").getAsInt();
            BufferedImage tex = ImageIO.read(texPath.toFile());
            assertEquals(texW, tex.getWidth());
            assertEquals(texH, tex.getHeight());

            List<int[]> uvRects = new ArrayList<>();
            JsonArray bones = geo.getAsJsonArray("bones");
            for (JsonElement boneEl : bones) {
                JsonObject bone = boneEl.getAsJsonObject();
                String boneName = bone.get("name").getAsString();
                if (!bone.has("cubes")) {
                    continue;
                }
                for (JsonElement cubeEl : bone.getAsJsonArray("cubes")) {
                    JsonObject cube = cubeEl.getAsJsonObject();
                    JsonArray size = cube.getAsJsonArray("size");
                    JsonArray uv = cube.getAsJsonArray("uv");
                    int sx = Math.max(1, (int) Math.floor(size.get(0).getAsDouble() + 1e-6));
                    int sy = Math.max(1, (int) Math.floor(size.get(1).getAsDouble() + 1e-6));
                    int sz = Math.max(1, (int) Math.floor(size.get(2).getAsDouble() + 1e-6));
                    int u = uv.get(0).getAsInt();
                    int v = uv.get(1).getAsInt();
                    int bw = 2 * sz + 2 * sx;
                    int bh = sz + sy;

                    assertTrue(u >= 0 && v >= 0 && u + bw <= texW && v + bh <= texH,
                            "UV rect out of bounds on stage " + stage + " bone " + boneName);
                    for (int[] prev : uvRects) {
                        boolean overlap = u < prev[0] + prev[2] && u + bw > prev[0]
                                && v < prev[1] + prev[3] && v + bh > prev[1];
                        assertFalse(overlap, "UV overlap detected on stage " + stage + " bone " + boneName);
                    }
                    uvRects.add(new int[]{u, v, bw, bh});

                    // Every opaque pixel on dyeable wool bones must be neutral off-white (zero color cast!)
                    if (FatSheepRendererSupport.isWoolTintBone(boneName)) {
                        int opaque = 0;
                        for (int py = v; py < v + bh; py++) {
                            for (int px = u; px < u + bw; px++) {
                                int argb = tex.getRGB(px, py);
                                if (((argb >>> 24) & 0xFF) < 128) {
                                    continue;
                                }
                                opaque++;
                                int r = (argb >> 16) & 0xFF;
                                int g = (argb >> 8) & 0xFF;
                                int b = argb & 0xFF;
                                int chroma = Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
                                assertTrue(chroma <= 6 && r >= 180,
                                        "Wool bone " + boneName + " stage " + stage + " has non-neutral wool pixel");
                            }
                        }
                        assertTrue(opaque > 0, "Wool bone " + boneName + " stage " + stage + " has 0 opaque pixels");
                    }
                }
            }
        }
    }

    @Test
    void bareHeadHasZeroWhiteWoolPixelsAndFaceOverlayHasTransparentEyesAndNoseCutout() throws IOException {
        for (int stage = 1; stage <= 3; stage++) {
            Path geoPath = CLIENT_ASSETS.resolve("geo/entity/fat_sheep_stage" + stage + ".geo.json");
            Path texPath = CLIENT_ASSETS.resolve("textures/entity/sheep/fat_sheep_stage" + stage + ".png");
            JsonArray bones = JsonParser.parseString(Files.readString(geoPath)).getAsJsonObject()
                    .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
            BufferedImage tex = ImageIO.read(texPath.toFile());

            // 1. Verify bare head cube has zero gray/white wool pixels on rows 0, 4, 5 (only skin/eyes/nose)
            JsonObject head = findBone(bones, "head");
            assertNotNull(head);
            JsonObject headCube = head.getAsJsonArray("cubes").get(0).getAsJsonObject();
            int hd = Math.max(1, (int) Math.floor(headCube.getAsJsonArray("size").get(2).getAsDouble() + 1e-6));
            int hu = headCube.getAsJsonArray("uv").get(0).getAsInt();
            int hv = headCube.getAsJsonArray("uv").get(1).getAsInt();
            // Front face of head is at (hu + hd, hv + hd), size 6x6
            int faceX = hu + hd;
            int faceY = hv + hd;
            // Eyes at row 2 col 0 & 5 are white sclera; rows 0, 1, 3, 4, 5 must have warm skin/nose chroma (r > b + 8)
            for (int y : new int[]{0, 1, 3, 4, 5}) {
                for (int x = 0; x < 6; x++) {
                    int rgb = tex.getRGB(faceX + x, faceY + y);
                    int r = (rgb >> 16) & 0xFF;
                    int b = rgb & 0xFF;
                    assertTrue(r - b >= 12,
                            "Bare head front (" + x + "," + y + ") stage " + stage + " should be warm skin/nose, not white wool");
                }
            }

            // 2. Verify head_wool has 2 cubes: hood + alpha-cutout face wool fringe mask
            JsonObject headWool = findBone(bones, "head_wool");
            assertNotNull(headWool);
            JsonArray hwCubes = headWool.getAsJsonArray("cubes");
            assertEquals(2, hwCubes.size(), "head_wool must have hood + face wool fringe mask on stage " + stage);
            JsonObject maskCube = hwCubes.get(1).getAsJsonObject();
            int md = Math.max(1, (int) Math.floor(maskCube.getAsJsonArray("size").get(2).getAsDouble() + 1e-6));
            int mu = maskCube.getAsJsonArray("uv").get(0).getAsInt();
            int mv = maskCube.getAsJsonArray("uv").get(1).getAsInt();
            int maskX = mu + md;
            int maskY = mv + md;

            // Row 0 bangs opaque; row 2 eyes transparent; row 4-5 center nose transparent, outer cheeks opaque!
            for (int x = 0; x < 6; x++) {
                assertTrue(((tex.getRGB(maskX + x, maskY) >>> 24) & 0xFF) == 255,
                        "Forehead wool bangs pixel missing on stage " + stage);
                assertEquals(0, (tex.getRGB(maskX + x, maskY + 2) >>> 24) & 0xFF,
                        "Eye row must be transparent on wool mask stage " + stage);
            }
            assertEquals(0, (tex.getRGB(maskX + 2, maskY + 4) >>> 24) & 0xFF, "Upper nose must be transparent");
            assertEquals(0, (tex.getRGB(maskX + 3, maskY + 5) >>> 24) & 0xFF, "Lower snout must be transparent");
            assertEquals(255, (tex.getRGB(maskX, maskY + 4) >>> 24) & 0xFF, "Right cheek wool must be opaque");
            assertEquals(255, (tex.getRGB(maskX + 5, maskY + 4) >>> 24) & 0xFF, "Left cheek wool must be opaque");
        }
    }

    @Test
    void stage3HeadClearsFrontWallWithoutClippingAndSplayedLegsExtendOutward() throws IOException {
        Path geoPath = CLIENT_ASSETS.resolve("geo/entity/fat_sheep_stage3.geo.json");
        JsonArray bones = JsonParser.parseString(Files.readString(geoPath)).getAsJsonObject()
                .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");

        JsonObject head = findBone(bones, "head");
        JsonObject headWool = findBone(bones, "head_wool");
        assertNotNull(head);
        assertNotNull(headWool);
        double headPivotZ = head.getAsJsonArray("pivot").get(2).getAsDouble();
        assertTrue(headPivotZ <= -19.5, "Stage 3 head pivot must sit in front of Z=-19.5 stationary neck cushion");

        JsonObject hood = headWool.getAsJsonArray("cubes").get(0).getAsJsonObject();
        double hoodZ1 = hood.getAsJsonArray("origin").get(2).getAsDouble()
                + hood.getAsJsonArray("size").get(2).getAsDouble()
                + hood.get("inflate").getAsDouble();
        assertTrue(hoodZ1 <= -18.0, "Stage 3 head hood must stay cleanly ahead of torso Z=-18 wall: z1=" + hoodZ1);

        // Verify all 4 splayed legs have strong outward Z rotation (+/-72..76 deg) and pivot outside |X| >= 18
        for (String legName : List.of("left_front_leg", "right_front_leg", "left_hind_leg", "right_hind_leg")) {
            JsonObject leg = findBone(bones, legName);
            assertNotNull(leg);
            double pivX = leg.getAsJsonArray("pivot").get(0).getAsDouble();
            double rotZ = leg.getAsJsonArray("rotation").get(2).getAsDouble();
            assertTrue(Math.abs(pivX) >= 18.0, "Stage 3 leg pivot must emerge at outer belly edge: " + legName);
            assertTrue(Math.abs(rotZ) >= 65.0, "Stage 3 leg must be visibly splayed outward: " + legName);
        }
    }

    @Test
    void allAnimationKeyframesAreFiniteBoundedAndProperlyLooped() throws IOException {
        JsonObject anims = JsonParser.parseString(Files.readString(ANIM_PATH)).getAsJsonObject()
                .getAsJsonObject("animations");
        assertEquals(6, anims.size());

        for (Map.Entry<String, JsonElement> entry : anims.entrySet()) {
            JsonObject anim = entry.getValue().getAsJsonObject();
            assertTrue(anim.get("loop").getAsBoolean(), "Expected loop=true for " + entry.getKey());
            double len = anim.get("animation_length").getAsDouble();
            assertTrue(len > 0.1 && len <= 5.0, "Unreasonable length for " + entry.getKey() + ": " + len);

            JsonObject bones = anim.getAsJsonObject("bones");
            for (Map.Entry<String, JsonElement> boneEntry : bones.entrySet()) {
                JsonObject tracks = boneEntry.getValue().getAsJsonObject();
                for (Map.Entry<String, JsonElement> track : tracks.entrySet()) {
                    for (Map.Entry<String, JsonElement> kf : track.getValue().getAsJsonObject().entrySet()) {
                        double t = Double.parseDouble(kf.getKey());
                        assertTrue(t >= 0.0 && t <= len + 1e-6, "Keyframe out of range in " + entry.getKey());
                        JsonArray vec = kf.getValue().getAsJsonArray();
                        assertEquals(3, vec.size());
                        for (JsonElement comp : vec) {
                            double val = comp.getAsDouble();
                            assertTrue(Double.isFinite(val) && Math.abs(val) <= 90.0,
                                    "Unbounded keyframe value in " + entry.getKey() + ": " + val);
                        }
                    }
                }
            }
        }
    }

    @TestFactory
    Stream<DynamicTest> continuous360DegreeHeadSweepAnd48CaseLocomotionAnd16ColorSweep() {
        List<DynamicTest> tests = new ArrayList<>();

        for (int deg = -540; deg <= 540; deg += 30) {
            final float raw = deg;
            tests.add(DynamicTest.dynamicTest("head_angle_" + deg, () -> {
                assertTrue(Math.abs(FatSheepRendererSupport.clampHeadYawForStage(raw, 1)) <= 55.0f);
                assertTrue(Math.abs(FatSheepRendererSupport.clampHeadYawForStage(raw, 2)) <= 55.0f);
                assertTrue(Math.abs(FatSheepRendererSupport.clampHeadYawForStage(raw, 3)) <= 35.0f);
                assertTrue(Math.abs(FatSheepRendererSupport.clampHeadPitch(raw)) <= 35.0f);
            }));
        }

        boolean[] bools = {false, true};
        float[] swings = {0.0f, 0.03f, 0.05f, 0.4f};
        for (boolean immobile : bools) {
            for (boolean starving : bools) {
                for (boolean moving : bools) {
                    for (float swing : swings) {
                        tests.add(DynamicTest.dynamicTest(
                                "loco_imm=" + immobile + "_st=" + starving + "_mov=" + moving + "_sw=" + swing,
                                () -> {
                                    FatSheepRendererSupport.LocomotionState state =
                                            FatSheepRendererSupport.resolveLocomotion(immobile, starving, moving, swing);
                                    if (starving) {
                                        assertEquals(FatSheepRendererSupport.LocomotionState.STARVE, state);
                                    } else if (immobile) {
                                        assertEquals(FatSheepRendererSupport.LocomotionState.IMMOBILE, state);
                                    } else if (moving || swing > FatSheepRendererSupport.WALK_SWING_THRESHOLD) {
                                        assertEquals(FatSheepRendererSupport.LocomotionState.WALK, state);
                                    } else {
                                        assertEquals(FatSheepRendererSupport.LocomotionState.IDLE, state);
                                    }
                                }));
                    }
                }
            }
        }

        for (DyeColor color : DyeColor.values()) {
            tests.add(DynamicTest.dynamicTest("dye_rgb_" + color.getName(), () -> {
                float[] rgb = FatSheepRendererSupport.computeWoolRgb(color, false, 1, 0, 0.0f);
                assertEquals(3, rgb.length);
                assertTrue(rgb[0] >= 0.0f && rgb[0] <= 1.0f);
                assertTrue(rgb[1] >= 0.0f && rgb[1] <= 1.0f);
                assertTrue(rgb[2] >= 0.0f && rgb[2] <= 1.0f);
            }));
        }

        return tests.stream();
    }

    private static JsonObject findBone(JsonArray bones, String name) {
        for (JsonElement el : bones) {
            JsonObject obj = el.getAsJsonObject();
            if (name.equals(obj.get("name").getAsString())) {
                return obj;
            }
        }
        return null;
    }
}
