package io.github.volodimirroskosnij.isdeath.module.spider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.volodimirroskosnij.isdeath.client.render.spider.minmin.MinminSpiderGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.spider.minmin.MinminSpiderGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.spider.minmin.MinminSpiderRendererSupport;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderMath;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderModule;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.util.JsonUtil;

/**
 * Comprehensive unit and GeckoLib 4 asset verification suite for {@link MinminSpiderModule}
 * and its 2 Cave Spider vanilla stubs.
 */
class MinminSpiderModuleAndAssetTest {

    private static final Path CLIENT_ASSETS = Path.of("src/client/resources/assets/isdeath");

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void mathConstantsHordeCapsReachAndActionFlagsAreDeterministic() {
        assertEquals(0.10f, MinminSpiderMath.SCALE, 1e-6f);
        assertEquals(0.07f, MinminSpiderMath.GEO_RENDER_SCALE, 1e-6f);
        assertEquals(0.5, MinminSpiderMath.MAX_HEALTH, 1e-6);
        assertEquals(0.1f, MinminSpiderMath.BITE_DAMAGE, 1e-6f);
        assertEquals(0.34, MinminSpiderMath.MOVEMENT_SPEED, 1e-6);
        assertEquals(48.0, MinminSpiderMath.MIN_RENDER_DISTANCE, 1e-6);
        assertEquals(0.20, MinminSpiderMath.POINT_BLANK_REACH_PADDING, 1e-6);
        assertEquals(0.38, MinminSpiderMath.MAX_VERTICAL_BITE_GAP, 1e-6);
        assertEquals(10.0, MinminSpiderMath.AGGRO_RADIUS, 1e-6);
        assertEquals(80, MinminSpiderMath.POISON_DURATION_TICKS);
        assertEquals(0, MinminSpiderMath.POISON_AMPLIFIER);
        assertEquals(5, MinminSpiderMath.MIN_HORDE_SIZE);
        assertEquals(30, MinminSpiderMath.MAX_HORDE_SIZE);
        assertEquals(24, MinminSpiderMath.COBWEB_SEARCH_RADIUS);
        assertEquals(80L, MinminSpiderMath.COBWEB_REPLENISH_INTERVAL_TICKS);

        // Horde clamping & full [5..30] uniform coverage
        assertEquals(5, MinminSpiderMath.clampHordeSize(-5));
        assertEquals(5, MinminSpiderMath.clampHordeSize(0));
        assertEquals(5, MinminSpiderMath.clampHordeSize(4));
        assertEquals(17, MinminSpiderMath.clampHordeSize(17));
        assertEquals(30, MinminSpiderMath.clampHordeSize(30));
        assertEquals(30, MinminSpiderMath.clampHordeSize(999));

        RandomSource random = RandomSource.create(42_1337L);
        Set<Integer> rolledSizes = new HashSet<>();
        for (int i = 0; i < 4000; i++) {
            int size = MinminSpiderMath.rollHordeSize(random);
            assertTrue(size >= 5 && size <= 30, "Rolled horde size out of [5..30]: " + size);
            rolledSizes.add(size);
        }
        assertEquals(26, rolledSizes.size(), "Every horde size in [5..30] must be reachable");

        // Strict replenishment cap invariants
        assertFalse(MinminSpiderMath.canReplenishHorde(0, 5));
        assertTrue(MinminSpiderMath.canReplenishHorde(1, 5));
        assertTrue(MinminSpiderMath.canReplenishHorde(4, 5));
        assertFalse(MinminSpiderMath.canReplenishHorde(5, 5));
        assertFalse(MinminSpiderMath.canReplenishHorde(6, 5));
        assertTrue(MinminSpiderMath.canReplenishHorde(29, 30));
        assertFalse(MinminSpiderMath.canReplenishHorde(30, 30));

        // Aggro radius (10 blocks) & strict cobweb nest tether (10 blocks)
        assertTrue(MinminSpiderMath.isWithinAggroRange(0.0));
        assertTrue(MinminSpiderMath.isWithinAggroRange(100.0));
        assertFalse(MinminSpiderMath.isWithinAggroRange(100.01));
        assertFalse(MinminSpiderMath.isWithinAggroRange(-1.0));

        assertEquals(10.0, MinminSpiderMath.NEST_TETHER_RADIUS, 1e-6);
        assertEquals(8.0, MinminSpiderMath.NEST_PATROL_MAX_RADIUS, 1e-6);
        assertTrue(MinminSpiderMath.isWithinNestTether(0.5, 0.5, 0.5, 0, 0, 0));
        assertTrue(MinminSpiderMath.isWithinNestTether(10.5, 0.5, 0.5, 0, 0, 0));
        assertFalse(MinminSpiderMath.isWithinNestTether(10.6, 0.5, 0.5, 0, 0, 0));
        assertTrue(MinminSpiderMath.isWithinNestTether(8.5, 0.5, 0.5, 0, 4, 0));
        assertFalse(MinminSpiderMath.isWithinNestTether(10.5, 0.5, 0.5, 0, 4, 0));

        // Strictly point-blank bite reach: tiny (0.07) spider must press right against target hitbox
        double reachPlayer = Math.sqrt(MinminSpiderMath.computeBiteReachSqr(0.07f, 0.6f));
        double reachSpider = Math.sqrt(MinminSpiderMath.computeBiteReachSqr(0.07f, 1.4f));
        assertEquals(0.535, reachPlayer, 1e-3);
        assertEquals(0.935, reachSpider, 1e-3);

        // True vertical bounding-box gap enforces point-blank vertical contact (<= 0.38)
        assertEquals(0.0, MinminSpiderMath.computeVerticalGap(0.0, 0.05, 0.0, 1.8), 1e-6);
        assertEquals(0.0, MinminSpiderMath.computeVerticalGap(1.8, 1.85, 0.0, 1.8), 1e-6);
        assertEquals(0.15, MinminSpiderMath.computeVerticalGap(0.0, 0.05, 0.20, 2.0), 1e-6);
        assertTrue(MinminSpiderMath.computeVerticalGap(0.0, 0.05, 0.20, 2.0)
                <= MinminSpiderMath.MAX_VERTICAL_BITE_GAP);
        assertEquals(0.30, MinminSpiderMath.computeVerticalGap(0.0, 0.05, 0.35, 2.15), 1e-6);
        assertTrue(MinminSpiderMath.computeVerticalGap(0.0, 0.05, 0.35, 2.15)
                <= MinminSpiderMath.MAX_VERTICAL_BITE_GAP);
        assertEquals(0.50, MinminSpiderMath.computeVerticalGap(0.0, 0.05, 0.55, 2.35), 1e-6);
        assertTrue(MinminSpiderMath.computeVerticalGap(0.0, 0.05, 0.55, 2.35)
                > MinminSpiderMath.MAX_VERTICAL_BITE_GAP);
        assertEquals(1.45, MinminSpiderMath.computeVerticalGap(0.0, 0.05, 1.5, 3.3), 1e-6);
        assertTrue(MinminSpiderMath.computeVerticalGap(0.0, 0.05, 1.5, 3.3)
                > MinminSpiderMath.MAX_VERTICAL_BITE_GAP);

        // Crowd-balanced spread score makes incoming spiders pick open nearby foes instead of piling 30 on 1
        double scoreEmptyClose = MinminSpiderMath.computeSpreadTargetScore(4.0, 0, 3);
        double scoreSaturatedClose = MinminSpiderMath.computeSpreadTargetScore(4.0, 3, 3);
        double scoreEmptySecond = MinminSpiderMath.computeSpreadTargetScore(6.5, 0, 3);
        assertTrue(scoreEmptyClose < scoreEmptySecond);
        assertTrue(scoreEmptySecond < scoreSaturatedClose,
                "Once target #1 hits idealPerTarget, spiders must spread to empty target #2");

        // Full 30-spider greedy crowd-spread simulation across 1, 2, 3, 4, and 5 foes within 10 blocks
        for (int enemyCount : new int[]{1, 2, 3, 4, 5}) {
            int[] assigned = new int[enemyCount];
            double[] distances = new double[enemyCount];
            for (int e = 0; e < enemyCount; e++) {
                distances[e] = 3.0 + e * 1.4; // strictly ordered distances inside 10-block aggro
            }
            int ideal = Math.max(1, 30 / enemyCount);
            for (int s = 0; s < 30; s++) {
                int bestIdx = 0;
                double bestScore = Double.POSITIVE_INFINITY;
                for (int e = 0; e < enemyCount; e++) {
                    double sc = MinminSpiderMath.computeSpreadTargetScore(distances[e], assigned[e], ideal);
                    if (sc < bestScore) {
                        bestScore = sc;
                        bestIdx = e;
                    }
                }
                assigned[bestIdx]++;
            }
            for (int e = 0; e < enemyCount; e++) {
                assertTrue(assigned[e] >= 1,
                        "Every enemy must receive attackers for enemyCount=" + enemyCount + " idx=" + e);
                if (enemyCount >= 3) {
                    assertTrue(assigned[e] <= 14,
                            "No single enemy should hoard >50% of 30 spiders for enemyCount=" + enemyCount
                                    + " got " + assigned[e]);
                }
            }
        }

        // Point-blank reach across diverse mob widths (tiny bee 0.25, player 0.6, spider 1.4, ravager 1.95)
        for (float width : new float[]{0.25f, 0.6f, 0.9f, 1.4f, 1.95f}) {
            double edgeContact = (0.07 * 0.5) + (width * 0.5);
            double reach = Math.sqrt(MinminSpiderMath.computeBiteReachSqr(0.07f, width));
            assertEquals(edgeContact + MinminSpiderMath.POINT_BLANK_REACH_PADDING, reach, 1e-4);
            assertTrue(reach < edgeContact + 0.25, "Reach must remain strictly point-blank for width=" + width);
        }

        // Action-flag bit packing & client decoder parity across all 8 combinations
        for (int mask = 0; mask < 8; mask++) {
            boolean biting = (mask & 1) != 0;
            boolean breeding = (mask & 2) != 0;
            boolean climbing = (mask & 4) != 0;
            byte packed = MinminSpiderMath.packActionFlags(biting, breeding, climbing);
            assertEquals(biting, MinminSpiderRendererSupport.isBitingFlags(packed));
            assertEquals(breeding, MinminSpiderRendererSupport.isBreedingFlags(packed));
            assertEquals(climbing, MinminSpiderRendererSupport.isClimbingFlags(packed));
        }
    }

    @Test
    void moduleAndStubsEnforceCaveSpiderOnlyContract() {
        MinminSpiderModule minmin = new MinminSpiderModule();
        assertEquals("minmin", minmin.getId());
        assertEquals("module.isdeath.minmin", minmin.getTranslationKey());
        assertTrue(minmin.shouldResetVanillaAi());
        assertTrue(minmin.preventsFallDamage(null));
        assertEquals(32, minmin.getMaxFallDistance(null, 3));
        assertFalse(minmin.isPushableByEntities(null));
        assertTrue(minmin.preventsStepSound(null));
        assertEquals(48.0, minmin.getMinRenderDistance(null), 1e-6);
        assertTrue(minmin.preventsAllDrops(null));
        assertEquals(0.10f, minmin.getWidthScale(null), 1e-6f);
        assertEquals(0.10f, minmin.getHeightScale(null), 1e-6f);
        assertEquals(0.10f, minmin.getShadowScale(null), 1e-6f);
        assertTrue(minmin.supportsEntityType(EntityType.CAVE_SPIDER));
        assertFalse(minmin.supportsEntityType(EntityType.SPIDER));
        assertFalse(minmin.supports(null));

        CaveSpiderStubModule stub1 = new CaveSpiderStubModule(CaveSpiderStubModule.STUB_1_ID);
        CaveSpiderStubModule stub2 = new CaveSpiderStubModule(CaveSpiderStubModule.STUB_2_ID);
        assertFalse(stub1.shouldResetVanillaAi());
        assertFalse(stub2.shouldResetVanillaAi());
        assertTrue(stub1.supportsEntityType(EntityType.CAVE_SPIDER));
        assertFalse(stub1.supportsEntityType(EntityType.SPIDER));
    }

    @Test
    void geckoLibModelTexturesGlowmaskAndAllFiveAnimationsBakeCleanly() throws IOException {
        Path geoPath = CLIENT_ASSETS.resolve("geo/entity/minmin_spider.geo.json");
        Path texPath = CLIENT_ASSETS.resolve("textures/entity/spider/minmin_spider.png");
        Path glowPath = CLIENT_ASSETS.resolve("textures/entity/spider/minmin_spider_glowmask.png");
        Path animPath = CLIENT_ASSETS.resolve("animations/entity/minmin_spider.animation.json");

        assertTrue(Files.isRegularFile(geoPath));
        assertTrue(Files.isRegularFile(texPath));
        assertTrue(Files.isRegularFile(glowPath));
        assertTrue(Files.isRegularFile(animPath));

        // 1. Real GeckoLib 4 model parse & bake
        String geoJson = Files.readString(geoPath);
        Model rawModel = JsonUtil.GEO_GSON.fromJson(geoJson, Model.class);
        BakedGeoModel baked = BakedModelFactory.getForNamespace("isdeath")
                .constructGeoModel(GeometryTree.fromModel(rawModel));
        assertNotNull(baked);

        List<String> expectedBones = List.of(
                "root", "body", "head", "fang_left", "fang_right", "abdomen",
                "leg_l1", "leg_l2", "leg_l3", "leg_l4",
                "leg_r1", "leg_r2", "leg_r3", "leg_r4"
        );
        for (String bone : expectedBones) {
            assertTrue(baked.getBone(bone).isPresent(), "Missing bone in minmin_spider.geo.json: " + bone);
        }

        // 2. Verify UV bounds strictly fit 128x64 texture atlas
        JsonObject geoRoot = JsonParser.parseString(geoJson).getAsJsonObject();
        JsonObject geom = geoRoot.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        JsonObject desc = geom.getAsJsonObject("description");
        int texW = desc.get("texture_width").getAsInt();
        int texH = desc.get("texture_height").getAsInt();
        assertEquals(128, texW);
        assertEquals(64, texH);

        BufferedImage diffuse = ImageIO.read(texPath.toFile());
        BufferedImage glow = ImageIO.read(glowPath.toFile());
        assertEquals(texW, diffuse.getWidth());
        assertEquals(texH, diffuse.getHeight());
        assertEquals(texW, glow.getWidth());
        assertEquals(texH, glow.getHeight());

        int redGlowPixels = 0;
        int greenGlowPixels = 0;
        for (int y = 0; y < glow.getHeight(); y++) {
            for (int x = 0; x < glow.getWidth(); x++) {
                int argb = glow.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                if (a > 128) {
                    int r = (argb >> 16) & 0xFF;
                    int g = (argb >> 8) & 0xFF;
                    int b = argb & 0xFF;
                    if (r > 180 && r > g * 2) {
                        redGlowPixels++;
                    }
                    if (g > 130 && g > r * 2 && g > b) {
                        greenGlowPixels++;
                    }
                }
            }
        }
        assertTrue(redGlowPixels >= 8, "Expected glowing crimson eye pixels in glowmask, got " + redGlowPixels);
        assertTrue(greenGlowPixels >= 30, "Expected glowing venom pixels in glowmask, got " + greenGlowPixels);

        for (JsonElement boneEl : geom.getAsJsonArray("bones")) {
            JsonObject boneObj = boneEl.getAsJsonObject();
            if (!boneObj.has("cubes")) {
                continue;
            }
            for (JsonElement cubeEl : boneObj.getAsJsonArray("cubes")) {
                JsonObject cube = cubeEl.getAsJsonObject();
                JsonArray size = cube.getAsJsonArray("size");
                JsonArray uv = cube.getAsJsonArray("uv");
                int w = Math.max(1, (int) Math.ceil(size.get(0).getAsDouble() - 1e-6));
                int h = Math.max(1, (int) Math.ceil(size.get(1).getAsDouble() - 1e-6));
                int d = Math.max(1, (int) Math.ceil(size.get(2).getAsDouble() - 1e-6));
                int u = uv.get(0).getAsInt();
                int v = uv.get(1).getAsInt();
                assertTrue(u >= 0 && u + 2 * d + 2 * w <= texW, "UV X out of bounds for bone " + boneObj.get("name"));
                assertTrue(v >= 0 && v + d + h <= texH, "UV Y out of bounds for bone " + boneObj.get("name"));
            }
        }

        // 3. Verify all 5 animations & renderer support mapping
        JsonObject anims = JsonParser.parseString(Files.readString(animPath))
                .getAsJsonObject()
                .getAsJsonObject("animations");
        for (String animName : List.of(
                MinminSpiderRendererSupport.ANIM_IDLE,
                MinminSpiderRendererSupport.ANIM_SKITTER,
                MinminSpiderRendererSupport.ANIM_CLIMB,
                MinminSpiderRendererSupport.ANIM_BITE,
                MinminSpiderRendererSupport.ANIM_BREED_PULSE
        )) {
            assertTrue(anims.has(animName), "Missing animation clip: " + animName);
            JsonObject clip = anims.getAsJsonObject(animName);
            assertTrue(clip.get("animation_length").getAsDouble() > 0.0);
        }

        assertEquals(MinminSpiderRendererSupport.ANIM_CLIMB,
                MinminSpiderRendererSupport.resolveLocomotionAnimation(true, false));
        assertEquals(MinminSpiderRendererSupport.ANIM_CLIMB,
                MinminSpiderRendererSupport.resolveLocomotionAnimation(true, true));
        assertEquals(MinminSpiderRendererSupport.ANIM_SKITTER,
                MinminSpiderRendererSupport.resolveLocomotionAnimation(false, true));
        assertEquals(MinminSpiderRendererSupport.ANIM_IDLE,
                MinminSpiderRendererSupport.resolveLocomotionAnimation(false, false));

        MinminSpiderGeoAnimatable animatable = new MinminSpiderGeoAnimatable();
        MinminSpiderGeoModel geoModel = new MinminSpiderGeoModel();
        assertEquals(EntityType.CAVE_SPIDER, animatable.getReplacingEntityType());
        assertNotNull(geoModel.getModelResource(animatable));
    }
}
