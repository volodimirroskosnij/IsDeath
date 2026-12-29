package io.github.volodimirroskosnij.isdeath.module.chicken;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet.MagnetChickenRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet.MagnetClientState;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetChickenMath;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetChickenModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetHeadSnapshot;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetPairWorldState;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetPole;
import io.github.volodimirroskosnij.isdeath.network.IsDeathNetworking;
import io.netty.buffer.Unpooled;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Pure JUnit 5 verification for {@link MagnetChickenModule}, {@link MagnetChickenMath},
 * {@link MagnetPairWorldState}, {@link MagnetHeadSnapshot}, Magnet networking codecs,
 * {@link MagnetClientState}, and all 4 GeckoLib 3D models, 5 animations, and 4 PNG textures.
 */
class MagnetChickenModuleAndAssetTest {

    private static final Path CLIENT_ASSETS = Path.of("src/client/resources/assets/isdeath");

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void moduleContractConstantsAndActionFlagBitPacking() {
        MagnetChickenModule module = new MagnetChickenModule();
        assertEquals("magnet", module.getId());
        assertEquals("module.isdeath.magnet", module.getTranslationKey());
        assertTrue(module.supportsEntityType(EntityType.CHICKEN));
        assertFalse(module.supportsEntityType(EntityType.PARROT));
        assertFalse(module.supports(null));
        assertTrue(module.shouldResetVanillaAi());
        assertTrue(module.preventsBreeding(null));
        assertTrue(module.preventsAllDrops(null));
        assertTrue(module.preventsFallDamage(null));
        assertEquals(0.5f, module.getWidthScale(null), 1e-6f);
        assertEquals(0.5f, module.getHeightScale(null), 1e-6f);
        assertEquals(MagnetChickenMath.MIN_RENDER_DISTANCE, module.getMinRenderDistance(null), 1e-6);

        assertEquals(MagnetPole.BLUE, MagnetPole.RED.opposite());
        assertEquals(MagnetPole.RED, MagnetPole.BLUE.opposite());

        for (MagnetPole pole : MagnetPole.values()) {
            for (boolean tamed : new boolean[]{false, true}) {
                for (boolean charged : new boolean[]{false, true}) {
                    for (boolean flying : new boolean[]{false, true}) {
                        byte packed = MagnetChickenMath.packActionFlags(pole, tamed, charged, flying);
                        assertEquals(pole, MagnetChickenMath.unpackPole(packed));
                        assertEquals(tamed, MagnetChickenMath.isTamedFlag(packed));
                        assertEquals(charged, MagnetChickenMath.isChargedFlag(packed));
                        assertEquals(flying, MagnetChickenMath.isFlyingFlag(packed));
                    }
                }
            }
        }

        // Phantom sanitization keeps ONLY pole color bit
        byte allFlags = MagnetChickenMath.packActionFlags(MagnetPole.BLUE, true, true, true);
        assertEquals(MagnetChickenMath.FLAG_POLE_BLUE, module.sanitizePhantomVisualActionFlags(null, allFlags));
    }

    @Test
    void hudArrow3dProjectionAccuratelyComputesYawPitchAndDistanceInAllDirections() {
        // Facing South (+Z, yaw=0, pitch=0):
        // 1. Target straight ahead (+Z) -> relYaw ~ 0, relPitch ~ 0
        MagnetChickenMath.ArrowDirection3D ahead = MagnetChickenMath.computeArrowDirection3D(
                0, 64, 0, 0.0f, 0.0f, 0, 64, 50);
        assertEquals(0.0f, ahead.relYawDeg(), 0.1f);
        assertEquals(0.0f, ahead.relPitchDeg(), 0.1f);
        assertEquals(50.0, ahead.distance(), 1e-4);

        // 2. Target to player's right when facing South = West (-X) -> relYaw ~ +90
        MagnetChickenMath.ArrowDirection3D right = MagnetChickenMath.computeArrowDirection3D(
                0, 64, 0, 0.0f, 0.0f, -30, 64, 0);
        assertEquals(90.0f, right.relYawDeg(), 0.1f);
        assertEquals(0.0f, right.relPitchDeg(), 0.1f);
        assertEquals(30.0, right.distance(), 1e-4);

        // 3. Target directly above (+Y) -> relPitch ~ +90
        MagnetChickenMath.ArrowDirection3D up = MagnetChickenMath.computeArrowDirection3D(
                0, 64, 0, 0.0f, 0.0f, 0, 104, 0);
        assertEquals(90.0f, up.relPitchDeg(), 0.1f);
        assertEquals(40.0, up.distance(), 1e-4);

        // 4. Target directly below (-Y) -> relPitch ~ -90
        MagnetChickenMath.ArrowDirection3D down = MagnetChickenMath.computeArrowDirection3D(
                0, 64, 0, 0.0f, 0.0f, 0, 24, 0);
        assertEquals(-90.0f, down.relPitchDeg(), 0.1f);

        // 5. Target behind (-Z) -> |relYaw| ~ 180
        MagnetChickenMath.ArrowDirection3D behind = MagnetChickenMath.computeArrowDirection3D(
                0, 64, 0, 0.0f, 0.0f, 0, 64, -20);
        assertEquals(180.0f, Math.abs(behind.relYawDeg()), 0.1f);

        // Dismount look-up pitch threshold
        assertTrue(MagnetChickenMath.isLookingUpForDismount(-45.0f));
        assertTrue(MagnetChickenMath.isLookingUpForDismount(-89.0f));
        assertFalse(MagnetChickenMath.isLookingUpForDismount(-44.9f));
        assertFalse(MagnetChickenMath.isLookingUpForDismount(0.0f));
        assertFalse(MagnetChickenMath.isLookingUpForDismount(60.0f));

        // Dimension kind encoding & cross-dimension portal resolution matrix
        assertEquals(MagnetChickenMath.DIM_OVERWORLD, MagnetChickenMath.encodeDimensionKind(Level.OVERWORLD));
        assertEquals(MagnetChickenMath.DIM_NETHER, MagnetChickenMath.encodeDimensionKind(Level.NETHER));
        assertEquals(MagnetChickenMath.DIM_END, MagnetChickenMath.encodeDimensionKind(Level.END));

        assertEquals(MagnetChickenMath.PORTAL_SEARCH_NONE, MagnetChickenMath.resolveCrossDimensionPortalType(
                MagnetChickenMath.DIM_OVERWORLD, MagnetChickenMath.DIM_OVERWORLD));
        assertEquals(MagnetChickenMath.PORTAL_SEARCH_NONE, MagnetChickenMath.resolveCrossDimensionPortalType(
                MagnetChickenMath.DIM_NETHER, MagnetChickenMath.DIM_NETHER));
        assertEquals(MagnetChickenMath.PORTAL_SEARCH_NONE, MagnetChickenMath.resolveCrossDimensionPortalType(
                MagnetChickenMath.DIM_END, MagnetChickenMath.DIM_END));
        assertEquals(MagnetChickenMath.PORTAL_SEARCH_NETHER, MagnetChickenMath.resolveCrossDimensionPortalType(
                MagnetChickenMath.DIM_NETHER, MagnetChickenMath.DIM_OVERWORLD));
        assertEquals(MagnetChickenMath.PORTAL_SEARCH_NETHER, MagnetChickenMath.resolveCrossDimensionPortalType(
                MagnetChickenMath.DIM_NETHER, MagnetChickenMath.DIM_END));
        assertEquals(MagnetChickenMath.PORTAL_SEARCH_NETHER, MagnetChickenMath.resolveCrossDimensionPortalType(
                MagnetChickenMath.DIM_OVERWORLD, MagnetChickenMath.DIM_NETHER));
        assertEquals(MagnetChickenMath.PORTAL_SEARCH_END, MagnetChickenMath.resolveCrossDimensionPortalType(
                MagnetChickenMath.DIM_OVERWORLD, MagnetChickenMath.DIM_END));
        assertEquals(MagnetChickenMath.PORTAL_SEARCH_END, MagnetChickenMath.resolveCrossDimensionPortalType(
                MagnetChickenMath.DIM_END, MagnetChickenMath.DIM_OVERWORLD));
        assertEquals(MagnetChickenMath.PORTAL_SEARCH_END, MagnetChickenMath.resolveCrossDimensionPortalType(
                MagnetChickenMath.DIM_END, MagnetChickenMath.DIM_NETHER));
        assertEquals(0.0f, MagnetChickenMath.STATIC_PORTAL_ARROW_YAW_DEG, 1e-4f);
        assertEquals(0.0f, MagnetChickenMath.STATIC_PORTAL_ARROW_PITCH_DEG, 1e-4f);
    }

    @Test
    void pairWorldStateAndHeadSnapshotNbtAndNetworkCodecsRoundTrip() {
        UUID pairId = UUID.randomUUID();
        UUID redId = UUID.randomUUID();
        UUID blueId = UUID.randomUUID();
        UUID ownerA = UUID.randomUUID();
        UUID ownerB = UUID.randomUUID();

        MagnetPairWorldState state = new MagnetPairWorldState();
        state.upsertWorldPole(pairId, MagnetPole.RED, redId, true, ownerA,
                Level.OVERWORLD, 120.5, 65.0, -44.25, 18.0f, "{\"text\":\"Reddy\"}");
        state.updateHeadPole(pairId, MagnetPole.BLUE, blueId, ownerB,
                Level.NETHER, -15.0, 72.0, 99.0, 20.0f, null, false);
        assertTrue(state.markPairCharged(pairId));
        assertFalse(state.markPairCharged(pairId));

        CompoundTag saved = state.save(new CompoundTag());
        MagnetPairWorldState loaded = MagnetPairWorldState.load(saved);
        assertEquals(1, loaded.pairCount());
        assertTrue(loaded.isPairCharged(pairId));
        assertFalse(loaded.isPairDead(pairId));
        MagnetPairWorldState.PairRecord rec = loaded.getPair(pairId);
        assertNotNull(rec);
        assertNotNull(rec.red);
        assertNotNull(rec.blue);
        assertEquals(Level.OVERWORLD, rec.red.dimension);
        assertEquals(120.5, rec.red.x, 1e-6);
        assertEquals(18.0f, rec.red.health, 1e-6f);
        assertEquals("{\"text\":\"Reddy\"}", rec.red.customNameJson);
        assertEquals(Level.NETHER, rec.blue.dimension);
        assertTrue(rec.blue.onHead);
        assertEquals(ownerB, rec.blue.headCarrierUuid);

        assertTrue(loaded.markPairDead(pairId));
        assertTrue(loaded.isPairDead(pairId));
        assertFalse(rec.blue.onHead);

        // MagnetHeadSnapshot NBT round-trip
        MagnetHeadSnapshot snap = new MagnetHeadSnapshot(
                pairId, blueId, MagnetPole.BLUE, true, 16.5f, "{\"text\":\"North\"}");
        MagnetHeadSnapshot restoredSnap = MagnetHeadSnapshot.fromNbt(snap.toNbt());
        assertEquals(snap, restoredSnap);
        assertNull(MagnetHeadSnapshot.fromNbt(new CompoundTag()));

        // S2C Magnet Head & HUD networking codec round-trips + client state
        FriendlyByteBuf headBuf = new FriendlyByteBuf(Unpooled.buffer());
        IsDeathNetworking.MagnetHeadSyncPayload headPayload =
                new IsDeathNetworking.MagnetHeadSyncPayload(42, true, MagnetPole.BLUE, true);
        IsDeathNetworking.encodeMagnetHeadSync(headBuf, headPayload);
        IsDeathNetworking.MagnetHeadSyncPayload decodedHead = IsDeathNetworking.decodeMagnetHeadSync(headBuf);
        assertEquals(headPayload, decodedHead);

        FriendlyByteBuf hudBuf = new FriendlyByteBuf(Unpooled.buffer());
        IsDeathNetworking.MagnetHudSyncPayload hudPayload = new IsDeathNetworking.MagnetHudSyncPayload(
                true, MagnetPole.RED, false, MagnetChickenMath.DIM_END, true, 12.5, 64.0, -88.0);
        IsDeathNetworking.encodeMagnetHudSync(hudBuf, hudPayload);
        IsDeathNetworking.MagnetHudSyncPayload decodedHud = IsDeathNetworking.decodeMagnetHudSync(hudBuf);
        assertEquals(hudPayload, decodedHud);

        FriendlyByteBuf hudStaticBuf = new FriendlyByteBuf(Unpooled.buffer());
        IsDeathNetworking.MagnetHudSyncPayload hudStatic = new IsDeathNetworking.MagnetHudSyncPayload(
                true, MagnetPole.BLUE, false, MagnetChickenMath.DIM_OVERWORLD, false, 0.0, 0.0, 0.0);
        IsDeathNetworking.encodeMagnetHudSync(hudStaticBuf, hudStatic);
        assertEquals(hudStatic, IsDeathNetworking.decodeMagnetHudSync(hudStaticBuf));

        MagnetClientState.clear();
        assertFalse(MagnetClientState.hasAnyHeadVisuals());
        MagnetClientState.applyHeadSync(decodedHead);
        assertTrue(MagnetClientState.hasAnyHeadVisuals());
        MagnetClientState.HeadVisual visual = MagnetClientState.getHeadVisual(42);
        assertNotNull(visual);
        assertEquals(MagnetPole.BLUE, visual.pole());
        assertTrue(visual.charged());
        MagnetClientState.applyHudSync(decodedHud);
        assertEquals(decodedHud, MagnetClientState.getCurrentHud());
        MagnetClientState.clear();
        assertFalse(MagnetClientState.hasAnyHeadVisuals());
        assertFalse(MagnetClientState.getCurrentHud().active());
    }

    @Test
    void allFourGeoModelsFiveAnimationsAndFourTexturesAreValid() throws IOException {
        for (Path geoPath : List.of(
                CLIENT_ASSETS.resolve(MagnetChickenRendererSupport.MODEL_RED.getPath()),
                CLIENT_ASSETS.resolve(MagnetChickenRendererSupport.MODEL_BLUE.getPath()),
                CLIENT_ASSETS.resolve(MagnetChickenRendererSupport.MODEL_HEAD_RED.getPath()),
                CLIENT_ASSETS.resolve(MagnetChickenRendererSupport.MODEL_HEAD_BLUE.getPath())
        )) {
            assertTrue(Files.isRegularFile(geoPath), "Missing geo file: " + geoPath);
            JsonObject geo = JsonParser.parseString(Files.readString(geoPath)).getAsJsonObject();
            assertEquals("1.12.0", geo.get("format_version").getAsString());
            JsonArray geometries = geo.getAsJsonArray("minecraft:geometry");
            assertNotNull(geometries);
            assertFalse(geometries.isEmpty());
            JsonArray bones = geometries.get(0).getAsJsonObject().getAsJsonArray("bones");
            assertTrue(bones.size() >= 7, "Expected full bone hierarchy in " + geoPath);
        }

        Path animPath = CLIENT_ASSETS.resolve(MagnetChickenRendererSupport.ANIMATIONS.getPath());
        assertTrue(Files.isRegularFile(animPath));
        JsonObject anims = JsonParser.parseString(Files.readString(animPath))
                .getAsJsonObject().getAsJsonObject("animations");
        for (String name : List.of(
                "animation.magnet_chicken.idle",
                "animation.magnet_chicken.walk",
                "animation.magnet_chicken.fly",
                "animation.magnet_chicken.head_idle",
                "animation.magnet_chicken.head_alert"
        )) {
            assertTrue(anims.has(name), "Missing Magnet Chicken animation: " + name);
        }

        BufferedImage redTex = ImageIO.read(
                CLIENT_ASSETS.resolve(MagnetChickenRendererSupport.TEXTURE_RED.getPath()).toFile());
        BufferedImage blueTex = ImageIO.read(
                CLIENT_ASSETS.resolve(MagnetChickenRendererSupport.TEXTURE_BLUE.getPath()).toFile());
        BufferedImage glintTex = ImageIO.read(
                CLIENT_ASSETS.resolve(MagnetChickenRendererSupport.GOLDEN_GLINT_TEXTURE.getPath()).toFile());
        BufferedImage worldsTex = ImageIO.read(
                CLIENT_ASSETS.resolve(MagnetChickenRendererSupport.WORLDS_TEXTURE.getPath()).toFile());

        assertEquals(128, redTex.getWidth());
        assertEquals(64, redTex.getHeight());
        assertEquals(128, blueTex.getWidth());
        assertEquals(64, blueTex.getHeight());
        assertEquals(64, glintTex.getWidth());
        assertEquals(64, glintTex.getHeight());
        assertEquals(48, worldsTex.getWidth());
        assertEquals(16, worldsTex.getHeight());
    }
}
