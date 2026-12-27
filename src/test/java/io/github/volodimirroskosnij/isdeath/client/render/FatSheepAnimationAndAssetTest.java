package io.github.volodimirroskosnij.isdeath.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.volodimirroskosnij.isdeath.client.render.sheep.fat.FatSheepGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.sheep.fat.FatSheepGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.sheep.fat.FatSheepRendererSupport;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.model.data.EntityModelData;
import software.bernie.geckolib.util.JsonUtil;

/**
 * Exhaustive GeckoLib 4 asset baking, 3-stage bone &amp; leaf-tint integrity, disjoint-controller
 * animation verification, 240-frame head-rotation stability, and 16-color + {@code jeb_} wool tint tests
 * for Fat Sheep ("Жирич").
 */
class FatSheepAnimationAndAssetTest {

    private static final Path CLIENT_ASSETS = Path.of("src/client/resources/assets/isdeath");
    private static final Path ANIM_PATH = CLIENT_ASSETS.resolve("animations/entity/fat_sheep.animation.json");
    private static final List<String> REQUIRED_BONES = List.of(
            "root", "body", "wool_coat", "head", "head_wool",
            "left_front_leg", "right_front_leg", "left_hind_leg", "right_hind_leg"
    );

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void allThreeStagesBakeCleanlyWithDisjointLeafWoolBonesAndValidTextures() throws IOException {
        int[] expectedSizes = {128, 128, 256};
        for (int stage = 1; stage <= 3; stage++) {
            Path geoPath = CLIENT_ASSETS.resolve("geo/entity/fat_sheep_stage" + stage + ".geo.json");
            Path texPath = CLIENT_ASSETS.resolve("textures/entity/sheep/fat_sheep_stage" + stage + ".png");

            BakedGeoModel model = bakeGeoModel(geoPath);
            Set<String> bones = collectBoneNames(model.topLevelBones());
            assertTrue(bones.containsAll(REQUIRED_BONES),
                    "Stage " + stage + " missing required bones: " + bones);

            // wool_coat and head_wool must be pure leaf bones so 16-color/jeb_ tinting never bleeds onto face/legs
            GeoBone woolCoat = findBone(model.topLevelBones(), FatSheepRendererSupport.BONE_WOOL_COAT);
            GeoBone headWool = findBone(model.topLevelBones(), FatSheepRendererSupport.BONE_HEAD_WOOL);
            assertNotNull(woolCoat, "Missing wool_coat on stage " + stage);
            assertNotNull(headWool, "Missing head_wool on stage " + stage);
            assertTrue(woolCoat.getChildBones().isEmpty(), "wool_coat must be a leaf bone on stage " + stage);
            assertTrue(headWool.getChildBones().isEmpty(), "head_wool must be a leaf bone on stage " + stage);

            if (stage == 1) {
                for (String legWoolName : FatSheepRendererSupport.LEG_WOOL_BONES) {
                    GeoBone legWool = findBone(model.topLevelBones(), legWoolName);
                    assertNotNull(legWool, "Stage 1 missing dyeable leg wool cuff: " + legWoolName);
                    assertTrue(legWool.getChildBones().isEmpty(),
                            "Stage 1 leg wool cuff must be a leaf bone: " + legWoolName);
                }
            }

            assertAllAnimationBonesExist(ANIM_PATH, bones);

            BufferedImage tex = ImageIO.read(texPath.toFile());
            assertNotNull(tex, "Missing texture for stage " + stage);
            assertEquals(expectedSizes[stage - 1], tex.getWidth());
            assertEquals(expectedSizes[stage - 1], tex.getHeight());
            int opaquePixels = 0;
            for (int y = 0; y < tex.getHeight(); y++) {
                for (int x = 0; x < tex.getWidth(); x++) {
                    if (((tex.getRGB(x, y) >>> 24) & 0xFF) >= 128) {
                        opaquePixels++;
                    }
                }
            }
            assertTrue(opaquePixels > 200, "Stage " + stage + " texture has too few opaque pixels: " + opaquePixels);
        }
    }

    @Test
    void fatSheepAnimationsBakeAndMoveVsActionControllersAreStrictlyDisjoint() throws IOException {
        BakedAnimations anims = bakeAnimations(ANIM_PATH);
        List<String> expectedAnims = List.of(
                FatSheepRendererSupport.ANIM_IDLE,
                FatSheepRendererSupport.ANIM_WALK,
                FatSheepRendererSupport.ANIM_IMMOBILE,
                FatSheepRendererSupport.ANIM_STARVE,
                FatSheepRendererSupport.ANIM_HEAD_IDLE,
                FatSheepRendererSupport.ANIM_EAT
        );
        for (String name : expectedAnims) {
            Animation anim = anims.getAnimation(name);
            assertNotNull(anim, "Missing animation: " + name);
            assertTrue(anim.length() > 0.0, "Non-positive animation length: " + name);
        }

        JsonObject animsJson = JsonParser.parseString(Files.readString(ANIM_PATH))
                .getAsJsonObject().getAsJsonObject("animations");
        Set<String> moveBones = new HashSet<>();
        for (String moveAnim : List.of(
                FatSheepRendererSupport.ANIM_IDLE,
                FatSheepRendererSupport.ANIM_WALK,
                FatSheepRendererSupport.ANIM_IMMOBILE,
                FatSheepRendererSupport.ANIM_STARVE
        )) {
            moveBones.addAll(animsJson.getAsJsonObject(moveAnim).getAsJsonObject("bones").keySet());
        }
        Set<String> actionBones = new HashSet<>();
        for (String actAnim : List.of(
                FatSheepRendererSupport.ANIM_HEAD_IDLE,
                FatSheepRendererSupport.ANIM_EAT
        )) {
            actionBones.addAll(animsJson.getAsJsonObject(actAnim).getAsJsonObject("bones").keySet());
        }
        Set<String> overlap = new HashSet<>(moveBones);
        overlap.retainAll(actionBones);
        assertTrue(overlap.isEmpty(), "Move and Action controllers must be strictly disjoint: overlap=" + overlap);
    }

    @Test
    void headRotationNeverAccumulatesAcross240FramesOnAnyStage() throws IOException {
        for (int stage = 1; stage <= 3; stage++) {
            BakedGeoModel baked = bakeGeoModel(
                    CLIENT_ASSETS.resolve("geo/entity/fat_sheep_stage" + stage + ".geo.json"));
            FatSheepGeoModel geoModel = new FatSheepGeoModel(stage);
            geoModel.getAnimationProcessor().setActiveModel(baked);

            FatSheepGeoAnimatable animatable = new FatSheepGeoAnimatable();
            assertEquals(EntityType.SHEEP, animatable.getReplacingEntityType());
            assertEquals(2, animatable.getAnimatableInstanceCache()
                    .getManagerForId(1L)
                    .getAnimationControllers()
                    .size());

            CoreGeoBone head = geoModel.getAnimationProcessor().getBone("head");
            CoreGeoBone woolCoat = geoModel.getAnimationProcessor().getBone(FatSheepRendererSupport.BONE_WOOL_COAT);
            assertNotNull(head);
            assertNotNull(woolCoat);

            float maxYawDeg = stage >= 3
                    ? FatSheepRendererSupport.STAGE_3_MAX_HEAD_YAW_DEG
                    : FatSheepRendererSupport.MAX_HEAD_YAW_DEG;
            float maxAllowedYawRad = maxYawDeg * Mth.DEG_TO_RAD + 1e-4f;
            float maxAllowedPitchRad = FatSheepRendererSupport.MAX_HEAD_PITCH_DEG * Mth.DEG_TO_RAD + 1e-4f;
            for (int frame = 0; frame < 240; frame++) {
                float yaw = (frame % 2 == 0) ? 50.0f : -50.0f;
                float pitch = (frame % 3 == 0) ? 20.0f : -15.0f;
                AnimationState<FatSheepGeoAnimatable> state =
                        new AnimationState<>(animatable, 0.0f, 0.0f, 0.5f, false);
                state.setData(DataTickets.ENTITY_MODEL_DATA, new EntityModelData(false, false, yaw, pitch));
                geoModel.setCustomAnimations(animatable, 1L, state);

                assertTrue(Math.abs(head.getRotY()) <= maxAllowedYawRad,
                        "Head yaw drifted on stage " + stage + " frame " + frame + ": " + head.getRotY());
                assertTrue(Math.abs(head.getRotX()) <= maxAllowedPitchRad,
                        "Head pitch drifted on stage " + stage + " frame " + frame + ": " + head.getRotX());
                assertEquals(0.0f, head.getRotZ(), 1e-5f);
                assertTrue(woolCoat.getScaleX() >= 0.9f && woolCoat.getScaleX() <= 2.0f,
                        "wool_coat scaleX drifted on frame " + frame + ": " + woolCoat.getScaleX());
                assertTrue(woolCoat.getPosY() <= 0.0f && woolCoat.getPosY() >= -5.0f,
                        "wool_coat posY drifted on frame " + frame + ": " + woolCoat.getPosY());
            }
        }
    }

    @Test
    void locomotionTruthTableAndAll16ColorsPlusJebRainbowProduceValidRgb() {
        assertEquals(FatSheepRendererSupport.LocomotionState.STARVE,
                FatSheepRendererSupport.resolveLocomotion(true, true, true, 0.5f));
        assertEquals(FatSheepRendererSupport.LocomotionState.IMMOBILE,
                FatSheepRendererSupport.resolveLocomotion(true, false, true, 0.5f));
        assertEquals(FatSheepRendererSupport.LocomotionState.WALK,
                FatSheepRendererSupport.resolveLocomotion(false, false, true, 0.0f));
        assertEquals(FatSheepRendererSupport.LocomotionState.WALK,
                FatSheepRendererSupport.resolveLocomotion(false, false, false, 0.2f));
        assertEquals(FatSheepRendererSupport.LocomotionState.IDLE,
                FatSheepRendererSupport.resolveLocomotion(false, false, false, 0.0f));

        assertTrue(FatSheepRendererSupport.isWoolTintBone("wool_coat"));
        assertTrue(FatSheepRendererSupport.isWoolTintBone("head_wool"));
        for (String legWool : FatSheepRendererSupport.LEG_WOOL_BONES) {
            assertTrue(FatSheepRendererSupport.isWoolTintBone(legWool));
        }
        assertFalse(FatSheepRendererSupport.isWoolTintBone("head"));
        assertEquals(35.0f, FatSheepRendererSupport.clampHeadYawForStage(50.0f, 3), 1e-4f);
        assertEquals(50.0f, FatSheepRendererSupport.clampHeadYawForStage(50.0f, 2), 1e-4f);
        assertFalse(FatSheepRendererSupport.isWoolTintBone("body"));
        assertFalse(FatSheepRendererSupport.isWoolTintBone("left_front_leg"));

        for (DyeColor color : DyeColor.values()) {
            float[] rgb = FatSheepRendererSupport.computeWoolRgb(color, false, 1, 0, 0.0f);
            assertEquals(3, rgb.length);
            for (float c : rgb) {
                assertTrue(c >= 0.0f && c <= 1.0f, "Invalid RGB channel for " + color + ": " + c);
            }
        }
        // jeb_ rainbow must smoothly vary across ticks and stay bounded in [0, 1]
        float[] t0 = FatSheepRendererSupport.computeWoolRgb(DyeColor.WHITE, true, 7, 0, 0.0f);
        float[] t50 = FatSheepRendererSupport.computeWoolRgb(DyeColor.WHITE, true, 7, 50, 0.5f);
        for (int i = 0; i < 3; i++) {
            assertTrue(t0[i] >= 0.0f && t0[i] <= 1.0f);
            assertTrue(t50[i] >= 0.0f && t50[i] <= 1.0f);
        }
        assertTrue(Math.abs(t0[0] - t50[0]) + Math.abs(t0[1] - t50[1]) + Math.abs(t0[2] - t50[2]) > 0.05f,
                "jeb_ rainbow color must change over time");
    }

    private static BakedGeoModel bakeGeoModel(Path path) throws IOException {
        JsonObject json = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
        Model raw = JsonUtil.GEO_GSON.fromJson(json, Model.class);
        return BakedModelFactory.getForNamespace("isdeath").constructGeoModel(GeometryTree.fromModel(raw));
    }

    private static BakedAnimations bakeAnimations(Path path) throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject animsObj = root.getAsJsonObject("animations");
        assertNotNull(animsObj, "Missing animations block in " + path);
        return JsonUtil.GEO_GSON.fromJson(animsObj, BakedAnimations.class);
    }

    private static Set<String> collectBoneNames(List<GeoBone> bones) {
        Set<String> names = new HashSet<>();
        for (GeoBone bone : bones) {
            names.add(bone.getName());
            names.addAll(collectBoneNames(bone.getChildBones()));
        }
        return names;
    }

    private static GeoBone findBone(List<GeoBone> bones, String target) {
        for (GeoBone bone : bones) {
            if (target.equals(bone.getName())) {
                return bone;
            }
            GeoBone found = findBone(bone.getChildBones(), target);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static void assertAllAnimationBonesExist(Path animPath, Set<String> modelBones) throws IOException {
        JsonObject anims = JsonParser.parseString(Files.readString(animPath, StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonObject("animations");
        for (Map.Entry<String, JsonElement> entry : anims.entrySet()) {
            JsonObject bones = entry.getValue().getAsJsonObject().getAsJsonObject("bones");
            if (bones == null) {
                continue;
            }
            for (String boneName : bones.keySet()) {
                assertTrue(modelBones.contains(boneName),
                        "Animation " + entry.getKey() + " references missing bone: " + boneName);
            }
        }
    }
}
