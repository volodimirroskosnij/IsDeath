package io.github.volodimirroskosnij.isdeath.module.cat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.volodimirroskosnij.isdeath.client.render.cat.freak.FreakCatCameraHelper;
import io.github.volodimirroskosnij.isdeath.client.render.cat.freak.FreakCatGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.cat.freak.FreakCatGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.cat.freak.FreakCatRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.cat.freak.FreakCatVictimRenderHelper;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatMath;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatPhase;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.client.model.CreeperModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Exhaustive pure unit &amp; asset validation suite for the adult Cat {@code freak_cat} module,
 * Cat stubs, 5-phase cutscene choreography ({@code rise -> approach -> flip -> rip -> return_normal}),
 * sideways roll/tension/split curves, GeckoLib 3D geometry &amp; vanilla 64x32 UV integrity,
 * exact vanilla-cat return pose parity, and macOS-safe split-half visibility restoration.
 */
class FreakCatModuleAndAssetTest {

    private static final Path GEO_PATH =
            Path.of("src/client/resources/assets/isdeath/geo/entity/freak_cat.geo.json");
    private static final Path ANIM_PATH =
            Path.of("src/client/resources/assets/isdeath/animations/entity/freak_cat.animation.json");

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void phaseEnumIdsAndDurationsMatchFivePhaseChoreography() {
        assertEquals(0, FreakCatPhase.DISGUISED.getId());
        assertEquals(0, FreakCatPhase.DISGUISED.getDurationTicks());
        assertFalse(FreakCatPhase.DISGUISED.isCutscene());

        assertEquals(1, FreakCatPhase.RISING.getId());
        assertEquals(24, FreakCatPhase.RISING.getDurationTicks());
        assertTrue(FreakCatPhase.RISING.isCutscene());

        assertEquals(2, FreakCatPhase.APPROACHING.getId());
        assertEquals(22, FreakCatPhase.APPROACHING.getDurationTicks());
        assertTrue(FreakCatPhase.APPROACHING.isCutscene());

        assertEquals(3, FreakCatPhase.FLIPPING.getId());
        assertEquals(18, FreakCatPhase.FLIPPING.getDurationTicks());
        assertTrue(FreakCatPhase.FLIPPING.isCutscene());

        assertEquals(4, FreakCatPhase.RIPPING.getId());
        assertEquals(30, FreakCatPhase.RIPPING.getDurationTicks());
        assertTrue(FreakCatPhase.RIPPING.isCutscene());

        assertEquals(5, FreakCatPhase.RETURNING.getId());
        assertEquals(22, FreakCatPhase.RETURNING.getDurationTicks());
        assertTrue(FreakCatPhase.RETURNING.isCutscene());

        for (FreakCatPhase phase : FreakCatPhase.values()) {
            assertEquals(phase, FreakCatPhase.byId(phase.getId()));
        }
        assertEquals(FreakCatPhase.DISGUISED, FreakCatPhase.byId(-1));
        assertEquals(FreakCatPhase.DISGUISED, FreakCatPhase.byId(99));
    }

    @TestFactory
    Stream<DynamicTest> actionFlagPackingRoundTripsEveryPhaseAndTickWithoutQuantizationDriftAtSnap() {
        List<DynamicTest> tests = new ArrayList<>();
        for (FreakCatPhase phase : FreakCatPhase.values()) {
            int maxTick = Math.max(1, phase.getDurationTicks());
            for (int tick = 0; tick < maxTick; tick++) {
                final int currentTick = tick;
                tests.add(DynamicTest.dynamicTest(phase.name() + "_t" + currentTick, () -> {
                    byte packed = FreakCatMath.packActionFlags(phase, currentTick);
                    assertEquals(phase, FreakCatMath.unpackPhase(packed));
                    float unpackedProgress = FreakCatMath.unpackProgress(packed);
                    assertTrue(unpackedProgress >= 0.0f && unpackedProgress <= 1.0f);
                    if (phase == FreakCatPhase.RIPPING) {
                        boolean expectedSplit = currentTick >= FreakCatMath.RIP_SNAP_TICK;
                        assertEquals(expectedSplit, FreakCatMath.isSplitHalvesActive(phase, unpackedProgress),
                                "Snap activation drift at ripping tick " + currentTick
                                        + " progress=" + unpackedProgress);
                    }
                }));
            }
        }
        return tests.stream();
    }

    @Test
    void mathConstantsHitboxScalesAndModuleStaticDefaultsAreConsistent() {
        assertEquals(3.5, FreakCatMath.TRIGGER_RANGE, 1e-6);
        assertEquals(4.2, FreakCatMath.FLEE_STOP_RANGE, 1e-6);
        assertEquals(10.0, FreakCatMath.FLEE_MAX_RANGE, 1e-6);
        assertEquals(60, FreakCatMath.POST_SCENE_COOLDOWN_TICKS);
        assertEquals(10.0, FreakCatMath.VANILLA_CAT_MAX_HEALTH, 1e-6);
        assertTrue(FreakCatMath.APPROACH_RUN_TICKS < FreakCatPhase.APPROACHING.getDurationTicks());
        assertTrue(FreakCatMath.RIP_SNAP_TICK < FreakCatMath.RIP_KILL_TICK);
        assertTrue(FreakCatMath.RIP_KILL_TICK < FreakCatPhase.RIPPING.getDurationTicks());

        assertEquals(1.0f, FreakCatMath.computeWidthScale(FreakCatPhase.DISGUISED), 1e-6f);
        assertEquals(1.0f, FreakCatMath.computeHeightScale(FreakCatPhase.DISGUISED), 1e-6f);
        for (FreakCatPhase phase : List.of(
                FreakCatPhase.RISING, FreakCatPhase.APPROACHING, FreakCatPhase.FLIPPING,
                FreakCatPhase.RIPPING, FreakCatPhase.RETURNING)) {
            assertEquals(FreakCatMath.CUTSCENE_WIDTH_SCALE, FreakCatMath.computeWidthScale(phase), 1e-6f);
            assertEquals(FreakCatMath.CUTSCENE_HEIGHT_SCALE, FreakCatMath.computeHeightScale(phase), 1e-6f);
        }

        FreakCatModule module = new FreakCatModule();
        assertEquals(FreakCatModule.ID, module.getId());
        assertEquals("module.isdeath.freak_cat", module.getTranslationKey());
        assertTrue(module.supportsEntityType(EntityType.CAT));
        assertFalse(module.supportsEntityType(EntityType.OCELOT));
        assertTrue(module.shouldResetVanillaAi());
        assertTrue(module.blocksTargetAcquisition(null));
        assertTrue(module.blocksPlayerInteraction(null));
        assertTrue(module.preventsBreeding(null));
        assertTrue(module.preventsFallDamage(null));
        assertFalse(FreakCatModule.isFreakCat(null));
        assertFalse(FreakCatModule.isInCutscene(null));
        assertEquals(FreakCatPhase.DISGUISED, FreakCatModule.getSyncedPhase(null));
        assertEquals(0, FreakCatModule.getSyncedVictimId(null));
    }

    @TestFactory
    Stream<DynamicTest> approachStrideAndVictimPinTrajectoryStayAccurateAcrossAll360Degrees() {
        List<DynamicTest> tests = new ArrayList<>();
        Vec3 catStart = new Vec3(10.0, 64.0, -20.0);
        for (int yaw = -180; yaw <= 180; yaw += 30) {
            final float y = yaw;
            tests.add(DynamicTest.dynamicTest("yaw=" + yaw, () -> {
                double rad = Math.toRadians(y);
                Vec3 victimStart = new Vec3(
                        catStart.x - Math.sin(rad) * 2.5,
                        catStart.y,
                        catStart.z + Math.cos(rad) * 2.5
                );
                Vec3 grabStand = FreakCatMath.computeGrabStandPosition(catStart, victimStart, y);
                assertEquals(FreakCatMath.GRAB_STAND_DISTANCE,
                        Math.hypot(victimStart.x - grabStand.x, victimStart.z - grabStand.z), 1e-5);

                Vec3 midRunCat = FreakCatMath.computeCatApproachPosition(
                        catStart, grabStand, FreakCatMath.APPROACH_GRAB_PROGRESS * 0.5f);
                assertTrue(midRunCat.distanceTo(victimStart) < catStart.distanceTo(victimStart));

                // During RISING and early APPROACHING run, victim stays planted at victimStart
                Vec3 risePin = FreakCatMath.computeVictimPinPosition(
                        catStart, victimStart, y, FreakCatPhase.RISING, 0.5f);
                assertEquals(victimStart, risePin);
                Vec3 runPin = FreakCatMath.computeVictimPinPosition(
                        midRunCat, victimStart, y, FreakCatPhase.APPROACHING, 0.25f);
                assertEquals(victimStart, runPin);

                // During late APPROACHING hoist, victim rises off the ground into paws
                Vec3 hoistPin = FreakCatMath.computeVictimPinPosition(
                        grabStand, victimStart, y, FreakCatPhase.APPROACHING, 0.8f);
                assertTrue(hoistPin.y > victimStart.y && hoistPin.y < grabStand.y + FreakCatMath.GRAB_PAWS_HEIGHT);

                // During FLIPPING & RIPPING, victim is held cleanly at outstretched paw height
                Vec3 flipPin = FreakCatMath.computeVictimPinPosition(
                        grabStand, victimStart, y, FreakCatPhase.FLIPPING, 0.5f);
                assertEquals(grabStand.y + FreakCatMath.GRAB_PAWS_HEIGHT, flipPin.y, 1e-6);
                assertEquals(FreakCatMath.GRAB_PAWS_FORWARD,
                        Math.hypot(flipPin.x - grabStand.x, flipPin.z - grabStand.z), 1e-5);
            }));
        }
        return tests.stream();
    }

    @Test
    void sidewaysRollHappensStrictlyDuringFlippingAndTensionSplitDuringRipping() {
        // Upright (0 deg) during DISGUISED, RISING, and APPROACHING
        assertEquals(0.0f, FreakCatMath.computeVictimSidewaysRollDeg(FreakCatPhase.DISGUISED, 0.5f), 1e-5f);
        assertEquals(0.0f, FreakCatMath.computeVictimSidewaysRollDeg(FreakCatPhase.RISING, 1.0f), 1e-5f);
        assertEquals(0.0f, FreakCatMath.computeVictimSidewaysRollDeg(FreakCatPhase.APPROACHING, 0.5f), 1e-5f);
        assertEquals(0.0f, FreakCatMath.computeVictimSidewaysRollDeg(FreakCatPhase.APPROACHING, 1.0f), 1e-5f);

        // Smoothly flips 0 -> 90 deg during FLIPPING
        assertEquals(0.0f, FreakCatMath.computeVictimSidewaysRollDeg(FreakCatPhase.FLIPPING, 0.0f), 1e-5f);
        assertEquals(45.0f, FreakCatMath.computeVictimSidewaysRollDeg(FreakCatPhase.FLIPPING, 0.5f), 1e-4f);
        assertEquals(90.0f, FreakCatMath.computeVictimSidewaysRollDeg(FreakCatPhase.FLIPPING, 1.0f), 1e-5f);

        // Locked 90 deg sideways during RIPPING
        assertEquals(90.0f, FreakCatMath.computeVictimSidewaysRollDeg(FreakCatPhase.RIPPING, 0.2f), 1e-5f);
        assertEquals(90.0f, FreakCatMath.computeVictimSidewaysRollDeg(FreakCatPhase.RIPPING, 0.9f), 1e-5f);

        // Pre-snap tension stretch strictly increases 1.0 -> 1.65
        float prevStretch = 1.0f;
        for (int i = 1; i <= 10; i++) {
            float p = (FreakCatMath.RIP_SNAP_PROGRESS - 0.01f) * (i / 10.0f);
            float s = FreakCatMath.computeVictimTensionStretch(FreakCatPhase.RIPPING, p);
            assertTrue(s >= prevStretch && s <= FreakCatMath.MAX_TENSION_STRETCH);
            float waist = FreakCatVictimRenderHelper.computeWaistScale(s);
            assertTrue(waist >= 0.83f && waist <= 1.0f);
            prevStretch = s;
        }
        assertTrue(prevStretch > 1.50f);
        assertEquals(1.0f, FreakCatMath.computeVictimTensionStretch(
                FreakCatPhase.RIPPING, FreakCatMath.RIP_SNAP_PROGRESS), 1e-5f);

        // Post-snap split separation strictly increases from SPLIT_BASE_OFFSET to base + max extra
        assertEquals(0.0, FreakCatMath.computeSplitHalfOffsetBlocks(0.0f), 1e-6);
        assertEquals(FreakCatMath.SPLIT_BASE_OFFSET,
                FreakCatMath.computeSplitHalfOffsetBlocks(FreakCatMath.RIP_SNAP_PROGRESS), 1e-5);
        assertEquals(FreakCatMath.SPLIT_BASE_OFFSET + FreakCatMath.SPLIT_MAX_EXTRA_OFFSET,
                FreakCatMath.computeSplitHalfOffsetBlocks(1.0f), 1e-5);
        assertTrue(FreakCatMath.computeSplitHalfOffsetBlocks(0.9f)
                > FreakCatMath.computeSplitHalfOffsetBlocks(0.75f));

        // Player camera roll tracks 0 deg upright -> smooth 0..90 deg flip -> ~90 deg ripping -> 0 deg off
        assertEquals(0.0f, FreakCatCameraHelper.resolveCameraRollDeg(null, 0.5f), 1e-5f);
        assertEquals(0.0f, FreakCatCameraHelper.computeCameraRollDeg(FreakCatPhase.DISGUISED, 0.5f), 1e-5f);
        assertEquals(0.0f, FreakCatCameraHelper.computeCameraRollDeg(FreakCatPhase.RISING, 0.8f), 1e-5f);
        assertEquals(0.0f, FreakCatCameraHelper.computeCameraRollDeg(FreakCatPhase.APPROACHING, 0.9f), 1e-5f);
        assertEquals(0.0f, FreakCatCameraHelper.computeCameraRollDeg(FreakCatPhase.FLIPPING, 0.0f), 1e-5f);
        assertEquals(45.0f, FreakCatCameraHelper.computeCameraRollDeg(FreakCatPhase.FLIPPING, 0.5f), 1e-4f);
        assertEquals(90.0f, FreakCatCameraHelper.computeCameraRollDeg(FreakCatPhase.FLIPPING, 1.0f), 1e-5f);
        float preSnapRoll = FreakCatCameraHelper.computeCameraRollDeg(FreakCatPhase.RIPPING, 0.35f);
        assertTrue(preSnapRoll >= 87.0f && preSnapRoll <= 93.0f,
                "Pre-snap ripping camera roll should stay centered on 90 deg +/- shudder: " + preSnapRoll);
        assertEquals(90.0f, FreakCatCameraHelper.computeCameraRollDeg(
                FreakCatPhase.RIPPING, FreakCatMath.RIP_SNAP_PROGRESS), 1e-5f);
        assertEquals(90.0f, FreakCatCameraHelper.computeCameraRollDeg(FreakCatPhase.RIPPING, 1.0f), 1e-5f);
        assertEquals(0.0f, FreakCatCameraHelper.computeCameraRollDeg(FreakCatPhase.RETURNING, 0.5f), 1e-5f);
    }

    @Test
    void rendererSupportAndGeoModelMapAllFivePhasesAndValidVanillaTexture() {
        assertEquals(FreakCatRendererSupport.ANIM_RISE,
                FreakCatRendererSupport.resolveAnimationForPhase(FreakCatPhase.RISING));
        assertEquals(FreakCatRendererSupport.ANIM_APPROACH,
                FreakCatRendererSupport.resolveAnimationForPhase(FreakCatPhase.APPROACHING));
        assertEquals(FreakCatRendererSupport.ANIM_FLIP,
                FreakCatRendererSupport.resolveAnimationForPhase(FreakCatPhase.FLIPPING));
        assertEquals(FreakCatRendererSupport.ANIM_RIP,
                FreakCatRendererSupport.resolveAnimationForPhase(FreakCatPhase.RIPPING));
        assertEquals(FreakCatRendererSupport.ANIM_RETURN_NORMAL,
                FreakCatRendererSupport.resolveAnimationForPhase(FreakCatPhase.RETURNING));
        assertEquals(FreakCatRendererSupport.ANIM_RETURN_NORMAL,
                FreakCatRendererSupport.resolveAnimationForPhase(FreakCatPhase.DISGUISED));

        FreakCatGeoAnimatable anim = new FreakCatGeoAnimatable();
        FreakCatGeoModel model = new FreakCatGeoModel();
        assertEquals(EntityType.CAT, anim.getReplacingEntityType());
        assertNotNull(anim.getAnimatableInstanceCache());
        assertEquals(FreakCatRendererSupport.MODEL, model.getModelResource(anim));
        assertEquals(FreakCatRendererSupport.ANIMATIONS, model.getAnimationResource(anim));
        assertEquals(FreakCatRendererSupport.DEFAULT_TEXTURE, model.getTextureResource(anim));
    }

    @Test
    void splitHalfVisibilityHelperSplitsAndRestoresHumanoidAndCreeperModelsCleanly() {
        HumanoidModel<?> humanoid = new HumanoidModel<>(
                HumanoidModel.createMesh(CubeDeformation.NONE, 0.0f)
                        .getRoot().bake(64, 64));

        FreakCatVictimRenderHelper.PartVisibilitySnapshot upperSnap =
                FreakCatVictimRenderHelper.hidePartsForSplitHalf(humanoid, true);
        assertTrue(upperSnap.hasDistinctHalfParts());
        assertTrue(humanoid.head.visible);
        assertTrue(humanoid.body.visible);
        assertFalse(humanoid.leftLeg.visible);
        assertFalse(humanoid.rightLeg.visible);
        upperSnap.restore();
        assertTrue(humanoid.leftLeg.visible);
        assertTrue(humanoid.rightLeg.visible);

        FreakCatVictimRenderHelper.PartVisibilitySnapshot lowerSnap =
                FreakCatVictimRenderHelper.hidePartsForSplitHalf(humanoid, false);
        assertTrue(lowerSnap.hasDistinctHalfParts());
        assertFalse(humanoid.head.visible);
        assertFalse(humanoid.body.visible);
        assertTrue(humanoid.leftLeg.visible);
        assertTrue(humanoid.rightLeg.visible);
        lowerSnap.restore();
        assertTrue(humanoid.head.visible);
        assertTrue(humanoid.body.visible);

        CreeperModel<?> creeperModel = new CreeperModel<>(
                CreeperModel.createBodyLayer(CubeDeformation.NONE).bakeRoot());
        ModelPart creeperRoot = creeperModel.root();
        FreakCatVictimRenderHelper.PartVisibilitySnapshot creeperUpper =
                FreakCatVictimRenderHelper.hidePartsForSplitHalf(creeperModel, true);
        assertTrue(creeperUpper.hasDistinctHalfParts());
        assertTrue(creeperRoot.getChild("head").visible);
        assertFalse(creeperRoot.getChild("right_hind_leg").visible);
        assertFalse(creeperRoot.getChild("left_front_leg").visible);
        creeperUpper.restore();
        assertTrue(creeperRoot.getChild("right_hind_leg").visible);
        assertTrue(creeperRoot.getChild("left_front_leg").visible);
    }

    @Test
    void freakCatGeoAndAnimationJsonHaveValidVanilla64x32UvsFiveAnimsAndExactReturnPose() throws IOException {
        JsonObject geoRoot = JsonParser.parseString(Files.readString(GEO_PATH)).getAsJsonObject();
        JsonArray geometries = geoRoot.getAsJsonArray("minecraft:geometry");
        assertEquals(1, geometries.size());
        JsonObject geo = geometries.get(0).getAsJsonObject();
        JsonObject desc = geo.getAsJsonObject("description");
        assertEquals("geometry.freak_cat", desc.get("identifier").getAsString());
        assertEquals(64, desc.get("texture_width").getAsInt());
        assertEquals(32, desc.get("texture_height").getAsInt());

        Set<String> boneNames = new HashSet<>();
        for (JsonElement el : geo.getAsJsonArray("bones")) {
            JsonObject bone = el.getAsJsonObject();
            String name = bone.get("name").getAsString();
            assertTrue(boneNames.add(name), "Duplicate bone: " + name);
            if (bone.has("cubes")) {
                for (JsonElement cubeEl : bone.getAsJsonArray("cubes")) {
                    JsonObject cube = cubeEl.getAsJsonObject();
                    JsonElement uvEl = cube.get("uv");
                    assertNotNull(uvEl, "Cube missing UV in bone " + name);
                    if (uvEl.isJsonObject()) {
                        for (String face : List.of("north", "east", "south", "west", "up", "down")) {
                            JsonObject faceObj = uvEl.getAsJsonObject().getAsJsonObject(face);
                            assertNotNull(faceObj, "Missing per-face UV " + face + " in " + name);
                            JsonArray uv = faceObj.getAsJsonArray("uv");
                            JsonArray uvSize = faceObj.getAsJsonArray("uv_size");
                            int u0 = uv.get(0).getAsInt();
                            int v0 = uv.get(1).getAsInt();
                            int u1 = u0 + uvSize.get(0).getAsInt();
                            int v1 = v0 + uvSize.get(1).getAsInt();
                            assertTrue(u0 >= 0 && u0 <= 64 && u1 >= 0 && u1 <= 64, "U out of 64px bounds in " + name);
                            assertTrue(v0 >= 0 && v0 <= 32 && v1 >= 0 && v1 <= 32, "V out of 32px bounds in " + name);
                        }
                    }
                }
            }
        }
        assertTrue(boneNames.containsAll(List.of(
                "root", "back_right_leg", "back_left_leg", "body", "head",
                "front_right_arm", "front_left_arm", "tail1", "tail2"
        )));

        JsonObject animRoot = JsonParser.parseString(Files.readString(ANIM_PATH)).getAsJsonObject();
        JsonObject anims = animRoot.getAsJsonObject("animations");
        assertEquals(5, anims.size());
        verifyAnimation(anims, FreakCatRendererSupport.ANIM_RISE, 1.2, boneNames);
        verifyAnimation(anims, FreakCatRendererSupport.ANIM_APPROACH, 1.1, boneNames);
        verifyAnimation(anims, FreakCatRendererSupport.ANIM_FLIP, 0.9, boneNames);
        verifyAnimation(anims, FreakCatRendererSupport.ANIM_RIP, 1.5, boneNames);
        verifyAnimation(anims, FreakCatRendererSupport.ANIM_RETURN_NORMAL, 1.1, boneNames);

        // Verify return_normal end frame matches rise start frame cleanly with zero leg upward offset
        JsonObject returnBones = anims.getAsJsonObject(FreakCatRendererSupport.ANIM_RETURN_NORMAL)
                .getAsJsonObject("bones");
        JsonArray legEndPos = returnBones.getAsJsonObject("back_right_leg")
                .getAsJsonObject("position").getAsJsonObject("1.1").getAsJsonArray("vector");
        assertEquals(0.0, legEndPos.get(1).getAsDouble(), 1e-4, "Hind legs must stay anchored at pivot (no +Y offset)");
        JsonArray rootEndPos = returnBones.getAsJsonObject("root")
                .getAsJsonObject("position").getAsJsonObject("1.1").getAsJsonArray("vector");
        assertEquals(-6.0, rootEndPos.get(1).getAsDouble(), 1e-4);
    }

    private static void verifyAnimation(
            JsonObject anims,
            String name,
            double expectedLengthSec,
            Set<String> validBones
    ) {
        JsonObject anim = anims.getAsJsonObject(name);
        assertNotNull(anim, "Missing animation: " + name);
        assertEquals(expectedLengthSec, anim.get("animation_length").getAsDouble(), 1e-4);
        JsonObject bones = anim.getAsJsonObject("bones");
        assertNotNull(bones);
        assertFalse(bones.keySet().isEmpty());
        for (String bone : bones.keySet()) {
            assertTrue(validBones.contains(bone), "Animation " + name + " references unknown bone: " + bone);
        }
    }
}
