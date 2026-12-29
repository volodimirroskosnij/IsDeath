package io.github.volodimirroskosnij.isdeath.module.chicken;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenMath;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenModule;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomWorldState;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowModule;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepModule;
import java.util.List;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Pure JUnit 5 verification for {@link PhantomChickenModule}, {@link ChickenStubModule},
 * {@link PhantomChickenMath}, and {@link PhantomWorldState} NBT serialization.
 */
class PhantomChickenModuleAndMathTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void phantomModuleIdentityVanillaAppearanceAndEntityTypeSupport() {
        PhantomChickenModule module = new PhantomChickenModule();
        assertEquals("phantom", module.getId());
        assertEquals("module.isdeath.phantom", module.getTranslationKey());
        assertTrue(module.supportsEntityType(EntityType.CHICKEN));
        assertFalse(module.supportsEntityType(EntityType.PARROT));
        assertFalse(module.supportsEntityType(EntityType.COW));
        assertFalse(module.supportsEntityType(EntityType.ZOMBIE));
        assertFalse(module.supports(null));
        assertFalse(PhantomChickenModule.isPhantomChicken(null));
        assertFalse(PhantomChickenManager.isPhantom(null));

        // Visually & behaviorally a normal vanilla chicken (zero scale/AI overrides)
        assertFalse(module.shouldResetVanillaAi());
        assertEquals(1.0f, module.getWidthScale(null), 1e-6f);
        assertEquals(1.0f, module.getHeightScale(null), 1e-6f);
        assertEquals(1.0f, module.getShadowScale(null), 1e-6f);
        assertFalse(module.hidesVisualPresence(null));
        assertFalse(module.isCompletelySilent(null));
        assertFalse(module.blocksPlayerInteraction(null));
        assertFalse(module.preventsAllDrops(null));
        assertTrue(module.isProtectedFromPhantomization(null));
        assertFalse(new PufikBeeModule().isProtectedFromPhantomization(null));
    }

    @Test
    void radiusClusterMoveWakeAndStaggerMathBoundaries() {
        assertEquals(100.0, PhantomChickenMath.EFFECT_RADIUS, 1e-9);
        assertEquals(10_000.0, PhantomChickenMath.EFFECT_RADIUS_SQR, 1e-9);
        assertTrue(PhantomChickenMath.isWithinEffectRadiusSqr(0.0));
        assertTrue(PhantomChickenMath.isWithinEffectRadiusSqr(10_000.0));
        assertFalse(PhantomChickenMath.isWithinEffectRadiusSqr(10_000.01));

        assertEquals(24.0, PhantomChickenMath.CLUSTER_DEDUP_RADIUS, 1e-9);
        assertTrue(PhantomChickenMath.isWithinClusterDedupSqr(576.0));
        assertFalse(PhantomChickenMath.isWithinClusterDedupSqr(576.1));

        assertEquals(132.0, PhantomChickenMath.PLAYER_WAKE_RADIUS, 1e-9);
        assertTrue(PhantomChickenMath.isWithinPlayerWakeSqr(132.0 * 132.0));
        assertFalse(PhantomChickenMath.isWithinPlayerWakeSqr(132.0 * 132.0 + 0.1));

        assertFalse(PhantomChickenMath.hasMovedEnoughForRescan(15.9, 0.0, 0.0));
        assertTrue(PhantomChickenMath.hasMovedEnoughForRescan(16.0, 0.0, 0.0));
        assertTrue(PhantomChickenMath.hasMovedEnoughForRescan(12.0, 0.0, 12.0));

        for (int entityId : new int[]{-500, -1, 0, 1, 99, 100, 123456}) {
            int stagger = PhantomChickenMath.computeInitialScanStagger(entityId);
            assertTrue(stagger >= 0 && stagger < PhantomChickenMath.PERIODIC_SCAN_INTERVAL_TICKS);
        }
    }

    @Test
    void deterministicOwnerSelectionHandlesDistanceAndUuidTieBreaking() {
        UUID uuidSmall = new UUID(0L, 1L);
        UUID uuidLarge = new UUID(0L, 2L);

        // Out of 100-block radius is rejected even when no owner exists yet
        assertFalse(PhantomChickenMath.isBetterOwnerCandidate(10_001.0, uuidSmall, Double.POSITIVE_INFINITY, null));
        assertFalse(PhantomChickenMath.isBetterOwnerCandidate(25.0, null, Double.POSITIVE_INFINITY, null));

        // First valid candidate within 100 blocks wins
        assertTrue(PhantomChickenMath.isBetterOwnerCandidate(10_000.0, uuidLarge, Double.POSITIVE_INFINITY, null));

        // Closer candidate strictly wins regardless of UUID ordering
        assertTrue(PhantomChickenMath.isBetterOwnerCandidate(100.0, uuidLarge, 200.0, uuidSmall));
        assertFalse(PhantomChickenMath.isBetterOwnerCandidate(200.0, uuidSmall, 100.0, uuidLarge));

        // Exact distance tie breaks deterministically by smaller UUID (order-independent)
        assertTrue(PhantomChickenMath.isBetterOwnerCandidate(400.0, uuidSmall, 400.0, uuidLarge));
        assertFalse(PhantomChickenMath.isBetterOwnerCandidate(400.0, uuidLarge, 400.0, uuidSmall));

        // Verify order-independence across reversed iteration orders
        List<UUID> orderA = List.of(uuidSmall, uuidLarge);
        List<UUID> orderB = List.of(uuidLarge, uuidSmall);
        assertEquals(selectBest(orderA, 250.0), selectBest(orderB, 250.0));
    }

    @Test
    void nullEntitySafetyAndWorldStateNbtRoundTrip() {
        assertFalse(PhantomChickenMath.isEligibleAnimalType(null));
        assertTrue(PhantomChickenMath.isProtectedFromPhantomization(null));
        assertFalse(PhantomChickenMath.isEligibleForPhantomization(null));

        UUID ownerA = UUID.randomUUID();
        UUID ownerB = UUID.randomUUID();

        PhantomWorldState state = new PhantomWorldState();
        assertEquals(0, state.aliveCount());
        assertFalse(state.isAlive(ownerA));
        assertFalse(state.isAlive(null));

        assertTrue(state.markAlive(ownerA));
        assertFalse(state.markAlive(ownerA));
        assertTrue(state.markAlive(ownerB));
        assertEquals(2, state.aliveCount());
        assertTrue(state.isAlive(ownerA));
        assertTrue(state.isAlive(ownerB));

        CompoundTag saved = state.save(new CompoundTag());
        PhantomWorldState loaded = PhantomWorldState.load(saved);
        assertEquals(2, loaded.aliveCount());
        assertTrue(loaded.isAlive(ownerA));
        assertTrue(loaded.isAlive(ownerB));

        assertTrue(loaded.markDead(ownerA));
        assertFalse(loaded.markDead(ownerA));
        assertFalse(loaded.isAlive(ownerA));
        assertTrue(loaded.isAlive(ownerB));
        assertEquals(1, loaded.aliveCount());

        CompoundTag savedAfterDeath = loaded.save(new CompoundTag());
        PhantomWorldState reloaded = PhantomWorldState.load(savedAfterDeath);
        assertFalse(reloaded.isAlive(ownerA));
        assertTrue(reloaded.isAlive(ownerB));
    }

    @Test
    void phantomVisualFlagAndModuleIntSanitizationRules() {
        PufikBeeModule pufik = new PufikBeeModule();
        byte allPufikFlags = (byte) (PufikBeeModule.ACTION_FLAG_TAMED
                | PufikBeeModule.ACTION_FLAG_SADDLED
                | PufikBeeModule.ACTION_FLAG_STAYING
                | PufikBeeModule.ACTION_FLAG_LEFT_CHEST_OPEN
                | PufikBeeModule.ACTION_FLAG_RIGHT_CHEST_OPEN);
        assertEquals(PufikBeeModule.ACTION_FLAG_SADDLED,
                pufik.sanitizePhantomVisualActionFlags(null, allPufikFlags));

        SurpriseLlamaModule surprise = new SurpriseLlamaModule();
        byte busySurpriseFlags = SurpriseLlamaModule.packActionFlags(true, 3, true);
        assertEquals(SurpriseLlamaModule.packActionFlags(false, 3, false),
                surprise.sanitizePhantomVisualActionFlags(null, busySurpriseFlags));

        FatSheepModule fatSheep = new FatSheepModule();
        assertEquals((byte) 0, fatSheep.sanitizePhantomVisualActionFlags(null, (byte) 7));

        FreakCatModule freakCat = new FreakCatModule();
        assertEquals(0, freakCat.sanitizePhantomVisualModuleInt(null, 999));

        assertFalse(SektantCowModule.isVisualSacredCow(null));
        assertEquals(0, SektantCowModule.getVisualGuardianVariant(null));
    }

    private static UUID selectBest(List<UUID> candidates, double sameDistSqr) {
        UUID best = null;
        double bestDist = Double.POSITIVE_INFINITY;
        for (UUID candidate : candidates) {
            if (PhantomChickenMath.isBetterOwnerCandidate(sameDistSqr, candidate, bestDist, best)) {
                best = candidate;
                bestDist = sameDistSqr;
            }
        }
        return best;
    }
}
