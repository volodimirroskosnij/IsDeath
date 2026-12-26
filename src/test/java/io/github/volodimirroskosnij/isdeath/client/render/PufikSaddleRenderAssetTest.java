package io.github.volodimirroskosnij.isdeath.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
