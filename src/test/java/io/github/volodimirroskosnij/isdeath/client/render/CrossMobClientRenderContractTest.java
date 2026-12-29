package io.github.volodimirroskosnij.isdeath.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.client.render.bee.PufikCargoChestLayer;
import io.github.volodimirroskosnij.isdeath.client.render.bee.PufikSaddleLayer;
import io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze.KamikazeCamelGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze.KamikazeCamelGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze.KamikazeRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.cat.freak.FreakCatGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.cat.freak.FreakCatGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.cat.freak.FreakCatRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet.MagnetChickenGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet.MagnetChickenGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet.MagnetChickenRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet.MagnetHeadGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet.MagnetHeadGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.cow.CowGuardianGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.cow.CowGuardianGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.cow.SacredCowGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.cow.SacredCowGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.cow.SektantCowRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.llama.minigun.MinigunLlamaGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.llama.minigun.MinigunLlamaGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.llama.minigun.MinigunLlamaRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.llama.surprise.SurpriseLlamaGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.llama.surprise.SurpriseLlamaGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.llama.surprise.SurpriseLlamaRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.sheep.fat.FatSheepGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.sheep.fat.FatSheepGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.sheep.fat.FatSheepRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.spider.minmin.MinminSpiderGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.spider.minmin.MinminSpiderGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.spider.minmin.MinminSpiderRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleZombieGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleZombieGeoModel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Unified cross-mob client rendering contract tests covering all GeckoLib models,
 * +/-180 degree yaw/pitch wrap-around safety across every custom mob, Pufik 3D saddle baking,
 * {@link CustomMobRendererHook} default behavior, and zero-orphan client asset verification.
 */
class CrossMobClientRenderContractTest {

    private static final Path CLIENT_ASSETS = Path.of("src/client/resources/assets/isdeath");

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @TestFactory
    Stream<DynamicTest> allFourGeckoLibMobsWrapAnglesSafelyAcrossPlusMinus180Seam() {
        float[] seamAngles = {
                -1080.0f, -720.0f, -360.0f, -358.0f, -355.0f, -181.0f, -180.0f,
                0.0f, 180.0f, 181.0f, 355.0f, 358.0f, 360.0f, 720.0f, 1080.0f
        };
        List<DynamicTest> tests = new java.util.ArrayList<>();
        for (float angle : seamAngles) {
            tests.add(DynamicTest.dynamicTest("seam_angle=" + angle, () -> {
                assertTrue(Math.abs(MoleRendererSupport.clampHeadYaw(angle))
                        <= MoleRendererSupport.MAX_HEAD_YAW_DEGREES);
                assertTrue(Math.abs(MoleRendererSupport.clampHeadPitch(angle))
                        <= MoleRendererSupport.MAX_HEAD_PITCH_DEGREES);
                assertTrue(Math.abs(KamikazeRendererSupport.clampHeadYaw(angle))
                        <= KamikazeRendererSupport.MAX_HEAD_YAW_DEGREES);
                assertTrue(Math.abs(MinigunLlamaRendererSupport.clampHeadYaw(angle))
                        <= MinigunLlamaRendererSupport.MAX_HEAD_YAW_DEG);
                assertTrue(Math.abs(MinigunLlamaRendererSupport.clampHeadPitch(angle))
                        <= MinigunLlamaRendererSupport.MAX_HEAD_PITCH_DEG);
                assertTrue(Math.abs(SurpriseLlamaRendererSupport.clampHeadYaw(angle))
                        <= SurpriseLlamaRendererSupport.MAX_HEAD_YAW_DEG);
                assertTrue(Math.abs(SurpriseLlamaRendererSupport.clampHeadPitch(angle))
                        <= SurpriseLlamaRendererSupport.MAX_HEAD_PITCH_DEG);
                assertTrue(Math.abs(FatSheepRendererSupport.clampHeadYaw(angle))
                        <= FatSheepRendererSupport.MAX_HEAD_YAW_DEG);
                assertTrue(Math.abs(FatSheepRendererSupport.clampHeadPitch(angle))
                        <= FatSheepRendererSupport.MAX_HEAD_PITCH_DEG);
                assertTrue(Math.abs(SektantCowRendererSupport.clampHeadYaw(angle))
                        <= SektantCowRendererSupport.MAX_HEAD_YAW_DEG);
                assertTrue(Math.abs(SektantCowRendererSupport.clampHeadPitch(angle))
                        <= SektantCowRendererSupport.MAX_HEAD_PITCH_DEG);
                assertTrue(Math.abs(FreakCatRendererSupport.clampHeadYaw(angle))
                        <= FreakCatRendererSupport.MAX_HEAD_YAW_DEG);
                assertTrue(Math.abs(FreakCatRendererSupport.clampHeadPitch(angle))
                        <= FreakCatRendererSupport.MAX_HEAD_PITCH_DEG);
                assertTrue(Math.abs(MinminSpiderRendererSupport.clampHeadYaw(angle))
                        <= MinminSpiderRendererSupport.MAX_HEAD_YAW_DEG);
                assertTrue(Math.abs(MinminSpiderRendererSupport.clampHeadPitch(angle))
                        <= MinminSpiderRendererSupport.MAX_HEAD_PITCH_DEG);
                assertTrue(Math.abs(MagnetChickenRendererSupport.clampHeadYaw(angle))
                        <= MagnetChickenRendererSupport.MAX_HEAD_YAW_DEG);
                assertTrue(Math.abs(MagnetChickenRendererSupport.clampHeadPitch(angle))
                        <= MagnetChickenRendererSupport.MAX_HEAD_PITCH_DEG);
            }));
        }
        return tests.stream();
    }

    @Test
    void wrapAroundMatchesExpectedSmallSignedAngleForAllFourCustomMobs() {
        // -358 deg == +2 deg (must NOT clamp to -45 / -35 / -50!)
        assertEquals(2.0f, MoleRendererSupport.clampHeadYaw(-358.0f), 1e-4f);
        assertEquals(2.0f, KamikazeRendererSupport.clampHeadYaw(-358.0f), 1e-4f);
        assertEquals(2.0f, MinigunLlamaRendererSupport.clampHeadYaw(-358.0f), 1e-4f);
        assertEquals(2.0f, SurpriseLlamaRendererSupport.clampHeadYaw(-358.0f), 1e-4f);
        assertEquals(2.0f, FatSheepRendererSupport.clampHeadYaw(-358.0f), 1e-4f);
        assertEquals(2.0f, SektantCowRendererSupport.clampHeadYaw(-358.0f), 1e-4f);
        assertEquals(2.0f, FreakCatRendererSupport.clampHeadYaw(-358.0f), 1e-4f);
        assertEquals(2.0f, MinminSpiderRendererSupport.clampHeadYaw(-358.0f), 1e-4f);
        assertEquals(2.0f, MagnetChickenRendererSupport.clampHeadYaw(-358.0f), 1e-4f);

        // +355 deg == -5 deg
        assertEquals(-5.0f, MoleRendererSupport.clampHeadYaw(355.0f), 1e-4f);
        assertEquals(-5.0f, KamikazeRendererSupport.clampHeadYaw(355.0f), 1e-4f);
        assertEquals(-5.0f, MinigunLlamaRendererSupport.clampHeadYaw(355.0f), 1e-4f);
        assertEquals(-5.0f, SurpriseLlamaRendererSupport.clampHeadYaw(355.0f), 1e-4f);
        assertEquals(-5.0f, FatSheepRendererSupport.clampHeadYaw(355.0f), 1e-4f);
        assertEquals(-5.0f, SektantCowRendererSupport.clampHeadYaw(355.0f), 1e-4f);
        assertEquals(-5.0f, FreakCatRendererSupport.clampHeadYaw(355.0f), 1e-4f);
        assertEquals(-5.0f, MinminSpiderRendererSupport.clampHeadYaw(355.0f), 1e-4f);
        assertEquals(-5.0f, MagnetChickenRendererSupport.clampHeadYaw(355.0f), 1e-4f);

        // +/-360 deg == 0 deg
        assertEquals(0.0f, MoleRendererSupport.clampHeadYaw(360.0f), 1e-4f);
        assertEquals(0.0f, KamikazeRendererSupport.clampHeadYaw(-360.0f), 1e-4f);
        assertEquals(0.0f, MinigunLlamaRendererSupport.clampHeadPitch(360.0f), 1e-4f);
        assertEquals(0.0f, SurpriseLlamaRendererSupport.clampHeadPitch(-360.0f), 1e-4f);
        assertEquals(0.0f, FatSheepRendererSupport.clampHeadPitch(360.0f), 1e-4f);
        assertEquals(0.0f, SektantCowRendererSupport.clampHeadPitch(360.0f), 1e-4f);
        assertEquals(0.0f, FreakCatRendererSupport.clampHeadPitch(-360.0f), 1e-4f);
        assertEquals(0.0f, MinminSpiderRendererSupport.clampHeadPitch(-360.0f), 1e-4f);
        assertEquals(0.0f, MagnetChickenRendererSupport.clampHeadPitch(-360.0f), 1e-4f);
    }

    @Test
    void allFourGeoModelsResolveValidExistingResourcesAndZeroOrphanAssetsExist() throws IOException {
        MoleZombieGeoAnimatable moleAnim = new MoleZombieGeoAnimatable();
        MoleZombieGeoModel moleModel = new MoleZombieGeoModel();
        KamikazeCamelGeoAnimatable kamiAnim = new KamikazeCamelGeoAnimatable();
        KamikazeCamelGeoModel kamiModel = new KamikazeCamelGeoModel();
        MinigunLlamaGeoAnimatable minAnim = new MinigunLlamaGeoAnimatable();
        MinigunLlamaGeoModel minModel = new MinigunLlamaGeoModel();
        SurpriseLlamaGeoAnimatable surAnim = new SurpriseLlamaGeoAnimatable();
        SurpriseLlamaGeoModel surModel = new SurpriseLlamaGeoModel();
        FatSheepGeoAnimatable sheepAnim = new FatSheepGeoAnimatable();
        FatSheepGeoModel sheepModel1 = new FatSheepGeoModel(1);
        FatSheepGeoModel sheepModel2 = new FatSheepGeoModel(2);
        FatSheepGeoModel sheepModel3 = new FatSheepGeoModel(3);
        SacredCowGeoAnimatable sacredCowAnim = new SacredCowGeoAnimatable();
        SacredCowGeoModel sacredCowModel = new SacredCowGeoModel();
        CowGuardianGeoAnimatable guardianCowAnim = new CowGuardianGeoAnimatable();
        CowGuardianGeoModel guardianCowModel = new CowGuardianGeoModel();
        FreakCatGeoAnimatable freakCatAnim = new FreakCatGeoAnimatable();
        FreakCatGeoModel freakCatModel = new FreakCatGeoModel();
        MinminSpiderGeoAnimatable minminAnim = new MinminSpiderGeoAnimatable();
        MinminSpiderGeoModel minminModel = new MinminSpiderGeoModel();
        MagnetChickenGeoAnimatable magnetAnim = new MagnetChickenGeoAnimatable();
        MagnetChickenGeoModel magnetModel = new MagnetChickenGeoModel();
        MagnetHeadGeoAnimatable magnetHeadAnim = new MagnetHeadGeoAnimatable();
        MagnetHeadGeoModel magnetHeadModel = new MagnetHeadGeoModel();

        List<ResourceLocation> expected = new java.util.ArrayList<>(List.of(
                moleModel.getModelResource(moleAnim),
                moleModel.getAnimationResource(moleAnim),
                moleModel.getTextureResource(moleAnim),
                MoleRendererSupport.HEADLAMP_GLOW_TEXTURE,
                new ResourceLocation("isdeath", "textures/entity/mole/undeadminer_b.png"),
                new ResourceLocation("isdeath", "textures/entity/mole/undeadminer_c.png"),
                kamiModel.getModelResource(kamiAnim),
                kamiModel.getAnimationResource(kamiAnim),
                kamiModel.getTextureResource(kamiAnim),
                new ResourceLocation("isdeath", "textures/entity/camel/kamikaze_camel_glowmask.png"),
                minModel.getModelResource(minAnim),
                minModel.getAnimationResource(minAnim),
                minModel.getTextureResource(minAnim),
                MinigunLlamaRendererSupport.GLOW_TEXTURE,
                surModel.getModelResource(surAnim),
                surModel.getAnimationResource(surAnim),
                surModel.getTextureResource(surAnim),
                SurpriseLlamaRendererSupport.GLOW_TEXTURE,
                sheepModel1.getModelResource(sheepAnim),
                sheepModel1.getTextureResource(sheepAnim),
                sheepModel1.getAnimationResource(sheepAnim),
                sheepModel2.getModelResource(sheepAnim),
                sheepModel2.getTextureResource(sheepAnim),
                sheepModel3.getModelResource(sheepAnim),
                sheepModel3.getTextureResource(sheepAnim),
                sacredCowModel.getModelResource(sacredCowAnim),
                sacredCowModel.getTextureResource(sacredCowAnim),
                sacredCowModel.getAnimationResource(sacredCowAnim),
                SektantCowRendererSupport.SACRED_GLOW_TEXTURE,
                guardianCowModel.getModelResource(guardianCowAnim),
                guardianCowModel.getAnimationResource(guardianCowAnim),
                new ResourceLocation("isdeath", "textures/mob_effect/totem_blessing.png"),
                freakCatModel.getModelResource(freakCatAnim),
                freakCatModel.getAnimationResource(freakCatAnim),
                minminModel.getModelResource(minminAnim),
                minminModel.getTextureResource(minminAnim),
                minminModel.getAnimationResource(minminAnim),
                MinminSpiderRendererSupport.GLOW_TEXTURE,
                magnetModel.getModelResource(magnetAnim),
                magnetModel.getTextureResource(magnetAnim),
                magnetModel.getAnimationResource(magnetAnim),
                MagnetChickenRendererSupport.MODEL_BLUE,
                MagnetChickenRendererSupport.TEXTURE_BLUE,
                magnetHeadModel.getModelResource(magnetHeadAnim),
                MagnetChickenRendererSupport.MODEL_HEAD_BLUE,
                MagnetChickenRendererSupport.GOLDEN_GLINT_TEXTURE,
                MagnetChickenRendererSupport.WORLDS_TEXTURE,
                PufikSaddleLayer.SADDLE_TEXTURE,
                PufikCargoChestLayer.CHEST_TEXTURE
        ));
        assertEquals("minecraft", freakCatModel.getTextureResource(freakCatAnim).getNamespace());
        for (int v = 0; v < 10; v++) {
            expected.add(SektantCowRendererSupport.getGuardianTexture(v));
        }

        Set<Path> referencedFiles = new java.util.HashSet<>();
        for (ResourceLocation rl : expected) {
            assertEquals("isdeath", rl.getNamespace());
            Path resolved = CLIENT_ASSETS.resolve(rl.getPath());
            assertTrue(Files.isRegularFile(resolved), "Missing client asset: " + resolved);
            referencedFiles.add(resolved.normalize());
        }

        // Verify ZERO orphan/unused files exist anywhere under src/client/resources/assets/isdeath
        try (Stream<Path> walk = Files.walk(CLIENT_ASSETS)) {
            List<Path> orphans = walk.filter(Files::isRegularFile)
                    .map(Path::normalize)
                    .filter(p -> !referencedFiles.contains(p))
                    .toList();
            assertTrue(orphans.isEmpty(), "Orphan unused client assets detected: " + orphans);
        }
    }

    @Test
    void pufikSaddleLayerBakesAllSixNamedPartsAndCustomMobRendererHookDefaultsFalse() {
        ModelPart root = PufikSaddleLayer.createSaddleLayer().bakeRoot();
        for (String partName : List.of(
                "girth_strap", "seat_cushion", "pommel", "cantle", "left_flap", "right_flap"
        )) {
            assertNotNull(root.getChild(partName), "Missing baked saddle part: " + partName);
        }

        CustomMobRendererHook defaultHook = new CustomMobRendererHook() {
        };
        assertFalse(defaultHook.isdeath$tryCustomRender(null, 0.0f, 0.0f, null, null, 0));
    }
}
