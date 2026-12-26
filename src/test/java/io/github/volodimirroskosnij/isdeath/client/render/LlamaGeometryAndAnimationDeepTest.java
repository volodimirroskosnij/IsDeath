package io.github.volodimirroskosnij.isdeath.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.volodimirroskosnij.isdeath.client.render.llama.minigun.MinigunLlamaRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.llama.surprise.SurpriseLlamaRendererSupport;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaController;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Deep 3D geometry, ear-cutout anti-clipping proof, UV-bounds audit, glowmask opacity validation,
 * Minigun collapse &amp; Surprise 4-flask drop trajectory proofs, and continuous head/locomotion sweeps.
 */
class LlamaGeometryAndAnimationDeepTest {

    private static final Path CLIENT_ASSETS = Path.of("src/client/resources/assets/isdeath");
    private static final Path MINIGUN_GEO = CLIENT_ASSETS.resolve("geo/entity/minigun_llama.geo.json");
    private static final Path MINIGUN_ANIM = CLIENT_ASSETS.resolve("animations/entity/minigun_llama.animation.json");
    private static final Path MINIGUN_TEX = CLIENT_ASSETS.resolve("textures/entity/llama/minigun_llama.png");
    private static final Path MINIGUN_GLOW = CLIENT_ASSETS.resolve("textures/entity/llama/minigun_llama_glowmask.png");

    private static final Path SURPRISE_GEO = CLIENT_ASSETS.resolve("geo/entity/surprise_llama.geo.json");
    private static final Path SURPRISE_ANIM = CLIENT_ASSETS.resolve("animations/entity/surprise_llama.animation.json");
    private static final Path SURPRISE_TEX = CLIENT_ASSETS.resolve("textures/entity/llama/surprise_llama.png");
    private static final Path SURPRISE_GLOW = CLIENT_ASSETS.resolve("textures/entity/llama/surprise_llama_glowmask.png");

    @Test
    void surpriseHatBrimLeavesTwoOpen3dEarCutoutSlotsWithZeroOverlap() throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(SURPRISE_GEO)).getAsJsonObject();
        JsonArray bones = root.getAsJsonArray("minecraft:geometry").get(0)
                .getAsJsonObject().getAsJsonArray("bones");

        JsonObject hatBone = findBone(bones, "alchemist_hat");
        assertNotNull(hatBone, "alchemist_hat bone must exist");
        JsonArray hatCubes = hatBone.getAsJsonArray("cubes");
        assertTrue(hatCubes.size() >= 6, "Hat must have 5-piece ear-cutout brim + lower crown");

        // Open ear cutout slots at brim height Y=[33.0..34.0]:
        // Left ear slot:  X=[1.85..4.15], Z=[-10.15..-7.85]
        // Right ear slot: X=[-4.15..-1.85], Z=[-10.15..-7.85]
        for (JsonElement elem : hatCubes) {
            JsonObject cube = elem.getAsJsonObject();
            double[] o = readVec3(cube.getAsJsonArray("origin"));
            double[] s = readVec3(cube.getAsJsonArray("size"));
            double x0 = o[0];
            double x1 = o[0] + s[0];
            double y0 = o[1];
            double y1 = o[1] + s[1];
            double z0 = o[2];
            double z1 = o[2] + s[2];

            if (y0 < 34.0 && y1 > 33.0) {
                boolean hitsLeftSlot = overlaps(x0, x1, 1.85, 4.15) && overlaps(z0, z1, -10.15, -7.85);
                boolean hitsRightSlot = overlaps(x0, x1, -4.15, -1.85) && overlaps(z0, z1, -10.15, -7.85);
                assertFalse(hitsLeftSlot, "Hat brim cube clips into left ear cutout slot: " + cube);
                assertFalse(hitsRightSlot, "Hat brim cube clips into right ear cutout slot: " + cube);
            } else if (y0 >= 34.0) {
                // Lower crown sits strictly between the two flared ears (X in [-2.05..2.05])
                assertTrue(x0 >= -2.05 && x1 <= 2.05,
                        "Lower hat crown must sit cleanly between flared ears: " + cube);
            }
        }
    }

    @Test
    void surpriseBackBottlesSitStrictlyAboveWoodRackWithZeroOverlapOrCoplanarClipping() throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(SURPRISE_GEO)).getAsJsonObject();
        JsonArray bones = root.getAsJsonArray("minecraft:geometry").get(0)
                .getAsJsonObject().getAsJsonArray("bones");

        // Locate wooden back rack cube on body (the widest non-body cube at Y in [22..26])
        JsonObject bodyBone = findBone(bones, "body");
        assertNotNull(bodyBone);
        double[] rackBox = null;
        for (JsonElement elem : bodyBone.getAsJsonArray("cubes")) {
            JsonObject cube = elem.getAsJsonObject();
            double[] o = readVec3(cube.getAsJsonArray("origin"));
            double[] s = readVec3(cube.getAsJsonArray("size"));
            if (o[1] >= 22.0 && o[1] < 24.0 && s[0] >= 8.0 && s[2] >= 8.0) {
                rackBox = new double[]{o[0], o[0] + s[0], o[1], o[1] + s[1], o[2], o[2] + s[2]};
                break;
            }
        }
        assertNotNull(rackBox, "Wooden back rack cube must exist on Surprise Llama body");
        // Wooden rack must clear leather straps (top at Y = 22.28)
        assertTrue(rackBox[2] >= 22.29, "Wooden rack must clear leather straps without Z-fighting: y0=" + rackBox[2]);

        // Collect the 3 back liquid bottle boxes
        List<double[]> bottleBoxes = new ArrayList<>();
        for (String name : List.of("liquid_back_center", "liquid_back_left", "liquid_back_right")) {
            JsonObject bone = findBone(bones, name);
            assertNotNull(bone, "Missing back bottle bone: " + name);
            JsonObject cube = bone.getAsJsonArray("cubes").get(0).getAsJsonObject();
            double[] o = readVec3(cube.getAsJsonArray("origin"));
            double[] s = readVec3(cube.getAsJsonArray("size"));
            double[] box = {o[0], o[0] + s[0], o[1], o[1] + s[1], o[2], o[2] + s[2]};

            // Strictly above the wooden rack top (zero vertical sinking!)
            assertTrue(box[2] >= rackBox[3] - 1e-6,
                    name + " must not sink into wooden back rack: bottleY0=" + box[2] + " rackY1=" + rackBox[3]);
            // Strictly inset from wooden rack outer X/Z walls (zero coplanar side Z-fighting!)
            assertTrue(box[0] >= rackBox[0] + 0.45 && box[1] <= rackBox[1] - 0.45,
                    name + " must stay inset from rack X edges: bottleX=[" + box[0] + "," + box[1] + "]");
            assertTrue(box[4] >= rackBox[4] + 0.45 && box[5] <= rackBox[5] - 0.45,
                    name + " must stay inset from rack Z edges: bottleZ=[" + box[4] + "," + box[5] + "]");
            bottleBoxes.add(box);
        }

        // Every pair of back bottles must have strict separation (>= 0.45px gap in X or Z — zero touching faces!)
        for (int i = 0; i < bottleBoxes.size(); i++) {
            for (int j = i + 1; j < bottleBoxes.size(); j++) {
                double[] a = bottleBoxes.get(i);
                double[] b = bottleBoxes.get(j);
                double gapX = Math.max(b[0] - a[1], a[0] - b[1]);
                double gapZ = Math.max(b[4] - a[5], a[4] - b[5]);
                assertTrue(Math.max(gapX, gapZ) >= 0.45,
                        "Back bottles " + i + " and " + j + " overlap or touch coplanarly: gapX="
                                + gapX + " gapZ=" + gapZ);
            }
        }
    }

    @TestFactory
    Stream<DynamicTest> surpriseAll4FlaskDropAnimationsPopOutwardFallToGroundAndMatchServerDuration()
            throws IOException {
        JsonObject anims = JsonParser.parseString(Files.readString(SURPRISE_ANIM))
                .getAsJsonObject().getAsJsonObject("animations");
        double expectedSeconds = SurpriseLlamaController.FLASK_FALL_DURATION_TICKS / 20.0;

        List<DynamicTest> tests = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            String animName = SurpriseLlamaRendererSupport.ANIM_DROP_FLASKS[idx];
            String boneName = SurpriseLlamaRendererSupport.FLASK_BONE_NAMES[idx];
            boolean leftSide = (idx % 2) == 0;
            tests.add(DynamicTest.dynamicTest(animName, () -> {
                JsonObject anim = anims.getAsJsonObject(animName);
                assertNotNull(anim);
                assertFalse(anim.get("loop").getAsBoolean(), "Flask drop must be non-looping one-shot");
                assertEquals(expectedSeconds, anim.get("animation_length").getAsDouble(), 1e-6);

                JsonObject boneTrack = anim.getAsJsonObject("bones").getAsJsonObject(boneName);
                assertNotNull(boneTrack);
                JsonObject pos = boneTrack.getAsJsonObject("position");
                JsonObject rot = boneTrack.getAsJsonObject("rotation");

                double[] startPos = readVec3(pos.getAsJsonArray("0.0"));
                double[] endPos = readVec3(pos.getAsJsonArray("0.5"));
                double[] endRot = readVec3(rot.getAsJsonArray("0.5"));

                assertEquals(0.0, startPos[0], 1e-6);
                assertEquals(0.0, startPos[1], 1e-6);
                assertEquals(0.0, startPos[2], 1e-6);

                // Must pop OUTWARD away from body (+X for left flasks, -X for right flasks)
                if (leftSide) {
                    assertTrue(endPos[0] >= 3.0, "Left flask must pop outward (+X): " + endPos[0]);
                    assertTrue(endRot[2] <= -100.0, "Left flask must tumble outward (-Z rot): " + endRot[2]);
                } else {
                    assertTrue(endPos[0] <= -3.0, "Right flask must pop outward (-X): " + endPos[0]);
                    assertTrue(endRot[2] >= 100.0, "Right flask must tumble outward (+Z rot): " + endRot[2]);
                }
                // Must fall all the way down to ground level (~-13.5 from Y=13..15)
                assertTrue(endPos[1] <= -12.5, "Flask must fall down to ground level: " + endPos[1]);
            }));
        }
        return tests.stream();
    }

    @Test
    void minigunExhaustedAnimationDropsBodyToFloorSplaysLegsDroopsHeadAndStopsRotor() throws IOException {
        JsonObject anims = JsonParser.parseString(Files.readString(MINIGUN_ANIM))
                .getAsJsonObject().getAsJsonObject("animations");
        JsonObject exhausted = anims.getAsJsonObject(MinigunLlamaRendererSupport.ANIM_EXHAUSTED);
        assertNotNull(exhausted);
        assertTrue(exhausted.get("loop").getAsBoolean());

        JsonObject bones = exhausted.getAsJsonObject("bones");
        double[] bodyPos = readKeyframeVec3(bones.getAsJsonObject("body").getAsJsonObject("position").get("0.0"));
        assertTrue(bodyPos[1] <= -10.0, "Exhausted body must drop onto the ground: y=" + bodyPos[1]);

        double[] headRot = readKeyframeVec3(bones.getAsJsonObject("head").getAsJsonObject("rotation").get("0.0"));
        assertTrue(headRot[0] >= 30.0, "Exhausted head must droop heavily downward: rotX=" + headRot[0]);

        double[] rotorRot = readKeyframeVec3(
                bones.getAsJsonObject("barrel_rotor").getAsJsonObject("rotation").get("0.0"));
        assertEquals(0.0, rotorRot[2], 1e-6, "Exhausted barrel rotor must remain completely stopped");

        for (String leg : List.of("left_front_leg", "right_front_leg", "left_hind_leg", "right_hind_leg")) {
            double[] legRot = readKeyframeVec3(bones.getAsJsonObject(leg).getAsJsonObject("rotation").get("0.0"));
            assertTrue(Math.abs(legRot[0]) >= 70.0, "Exhausted leg must fold/splay flat: " + leg);
        }

        // Verify full 1.6s (32t) fall_down (6 staged keyframes, Y: 0 -> -10.4 matching exhausted@0.0)
        JsonObject fallDown = anims.getAsJsonObject(MinigunLlamaRendererSupport.ANIM_FALL_DOWN);
        assertNotNull(fallDown);
        assertFalse(fallDown.get("loop").getAsBoolean());
        assertEquals(1.6, fallDown.get("animation_length").getAsDouble(), 1e-6);
        JsonObject fallBodyPos = fallDown.getAsJsonObject("bones").getAsJsonObject("body").getAsJsonObject("position");
        assertTrue(fallBodyPos.size() >= 6, "fall_down must have multi-stage visible descent keyframes");
        assertEquals(0.0, readKeyframeVec3(fallBodyPos.get("0.0"))[1], 1e-6);
        assertEquals(bodyPos[1], readKeyframeVec3(fallBodyPos.get("1.6"))[1], 1e-6);

        // Verify full 1.8s (36t) stand_up (6 staged keyframes, Y: -10.4 matching exhausted@0.0 -> 0.0)
        JsonObject standUp = anims.getAsJsonObject(MinigunLlamaRendererSupport.ANIM_STAND_UP);
        assertNotNull(standUp);
        assertFalse(standUp.get("loop").getAsBoolean());
        assertEquals(1.8, standUp.get("animation_length").getAsDouble(), 1e-6);
        JsonObject upBodyPos = standUp.getAsJsonObject("bones").getAsJsonObject("body").getAsJsonObject("position");
        assertTrue(upBodyPos.size() >= 6, "stand_up must have multi-stage visible rising keyframes");
        assertEquals(bodyPos[1], readKeyframeVec3(upBodyPos.get("0.0"))[1], 1e-6);
        assertEquals(0.0, readKeyframeVec3(upBodyPos.get("1.8"))[1], 1e-6);

        // Verify Surprise charge_spit keeps clean vertical head nod with zero side Z roll
        JsonObject surAnims = JsonParser.parseString(Files.readString(SURPRISE_ANIM))
                .getAsJsonObject().getAsJsonObject("animations");
        JsonObject spitHeadRot = surAnims.getAsJsonObject(SurpriseLlamaRendererSupport.ANIM_CHARGE_SPIT)
                .getAsJsonObject("bones").getAsJsonObject("head").getAsJsonObject("rotation");
        for (String t : spitHeadRot.keySet()) {
            double[] vec = readKeyframeVec3(spitHeadRot.get(t));
            assertEquals(0.0, vec[1], 1e-6, "charge_spit must not twist head yaw at t=" + t);
            assertEquals(0.0, vec[2], 1e-6, "charge_spit must not roll head sideways at t=" + t);
        }
    }

    @Test
    void walkLegSwingNeverScissorsOrCollidesBetweenFrontAndHindLegsOnBothLlamas() throws IOException {
        for (Path animPath : List.of(MINIGUN_ANIM, SURPRISE_ANIM)) {
            JsonObject anims = JsonParser.parseString(Files.readString(animPath))
                    .getAsJsonObject().getAsJsonObject("animations");
            String walkKey = animPath.equals(MINIGUN_ANIM)
                    ? MinigunLlamaRendererSupport.ANIM_WALK
                    : SurpriseLlamaRendererSupport.ANIM_WALK;
            JsonObject walkBones = anims.getAsJsonObject(walkKey).getAsJsonObject("bones");
            for (String leg : List.of("left_front_leg", "right_front_leg", "left_hind_leg", "right_hind_leg")) {
                JsonObject rot = walkBones.getAsJsonObject(leg).getAsJsonObject("rotation");
                for (String t : rot.keySet()) {
                    double deg = Math.abs(readKeyframeVec3(rot.get(t))[0]);
                    // Front/hind leg spacing is 11px, leg length is 14px -> max swing <= 20 deg guarantees zero crossing!
                    assertTrue(deg <= 20.0, "Leg swing exceeds anti-scissor bound in " + walkKey + " " + leg + ": " + deg);
                }
            }
        }
    }

    @TestFactory
    Stream<DynamicTest> allCubesInBothLlamaModelsHaveValidInBoundsUvsAndOpaqueTextures() throws IOException {
        List<DynamicTest> tests = new ArrayList<>();
        collectUvCubeTests(tests, "minigun", MINIGUN_GEO, MINIGUN_TEX, MINIGUN_GLOW);
        collectUvCubeTests(tests, "surprise", SURPRISE_GEO, SURPRISE_TEX, SURPRISE_GLOW);
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> locomotionThresholdsAndHeadAngleClampingSweeps() {
        List<DynamicTest> tests = new ArrayList<>();
        float[] swings = {0.0f, 0.01f, 0.049f, 0.05f, 0.051f, 0.15f, 0.4f, 1.0f};
        for (boolean movingFlag : new boolean[]{false, true}) {
            for (float swing : swings) {
                tests.add(DynamicTest.dynamicTest("move=" + movingFlag + "_swing=" + swing, () -> {
                    boolean expected = movingFlag || swing > MinigunLlamaRendererSupport.MIN_WALK_LIMB_SWING;
                    assertEquals(expected, MinigunLlamaRendererSupport.isEffectivelyMoving(movingFlag, swing));
                    assertEquals(expected, SurpriseLlamaRendererSupport.isEffectivelyMoving(movingFlag, swing));
                    assertEquals(
                            expected ? SurpriseLlamaRendererSupport.LocomotionState.WALK
                                    : SurpriseLlamaRendererSupport.LocomotionState.IDLE,
                            SurpriseLlamaRendererSupport.resolveLocomotion(movingFlag, swing)
                    );
                }));
            }
        }
        for (int angle = -360; angle <= 360; angle += 30) {
            final float deg = angle;
            tests.add(DynamicTest.dynamicTest("clamp_deg=" + angle, () -> {
                float minY = MinigunLlamaRendererSupport.clampHeadYaw(deg);
                float minP = MinigunLlamaRendererSupport.clampHeadPitch(deg);
                float surY = SurpriseLlamaRendererSupport.clampHeadYaw(deg);
                float surP = SurpriseLlamaRendererSupport.clampHeadPitch(deg);
                assertTrue(minY >= -50.0f && minY <= 50.0f);
                assertTrue(minP >= -35.0f && minP <= 35.0f);
                assertTrue(surY >= -50.0f && surY <= 50.0f);
                assertTrue(surP >= -35.0f && surP <= 35.0f);
            }));
        }
        return tests.stream();
    }

    private static void collectUvCubeTests(
            List<DynamicTest> out,
            String prefix,
            Path geoPath,
            Path texPath,
            Path glowPath
    ) throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(geoPath)).getAsJsonObject();
        JsonObject geom = root.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        JsonObject desc = geom.getAsJsonObject("description");
        int texW = desc.get("texture_width").getAsInt();
        int texH = desc.get("texture_height").getAsInt();
        BufferedImage diff = ImageIO.read(texPath.toFile());
        BufferedImage glow = ImageIO.read(glowPath.toFile());

        // Global glowmask sanity: every lit glow pixel must sit over an opaque diffuse pixel
        out.add(DynamicTest.dynamicTest(prefix + "_glowmask_aligns_with_diffuse", () -> {
            for (int y = 0; y < texH; y++) {
                for (int x = 0; x < texW; x++) {
                    int gAlpha = (glow.getRGB(x, y) >>> 24) & 0xFF;
                    if (gAlpha > 0) {
                        int dAlpha = (diff.getRGB(x, y) >>> 24) & 0xFF;
                        assertTrue(dAlpha > 0, "Orphan glow pixel at (" + x + "," + y + ") in " + prefix);
                    }
                }
            }
        }));

        for (JsonElement boneElem : geom.getAsJsonArray("bones")) {
            JsonObject bone = boneElem.getAsJsonObject();
            String boneName = bone.get("name").getAsString();
            if (!bone.has("cubes")) {
                continue;
            }
            JsonArray cubes = bone.getAsJsonArray("cubes");
            for (int ci = 0; ci < cubes.size(); ci++) {
                JsonObject cube = cubes.get(ci).getAsJsonObject();
                final int cubeIdx = ci;
                out.add(DynamicTest.dynamicTest(prefix + "_" + boneName + "_cube" + cubeIdx, () -> {
                    double[] size = readVec3(cube.getAsJsonArray("size"));
                    JsonArray uv = cube.getAsJsonArray("uv");
                    int u = uv.get(0).getAsInt();
                    int v = uv.get(1).getAsInt();
                    int w = Math.max(1, (int) Math.floor(size[0] + 1e-6));
                    int h = Math.max(1, (int) Math.floor(size[1] + 1e-6));
                    int d = Math.max(1, (int) Math.floor(size[2] + 1e-6));
                    int boxW = 2 * d + 2 * w;
                    int boxH = d + h;
                    assertTrue(u >= 0 && v >= 0 && u + boxW <= texW && v + boxH <= texH,
                            "UV out of bounds for " + boneName + "[" + cubeIdx + "]: u=" + u + " v=" + v
                                    + " box=" + boxW + "x" + boxH);
                    // Front face at (u + d, v + d) must be painted opaque
                    int frontAlpha = (diff.getRGB(u + d, v + d) >>> 24) & 0xFF;
                    assertTrue(frontAlpha >= 200,
                            "Unpainted transparent front face UV for " + boneName + "[" + cubeIdx + "]");
                }));
            }
        }
    }

    private static JsonObject findBone(JsonArray bones, String name) {
        for (JsonElement elem : bones) {
            JsonObject obj = elem.getAsJsonObject();
            if (name.equals(obj.get("name").getAsString())) {
                return obj;
            }
        }
        return null;
    }

    private static double[] readKeyframeVec3(JsonElement elem) {
        if (elem.isJsonObject()) {
            return readVec3(elem.getAsJsonObject().getAsJsonArray("vector"));
        }
        return readVec3(elem.getAsJsonArray());
    }

    private static double[] readVec3(JsonArray arr) {
        return new double[]{
                arr.get(0).getAsDouble(),
                arr.get(1).getAsDouble(),
                arr.get(2).getAsDouble()
        };
    }

    private static boolean overlaps(double a0, double a1, double b0, double b1) {
        return a0 < b1 && a1 > b0;
    }
}
