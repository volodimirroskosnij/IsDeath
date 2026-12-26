package io.github.volodimirroskosnij.isdeath.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.eliotlash.mclib.math.IValue;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze.KamikazeRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleRendererSupport;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.keyframe.BoneAnimation;
import software.bernie.geckolib.core.keyframe.Keyframe;
import software.bernie.geckolib.core.keyframe.KeyframeStack;
import software.bernie.geckolib.core.molang.MolangParser;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.util.JsonUtil;

/**
 * Exhaustive asset, geometry, UV, texture, glowmask, keyframe, easing, seam-continuity,
 * anatomical-safety, and real GeckoLib 4 baking tests for both Mole Zombie and Kamikaze Camel.
 */
class GeoModelAndAnimationAssetTest {

    private static final Path CLIENT_ASSETS = Path.of("src/client/resources/assets/isdeath");

    private static final Path MOLE_GEO = CLIENT_ASSETS.resolve("geo/entity/mole_zombie.geo.json");
    private static final Path MOLE_ANIM = CLIENT_ASSETS.resolve("animations/entity/mole_zombie.animation.json");
    private static final List<Path> MOLE_TEXTURES = List.of(
            CLIENT_ASSETS.resolve("textures/entity/mole/undeadminer_a.png"),
            CLIENT_ASSETS.resolve("textures/entity/mole/undeadminer_b.png"),
            CLIENT_ASSETS.resolve("textures/entity/mole/undeadminer_c.png")
    );
    private static final Path MOLE_GLOW = CLIENT_ASSETS.resolve("textures/entity/mole/mole_headlamp_glow.png");

    private static final Path KAMIKAZE_GEO = CLIENT_ASSETS.resolve("geo/entity/kamikaze_camel.geo.json");
    private static final Path KAMIKAZE_ANIM = CLIENT_ASSETS.resolve("animations/entity/kamikaze_camel.animation.json");
    private static final Path KAMIKAZE_TEX = CLIENT_ASSETS.resolve("textures/entity/camel/kamikaze_camel.png");
    private static final Path KAMIKAZE_GLOW = CLIENT_ASSETS.resolve("textures/entity/camel/kamikaze_camel_glowmask.png");

    private static final Set<String> VALID_GECKOLIB_EASINGS = Set.of(
            "linear", "none", "step",
            "easeinsine", "easeoutsine", "easeinoutsine",
            "easeinquad", "easeoutquad", "easeinoutquad",
            "easeincubic", "easeoutcubic", "easeinoutcubic",
            "easeinquart", "easeoutquart", "easeinoutquart",
            "easeinquint", "easeoutquint", "easeinoutquint",
            "easeinexpo", "easeoutexpo", "easeinoutexpo",
            "easeincirc", "easeoutcirc", "easeinoutcirc",
            "easeinback", "easeoutback", "easeinoutback",
            "easeinelastic", "easeoutelastic", "easeinoutelastic",
            "easeinbounce", "easeoutbounce", "easeinoutbounce",
            "catmullrom"
    );

    private static final List<String> MOLE_EXPECTED_ANIMS = List.of(
            MoleRendererSupport.ANIM_IDLE,
            MoleRendererSupport.ANIM_WALK,
            MoleRendererSupport.ANIM_CHASE,
            MoleRendererSupport.ANIM_MINING,
            MoleRendererSupport.ANIM_ATTACK,
            MoleRendererSupport.ANIM_CLIMB
    );

    private static final List<String> KAMIKAZE_EXPECTED_ANIMS = List.of(
            KamikazeRendererSupport.ANIM_SLEEP,
            KamikazeRendererSupport.ANIM_FLIGHT,
            KamikazeRendererSupport.ANIM_ANGER
    );

    @Test
    void moleGeoBakesCleanlyThroughGeckoLibAndMatchesExpectedStructure() throws IOException {
        BakedGeoModel baked = bakeGeoModel(MOLE_GEO);
        Map<String, GeoBone> byName = indexBakedBones(baked);

        List<String> requiredBones = List.of(
                "root", "upper_body", "body", "backpack", "head",
                "right_arm", MoleRendererSupport.RIGHT_HAND_ITEM_BONE,
                "left_arm", "right_leg", "left_leg"
        );
        assertEquals(requiredBones.size(), byName.size(), "Unexpected Mole bone count");
        for (String boneName : requiredBones) {
            assertTrue(byName.containsKey(boneName), "Missing required Mole bone: " + boneName);
        }

        GeoBone handItem = byName.get(MoleRendererSupport.RIGHT_HAND_ITEM_BONE);
        assertNotNull(handItem.getParent(), "right_hand_item must have parent right_arm");
        assertEquals("right_arm", handItem.getParent().getName());
        assertTrue(handItem.getCubes().isEmpty(), "right_hand_item anchor bone must have no cubes");
        assertEquals(0.0f, handItem.getRotX(), 1e-6f);
        assertEquals(0.0f, handItem.getRotY(), 1e-6f);
        assertEquals(0.0f, handItem.getRotZ(), 1e-6f);
        // GeckoLib negates pivot.x: Bedrock [-6, 12, -2] -> baked [+6, 12, -2]
        assertEquals(6.0f, handItem.getPivotX(), 1e-4f);
        assertEquals(12.0f, handItem.getPivotY(), 1e-4f);
        assertEquals(-2.0f, handItem.getPivotZ(), 1e-4f);

        int totalCubes = byName.values().stream().mapToInt(b -> b.getCubes().size()).sum();
        assertEquals(17, totalCubes, "Mole model must preserve all 17 Undead Miner cubes");
    }

    @Test
    void kamikazeGeoBakesCleanlyThroughGeckoLibWithTntAndNoFuse() throws IOException {
        BakedGeoModel baked = bakeGeoModel(KAMIKAZE_GEO);
        Map<String, GeoBone> byName = indexBakedBones(baked);

        List<String> requiredBones = List.of(
                "root", "body", "harness", "hump", "tnt_hump_cluster",
                "tnt_pack_left", "tnt_pack_right", "tnt_chest_pack",
                "tail", "head", "left_ear", "right_ear",
                "left_front_leg", "right_front_leg", "left_hind_leg", "right_hind_leg"
        );
        for (String boneName : requiredBones) {
            assertTrue(byName.containsKey(boneName), "Missing required Kamikaze bone: " + boneName);
        }
        for (String boneName : byName.keySet()) {
            assertFalse(boneName.toLowerCase(Locale.ROOT).contains("fuse"),
                    "Kamikaze Camel must not contain removed fuse bone: " + boneName);
        }

        int totalCubes = byName.values().stream().mapToInt(b -> b.getCubes().size()).sum();
        assertTrue(totalCubes >= 35, "Expected detailed Kamikaze TNT model (>= 35 cubes), got " + totalCubes);
    }

    @TestFactory
    Stream<DynamicTest> everyCubeInBothModelsHasValidRawAndBakedUvGeometry() throws IOException {
        List<DynamicTest> tests = new ArrayList<>();
        appendCubeTests(tests, "mole_zombie", MOLE_GEO, 96, 96);
        appendCubeTests(tests, "kamikaze_camel", KAMIKAZE_GEO, 128, 256);
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> everyBoneHierarchyInBothModelsIsAcyclicAndValid() throws IOException {
        List<DynamicTest> tests = new ArrayList<>();
        appendHierarchyTests(tests, "mole_zombie", MOLE_GEO);
        appendHierarchyTests(tests, "kamikaze_camel", KAMIKAZE_GEO);
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> moleAndKamikazeTexturesAndGlowmasksMatchGeometrySpecs() throws IOException {
        List<DynamicTest> tests = new ArrayList<>();

        for (Path texPath : MOLE_TEXTURES) {
            tests.add(DynamicTest.dynamicTest("mole_texture:" + texPath.getFileName(), () -> {
                assertTrue(Files.isRegularFile(texPath), "Missing texture: " + texPath);
                BufferedImage img = ImageIO.read(texPath.toFile());
                assertNotNull(img);
                assertEquals(96, img.getWidth(), "Mole texture width must be 96");
                assertEquals(96, img.getHeight(), "Mole texture height must be 96");
                // Head front face UV box [8..16, 8..16] must contain opaque pixels
                assertTrue(countOpaquePixels(img, 8, 8, 8, 8) >= 48,
                        "Mole face region must be painted in " + texPath.getFileName());
                // Torso front face UV box [4..12, 20..32] must contain opaque pixels
                assertTrue(countOpaquePixels(img, 4, 20, 8, 12) >= 64,
                        "Mole torso region must be painted in " + texPath.getFileName());
            }));
        }

        tests.add(DynamicTest.dynamicTest("mole_glowmask:headlamp_only", () -> {
            assertTrue(Files.isRegularFile(MOLE_GLOW));
            BufferedImage glow = ImageIO.read(MOLE_GLOW.toFile());
            assertNotNull(glow);
            assertEquals(96, glow.getWidth());
            assertEquals(96, glow.getHeight());

            int insideHeadlamp = 0;
            int outsideHeadlamp = 0;
            for (int y = 0; y < glow.getHeight(); y++) {
                for (int x = 0; x < glow.getWidth(); x++) {
                    int argb = glow.getRGB(x, y);
                    int a = (argb >>> 24) & 0xFF;
                    int rgbSum = ((argb >> 16) & 0xFF) + ((argb >> 8) & 0xFF) + (argb & 0xFF);
                    if (a > 16 && rgbSum > 20) {
                        if (x < 8 && y < 8) {
                            insideHeadlamp++;
                        } else {
                            outsideHeadlamp++;
                        }
                    }
                }
            }
            assertTrue(insideHeadlamp >= 4, "Headlamp glowmask must illuminate bulb pixels, found " + insideHeadlamp);
            assertEquals(0, outsideHeadlamp, "Headlamp glowmask must not leak emissive pixels outside bulb UV");
        }));

        tests.add(DynamicTest.dynamicTest("kamikaze_texture:dimensions_and_opacity", () -> {
            assertTrue(Files.isRegularFile(KAMIKAZE_TEX));
            BufferedImage tex = ImageIO.read(KAMIKAZE_TEX.toFile());
            assertNotNull(tex);
            assertEquals(128, tex.getWidth());
            assertEquals(256, tex.getHeight());
            assertTrue(countOpaquePixels(tex, 0, 0, 128, 256) > 5000, "Kamikaze texture appears mostly empty");
        }));

        tests.add(DynamicTest.dynamicTest("kamikaze_glowmask:saturated_crimson_eyes", () -> {
            assertTrue(Files.isRegularFile(KAMIKAZE_GLOW));
            BufferedImage glow = ImageIO.read(KAMIKAZE_GLOW.toFile());
            assertNotNull(glow);
            assertEquals(128, glow.getWidth());
            assertEquals(256, glow.getHeight());

            int redEmissivePixels = 0;
            for (int y = 0; y < glow.getHeight(); y++) {
                for (int x = 0; x < glow.getWidth(); x++) {
                    int argb = glow.getRGB(x, y);
                    int a = (argb >>> 24) & 0xFF;
                    int r = (argb >> 16) & 0xFF;
                    int g = (argb >> 8) & 0xFF;
                    int b = argb & 0xFF;
                    if (a > 128 && r >= 180 && r > g * 2 && r > b * 2) {
                        redEmissivePixels++;
                    }
                }
            }
            assertTrue(redEmissivePixels >= 4,
                    "Kamikaze glowmask must contain saturated crimson emissive eye/LED pixels, found "
                            + redEmissivePixels);
        }));

        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> allNineAnimationsBakeThroughGeckoLibAndPassStructuralInvariants() throws IOException {
        List<DynamicTest> tests = new ArrayList<>();
        appendAnimationSuiteTests(tests, "mole_zombie", MOLE_GEO, MOLE_ANIM, MOLE_EXPECTED_ANIMS,
                Set.of(MoleRendererSupport.ANIM_ATTACK));
        appendAnimationSuiteTests(tests, "kamikaze_camel", KAMIKAZE_GEO, KAMIKAZE_ANIM, KAMIKAZE_EXPECTED_ANIMS,
                Set.of());
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> moleAnatomicalSafetyAndAntiClippingInvariants() throws IOException {
        JsonObject anims = readJson(MOLE_ANIM).getAsJsonObject("animations");
        List<DynamicTest> tests = new ArrayList<>();

        for (String animName : MOLE_EXPECTED_ANIMS) {
            JsonObject animObj = anims.getAsJsonObject(animName);
            JsonObject bones = animObj.getAsJsonObject("bones");

            tests.add(DynamicTest.dynamicTest("mole_no_torso_detachment:" + animName, () -> {
                if (bones.has("upper_body")) {
                    assertFalse(bones.getAsJsonObject("upper_body").has("position"),
                            animName + " must not translate upper_body (detaches torso from legs)");
                }
                if (bones.has("body")) {
                    assertFalse(bones.getAsJsonObject("body").has("position"),
                            animName + " must not translate body (detaches torso from hips)");
                }
            }));

            tests.add(DynamicTest.dynamicTest("mole_safe_joint_limits:" + animName, () -> {
                for (Map.Entry<String, JsonElement> entry : bones.entrySet()) {
                    String boneName = entry.getKey();
                    JsonObject boneObj = entry.getValue().getAsJsonObject();
                    if (!boneObj.has("rotation")) {
                        continue;
                    }
                    for (double[] vec : extractChannelVectors(boneObj.get("rotation"))) {
                        switch (boneName) {
                            case "upper_body" -> {
                                assertTrue(Math.abs(vec[0]) <= 45.0,
                                        animName + " upper_body.rotX out of safe range: " + vec[0]);
                                assertTrue(Math.abs(vec[1]) <= 45.0,
                                        animName + " upper_body.rotY out of safe range: " + vec[1]);
                                assertTrue(Math.abs(vec[2]) <= 20.0,
                                        animName + " upper_body.rotZ out of safe range: " + vec[2]);
                            }
                            case "head" -> {
                                assertTrue(Math.abs(vec[0]) <= 45.0,
                                        animName + " head.rotX out of safe range: " + vec[0]);
                                assertTrue(Math.abs(vec[1]) <= 45.0,
                                        animName + " head.rotY out of safe range: " + vec[1]);
                            }
                            case "right_arm" -> {
                                assertTrue(vec[0] >= -170.0 && vec[0] <= 75.0,
                                        animName + " right_arm.rotX out of safe range: " + vec[0]);
                                if (MoleRendererSupport.ANIM_ATTACK.equals(animName)) {
                                    assertTrue(vec[2] >= 0.0,
                                            "Mole attack right_arm.rotZ must stay >= 0 to avoid chest clipping: "
                                                    + vec[2]);
                                }
                            }
                            case "left_arm" -> assertTrue(vec[0] >= -170.0 && vec[0] <= 75.0,
                                    animName + " left_arm.rotX out of safe range: " + vec[0]);
                            case "right_leg", "left_leg" -> assertTrue(Math.abs(vec[0]) <= 65.0,
                                    animName + " " + boneName + ".rotX out of safe range: " + vec[0]);
                            default -> {
                                // backpack or auxiliary bone
                            }
                        }
                    }
                }
            }));
        }

        // Verify Mole attack has meaningful overhead-to-downward arc (>= 100 degrees)
        tests.add(DynamicTest.dynamicTest("mole_attack_strike_arc_amplitude", () -> {
            JsonObject attackBones = anims.getAsJsonObject(MoleRendererSupport.ANIM_ATTACK).getAsJsonObject("bones");
            List<double[]> armFrames = extractChannelVectors(
                    attackBones.getAsJsonObject("right_arm").get("rotation"));
            double minX = armFrames.stream().mapToDouble(v -> v[0]).min().orElse(0.0);
            double maxX = armFrames.stream().mapToDouble(v -> v[0]).max().orElse(0.0);
            assertTrue(maxX - minX >= 100.0,
                    "Mole attack right_arm swing arc must be >= 100 deg, got " + (maxX - minX));
        }));

        // Verify Mole mining has rhythmic power swing (>= 90 degrees)
        tests.add(DynamicTest.dynamicTest("mole_mining_pickaxe_arc_amplitude", () -> {
            JsonObject miningBones = anims.getAsJsonObject(MoleRendererSupport.ANIM_MINING).getAsJsonObject("bones");
            List<double[]> armFrames = extractChannelVectors(
                    miningBones.getAsJsonObject("right_arm").get("rotation"));
            double minX = armFrames.stream().mapToDouble(v -> v[0]).min().orElse(0.0);
            double maxX = armFrames.stream().mapToDouble(v -> v[0]).max().orElse(0.0);
            assertTrue(maxX - minX >= 90.0,
                    "Mole mining right_arm swing arc must be >= 90 deg, got " + (maxX - minX));
        }));

        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> kamikazeBehaviorSpecificAnimationInvariants() throws IOException {
        JsonObject anims = readJson(KAMIKAZE_ANIM).getAsJsonObject("animations");
        List<DynamicTest> tests = new ArrayList<>();

        tests.add(DynamicTest.dynamicTest("kamikaze_sleep_sits_low_with_folded_legs", () -> {
            JsonObject bones = anims.getAsJsonObject(KamikazeRendererSupport.ANIM_SLEEP).getAsJsonObject("bones");
            List<double[]> bodyPos = extractChannelVectors(bones.getAsJsonObject("body").get("position"));
            for (double[] v : bodyPos) {
                assertTrue(v[1] <= -18.0, "Sleeping Kamikaze body must rest low on ground, got posY=" + v[1]);
            }
            for (String leg : List.of("left_front_leg", "right_front_leg", "left_hind_leg", "right_hind_leg")) {
                List<double[]> rot = extractChannelVectors(bones.getAsJsonObject(leg).get("rotation"));
                assertTrue(Math.abs(rot.get(0)[0]) >= 80.0, "Sleeping leg must be folded: " + leg);
            }
        }));

        tests.add(DynamicTest.dynamicTest("kamikaze_flight_pulses_all_tnt_packs_and_sweeps_legs", () -> {
            JsonObject bones = anims.getAsJsonObject(KamikazeRendererSupport.ANIM_FLIGHT).getAsJsonObject("bones");
            for (String pack : List.of("tnt_pack_left", "tnt_pack_right", "tnt_hump_cluster", "tnt_chest_pack")) {
                List<double[]> scales = extractChannelVectors(bones.getAsJsonObject(pack).get("scale"));
                double maxScale = scales.stream().mapToDouble(v -> v[0]).max().orElse(1.0);
                assertTrue(maxScale >= 1.10, "Flight TNT pack must pulse >= 1.10x: " + pack);
            }
            double frontLegRot = extractChannelVectors(
                    bones.getAsJsonObject("left_front_leg").get("rotation")).get(0)[0];
            double hindLegRot = extractChannelVectors(
                    bones.getAsJsonObject("left_hind_leg").get("rotation")).get(0)[0];
            assertTrue(frontLegRot < -30.0 && hindLegRot > 30.0,
                    "Flight legs must splay forward/back: front=" + frontLegRot + " hind=" + hindLegRot);
        }));

        tests.add(DynamicTest.dynamicTest("kamikaze_anger_shakes_head_and_pulses_tnt", () -> {
            JsonObject bones = anims.getAsJsonObject(KamikazeRendererSupport.ANIM_ANGER).getAsJsonObject("bones");
            List<double[]> headRot = extractChannelVectors(bones.getAsJsonObject("head").get("rotation"));
            assertTrue(headRot.size() >= 4, "Anger head animation must thrash across >= 4 keyframes");
            double yawSpan = headRot.stream().mapToDouble(v -> v[1]).max().orElse(0.0)
                    - headRot.stream().mapToDouble(v -> v[1]).min().orElse(0.0);
            assertTrue(yawSpan >= 12.0, "Anger head yaw shake span must be >= 12 deg, got " + yawSpan);
            for (String pack : List.of("tnt_pack_left", "tnt_pack_right", "tnt_hump_cluster", "tnt_chest_pack")) {
                List<double[]> scales = extractChannelVectors(bones.getAsJsonObject(pack).get("scale"));
                double maxScale = scales.stream().mapToDouble(v -> v[0]).max().orElse(1.0);
                assertTrue(maxScale >= 1.10, "Anger TNT pack must swell >= 1.10x: " + pack);
            }
        }));

        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> everyPairOfAnimationsWithinEachMobIsVisuallyDistinct() throws IOException {
        List<DynamicTest> tests = new ArrayList<>();
        appendDistinctPairTests(tests, "mole", MOLE_ANIM, MOLE_EXPECTED_ANIMS);
        appendDistinctPairTests(tests, "kamikaze", KAMIKAZE_ANIM, KAMIKAZE_EXPECTED_ANIMS);
        return tests.stream();
    }

    private static void appendCubeTests(
            List<DynamicTest> tests,
            String mobName,
            Path geoPath,
            int expectedTexW,
            int expectedTexH
    ) throws IOException {
        JsonObject geoRoot = readJson(geoPath);
        JsonObject geom = geoRoot.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        JsonObject desc = geom.getAsJsonObject("description");
        assertEquals(expectedTexW, desc.get("texture_width").getAsInt());
        assertEquals(expectedTexH, desc.get("texture_height").getAsInt());

        BakedGeoModel baked = bakeGeoModel(geoPath);
        Map<String, GeoBone> bakedByName = indexBakedBones(baked);

        for (JsonElement boneEl : geom.getAsJsonArray("bones")) {
            JsonObject boneObj = boneEl.getAsJsonObject();
            String boneName = boneObj.get("name").getAsString();
            if (!boneObj.has("cubes")) {
                continue;
            }
            JsonArray cubes = boneObj.getAsJsonArray("cubes");
            GeoBone bakedBone = bakedByName.get(boneName);
            assertNotNull(bakedBone);
            assertEquals(cubes.size(), bakedBone.getCubes().size(),
                    mobName + ":" + boneName + " baked cube count mismatch");

            for (int i = 0; i < cubes.size(); i++) {
                final int idx = i;
                JsonObject cubeObj = cubes.get(i).getAsJsonObject();
                GeoCube bakedCube = bakedBone.getCubes().get(i);
                tests.add(DynamicTest.dynamicTest(mobName + "_cube:" + boneName + "[" + idx + "]", () -> {
                    double[] size = toDoubleArray(cubeObj.getAsJsonArray("size"));
                    double[] uv = toDoubleArray(cubeObj.getAsJsonArray("uv"));
                    assertTrue(size[0] > 0.0 && size[1] > 0.0 && size[2] > 0.0, "Cube size must be positive");
                    int sx = (int) Math.floor(size[0]);
                    int sy = (int) Math.floor(size[1]);
                    int sz = (int) Math.floor(size[2]);
                    assertTrue(uv[0] >= 0.0 && uv[1] >= 0.0, "Negative UV origin");
                    assertTrue(uv[0] + 2 * sz + 2 * sx <= expectedTexW,
                            "Box UV exceeds texture_width on " + boneName + "[" + idx + "]");
                    assertTrue(uv[1] + sz + sy <= expectedTexH,
                            "Box UV exceeds texture_height on " + boneName + "[" + idx + "]");

                    GeoQuad[] quads = bakedCube.quads();
                    assertEquals(6, quads.length, "Baked cube must have 6 quads");
                    for (GeoQuad quad : quads) {
                        assertNotNull(quad);
                        assertEquals(4, quad.vertices().length);
                        for (GeoVertex v : quad.vertices()) {
                            assertTrue(Float.isFinite(v.position().x())
                                    && Float.isFinite(v.position().y())
                                    && Float.isFinite(v.position().z()));
                            assertTrue(v.texU() >= -1e-5f && v.texU() <= 1.0f + 1e-5f,
                                    "Baked UV texU out of [0,1]: " + v.texU());
                            assertTrue(v.texV() >= -1e-5f && v.texV() <= 1.0f + 1e-5f,
                                    "Baked UV texV out of [0,1]: " + v.texV());
                        }
                    }
                }));
            }
        }
    }

    private static void appendHierarchyTests(List<DynamicTest> tests, String mobName, Path geoPath) throws IOException {
        JsonObject geom = readJson(geoPath).getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        Map<String, String> parentMap = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        for (JsonElement boneEl : geom.getAsJsonArray("bones")) {
            JsonObject boneObj = boneEl.getAsJsonObject();
            String name = boneObj.get("name").getAsString();
            assertTrue(seen.add(name), mobName + " duplicate bone name: " + name);
            parentMap.put(name, boneObj.has("parent") ? boneObj.get("parent").getAsString() : null);
        }

        for (String boneName : parentMap.keySet()) {
            tests.add(DynamicTest.dynamicTest(mobName + "_hierarchy:" + boneName, () -> {
                Set<String> visited = new HashSet<>();
                String curr = boneName;
                while (curr != null) {
                    assertTrue(visited.add(curr), mobName + " cycle detected at bone " + curr);
                    assertTrue(parentMap.containsKey(curr), mobName + " missing parent bone " + curr);
                    curr = parentMap.get(curr);
                }
            }));
        }
    }

    private static void appendAnimationSuiteTests(
            List<DynamicTest> tests,
            String mobName,
            Path geoPath,
            Path animPath,
            List<String> expectedAnims,
            Set<String> oneShotAnims
    ) throws IOException {
        BakedGeoModel bakedModel = bakeGeoModel(geoPath);
        Map<String, GeoBone> modelBones = indexBakedBones(bakedModel);
        JsonObject animRoot = readJson(animPath);
        assertEquals("1.8.0", animRoot.get("format_version").getAsString());
        JsonObject rawAnims = animRoot.getAsJsonObject("animations");

        // Run GeckoLib 4's real BakedAnimations deserializer (takes the inner "animations" object)
        BakedAnimations bakedAnims = JsonUtil.GEO_GSON.fromJson(rawAnims, BakedAnimations.class);
        assertNotNull(bakedAnims);
        assertEquals(expectedAnims.size(), rawAnims.size(), mobName + " unexpected animation count");

        for (String animName : expectedAnims) {
            tests.add(DynamicTest.dynamicTest(mobName + "_anim_bake_and_structure:" + animName, () -> {
                assertTrue(rawAnims.has(animName), "Missing raw animation: " + animName);
                Animation bakedAnim = bakedAnims.getAnimation(animName);
                assertNotNull(bakedAnim, "GeckoLib failed to bake animation: " + animName);

                JsonObject animObj = rawAnims.getAsJsonObject(animName);
                double lengthSec = animObj.get("animation_length").getAsDouble();
                assertTrue(lengthSec > 0.0 && lengthSec <= 10.0, "Unexpected animation_length: " + lengthSec);
                assertEquals(lengthSec * 20.0, bakedAnim.length(), 1e-4, "Baked tick length mismatch");

                boolean expectOneShot = oneShotAnims.contains(animName);
                if (expectOneShot) {
                    assertEquals(Animation.LoopType.PLAY_ONCE, bakedAnim.loopType(),
                            animName + " must bake as PLAY_ONCE");
                } else {
                    assertEquals(Animation.LoopType.LOOP, bakedAnim.loopType(),
                            animName + " must bake as LOOP");
                }

                // Verify every baked BoneAnimation targets a real bone and evaluates to finite Molang values
                assertTrue(bakedAnim.boneAnimations().length > 0, animName + " has no bone animations");
                MolangParser.INSTANCE.setValue("query.anim_time", () -> 0.0);
                for (BoneAnimation ba : bakedAnim.boneAnimations()) {
                    assertTrue(modelBones.containsKey(ba.boneName()),
                            animName + " targets unknown bone: " + ba.boneName());
                    assertFiniteKeyframeStack(ba.rotationKeyFrames(), animName, ba.boneName(), "rotation");
                    assertFiniteKeyframeStack(ba.positionKeyFrames(), animName, ba.boneName(), "position");
                    assertFiniteKeyframeStack(ba.scaleKeyFrames(), animName, ba.boneName(), "scale");
                }

                // Raw JSON validation: timestamps sorted, valid GeckoLib easing names, finite vectors, loop seam check
                JsonObject bones = animObj.getAsJsonObject("bones");
                assertNotNull(bones);
                boolean hasMotionDelta = false;
                for (Map.Entry<String, JsonElement> boneEntry : bones.entrySet()) {
                    String boneName = boneEntry.getKey();
                    assertTrue(modelBones.containsKey(boneName),
                            animName + " raw JSON references unknown bone: " + boneName);
                    JsonObject channels = boneEntry.getValue().getAsJsonObject();
                    for (String channelName : List.of("rotation", "position", "scale")) {
                        if (!channels.has(channelName)) {
                            continue;
                        }
                        JsonElement ch = channels.get(channelName);
                        if (ch.isJsonObject()) {
                            JsonObject kfMap = ch.getAsJsonObject();
                            List<Double> times = new ArrayList<>();
                            List<double[]> values = new ArrayList<>();
                            for (Map.Entry<String, JsonElement> kf : kfMap.entrySet()) {
                                double t = Double.parseDouble(kf.getKey());
                                assertTrue(t >= 0.0 && t <= lengthSec + 1e-6,
                                        animName + " keyframe out of bounds: t=" + t + " len=" + lengthSec);
                                times.add(t);
                                values.add(parseKeyframeVectorAndValidateEasing(
                                        kf.getValue(), animName + ":" + boneName + "." + channelName));
                            }
                            for (int i = 1; i < times.size(); i++) {
                                assertTrue(times.get(i) > times.get(i - 1),
                                        animName + " timestamps not strictly increasing on " + boneName);
                            }
                            if (values.size() >= 2) {
                                double[] first = values.get(0);
                                double[] last = values.get(values.size() - 1);
                                for (double[] v : values) {
                                    if (vecDist(first, v) > 0.1) {
                                        hasMotionDelta = true;
                                    }
                                }
                                if (!expectOneShot && Math.abs(times.get(0)) < 1e-6
                                        && Math.abs(times.get(times.size() - 1) - lengthSec) < 1e-6) {
                                    assertTrue(vecDist(first, last) <= 1e-4,
                                            animName + " loop seam mismatch on " + boneName + "." + channelName
                                                    + ": start!=end");
                                }
                            }
                        } else if (ch.isJsonArray()) {
                            double[] v = toDoubleArray(ch.getAsJsonArray());
                            assertEquals(3, v.length);
                        }
                    }
                }
                assertTrue(hasMotionDelta, animName + " appears completely static (no keyframe motion delta)");
            }));
        }
    }

    private static void appendDistinctPairTests(
            List<DynamicTest> tests,
            String mobName,
            Path animPath,
            List<String> animNames
    ) throws IOException {
        JsonObject anims = readJson(animPath).getAsJsonObject("animations");
        Map<String, String> signatures = new HashMap<>();
        for (String name : animNames) {
            signatures.put(name, anims.getAsJsonObject(name).toString());
        }
        for (int i = 0; i < animNames.size(); i++) {
            for (int j = i + 1; j < animNames.size(); j++) {
                String a = animNames.get(i);
                String b = animNames.get(j);
                tests.add(DynamicTest.dynamicTest(mobName + "_distinct:" + shortName(a) + "_vs_" + shortName(b),
                        () -> assertFalse(signatures.get(a).equals(signatures.get(b)),
                                "Animations must be distinct: " + a + " vs " + b)));
            }
        }
    }

    private static void assertFiniteKeyframeStack(
            KeyframeStack<Keyframe<IValue>> stack,
            String animName,
            String boneName,
            String channel
    ) {
        assertFiniteKeyframes(stack.xKeyframes(), animName, boneName, channel + ".x");
        assertFiniteKeyframes(stack.yKeyframes(), animName, boneName, channel + ".y");
        assertFiniteKeyframes(stack.zKeyframes(), animName, boneName, channel + ".z");
    }

    private static void assertFiniteKeyframes(
            List<Keyframe<IValue>> frames,
            String animName,
            String boneName,
            String axis
    ) {
        for (Keyframe<IValue> kf : frames) {
            assertTrue(kf.length() >= 0.0, animName + " negative keyframe length on " + boneName + "." + axis);
            assertNotNull(kf.easingType(), animName + " null easing on " + boneName + "." + axis);
            double start = kf.startValue().get();
            double end = kf.endValue().get();
            assertTrue(Double.isFinite(start) && Double.isFinite(end),
                    animName + " non-finite baked value on " + boneName + "." + axis);
        }
    }

    private static double[] parseKeyframeVectorAndValidateEasing(JsonElement kfValue, String context) {
        if (kfValue.isJsonArray()) {
            return toDoubleArray(kfValue.getAsJsonArray());
        }
        JsonObject obj = kfValue.getAsJsonObject();
        if (obj.has("easing")) {
            String easing = obj.get("easing").getAsString().toLowerCase(Locale.ROOT);
            assertTrue(VALID_GECKOLIB_EASINGS.contains(easing),
                    "Invalid GeckoLib easing '" + easing + "' in " + context);
        }
        JsonElement vecEl = obj.has("vector") ? obj.get("vector") : obj.get("post");
        assertNotNull(vecEl, "Missing vector in keyframe for " + context);
        return toDoubleArray(vecEl.getAsJsonArray());
    }

    private static List<double[]> extractChannelVectors(JsonElement channel) {
        List<double[]> out = new ArrayList<>();
        if (channel.isJsonArray()) {
            out.add(toDoubleArray(channel.getAsJsonArray()));
            return out;
        }
        for (Map.Entry<String, JsonElement> entry : channel.getAsJsonObject().entrySet()) {
            out.add(parseKeyframeVectorAndValidateEasing(entry.getValue(), entry.getKey()));
        }
        return out;
    }

    private static BakedGeoModel bakeGeoModel(Path geoPath) throws IOException {
        String content = Files.readString(geoPath, StandardCharsets.UTF_8);
        Model raw = JsonUtil.GEO_GSON.fromJson(content, Model.class);
        assertNotNull(raw, "Failed to parse raw GeckoLib Model: " + geoPath);
        GeometryTree tree = GeometryTree.fromModel(raw);
        BakedGeoModel baked = new BakedModelFactory.Builtin().constructGeoModel(tree);
        assertNotNull(baked);
        return baked;
    }

    private static Map<String, GeoBone> indexBakedBones(BakedGeoModel model) {
        Map<String, GeoBone> map = new LinkedHashMap<>();
        for (GeoBone top : model.topLevelBones()) {
            collectBones(top, map);
        }
        return map;
    }

    private static void collectBones(GeoBone bone, Map<String, GeoBone> out) {
        out.put(bone.getName(), bone);
        for (GeoBone child : bone.getChildBones()) {
            collectBones(child, out);
        }
    }

    private static JsonObject readJson(Path path) throws IOException {
        return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static double[] toDoubleArray(JsonArray arr) {
        double[] out = new double[arr.size()];
        for (int i = 0; i < arr.size(); i++) {
            double val = arr.get(i).getAsDouble();
            assertTrue(Double.isFinite(val), "Non-finite numeric value in JSON array");
            out[i] = val;
        }
        return out;
    }

    private static double vecDist(double[] a, double[] b) {
        double dx = a[0] - b[0];
        double dy = a[1] - b[1];
        double dz = a[2] - b[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static int countOpaquePixels(BufferedImage img, int x0, int y0, int w, int h) {
        int count = 0;
        for (int y = y0; y < y0 + h; y++) {
            for (int x = x0; x < x0 + w; x++) {
                if (((img.getRGB(x, y) >>> 24) & 0xFF) >= 128) {
                    count++;
                }
            }
        }
        return count;
    }

    private static String shortName(String fullAnimName) {
        int lastDot = fullAnimName.lastIndexOf('.');
        return lastDot >= 0 ? fullAnimName.substring(lastDot + 1) : fullAnimName;
    }
}
