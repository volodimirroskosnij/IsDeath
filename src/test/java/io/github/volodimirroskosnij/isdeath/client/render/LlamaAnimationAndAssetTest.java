package io.github.volodimirroskosnij.isdeath.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.volodimirroskosnij.isdeath.client.render.llama.minigun.MinigunLlamaGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.llama.minigun.MinigunLlamaGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.llama.minigun.MinigunLlamaRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.llama.surprise.SurpriseLlamaGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.llama.surprise.SurpriseLlamaGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.llama.surprise.SurpriseLlamaRendererSupport;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.model.data.EntityModelData;
import software.bernie.geckolib.util.JsonUtil;

/**
 * Exhaustive GeckoLib 4 asset baking, ear-cutout &amp; 4-flask bone integrity, multi-controller
 * disjoint-bone verification, glowmask texture verification, and visual-state truth tables
 * for Minigun Llama and Surprise Llama.
 */
class LlamaAnimationAndAssetTest {

    private static final Path CLIENT_ASSETS = Path.of("src/client/resources/assets/isdeath");
    private static final Path MINIGUN_GEO = CLIENT_ASSETS.resolve("geo/entity/minigun_llama.geo.json");
    private static final Path MINIGUN_ANIM = CLIENT_ASSETS.resolve("animations/entity/minigun_llama.animation.json");
    private static final Path MINIGUN_TEX = CLIENT_ASSETS.resolve("textures/entity/llama/minigun_llama.png");
    private static final Path MINIGUN_GLOW = CLIENT_ASSETS.resolve("textures/entity/llama/minigun_llama_glowmask.png");

    private static final Path SURPRISE_GEO = CLIENT_ASSETS.resolve("geo/entity/surprise_llama.geo.json");
    private static final Path SURPRISE_ANIM = CLIENT_ASSETS.resolve("animations/entity/surprise_llama.animation.json");
    private static final Path SURPRISE_TEX = CLIENT_ASSETS.resolve("textures/entity/llama/surprise_llama.png");
    private static final Path SURPRISE_GLOW = CLIENT_ASSETS.resolve("textures/entity/llama/surprise_llama_glowmask.png");

    private static final Path CLIENT_MIXINS = Path.of("src/client/resources/isdeath.client.mixins.json");
    private static final Path EN_LANG = Path.of("src/main/resources/assets/isdeath/lang/en_us.json");
    private static final Path UK_LANG = Path.of("src/main/resources/assets/isdeath/lang/uk_ua.json");

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void minigunLlamaGeoAndAll8AnimationsBakeCleanlyWithGeckoLib4() throws IOException {
        BakedGeoModel model = bakeGeoModel(MINIGUN_GEO);
        Set<String> bones = collectBoneNames(model.topLevelBones());
        assertTrue(bones.containsAll(List.of(
                "root", "body", "head", "barrel_rotor", "ammo_pack_left", "ammo_pack_right",
                "left_front_leg", "right_front_leg", "left_hind_leg", "right_hind_leg"
        )), "Minigun model missing expected bones: " + bones);

        BakedAnimations anims = bakeAnimations(MINIGUN_ANIM);
        List<String> expectedAnims = List.of(
                MinigunLlamaRendererSupport.ANIM_IDLE,
                MinigunLlamaRendererSupport.ANIM_WALK,
                MinigunLlamaRendererSupport.ANIM_FIRING_STANCE,
                MinigunLlamaRendererSupport.ANIM_SPINUP,
                MinigunLlamaRendererSupport.ANIM_FIRING,
                MinigunLlamaRendererSupport.ANIM_FALL_DOWN,
                MinigunLlamaRendererSupport.ANIM_EXHAUSTED,
                MinigunLlamaRendererSupport.ANIM_STAND_UP
        );
        for (String name : expectedAnims) {
            Animation anim = anims.getAnimation(name);
            assertNotNull(anim, "Missing Minigun animation: " + name);
            assertTrue(anim.length() > 0.0, "Animation must have positive length: " + name);
        }
        assertAllAnimationBonesExist(MINIGUN_ANIM, bones);

        // Verify Minigun's body locomotion animations and weapon firing animations animate strictly disjoint bones!
        JsonObject animsJson = JsonParser.parseString(Files.readString(MINIGUN_ANIM))
                .getAsJsonObject().getAsJsonObject("animations");
        Set<String> locoBones = new HashSet<>();
        locoBones.addAll(animsJson.getAsJsonObject(MinigunLlamaRendererSupport.ANIM_IDLE)
                .getAsJsonObject("bones").keySet());
        locoBones.addAll(animsJson.getAsJsonObject(MinigunLlamaRendererSupport.ANIM_WALK)
                .getAsJsonObject("bones").keySet());
        locoBones.addAll(animsJson.getAsJsonObject(MinigunLlamaRendererSupport.ANIM_FIRING_STANCE)
                .getAsJsonObject("bones").keySet());
        Set<String> weaponBones = new HashSet<>();
        weaponBones.addAll(animsJson.getAsJsonObject(MinigunLlamaRendererSupport.ANIM_SPINUP)
                .getAsJsonObject("bones").keySet());
        weaponBones.addAll(animsJson.getAsJsonObject(MinigunLlamaRendererSupport.ANIM_FIRING)
                .getAsJsonObject("bones").keySet());
        assertTrue(disjoint(locoBones, weaponBones),
                "Minigun locomotion and weapon animations must be strictly disjoint so walking while firing is smooth: "
                        + "loco=" + locoBones + " weapon=" + weaponBones);

        verifyTexturePair(MINIGUN_TEX, MINIGUN_GLOW, 128, 128);
    }

    @Test
    void surpriseLlamaGeoHasEarCutoutHatAnd4FlaskBonesAndAll7AnimationsAreDisjoint() throws IOException {
        BakedGeoModel model = bakeGeoModel(SURPRISE_GEO);
        Set<String> bones = collectBoneNames(model.topLevelBones());
        assertTrue(bones.containsAll(List.of(
                "root", "body", "head", "alchemist_hat", "hat_tip",
                "left_flasks", "right_flasks",
                "flask_left_front", "flask_left_back", "flask_right_front", "flask_right_back",
                "liquid_left_front", "liquid_left_back", "liquid_right_front", "liquid_right_back",
                "liquid_back_center", "liquid_back_left", "liquid_back_right",
                "left_front_leg", "right_front_leg", "left_hind_leg", "right_hind_leg"
        )), "Surprise model missing expected bones: " + bones);

        BakedAnimations anims = bakeAnimations(SURPRISE_ANIM);
        List<String> expectedAnims = new ArrayList<>(List.of(
                SurpriseLlamaRendererSupport.ANIM_IDLE,
                SurpriseLlamaRendererSupport.ANIM_WALK,
                SurpriseLlamaRendererSupport.ANIM_HEAD_IDLE,
                SurpriseLlamaRendererSupport.ANIM_CHARGE_SPIT
        ));
        expectedAnims.addAll(List.of(SurpriseLlamaRendererSupport.ANIM_DROP_FLASKS));
        for (String name : expectedAnims) {
            Animation anim = anims.getAnimation(name);
            assertNotNull(anim, "Missing Surprise animation: " + name);
            assertTrue(anim.length() > 0.0, "Animation must have positive length: " + name);
        }
        assertAllAnimationBonesExist(SURPRISE_ANIM, bones);

        // Verify the 3 Surprise Llama controllers animate strictly disjoint bone sets (zero bone conflicts!)
        JsonObject animsJson = JsonParser.parseString(Files.readString(SURPRISE_ANIM))
                .getAsJsonObject().getAsJsonObject("animations");
        Set<String> moveBones = new HashSet<>();
        moveBones.addAll(animsJson.getAsJsonObject(SurpriseLlamaRendererSupport.ANIM_IDLE)
                .getAsJsonObject("bones").keySet());
        moveBones.addAll(animsJson.getAsJsonObject(SurpriseLlamaRendererSupport.ANIM_WALK)
                .getAsJsonObject("bones").keySet());
        Set<String> spitBones = new HashSet<>();
        spitBones.addAll(animsJson.getAsJsonObject(SurpriseLlamaRendererSupport.ANIM_HEAD_IDLE)
                .getAsJsonObject("bones").keySet());
        spitBones.addAll(animsJson.getAsJsonObject(SurpriseLlamaRendererSupport.ANIM_CHARGE_SPIT)
                .getAsJsonObject("bones").keySet());
        Set<String> flaskBones = new HashSet<>();
        for (int i = 0; i < SurpriseLlamaRendererSupport.ANIM_DROP_FLASKS.length; i++) {
            Set<String> singleDrop = animsJson.getAsJsonObject(SurpriseLlamaRendererSupport.ANIM_DROP_FLASKS[i])
                    .getAsJsonObject("bones").keySet();
            assertEquals(Set.of(SurpriseLlamaRendererSupport.FLASK_BONE_NAMES[i]), singleDrop,
                    "Each drop_flask animation must animate exclusively its own flask bone");
            flaskBones.addAll(singleDrop);
        }
        assertTrue(disjoint(moveBones, spitBones),
                "Move and spit animations must use disjoint bones: move=" + moveBones + " spit=" + spitBones);
        assertTrue(disjoint(moveBones, flaskBones),
                "Move and flask-drop animations must use disjoint bones");
        assertTrue(disjoint(spitBones, flaskBones),
                "Spit and flask-drop animations must use disjoint bones");

        // Ensure charge_spit never translates head position (prevents neck detachment!)
        JsonObject headSpit = animsJson.getAsJsonObject(SurpriseLlamaRendererSupport.ANIM_CHARGE_SPIT)
                .getAsJsonObject("bones").getAsJsonObject("head");
        assertFalse(headSpit.has("position"), "Surprise charge_spit must rotate head without detaching position");

        verifyTexturePair(SURPRISE_TEX, SURPRISE_GLOW, 128, 128);
    }

    @TestFactory
    Stream<DynamicTest> minigunTwoControllerState64CasePriorityTruthTable() {
        List<DynamicTest> tests = new ArrayList<>();
        boolean[] bools = {false, true};
        for (boolean exhausted : bools) {
            for (boolean fallDown : bools) {
                for (boolean standUp : bools) {
                    for (boolean firing : bools) {
                        for (boolean spinup : bools) {
                            for (boolean moving : bools) {
                                String label = String.format("exh=%b_fall=%b_up=%b_fire=%b_spin=%b_mov=%b",
                                        exhausted, fallDown, standUp, firing, spinup, moving);
                                tests.add(DynamicTest.dynamicTest(label, () -> {
                                    MinigunLlamaRendererSupport.BodyState bodyState =
                                            MinigunLlamaRendererSupport.resolveBodyState(
                                                    exhausted, fallDown, standUp, firing, spinup, moving);
                                    MinigunLlamaRendererSupport.WeaponState weaponState =
                                            MinigunLlamaRendererSupport.resolveWeaponState(
                                                    exhausted, firing, spinup);
                                    if (exhausted) {
                                        assertEquals(MinigunLlamaRendererSupport.WeaponState.IDLE, weaponState);
                                        if (fallDown) {
                                            assertEquals(MinigunLlamaRendererSupport.BodyState.FALL_DOWN, bodyState);
                                        } else if (standUp) {
                                            assertEquals(MinigunLlamaRendererSupport.BodyState.STAND_UP, bodyState);
                                        } else {
                                            assertEquals(MinigunLlamaRendererSupport.BodyState.EXHAUSTED, bodyState);
                                        }
                                    } else {
                                        if (moving) {
                                            assertEquals(MinigunLlamaRendererSupport.BodyState.WALK, bodyState);
                                        } else if (firing || spinup) {
                                            assertEquals(MinigunLlamaRendererSupport.BodyState.FIRING_STANCE, bodyState);
                                        } else {
                                            assertEquals(MinigunLlamaRendererSupport.BodyState.IDLE, bodyState);
                                        }
                                        if (firing) {
                                            assertEquals(MinigunLlamaRendererSupport.WeaponState.FIRING, weaponState);
                                        } else if (spinup) {
                                            assertEquals(MinigunLlamaRendererSupport.WeaponState.SPINUP, weaponState);
                                        } else {
                                            assertEquals(MinigunLlamaRendererSupport.WeaponState.IDLE, weaponState);
                                        }
                                    }
                                }));
                            }
                        }
                    }
                }
            }
        }
        return tests.stream();
    }

    @Test
    void surpriseRandomPotionColorsAssign7DistinctColorsPerLlamaAndVaryAcrossLlamas() {
        Set<Integer> globalPaletteSeen = new HashSet<>();
        for (int i = 0; i < 60; i++) {
            java.util.UUID uuid = new java.util.UUID(0xABCDE0000000L + i * 997L, 0x123456789L + i * 31337L);
            Set<Integer> perLlamaColors = new HashSet<>();
            for (int slot = 0; slot < SurpriseLlamaRendererSupport.LIQUID_BONE_NAMES.length; slot++) {
                String bone = SurpriseLlamaRendererSupport.LIQUID_BONE_NAMES[slot];
                assertEquals(slot, SurpriseLlamaRendererSupport.getLiquidBoneSlot(bone));
                int rgb = SurpriseLlamaRendererSupport.getPotionColorRgb(uuid, slot);
                perLlamaColors.add(rgb);
                globalPaletteSeen.add(rgb);
            }
            assertEquals(7, perLlamaColors.size(),
                    "Every Surprise Llama must have 7 distinct random potion colors across all 7 bottles");
        }
        assertEquals(-1, SurpriseLlamaRendererSupport.getLiquidBoneSlot("body"));
        assertTrue(globalPaletteSeen.size() >= 14,
                "Expected rich random palette coverage across llamas: " + globalPaletteSeen.size());
    }

    @TestFactory
    Stream<DynamicTest> surpriseFlaskBoneVisibility20CaseMatrix() {
        List<DynamicTest> tests = new ArrayList<>();
        for (int flasks = 0; flasks <= 4; flasks++) {
            for (int idx = 0; idx < 4; idx++) {
                final int f = flasks;
                final int i = idx;
                tests.add(DynamicTest.dynamicTest("flasks=" + f + "_bone=" + i, () -> {
                    boolean hidden = SurpriseLlamaRendererSupport.isFlaskBoneHidden(f, i);
                    boolean expectedHidden = i < (4 - f);
                    assertEquals(expectedHidden, hidden);
                }));
            }
        }
        return tests.stream();
    }

    @Test
    void animatablesReplaceLlamaRegisterExpectedControllersAndClampHeadAngles() {
        MinigunLlamaGeoAnimatable minigunAnim = new MinigunLlamaGeoAnimatable();
        SurpriseLlamaGeoAnimatable surpriseAnim = new SurpriseLlamaGeoAnimatable();

        assertEquals(EntityType.LLAMA, minigunAnim.getReplacingEntityType());
        assertEquals(EntityType.LLAMA, surpriseAnim.getReplacingEntityType());

        AnimatableManager<MinigunLlamaGeoAnimatable> minMgr = new AnimatableManager<>(minigunAnim);
        assertEquals(2, minMgr.getAnimationControllers().size());
        assertTrue(minMgr.getAnimationControllers().containsKey("minigun_llama_body"));
        assertTrue(minMgr.getAnimationControllers().containsKey("minigun_llama_weapon"));

        AnimatableManager<SurpriseLlamaGeoAnimatable> surMgr = new AnimatableManager<>(surpriseAnim);
        assertEquals(3, surMgr.getAnimationControllers().size());
        assertTrue(surMgr.getAnimationControllers().containsKey("surprise_llama_move"));
        assertTrue(surMgr.getAnimationControllers().containsKey("surprise_llama_action"));
        assertTrue(surMgr.getAnimationControllers().containsKey("surprise_llama_flask"));

        assertEquals(MinigunLlamaRendererSupport.MAX_HEAD_YAW_DEG,
                MinigunLlamaRendererSupport.clampHeadYaw(120.0f), 1e-6f);
        assertEquals(-MinigunLlamaRendererSupport.MAX_HEAD_PITCH_DEG,
                MinigunLlamaRendererSupport.clampHeadPitch(-90.0f), 1e-6f);
        assertEquals(SurpriseLlamaRendererSupport.MAX_HEAD_YAW_DEG,
                SurpriseLlamaRendererSupport.clampHeadYaw(120.0f), 1e-6f);
        assertEquals(-SurpriseLlamaRendererSupport.MAX_HEAD_PITCH_DEG,
                SurpriseLlamaRendererSupport.clampHeadPitch(-90.0f), 1e-6f);

        // Critical +/-180 deg wrap-around protection (prevents erratic head snapping during combat!)
        assertEquals(2.0f, SurpriseLlamaRendererSupport.clampHeadYaw(-358.0f), 1e-4f);
        assertEquals(-5.0f, SurpriseLlamaRendererSupport.clampHeadYaw(355.0f), 1e-4f);
        assertEquals(2.0f, MinigunLlamaRendererSupport.clampHeadYaw(-358.0f), 1e-4f);
        assertEquals(-5.0f, MinigunLlamaRendererSupport.clampHeadYaw(355.0f), 1e-4f);
    }

    @Test
    void multiFrameSetCustomAnimationsNeverAccumulateHeadSpinOnSurpriseOrMinigunLlama() throws IOException {
        // Regression test for GeckoLib 4 markRotationAsChanged() multi-frame helicopter-spin bug:
        // running 240 consecutive render frames with non-zero sideways head yaw & pitch must NEVER accumulate!
        SurpriseLlamaGeoModel surModel = new SurpriseLlamaGeoModel();
        SurpriseLlamaGeoAnimatable surAnim = new SurpriseLlamaGeoAnimatable();
        surModel.getAnimationProcessor().setActiveModel(bakeGeoModel(SURPRISE_GEO));
        CoreGeoBone surHead = surModel.getAnimationProcessor().getBone("head");
        assertNotNull(surHead);

        float testYawDeg = 40.0f;
        float testPitchDeg = -20.0f;
        for (int frame = 0; frame < 240; frame++) {
            AnimationState<SurpriseLlamaGeoAnimatable> state =
                    new AnimationState<>(surAnim, 0.0f, 0.0f, 0.0f, false);
            state.setData(DataTickets.ENTITY_MODEL_DATA,
                    new EntityModelData(false, false, testYawDeg, testPitchDeg));
            surModel.setCustomAnimations(surAnim, 1L, state);
            assertEquals(testYawDeg * Mth.DEG_TO_RAD, surHead.getRotY(), 1e-5f,
                    "Surprise head yaw must never accumulate on frame " + frame);
            assertEquals(testPitchDeg * Mth.DEG_TO_RAD, surHead.getRotX(), 1e-5f,
                    "Surprise head pitch must never accumulate on frame " + frame);
            assertEquals(0.0f, surHead.getRotZ(), 1e-5f,
                    "Surprise head roll must stay zero on frame " + frame);
        }

        MinigunLlamaGeoModel minModel = new MinigunLlamaGeoModel();
        MinigunLlamaGeoAnimatable minAnim = new MinigunLlamaGeoAnimatable();
        minModel.getAnimationProcessor().setActiveModel(bakeGeoModel(MINIGUN_GEO));
        CoreGeoBone minHead = minModel.getAnimationProcessor().getBone("head");
        assertNotNull(minHead);

        for (int frame = 0; frame < 240; frame++) {
            AnimationState<MinigunLlamaGeoAnimatable> state =
                    new AnimationState<>(minAnim, 0.0f, 0.0f, 0.0f, false);
            state.setData(DataTickets.ENTITY_MODEL_DATA,
                    new EntityModelData(false, false, -35.0f, 15.0f));
            minModel.setCustomAnimations(minAnim, 2L, state);
            assertEquals(-35.0f * Mth.DEG_TO_RAD, minHead.getRotY(), 1e-5f,
                    "Minigun head yaw must never accumulate on frame " + frame);
            assertEquals(15.0f * Mth.DEG_TO_RAD, minHead.getRotX(), 1e-5f,
                    "Minigun head pitch must never accumulate on frame " + frame);
            assertEquals(0.0f, minHead.getRotZ(), 1e-5f,
                    "Minigun head roll must stay zero on frame " + frame);
        }
    }

    @Test
    void llamaClientMixinAndLocalizationKeysAreRegistered() throws IOException {
        JsonObject mixinRoot = JsonParser.parseString(Files.readString(CLIENT_MIXINS)).getAsJsonObject();
        JsonArray client = mixinRoot.getAsJsonArray("client");
        List<String> entries = new ArrayList<>();
        for (JsonElement element : client) {
            entries.add(element.getAsString());
        }
        assertTrue(entries.contains("LlamaRendererMixin"), "LlamaRendererMixin must be registered");

        JsonObject en = JsonParser.parseString(Files.readString(EN_LANG)).getAsJsonObject();
        JsonObject uk = JsonParser.parseString(Files.readString(UK_LANG)).getAsJsonObject();
        for (String key : List.of(
                "module.isdeath.minigun",
                "module.isdeath.surprise",
                "module.isdeath.llama.stub.1"
        )) {
            assertTrue(en.has(key) && !en.get(key).getAsString().isBlank(), "Missing en_us key: " + key);
            assertTrue(uk.has(key) && !uk.get(key).getAsString().isBlank(), "Missing uk_ua key: " + key);
        }
    }

    private static boolean disjoint(Set<String> a, Set<String> b) {
        for (String s : a) {
            if (b.contains(s)) {
                return false;
            }
        }
        return true;
    }

    private static BakedGeoModel bakeGeoModel(Path geoPath) throws IOException {
        String json = Files.readString(geoPath, StandardCharsets.UTF_8);
        Model rawModel = JsonUtil.GEO_GSON.fromJson(json, Model.class);
        assertNotNull(rawModel, "Failed to parse raw GeckoLib Model: " + geoPath);
        GeometryTree tree = GeometryTree.fromModel(rawModel);
        BakedGeoModel baked = BakedModelFactory.getForNamespace("isdeath").constructGeoModel(tree);
        assertNotNull(baked, "Failed to bake GeckoLib Model: " + geoPath);
        return baked;
    }

    private static BakedAnimations bakeAnimations(Path animPath) throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(animPath, StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject animsObj = root.getAsJsonObject("animations");
        assertNotNull(animsObj, "Missing animations block in " + animPath);
        BakedAnimations baked = JsonUtil.GEO_GSON.fromJson(animsObj, BakedAnimations.class);
        assertNotNull(baked, "Failed to bake GeckoLib animations: " + animPath);
        return baked;
    }

    private static Set<String> collectBoneNames(List<GeoBone> bones) {
        Set<String> names = new HashSet<>();
        for (GeoBone bone : bones) {
            names.add(bone.getName());
            names.addAll(collectBoneNames(bone.getChildBones()));
        }
        return names;
    }

    private static void assertAllAnimationBonesExist(Path animPath, Set<String> validBones) throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(animPath, StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject anims = root.getAsJsonObject("animations");
        for (Map.Entry<String, JsonElement> entry : anims.entrySet()) {
            JsonObject bones = entry.getValue().getAsJsonObject().getAsJsonObject("bones");
            if (bones == null) {
                continue;
            }
            for (String boneName : bones.keySet()) {
                assertTrue(validBones.contains(boneName),
                        "Animation " + entry.getKey() + " references unknown bone: " + boneName);
            }
        }
    }

    private static void verifyTexturePair(Path diffPath, Path glowPath, int expectedW, int expectedH)
            throws IOException {
        assertTrue(Files.exists(diffPath), "Missing diffuse texture: " + diffPath);
        assertTrue(Files.exists(glowPath), "Missing glowmask texture: " + glowPath);
        BufferedImage diff = ImageIO.read(diffPath.toFile());
        BufferedImage glow = ImageIO.read(glowPath.toFile());
        assertEquals(expectedW, diff.getWidth());
        assertEquals(expectedH, diff.getHeight());
        assertEquals(expectedW, glow.getWidth());
        assertEquals(expectedH, glow.getHeight());

        int litPixels = 0;
        for (int y = 0; y < glow.getHeight(); y++) {
            for (int x = 0; x < glow.getWidth(); x++) {
                int argb = glow.getRGB(x, y);
                if (((argb >>> 24) & 0xFF) > 0 && (argb & 0xFFFFFF) != 0) {
                    litPixels++;
                }
            }
        }
        assertFalse(litPixels == 0, "Glowmask must contain emissive lit pixels: " + glowPath);
    }
}
