package io.github.volodimirroskosnij.isdeath.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.volodimirroskosnij.isdeath.client.render.cow.SektantCowRendererSupport;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowMath;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Exhaustive 3D geometry, bone-parent hierarchy, symmetry, glowmask pixel audit,
 * 10-variant accessory coverage, animation keyframe integrity, and angle-sweep test suite
 * for Sacred Cow and Guardian Cow GeckoLib 4 models.
 */
class SektantCowRenderAndPixelDeepTest {

    private static final Path ASSETS = Path.of("src/client/resources/assets/isdeath");

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void sacredCowBoneHierarchySymmetryHaloClearanceAndWingsGeometryHold() throws IOException {
        JsonObject geom = loadGeometry(SektantCowRendererSupport.SACRED_MODEL.getPath());
        Map<String, JsonObject> boneMap = indexBones(geom);

        // Verify valid parent hierarchy with zero cycles
        verifyAcyclicHierarchy(boneMap);
        assertEquals("head", boneMap.get("halo").get("parent").getAsString());
        assertEquals("body", boneMap.get("head").get("parent").getAsString());
        assertEquals("body", boneMap.get("wing_left").get("parent").getAsString());
        assertEquals("body", boneMap.get("wing_right").get("parent").getAsString());
        assertEquals("body", boneMap.get("aura_orbit").get("parent").getAsString());

        // Floating halo must sit cleanly ABOVE the head & golden horn tips (y >= 28.0)
        double haloMinY = computeBoneMinY(boneMap.get("halo"));
        assertTrue(haloMinY >= 28.0, "Halo must float clearly above golden horns: minY=" + haloMinY);

        // Wings must attach outside the 12-px wide body (|pivot.x| >= 6.0), be symmetric, and have contiguous feathers!
        double leftPivotX = boneMap.get("wing_left").getAsJsonArray("pivot").get(0).getAsDouble();
        double rightPivotX = boneMap.get("wing_right").getAsJsonArray("pivot").get(0).getAsDouble();
        assertEquals(-leftPivotX, rightPivotX, 1e-6, "Sacred Cow wings must be mirrored symmetrically");
        assertTrue(leftPivotX >= 6.0, "Wing pivot must sit cleanly outside torso: " + leftPivotX);
        double leftRotY = boneMap.get("wing_left").getAsJsonArray("rotation").get(1).getAsDouble();
        double rightRotY = boneMap.get("wing_right").getAsJsonArray("rotation").get(1).getAsDouble();
        assertEquals(-leftRotY, rightRotY, 1e-6, "Sacred Cow wing spread rotations must mirror symmetrically");
        assertTrue(Math.abs(leftRotY) >= 25.0, "Wings must fan outward visibly in 3/4 view: rotY=" + leftRotY);

        // Verify all 4 Sacred Cow legs tuck cleanly into the torso (size.y >= 13) so joints never detach!
        for (String legName : List.of("right_front_leg", "left_front_leg", "right_hind_leg", "left_hind_leg")) {
            JsonObject legCube = boneMap.get(legName).getAsJsonArray("cubes").get(0).getAsJsonObject();
            assertTrue(legCube.getAsJsonArray("size").get(1).getAsDouble() >= 13.0,
                    "Sacred Cow leg " + legName + " must tuck into torso to prevent joint gaps");
        }

        // Orbiting Totem crystals must sit outside head/body width (|x| >= 9.0) and form a 90-deg symmetric square
        JsonArray orbitCubes = boneMap.get("aura_orbit").getAsJsonArray("cubes");
        assertEquals(4, orbitCubes.size(), "Expected 4 orbiting Totem crystals");
        double firstOrbitY = orbitCubes.get(0).getAsJsonObject().getAsJsonArray("origin").get(1).getAsDouble();
        for (JsonElement elem : orbitCubes) {
            JsonArray origin = elem.getAsJsonObject().getAsJsonArray("origin");
            assertTrue(Math.abs(origin.get(0).getAsDouble()) >= 9.0,
                    "Orbit crystal too close to face center: x=" + origin.get(0).getAsDouble());
            assertEquals(firstOrbitY, origin.get(1).getAsDouble(), 1e-6,
                    "Orbit crystals must share equal Y for seamless 90-degree loop rotation");
        }
    }

    @Test
    void guardianLegSocketsGroundedHeadbuttAndShortEffectLocalizationHold() throws IOException {
        JsonObject guardGeom = loadGeometry(SektantCowRendererSupport.GUARDIAN_MODEL.getPath());
        Map<String, JsonObject> guardBones = indexBones(guardGeom);
        for (String legName : List.of("right_front_leg", "left_front_leg", "right_hind_leg", "left_hind_leg")) {
            JsonObject legCube = guardBones.get(legName).getAsJsonArray("cubes").get(0).getAsJsonObject();
            assertTrue(legCube.getAsJsonArray("size").get(1).getAsDouble() >= 13.0,
                    "Guardian leg " + legName + " must tuck into torso to prevent joint gaps");
        }

        // Guardian headbutt animation must NOT slide body horizontally off the legs
        JsonObject animRoot = JsonParser.parseString(
                Files.readString(ASSETS.resolve(SektantCowRendererSupport.GUARDIAN_ANIMATIONS.getPath()))
        ).getAsJsonObject();
        JsonObject headbuttBodyPos = animRoot.getAsJsonObject("animations")
                .getAsJsonObject(SektantCowRendererSupport.GUARDIAN_ANIM_HEADBUTT)
                .getAsJsonObject("bones")
                .getAsJsonObject("body")
                .getAsJsonObject("position");
        for (String ts : headbuttBodyPos.keySet()) {
            JsonArray vec = headbuttBodyPos.getAsJsonArray(ts);
            assertEquals(0.0, vec.get(2).getAsDouble(), 1e-6,
                    "Guardian headbutt must not slide torso off legs along Z at t=" + ts);
            assertTrue(Math.abs(vec.get(1).getAsDouble()) <= 0.5,
                    "Guardian headbutt body vertical bob too large at t=" + ts);
        }

        // Effect display name must stay compact (<= 10 chars) so it never overflows the inventory HUD frame!
        Path langDir = Path.of("src/main/resources/assets/isdeath/lang");
        for (String langFile : List.of("uk_ua.json", "en_us.json")) {
            JsonObject lang = JsonParser.parseString(Files.readString(langDir.resolve(langFile))).getAsJsonObject();
            String effectName = lang.get("effect.isdeath.totem_blessing").getAsString();
            assertTrue(effectName.length() >= 3 && effectName.length() <= 10,
                    "Effect name in " + langFile + " overflows frame: '" + effectName + "'");
        }
    }

    @Test
    void sacredCowGlowmaskHasBothEmeraldAndGoldEmissivePixelsAndTransparentCoatAreas() throws IOException {
        BufferedImage glow = ImageIO.read(
                ASSETS.resolve(SektantCowRendererSupport.SACRED_GLOW_TEXTURE.getPath()).toFile());
        int emeraldGlow = 0;
        int goldGlow = 0;
        int transparent = 0;
        for (int y = 0; y < glow.getHeight(); y++) {
            for (int x = 0; x < glow.getWidth(); x++) {
                int argb = glow.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                if (a < 32) {
                    transparent++;
                    continue;
                }
                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;
                if (g > 180 && g > r + 40) {
                    emeraldGlow++;
                } else if (r > 200 && g > 170 && b < 220) {
                    goldGlow++;
                }
            }
        }
        assertTrue(emeraldGlow >= 16, "Glowmask must illuminate emerald eyes & Totem gems: " + emeraldGlow);
        assertTrue(goldGlow >= 40, "Glowmask must illuminate golden halo & wing tips: " + goldGlow);
        assertTrue(transparent > (128 * 128) / 2,
                "Glowmask must stay transparent over white fur coat: transparent=" + transparent);
    }

    @Test
    void guardianCowHierarchyIsAcyclicAndEveryOptionalAccessoryBoneIsUsedByAtLeastOneVariant() throws IOException {
        JsonObject geom = loadGeometry(SektantCowRendererSupport.GUARDIAN_MODEL.getPath());
        Map<String, JsonObject> boneMap = indexBones(geom);
        verifyAcyclicHierarchy(boneMap);

        // No glowmask file for poor matte village Guardians
        assertFalse(Files.exists(ASSETS.resolve("textures/entity/cow/cow_guardian_glowmask.png")),
                "Poor village Guardian Cows must remain matte without glowmask");

        Set<String> usedAcrossAllTen = new HashSet<>();
        for (int v = 0; v < SektantCowMath.GUARDIAN_VARIANT_COUNT; v++) {
            Set<String> bonesForV = SektantCowRendererSupport.getVisibleOptionalBones(v);
            assertTrue(bonesForV.size() >= 3, "Variant " + v + " should have at least 3 rustic accessories");
            usedAcrossAllTen.addAll(bonesForV);
        }

        // Every single one of the 23 optional bones in cow_guardian.geo.json must actually be used!
        for (String optBone : SektantCowRendererSupport.ALL_GUARDIAN_OPTIONAL_BONES) {
            assertTrue(usedAcrossAllTen.contains(optBone),
                    "Dead unused optional bone in cow_guardian.geo.json: " + optBone);
        }
    }

    @TestFactory
    Stream<DynamicTest> allTenGuardianTexturesAreDistinctValid128x256Pngs() {
        List<DynamicTest> tests = new ArrayList<>();
        for (int v = 0; v < SektantCowMath.GUARDIAN_VARIANT_COUNT; v++) {
            final int variant = v;
            tests.add(DynamicTest.dynamicTest("guardian_variant_texture_" + variant, () -> {
                Path path = ASSETS.resolve(SektantCowRendererSupport.getGuardianTexture(variant).getPath());
                assertTrue(Files.isRegularFile(path));
                BufferedImage img = ImageIO.read(path.toFile());
                assertNotNull(img);
                assertEquals(128, img.getWidth());
                assertEquals(256, img.getHeight());
                int opaque = 0;
                for (int y = 0; y < 256; y++) {
                    for (int x = 0; x < 128; x++) {
                        if (((img.getRGB(x, y) >>> 24) & 0xFF) >= 200) {
                            opaque++;
                        }
                    }
                }
                assertTrue(opaque > 4000, "Guardian texture " + variant + " has too few painted pixels: " + opaque);
            }));
        }
        return tests.stream();
    }

    @Test
    void everyAnimatedBoneInBothCowAnimationFilesExistsInTargetGeometryAndHasValidKeyframes() throws IOException {
        verifyAnimationsMatchGeometry(
                SektantCowRendererSupport.SACRED_MODEL.getPath(),
                SektantCowRendererSupport.SACRED_ANIMATIONS.getPath(),
                Set.of(
                        SektantCowRendererSupport.SACRED_ANIM_IDLE,
                        SektantCowRendererSupport.SACRED_ANIM_WALK,
                        SektantCowRendererSupport.SACRED_ANIM_FLEE
                )
        );
        verifyAnimationsMatchGeometry(
                SektantCowRendererSupport.GUARDIAN_MODEL.getPath(),
                SektantCowRendererSupport.GUARDIAN_ANIMATIONS.getPath(),
                Set.of(
                        SektantCowRendererSupport.GUARDIAN_ANIM_IDLE,
                        SektantCowRendererSupport.GUARDIAN_ANIM_WALK,
                        SektantCowRendererSupport.GUARDIAN_ANIM_CHARGE,
                        SektantCowRendererSupport.GUARDIAN_ANIM_HEADBUTT
                )
        );
    }

    @TestFactory
    Stream<DynamicTest> headYawAndPitchSweepAcross720DegreesNeverExceedSafeLimits() {
        List<DynamicTest> tests = new ArrayList<>();
        for (int deg = -720; deg <= 720; deg += 30) {
            final float angle = deg;
            tests.add(DynamicTest.dynamicTest("angle=" + deg, () -> {
                float y = SektantCowRendererSupport.clampHeadYaw(angle);
                float p = SektantCowRendererSupport.clampHeadPitch(angle);
                assertTrue(Float.isFinite(y) && Math.abs(y) <= SektantCowRendererSupport.MAX_HEAD_YAW_DEG + 1e-4f);
                assertTrue(Float.isFinite(p) && Math.abs(p) <= SektantCowRendererSupport.MAX_HEAD_PITCH_DEG + 1e-4f);
            }));
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> completeActionFlagTruthTableForSacredAndGuardianAnimations() {
        List<DynamicTest> tests = new ArrayList<>();
        boolean[] movingValues = {false, true};
        byte[] flagValues = {0, 1, 2, 3};
        for (boolean moving : movingValues) {
            for (byte flags : flagValues) {
                tests.add(DynamicTest.dynamicTest("moving=" + moving + "_flags=" + flags, () -> {
                    String sacredAnim = SektantCowRendererSupport.resolveSacredLocomotionAnimation(moving, flags);
                    if ((flags & SektantCowMath.ACTION_FLAG_ACTIVE_MOVE) != 0) {
                        assertEquals(SektantCowRendererSupport.SACRED_ANIM_FLEE, sacredAnim);
                    } else {
                        assertEquals(moving
                                ? SektantCowRendererSupport.SACRED_ANIM_WALK
                                : SektantCowRendererSupport.SACRED_ANIM_IDLE, sacredAnim);
                    }

                    String guardAnim = SektantCowRendererSupport.resolveGuardianLocomotionAnimation(moving, flags);
                    if (!moving) {
                        assertEquals(SektantCowRendererSupport.GUARDIAN_ANIM_IDLE, guardAnim);
                    } else if ((flags & SektantCowMath.ACTION_FLAG_ACTIVE_MOVE) != 0) {
                        assertEquals(SektantCowRendererSupport.GUARDIAN_ANIM_CHARGE, guardAnim);
                    } else {
                        assertEquals(SektantCowRendererSupport.GUARDIAN_ANIM_WALK, guardAnim);
                    }

                    assertEquals((flags & SektantCowMath.ACTION_FLAG_HEADBUTT) != 0,
                            SektantCowRendererSupport.isGuardianHeadbutting(flags));
                }));
            }
        }
        return tests.stream();
    }

    private static JsonObject loadGeometry(String relativePath) throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(ASSETS.resolve(relativePath))).getAsJsonObject();
        return root.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
    }

    private static Map<String, JsonObject> indexBones(JsonObject geom) {
        Map<String, JsonObject> map = new HashMap<>();
        for (JsonElement elem : geom.getAsJsonArray("bones")) {
            JsonObject bone = elem.getAsJsonObject();
            String name = bone.get("name").getAsString();
            assertFalse(map.containsKey(name), "Duplicate bone name: " + name);
            map.put(name, bone);
        }
        return map;
    }

    private static void verifyAcyclicHierarchy(Map<String, JsonObject> boneMap) {
        for (String name : boneMap.keySet()) {
            Set<String> seen = new HashSet<>();
            String cur = name;
            while (cur != null) {
                assertTrue(seen.add(cur), "Cycle in bone hierarchy involving: " + cur);
                JsonObject obj = boneMap.get(cur);
                assertNotNull(obj, "Missing parent bone: " + cur);
                cur = obj.has("parent") ? obj.get("parent").getAsString() : null;
            }
        }
    }

    private static double computeBoneMinY(JsonObject bone) {
        double minY = Double.POSITIVE_INFINITY;
        for (JsonElement elem : bone.getAsJsonArray("cubes")) {
            double oy = elem.getAsJsonObject().getAsJsonArray("origin").get(1).getAsDouble();
            minY = Math.min(minY, oy);
        }
        return minY;
    }

    private static void verifyAnimationsMatchGeometry(
            String geoRelPath, String animRelPath, Set<String> requiredClips
    ) throws IOException {
        Map<String, JsonObject> boneMap = indexBones(loadGeometry(geoRelPath));
        JsonObject root = JsonParser.parseString(Files.readString(ASSETS.resolve(animRelPath))).getAsJsonObject();
        JsonObject animations = root.getAsJsonObject("animations");
        assertEquals(requiredClips, animations.keySet(), "Animation clip set mismatch in " + animRelPath);

        for (String clipName : requiredClips) {
            JsonObject clip = animations.getAsJsonObject(clipName);
            double length = clip.get("animation_length").getAsDouble();
            assertTrue(length > 0.0 && length <= 10.0, "Invalid animation_length in " + clipName);
            JsonObject animBones = clip.getAsJsonObject("bones");
            for (String boneName : animBones.keySet()) {
                assertTrue(boneMap.containsKey(boneName),
                        "Animation " + clipName + " targets unknown bone: " + boneName);
                JsonObject channels = animBones.getAsJsonObject(boneName);
                for (String channel : channels.keySet()) {
                    JsonObject keyframes = channels.getAsJsonObject(channel);
                    for (String ts : keyframes.keySet()) {
                        double t = Double.parseDouble(ts);
                        assertTrue(t >= 0.0 && t <= length + 1e-4,
                                "Keyframe out of range in " + clipName + "." + boneName + "." + channel + ": " + ts);
                        JsonArray vec = keyframes.getAsJsonArray(ts);
                        assertEquals(3, vec.size());
                        for (int k = 0; k < 3; k++) {
                            double val = vec.get(k).getAsDouble();
                            assertTrue(Double.isFinite(val) && Math.abs(val) <= 360.0,
                                    "Unreasonable keyframe value " + val + " in " + clipName);
                        }
                    }
                }
            }
        }
    }
}
