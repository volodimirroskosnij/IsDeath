package io.github.volodimirroskosnij.isdeath.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze.KamikazeCamelGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze.KamikazeCamelGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleZombieGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleZombieGeoModel;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikWorldState;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeModule;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepController;
import io.github.volodimirroskosnij.isdeath.network.IsDeathNetworking;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.model.data.EntityModelData;
import software.bernie.geckolib.util.JsonUtil;

/**
 * Pure JUnit 5 regression suite covering multiplayer playtest bugfixes:
 * multi-frame head-spin stability for Mole Zombie &amp; Kamikaze Camel,
 * {@code isdeath:mob_sync} S2C packet serialization round-trips,
 * {@code jeb_} rainbow shear wool cycling, and Tiny Bee interaction locks.
 */
class MultiplayerPlaytestFixesUnitTest {

    private static final Path MOLE_GEO =
            Path.of("src/client/resources/assets/isdeath/geo/entity/mole_zombie.geo.json");
    private static final Path KAMIKAZE_GEO =
            Path.of("src/client/resources/assets/isdeath/geo/entity/kamikaze_camel.geo.json");

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void multiFrameSetCustomAnimationsNeverAccumulateHeadSpinOnMoleZombieOrKamikazeCamel() throws IOException {
        MoleZombieGeoModel moleModel = new MoleZombieGeoModel();
        MoleZombieGeoAnimatable moleAnim = new MoleZombieGeoAnimatable();
        moleModel.getAnimationProcessor().setActiveModel(bakeGeoModel(MOLE_GEO));
        CoreGeoBone moleHead = moleModel.getAnimationProcessor().getBone("head");
        assertNotNull(moleHead);

        float moleYaw = 38.0f;
        float molePitch = -22.0f;
        for (int frame = 0; frame < 240; frame++) {
            AnimationState<MoleZombieGeoAnimatable> state =
                    new AnimationState<>(moleAnim, 0.0f, 0.0f, 0.0f, false);
            state.setData(DataTickets.ENTITY_MODEL_DATA, new EntityModelData(false, false, moleYaw, molePitch));
            moleModel.setCustomAnimations(moleAnim, 101L, state);
            assertEquals(moleYaw * Mth.DEG_TO_RAD, moleHead.getRotY(), 1e-5f,
                    "Mole Zombie head yaw must stay bounded (zero spin accumulation) on frame " + frame);
            assertEquals(molePitch * Mth.DEG_TO_RAD, moleHead.getRotX(), 1e-5f,
                    "Mole Zombie head pitch must stay bounded on frame " + frame);
            assertEquals(0.0f, moleHead.getRotZ(), 1e-5f,
                    "Mole Zombie head roll must stay zero on frame " + frame);
        }

        KamikazeCamelGeoModel camelModel = new KamikazeCamelGeoModel();
        KamikazeCamelGeoAnimatable camelAnim = new KamikazeCamelGeoAnimatable();
        camelModel.getAnimationProcessor().setActiveModel(bakeGeoModel(KAMIKAZE_GEO));
        CoreGeoBone camelHead = camelModel.getAnimationProcessor().getBone("head");
        assertNotNull(camelHead);

        float camelYaw = -30.0f;
        for (int frame = 0; frame < 240; frame++) {
            AnimationState<KamikazeCamelGeoAnimatable> state =
                    new AnimationState<>(camelAnim, 0.0f, 0.0f, 0.0f, false);
            state.setData(DataTickets.ENTITY_MODEL_DATA, new EntityModelData(false, false, camelYaw, 10.0f));
            camelModel.setCustomAnimations(camelAnim, 202L, state);
            assertEquals(camelYaw * Mth.DEG_TO_RAD, camelHead.getRotY(), 1e-5f,
                    "Kamikaze Camel head yaw must stay bounded (zero spin accumulation) on frame " + frame);
            assertEquals(0.0f, camelHead.getRotZ(), 1e-5f,
                    "Kamikaze Camel head roll must stay zero on frame " + frame);
        }
    }

    @Test
    void isDeathNetworkingMobSyncPayloadRoundTripsAllModuleAndPhantomStates() {
        assertEquals(IsDeath.MOD_ID, IsDeathNetworking.MOB_SYNC_CHANNEL.getNamespace());
        assertEquals("mob_sync", IsDeathNetworking.MOB_SYNC_CHANNEL.getPath());

        List<IsDeathNetworking.MobSyncPayload> samples = List.of(
                new IsDeathNetworking.MobSyncPayload(1, "", false, 0, (byte) 0),
                new IsDeathNetworking.MobSyncPayload(42, "silence", false, 0, (byte) 0),
                new IsDeathNetworking.MobSyncPayload(777, "pufik", false, 0x22, (byte) 0x1F),
                new IsDeathNetworking.MobSyncPayload(99999, "freak_cat", false, 12345, (byte) 0xF4),
                new IsDeathNetworking.MobSyncPayload(512, "fat", true, 80, (byte) 0x03),
                new IsDeathNetworking.MobSyncPayload(88, null, true, -1, (byte) -128)
        );

        for (IsDeathNetworking.MobSyncPayload original : samples) {
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                IsDeathNetworking.encodeMobSync(buf, original);
                IsDeathNetworking.MobSyncPayload decoded = IsDeathNetworking.decodeMobSync(buf);
                assertEquals(original, decoded);
                assertEquals(0, buf.readableBytes(), "Buffer must be fully consumed");
            } finally {
                buf.release();
            }
        }
    }

    @Test
    void fatSheepJebRainbowColorCyclesThroughAllSixteenDyeColors() {
        Set<DyeColor> seen = new HashSet<>();
        for (int step = 0; step < 16; step++) {
            DyeColor color = FatSheepController.resolveJebRainbowColor(0, step * 25);
            assertEquals(DyeColor.byId(step), color);
            seen.add(color);
        }
        assertEquals(16, seen.size(), "jeb_ rainbow wool cycle must visit all 16 DyeColor values");
        assertNotNull(FatSheepController.resolveJebRainbowColor(-17, 13));
        assertNotNull(FatSheepController.resolveJebRainbowColor(Integer.MAX_VALUE, 9999));
    }

    @Test
    void tinyBeeModuleBlocksBreedingAndPlayerFeedingInteractions() {
        TinyBeeModule tiny = new TinyBeeModule();
        assertTrue(tiny.preventsBreeding(null));
        assertTrue(tiny.blocksPlayerInteraction(null));
    }

    @Test
    void pufikWorldStateRoundTripsOverworldNetherEndAndLegacyEntries() {
        UUID owner = UUID.randomUUID();
        UUID beeOverworld = UUID.randomUUID();
        UUID beeNether = UUID.randomUUID();
        UUID beeEnd = UUID.randomUUID();
        UUID beeStaying = UUID.randomUUID();

        PufikWorldState state = new PufikWorldState();
        state.upsert(beeOverworld, owner, Level.OVERWORLD, 12, -34, false);
        state.upsert(beeNether, owner, Level.NETHER, -5, 8, false);
        state.upsert(beeEnd, owner, Level.END, 100, 200, false);
        state.upsert(beeStaying, owner, Level.OVERWORLD, 1, 2, true);

        CompoundTag saved = state.save(new CompoundTag());
        PufikWorldState reloaded = PufikWorldState.load(saved);
        List<PufikWorldState.PufikRecallEntry> recallable = reloaded.getRecallableForOwner(owner);
        assertEquals(3, recallable.size(), "Staying Pufik must stay excluded from recall list");
        assertTrue(recallable.stream().anyMatch(e -> e.beeUuid().equals(beeOverworld)
                && e.dimension().equals(Level.OVERWORLD) && e.chunkX() == 12 && e.chunkZ() == -34));
        assertTrue(recallable.stream().anyMatch(e -> e.beeUuid().equals(beeNether)
                && e.dimension().equals(Level.NETHER) && e.chunkX() == -5 && e.chunkZ() == 8));
        assertTrue(recallable.stream().anyMatch(e -> e.beeUuid().equals(beeEnd)
                && e.dimension().equals(Level.END) && e.chunkX() == 100 && e.chunkZ() == 200));
    }

    private static BakedGeoModel bakeGeoModel(Path geoPath) throws IOException {
        Model raw = JsonUtil.GEO_GSON.fromJson(Files.readString(geoPath), Model.class);
        return BakedModelFactory.getForNamespace("isdeath").constructGeoModel(GeometryTree.fromModel(raw));
    }
}
