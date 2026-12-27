package io.github.volodimirroskosnij.isdeath.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import javax.imageio.ImageIO;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.util.JsonUtil;

/**
 * Deep asset, UV-atlas, glowmask, HUD icon, animation, and 10-variant visibility test suite
 * for Sacred Cow and Guardian Cow GeckoLib 4 models.
 */
class SektantCowGeometryAndAssetTest {

    private static final Path ASSETS = Path.of("src/client/resources/assets/isdeath");

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void sacredCowGeometryAndGlowmaskAndAnimationsBakeCleanlyWithZeroUvOverlap() throws IOException {
        Path geoPath = ASSETS.resolve(SektantCowRendererSupport.SACRED_MODEL.getPath());
        String geoJson = Files.readString(geoPath);
        Model parsed = JsonUtil.GEO_GSON.fromJson(geoJson, Model.class);
        assertNotNull(parsed);
        assertEquals(1, parsed.minecraftGeometry().length);

        Set<String> bones = verifyNonOverlappingUvAndCollectBones(geoJson, 128, 128);
        assertTrue(bones.containsAll(Set.of(
                "root", "body", "head", "halo", "wing_left", "wing_right", "aura_orbit", "tail",
                "right_front_leg", "left_front_leg", "right_hind_leg", "left_hind_leg"
        )), "Sacred Cow missing expected bones: " + bones);

        BufferedImage diff = ImageIO.read(ASSETS.resolve(SektantCowRendererSupport.SACRED_TEXTURE.getPath()).toFile());
        BufferedImage glow = ImageIO.read(
                ASSETS.resolve(SektantCowRendererSupport.SACRED_GLOW_TEXTURE.getPath()).toFile());
        assertEquals(128, diff.getWidth());
        assertEquals(128, diff.getHeight());
        assertEquals(128, glow.getWidth());
        assertEquals(128, glow.getHeight());
        assertTrue(countOpaquePixels(glow) > 100, "Sacred Cow glowmask must illuminate eyes, halo, and crystals");

        BakedAnimations anims = parseAnimations(
                ASSETS.resolve(SektantCowRendererSupport.SACRED_ANIMATIONS.getPath()));
        assertNotNull(anims.getAnimation(SektantCowRendererSupport.SACRED_ANIM_IDLE));
        assertNotNull(anims.getAnimation(SektantCowRendererSupport.SACRED_ANIM_WALK));
        assertNotNull(anims.getAnimation(SektantCowRendererSupport.SACRED_ANIM_FLEE));
    }

    @Test
    void guardianCowGeometryBakesCleanlyAndAllTenVariantsHaveUniqueTexturesAndBoneSets() throws IOException {
        Path geoPath = ASSETS.resolve(SektantCowRendererSupport.GUARDIAN_MODEL.getPath());
        String geoJson = Files.readString(geoPath);
        Model parsed = JsonUtil.GEO_GSON.fromJson(geoJson, Model.class);
        assertNotNull(parsed);
        assertEquals(1, parsed.minecraftGeometry().length);

        Set<String> bones = verifyNonOverlappingUvAndCollectBones(geoJson, 128, 256);
        for (String optBone : SektantCowRendererSupport.ALL_GUARDIAN_OPTIONAL_BONES) {
            assertTrue(bones.contains(optBone), "Guardian geo missing optional bone: " + optBone);
        }

        // Verify all 10 Guardian variants have distinct 128x256 textures and distinct accessory sets
        Set<Integer> textureHashes = new HashSet<>();
        Set<Set<String>> accessorySets = new HashSet<>();
        for (int v = 0; v < SektantCowMath.GUARDIAN_VARIANT_COUNT; v++) {
            Path texPath = ASSETS.resolve(SektantCowRendererSupport.getGuardianTexture(v).getPath());
            assertTrue(Files.isRegularFile(texPath), "Missing Guardian texture: " + texPath);
            BufferedImage img = ImageIO.read(texPath.toFile());
            assertEquals(128, img.getWidth());
            assertEquals(256, img.getHeight());
            assertTrue(countOpaquePixels(img) > 1000, "Guardian texture " + v + " looks empty");
            textureHashes.add(hashImage(img));

            Set<String> visible = SektantCowRendererSupport.getVisibleOptionalBones(v);
            assertFalse(visible.isEmpty(), "Guardian variant " + v + " must enable rustic accessories");
            for (String boneName : visible) {
                assertTrue(SektantCowRendererSupport.ALL_GUARDIAN_OPTIONAL_BONES.contains(boneName),
                        "Variant " + v + " references unknown optional bone: " + boneName);
            }
            accessorySets.add(visible);
        }
        assertEquals(10, textureHashes.size(), "All 10 Guardian textures must be visually distinct");
        assertEquals(10, accessorySets.size(), "All 10 Guardian variants must have distinct 3D accessory sets");

        BakedAnimations anims = parseAnimations(
                ASSETS.resolve(SektantCowRendererSupport.GUARDIAN_ANIMATIONS.getPath()));
        assertNotNull(anims.getAnimation(SektantCowRendererSupport.GUARDIAN_ANIM_IDLE));
        assertNotNull(anims.getAnimation(SektantCowRendererSupport.GUARDIAN_ANIM_WALK));
        assertNotNull(anims.getAnimation(SektantCowRendererSupport.GUARDIAN_ANIM_CHARGE));
        assertNotNull(anims.getAnimation(SektantCowRendererSupport.GUARDIAN_ANIM_HEADBUTT));
    }

    @Test
    void totemBlessingHudIconIs18x18WithGoldAndEmeraldPixels() throws IOException {
        Path iconPath = ASSETS.resolve("textures/mob_effect/totem_blessing.png");
        assertTrue(Files.isRegularFile(iconPath), "Missing Totem Blessing HUD icon");
        BufferedImage img = ImageIO.read(iconPath.toFile());
        assertEquals(18, img.getWidth());
        assertEquals(18, img.getHeight());
        int emeraldPixels = 0;
        int goldPixels = 0;
        for (int y = 0; y < 18; y++) {
            for (int x = 0; x < 18; x++) {
                int argb = img.getRGB(x, y);
                if (((argb >>> 24) & 0xFF) < 200) {
                    continue;
                }
                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;
                if (g > 200 && g > r + 80) {
                    emeraldPixels++;
                } else if (r > 180 && g > 140 && b < 160) {
                    goldPixels++;
                }
            }
        }
        assertTrue(emeraldPixels >= 4, "Totem HUD icon must have emerald eyes/heart");
        assertTrue(goldPixels >= 40, "Totem HUD icon must have golden silhouette");
    }

    @Test
    void animationStateResolversCoverAllSacredAndGuardianFlags() {
        assertEquals(SektantCowRendererSupport.SACRED_ANIM_IDLE,
                SektantCowRendererSupport.resolveSacredLocomotionAnimation(false, (byte) 0));
        assertEquals(SektantCowRendererSupport.SACRED_ANIM_WALK,
                SektantCowRendererSupport.resolveSacredLocomotionAnimation(true, (byte) 0));
        assertEquals(SektantCowRendererSupport.SACRED_ANIM_FLEE,
                SektantCowRendererSupport.resolveSacredLocomotionAnimation(true, SektantCowMath.ACTION_FLAG_ACTIVE_MOVE));

        assertEquals(SektantCowRendererSupport.GUARDIAN_ANIM_IDLE,
                SektantCowRendererSupport.resolveGuardianLocomotionAnimation(false, (byte) 0));
        assertEquals(SektantCowRendererSupport.GUARDIAN_ANIM_WALK,
                SektantCowRendererSupport.resolveGuardianLocomotionAnimation(true, (byte) 0));
        assertEquals(SektantCowRendererSupport.GUARDIAN_ANIM_CHARGE,
                SektantCowRendererSupport.resolveGuardianLocomotionAnimation(
                        true, SektantCowMath.ACTION_FLAG_ACTIVE_MOVE));
        assertEquals(SektantCowRendererSupport.GUARDIAN_ANIM_IDLE,
                SektantCowRendererSupport.resolveGuardianLocomotionAnimation(
                        false, SektantCowMath.ACTION_FLAG_ACTIVE_MOVE));

        assertFalse(SektantCowRendererSupport.isGuardianHeadbutting((byte) 0));
        assertTrue(SektantCowRendererSupport.isGuardianHeadbutting(SektantCowMath.ACTION_FLAG_HEADBUTT));
        assertNotEquals(
                SektantCowRendererSupport.getGuardianTexture(0),
                SektantCowRendererSupport.getGuardianTexture(9)
        );
    }

    private static BakedAnimations parseAnimations(Path path) throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        BakedAnimations baked = JsonUtil.GEO_GSON.fromJson(
                root.getAsJsonObject("animations"), BakedAnimations.class);
        assertNotNull(baked);
        return baked;
    }

    private static Set<String> verifyNonOverlappingUvAndCollectBones(String geoJson, int texW, int texH) {
        JsonObject root = JsonParser.parseString(geoJson).getAsJsonObject();
        JsonObject geom = root.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        JsonObject desc = geom.getAsJsonObject("description");
        assertEquals(texW, desc.get("texture_width").getAsInt());
        assertEquals(texH, desc.get("texture_height").getAsInt());

        boolean[] used = new boolean[texW * texH];
        Set<String> boneNames = new HashSet<>();
        JsonArray bones = geom.getAsJsonArray("bones");
        for (JsonElement elem : bones) {
            JsonObject bone = elem.getAsJsonObject();
            boneNames.add(bone.get("name").getAsString());
            if (!bone.has("cubes")) {
                continue;
            }
            for (JsonElement ce : bone.getAsJsonArray("cubes")) {
                JsonObject cube = ce.getAsJsonObject();
                JsonArray size = cube.getAsJsonArray("size");
                JsonArray uv = cube.getAsJsonArray("uv");
                int w = Math.max(1, (int) Math.floor(size.get(0).getAsDouble() + 1e-6));
                int h = Math.max(1, (int) Math.floor(size.get(1).getAsDouble() + 1e-6));
                int d = Math.max(1, (int) Math.floor(size.get(2).getAsDouble() + 1e-6));
                int u = uv.get(0).getAsInt();
                int v = uv.get(1).getAsInt();
                int bw = 2 * d + 2 * w;
                int bh = d + h;
                assertTrue(u >= 0 && v >= 0 && u + bw <= texW && v + bh <= texH,
                        "UV out of bounds in bone " + bone.get("name").getAsString());
                for (int py = v; py < v + bh; py++) {
                    for (int px = u; px < u + bw; px++) {
                        int idx = py * texW + px;
                        assertFalse(used[idx], "Overlapping UV pixel at (" + px + "," + py + ")");
                        used[idx] = true;
                    }
                }
            }
        }
        return boneNames;
    }

    private static int countOpaquePixels(BufferedImage img) {
        int count = 0;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if (((img.getRGB(x, y) >>> 24) & 0xFF) >= 128) {
                    count++;
                }
            }
        }
        return count;
    }

    private static int hashImage(BufferedImage img) {
        int[] pixels = img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth());
        return Arrays.hashCode(pixels);
    }
}
