package io.github.volodimirroskosnij.isdeath.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.volodimirroskosnij.isdeath.client.render.bee.PufikCargoChestLayer;
import io.github.volodimirroskosnij.isdeath.client.render.bee.PufikSaddleLayer;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import net.minecraft.SharedConstants;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Verifies Pufik Bee's 3D saddle {@link PufikSaddleLayer} geometry, PNG texture dimensions &amp; UV
 * coverage, client mixin registration, and English/Ukrainian localization completeness for both bee modules.
 */
class PufikSaddleRenderAssetTest {

    private static final Path SADDLE_TEXTURE_PATH =
            Path.of("src/client/resources/assets/isdeath/textures/entity/bee/pufik_saddle.png");
    private static final Path CARGO_CHEST_TEXTURE_PATH =
            Path.of("src/client/resources/assets/isdeath/textures/entity/bee/pufik_cargo_chest.png");
    private static final Path CLIENT_MIXINS_PATH =
            Path.of("src/client/resources/isdeath.client.mixins.json");
    private static final Path EN_LANG_PATH =
            Path.of("src/main/resources/assets/isdeath/lang/en_us.json");
    private static final Path UK_LANG_PATH =
            Path.of("src/main/resources/assets/isdeath/lang/uk_ua.json");

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void saddleLayerBakesAllSixPartsCleanly() {
        ModelPart root = PufikSaddleLayer.createSaddleLayer().bakeRoot();
        assertNotNull(root);
        List<String> expectedParts = List.of(
                "girth_strap",
                "seat_cushion",
                "pommel",
                "cantle",
                "left_flap",
                "right_flap"
        );
        for (String name : expectedParts) {
            assertTrue(root.hasChild(name), "Missing saddle ModelPart child: " + name);
            ModelPart child = root.getChild(name);
            assertNotNull(child);
            assertFalse(child.isEmpty(), "Saddle child part must contain geometry cubes: " + name);
        }
    }

    @Test
    void saddleTextureExistsWithExpected64x32SizeAndPopulatedUvRegions() throws IOException {
        assertTrue(Files.exists(SADDLE_TEXTURE_PATH), "Missing saddle texture: " + SADDLE_TEXTURE_PATH);
        BufferedImage img = ImageIO.read(SADDLE_TEXTURE_PATH.toFile());
        assertNotNull(img, "Failed to decode saddle PNG");
        assertEquals(64, img.getWidth(), "Saddle texture width must match LayerDefinition (64)");
        assertEquals(32, img.getHeight(), "Saddle texture height must match LayerDefinition (32)");

        // Verify every UV region referenced by PufikSaddleLayer has opaque painted pixels
        assertRegionOpaque(img, "girth_strap", 0, 0, 20, 10);
        assertRegionOpaque(img, "seat_cushion", 0, 12, 22, 6);
        assertRegionOpaque(img, "pommel", 24, 0, 12, 2);
        assertRegionOpaque(img, "cantle", 24, 4, 12, 2);
        assertRegionOpaque(img, "flaps", 24, 10, 8, 7);
    }

    @Test
    void cargoChestLayerBakesHingedBaseLidLatchAndTextureCoversAllUvRegions() throws IOException {
        ModelPart root = PufikCargoChestLayer.createCargoLayer().bakeRoot();
        assertNotNull(root);
        List<String> flanks = List.of("left_single", "left_double", "right_single", "right_double");
        for (String name : flanks) {
            assertTrue(root.hasChild(name), "Missing cargo chest ModelPart child: " + name);
            ModelPart flank = root.getChild(name);
            assertNotNull(flank);
            assertTrue(flank.hasChild("base"), "Missing base child on " + name);
            assertTrue(flank.hasChild("lid"), "Missing hinged lid child on " + name);
            assertFalse(flank.getChild("base").isEmpty(), "Base part must have geometry: " + name);
            ModelPart lid = flank.getChild("lid");
            assertFalse(lid.isEmpty(), "Lid part must have geometry: " + name);
            assertTrue(lid.hasChild("latch"), "Missing latch child welded to lid on " + name);
            assertFalse(lid.getChild("latch").isEmpty(), "Latch part must have geometry: " + name);

            // Verify lid pivot sits cleanly on the inner flank hinge (±3.55)
            float expectedX = name.startsWith("left_") ? 3.55f : -3.55f;
            assertEquals(expectedX, lid.x, 1e-4f, "Lid hinge X mismatch on " + name);
        }

        assertTrue(Files.exists(CARGO_CHEST_TEXTURE_PATH), "Missing cargo chest texture: " + CARGO_CHEST_TEXTURE_PATH);
        BufferedImage img = ImageIO.read(CARGO_CHEST_TEXTURE_PATH.toFile());
        assertNotNull(img, "Failed to decode cargo chest PNG");
        assertEquals(64, img.getWidth(), "Cargo chest texture width must match LayerDefinition (64)");
        assertEquals(32, img.getHeight(), "Cargo chest texture height must match LayerDefinition (32)");

        assertRegionOpaque(img, "single_base", 0, 0, 10, 5);
        assertRegionOpaque(img, "single_lid", 0, 6, 10, 4);
        assertRegionOpaque(img, "double_base", 0, 12, 16, 8);
        assertRegionOpaque(img, "double_lid", 0, 21, 16, 7);
        assertRegionOpaque(img, "single_latch", 20, 0, 4, 2);
        assertRegionOpaque(img, "double_latch", 20, 4, 6, 3);
        assertRegionOpaque(img, "leather_strap", 28, 0, 6, 2);
    }

    @Test
    void clientMixinConfigRegistersBeeModelAccessorAndBeeRendererMixin() throws IOException {
        JsonObject root = JsonParser.parseString(Files.readString(CLIENT_MIXINS_PATH)).getAsJsonObject();
        JsonArray client = root.getAsJsonArray("client");
        List<String> entries = new java.util.ArrayList<>();
        for (JsonElement element : client) {
            entries.add(element.getAsString());
        }
        assertTrue(entries.contains("BeeModelAccessor"), "BeeModelAccessor must be registered in client mixins");
        assertTrue(entries.contains("BeeRendererMixin"), "BeeRendererMixin must be registered in client mixins");
    }

    @Test
    void beeLocalizationKeysExistAndAreNonEmptyInEnglishAndUkrainian() throws IOException {
        JsonObject en = JsonParser.parseString(Files.readString(EN_LANG_PATH)).getAsJsonObject();
        JsonObject uk = JsonParser.parseString(Files.readString(UK_LANG_PATH)).getAsJsonObject();
        List<String> requiredKeys = List.of(
                "module.isdeath.tiny",
                "module.isdeath.pufik"
        );
        for (String key : requiredKeys) {
            assertTrue(en.has(key) && !en.get(key).getAsString().isBlank(), "Missing en_us key: " + key);
            assertTrue(uk.has(key) && !uk.get(key).getAsString().isBlank(), "Missing uk_ua key: " + key);
        }
        // Custom overflowing chest titles must stay removed (uses clean vanilla container.chest / container.chestDouble)
        for (String removed : List.of(
                "container.isdeath.pufik_chest_left",
                "container.isdeath.pufik_large_chest_left",
                "container.isdeath.pufik_chest_right",
                "container.isdeath.pufik_large_chest_right"
        )) {
            assertFalse(en.has(removed), "Removed custom chest key should not exist in en_us: " + removed);
            assertFalse(uk.has(removed), "Removed custom chest key should not exist in uk_ua: " + removed);
        }
    }

    private static void assertRegionOpaque(BufferedImage img, String name, int x0, int y0, int w, int h) {
        int opaqueCount = 0;
        for (int y = y0; y < y0 + h; y++) {
            for (int x = x0; x < x0 + w; x++) {
                int alpha = (img.getRGB(x, y) >>> 24) & 0xFF;
                if (alpha == 255) {
                    opaqueCount++;
                }
            }
        }
        assertEquals(w * h, opaqueCount, "UV region " + name + " must be fully painted without transparent holes");
    }
}
