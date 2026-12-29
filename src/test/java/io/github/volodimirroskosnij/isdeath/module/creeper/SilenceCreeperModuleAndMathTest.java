package io.github.volodimirroskosnij.isdeath.module.creeper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperController;
import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperMath;
import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperModule;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link SilenceCreeperModule}, {@link CreeperStubModule}, and {@link SilenceCreeperMath}.
 */
class SilenceCreeperModuleAndMathTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void silenceModuleFlagsAndHitboxScalesMatchSpecification() {
        SilenceCreeperModule module = new SilenceCreeperModule();

        assertEquals("silence", module.getId());
        assertEquals("module.isdeath.silence", module.getTranslationKey());
        assertTrue(module.supportsEntityType(EntityType.CREEPER));
        assertFalse(module.supportsEntityType(EntityType.ZOMBIE));
        assertFalse(module.supportsEntityType(EntityType.CAVE_SPIDER));
        assertFalse(module.supports(null));

        // Exact 0.6 x 1.99 (~2-block door-passable) hitbox and zero shadow
        assertEquals(0.6f, SilenceCreeperMath.VANILLA_WIDTH * module.getWidthScale(null), 1e-5f);
        assertEquals(SilenceCreeperMath.TARGET_HEIGHT,
                SilenceCreeperMath.VANILLA_HEIGHT * module.getHeightScale(null), 1e-5f);
        assertEquals(0.0f, module.getShadowScale(null), 1e-6f);

        // Complete invisibility, silence, projectile pass-through, potion & knockback immunity
        assertTrue(module.shouldResetVanillaAi());
        assertTrue(module.isCompletelySilent(null));
        assertTrue(module.preventsStepSound(null));
        assertTrue(module.playCustomAmbientSound(null));
        assertTrue(module.playCustomHurtSound(null, null));
        assertTrue(module.hidesVisualPresence(null));
        assertTrue(module.passesThroughProjectiles(null));
        assertTrue(module.isImmuneToAllEffects(null));
        assertTrue(module.isImmuneToKnockback(null));
        assertTrue(module.ignoresExplosionKnockback(null));
        assertFalse(module.isPushableByEntities(null));
        assertTrue(module.isImmuneToFireAndLava(null));
        assertTrue(module.isImmuneToDrowning(null));
        assertTrue(module.preventsFallDamage(null));
        assertTrue(module.isImmuneToPowderSnowFreezeAndSlow(null));
        assertTrue(module.blocksPlayerInteraction(null));
        assertFalse(module.canAcceptPassenger(null, null));
        assertFalse(module.onStartRidingVehicle(null, null));
        assertTrue(module.isImmuneToTinyBeeConversion(null));
        assertTrue(module.preventsAllDrops(null));
        assertTrue(module.isInvulnerableToDamageSource(null, null));
        assertEquals(Boolean.FALSE, module.interceptHurt(null, null, 100.0f));
        assertFalse(SilenceCreeperModule.isSilenceCreeper(null));
        assertFalse(SilenceCreeperController.isSelfDetonating(null));
    }

    @Test
    void creeperStubModulesPreserveVanillaBehavior() {
        CreeperStubModule stub1 = new CreeperStubModule(CreeperStubModule.STUB_1_ID);
        CreeperStubModule stub2 = new CreeperStubModule(CreeperStubModule.STUB_2_ID);

        for (CreeperStubModule stub : new CreeperStubModule[] {stub1, stub2}) {
            assertTrue(stub.supportsEntityType(EntityType.CREEPER));
            assertFalse(stub.supportsEntityType(EntityType.SKELETON));
            assertFalse(stub.shouldResetVanillaAi());
            assertEquals(1.0f, stub.getWidthScale(null), 1e-6f);
            assertEquals(1.0f, stub.getHeightScale(null), 1e-6f);
            assertEquals(1.0f, stub.getShadowScale(null), 1e-6f);
            assertFalse(stub.isCompletelySilent(null));
            assertFalse(stub.hidesVisualPresence(null));
            assertFalse(stub.passesThroughProjectiles(null));
            assertFalse(stub.isImmuneToAllEffects(null));
            assertFalse(stub.isInvulnerableToDamageSource(null, null));
            assertNull(stub.interceptHurt(null, null, 5.0f));
        }
    }

    @Test
    void detonationRangeWorksOpenAndThroughSolidWallAndCeiling() {
        assertEquals(3.0f, SilenceCreeperMath.EXPLOSION_POWER, 1e-6f);

        // Open space close approach
        assertTrue(SilenceCreeperMath.isWithinDetonationRange(0.5, 1.0, 0.5, 2.0, 0.9, 0.5));
        // Right across a 1-block-thick solid wall (center-to-center = 2.0 <= 2.2)
        assertTrue(SilenceCreeperMath.isWithinDetonationRange(0.5, 1.0, 0.5, 2.5, 0.9, 0.5));
        // Right above a 1-block ceiling (dy = 1.9 <= 2.2)
        assertTrue(SilenceCreeperMath.isWithinDetonationRange(0.5, 1.0, 0.5, 0.5, 2.9, 0.5));
        // Exact boundary 2.2
        assertTrue(SilenceCreeperMath.isWithinDetonationRange(0.0, 1.0, 0.0, 2.2, 1.0, 0.0));
        // Beyond boundary 2.21
        assertFalse(SilenceCreeperMath.isWithinDetonationRange(0.0, 1.0, 0.0, 2.21, 1.0, 0.0));
        // Spawn command distance (~4.0 blocks) safely outside trigger
        assertFalse(SilenceCreeperMath.isWithinDetonationRange(0.0, 1.0, 0.0, 4.0, 1.0, 0.0));
    }

    @Test
    void adaptiveLodScanIntervalsStaggerAndRepathBackoffBehaveCorrectly() {
        assertEquals(1, SilenceCreeperMath.computeScanInterval(0.0));
        assertEquals(1, SilenceCreeperMath.computeScanInterval(64.0));
        assertEquals(3, SilenceCreeperMath.computeScanInterval(64.01));
        assertEquals(3, SilenceCreeperMath.computeScanInterval(576.0));
        assertEquals(10, SilenceCreeperMath.computeScanInterval(576.01));
        assertEquals(10, SilenceCreeperMath.computeScanInterval(Double.POSITIVE_INFINITY));

        for (int id = -5; id < 25; id++) {
            assertEquals(1, SilenceCreeperMath.computeInitialStagger(id, 1));
            int s3 = SilenceCreeperMath.computeInitialStagger(id, 3);
            assertTrue(s3 >= 1 && s3 <= 3, "Stagger out of [1..3]: " + s3);
            int s10 = SilenceCreeperMath.computeInitialStagger(id, 10);
            assertTrue(s10 >= 1 && s10 <= 10, "Stagger out of [1..10]: " + s10);
        }

        assertEquals(4, SilenceCreeperMath.computeRepathInterval(16.0));
        assertEquals(4, SilenceCreeperMath.computeRepathInterval(36.0));
        assertEquals(10, SilenceCreeperMath.computeRepathInterval(36.1));
        assertEquals(10, SilenceCreeperMath.computeRepathInterval(144.0));
        assertEquals(20, SilenceCreeperMath.computeRepathInterval(144.1));

        assertEquals(20, SilenceCreeperMath.nextFailedRepathBackoff(0));
        assertEquals(40, SilenceCreeperMath.nextFailedRepathBackoff(20));
        assertEquals(40, SilenceCreeperMath.nextFailedRepathBackoff(40));
    }
}
