package io.github.volodimirroskosnij.isdeath.module.cow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.effect.IsDeathEffects;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowMath;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowModule;
import io.github.volodimirroskosnij.isdeath.random.ModuleGridRandomizer;
import java.util.List;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.EntityType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Unit test suite for {@link SektantCowMath}, {@link SektantCowModule}, {@link CowStubModule},
 * and {@link IsDeathEffects#TOTEM_BLESSING}.
 */
class SektantCowModulesAndMathTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        IsDeathEffects.register();
    }

    @Test
    void sacredRollIsExactlyOnePercentOutOfHundred() {
        int sacredCount = 0;
        for (int roll = 0; roll < 100; roll++) {
            if (SektantCowMath.isSacredRoll(roll)) {
                sacredCount++;
            }
        }
        assertEquals(1, sacredCount, "Exactly 1 out of 100 rolls (1%) must be Sacred Cow");
        assertTrue(SektantCowMath.isSacredRoll(0));
        assertFalse(SektantCowMath.isSacredRoll(1));
        assertFalse(SektantCowMath.isSacredRoll(50));
        assertFalse(SektantCowMath.isSacredRoll(99));
    }

    @Test
    void variantClampAndSyncEncodingRoundTripAllTenGuardianSkinsAndSacredRole() {
        assertEquals(SektantCowMath.SYNC_ROLE_SACRED, SektantCowMath.encodeSyncState(true, 7));
        assertTrue(SektantCowMath.isSyncedSacred(SektantCowMath.encodeSyncState(true, 0)));
        assertEquals(0, SektantCowMath.decodeSyncedVariant(SektantCowMath.SYNC_ROLE_SACRED));

        for (int v = 0; v < SektantCowMath.GUARDIAN_VARIANT_COUNT; v++) {
            int encoded = SektantCowMath.encodeSyncState(false, v);
            assertFalse(SektantCowMath.isSyncedSacred(encoded));
            assertEquals(v, SektantCowMath.decodeSyncedVariant(encoded));
        }

        // Wrapping bounds
        assertEquals(9, SektantCowMath.clampVariant(-1));
        assertEquals(0, SektantCowMath.clampVariant(10));
        assertEquals(3, SektantCowMath.clampVariant(23));
    }

    @Test
    void escortRingOffsetsDistributeTwelveSlotsCleanlyAroundSacredCow() {
        double minX = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;

        for (int id = 0; id < 12; id++) {
            double[] off = SektantCowMath.computeEscortRingOffset(id, 0L);
            assertEquals(off[0], SektantCowMath.computeEscortRingOffsetX(id, 0L), 1e-9);
            assertEquals(off[1], SektantCowMath.computeEscortRingOffsetZ(id, 0L), 1e-9);
            double dist = Math.hypot(off[0], off[1]);
            assertTrue(dist >= 3.19 && dist <= 5.21,
                    "Escort ring radius out of [3.2, 5.2] for id=" + id + ": " + dist);
            minX = Math.min(minX, off[0]);
            maxX = Math.max(maxX, off[0]);
            minZ = Math.min(minZ, off[1]);
            maxZ = Math.max(maxZ, off[1]);
        }
        assertTrue(minX < -2.5 && maxX > 2.5 && minZ < -2.5 && maxZ > 2.5,
                "Escort ring must surround Sacred Cow on all 4 cardinal sides");

        // Orbit advances smoothly over ticks
        double[] t0 = SektantCowMath.computeEscortRingOffset(1, 0L);
        double[] t50 = SektantCowMath.computeEscortRingOffset(1, 50L);
        assertNotEquals(t0[0], t50[0], 1e-3);
    }

    @Test
    void cowModulesSupportOnlyCowEntityTypeAndEnforceNoDropsNoBreeding() {
        SektantCowModule sektant = new SektantCowModule();
        CowStubModule stub1 = new CowStubModule(CowStubModule.STUB_1_ID);
        CowStubModule stub2 = new CowStubModule(CowStubModule.STUB_2_ID);

        assertEquals("sektant", sektant.getId());
        assertTrue(sektant.supportsEntityType(EntityType.COW));
        assertFalse(sektant.supportsEntityType(EntityType.MOOSHROOM));
        assertFalse(sektant.supportsEntityType(EntityType.SHEEP));
        assertTrue(sektant.shouldResetVanillaAi());
        assertTrue(sektant.preventsAllDrops(null));
        assertTrue(sektant.preventsBreeding(null));

        assertEquals("cow.stub.1", stub1.getId());
        assertEquals("cow.stub.2", stub2.getId());
        assertTrue(stub1.supportsEntityType(EntityType.COW));
        assertFalse(stub1.supportsEntityType(EntityType.MOOSHROOM));
        assertFalse(stub1.preventsAllDrops(null));
        assertFalse(stub1.preventsBreeding(null));
    }

    @Test
    void totemBlessingEffectIsRegisteredBeneficialWithEmeraldColor() {
        assertTrue(BuiltInRegistries.MOB_EFFECT.containsKey(IsDeathEffects.TOTEM_BLESSING_ID));
        assertEquals(IsDeathEffects.TOTEM_BLESSING,
                BuiltInRegistries.MOB_EFFECT.get(IsDeathEffects.TOTEM_BLESSING_ID));
        assertEquals(MobEffectCategory.BENEFICIAL, IsDeathEffects.TOTEM_BLESSING.getCategory());
        assertEquals(IsDeathEffects.TOTEM_BLESSING_COLOR, IsDeathEffects.TOTEM_BLESSING.getColor());
        assertEquals("effect.isdeath.totem_blessing", IsDeathEffects.TOTEM_BLESSING.getDescriptionId());
    }

    @Test
    void randomizerGridDistributesFairlyAcrossSektantAndTwoCowStubs() {
        List<String> candidates = List.of(SektantCowModule.ID, CowStubModule.STUB_1_ID, CowStubModule.STUB_2_ID);
        int[] counts = new int[3];
        long baseTime = 1_766_000_000_000L;
        for (int i = 0; i < 6000; i++) {
            UUID uuid = new UUID(i * 6364136223846793005L + 1L, i * 1442695040888963407L + 7L);
            var res = ModuleGridRandomizer.drawAndSelectDetailed(
                    baseTime + i * 7919L, uuid, i * 1.3, 64.0, -i * 0.7, candidates);
            if (!res.outcome().luckyTieFailure()) {
                int idx = candidates.indexOf(res.outcome().winner());
                counts[idx]++;
            }
        }
        for (int c : counts) {
            assertTrue(c > 1500 && c < 2500, "Expected balanced ~1/3 share among 3 cow modules, got " + c);
        }
    }
}
