package io.github.volodimirroskosnij.isdeath.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze.KamikazeCamelGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze.KamikazeCamelGeoModel;
import io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze.KamikazeRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze.KamikazeRendererSupport.VisualState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import software.bernie.geckolib.core.animation.AnimatableManager;

/**
 * Exhaustive state-machine truth-table, visual lifecycle, head-clamping, and GeckoLib controller
 * contract tests for Kamikaze Camel.
 */
class KamikazeAnimationStateTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @TestFactory
    Stream<DynamicTest> exhaustive8StateVisualPriorityTruthTable() {
        List<DynamicTest> tests = new ArrayList<>(8);
        boolean[] bools = {false, true};
        for (boolean sitting : bools) {
            for (boolean dashing : bools) {
                for (boolean onGround : bools) {
                    String label = String.format("sit=%b,dash=%b,ground=%b", sitting, dashing, onGround);
                    tests.add(DynamicTest.dynamicTest(label, () -> {
                        VisualState actual = KamikazeRendererSupport.resolveVisualState(sitting, dashing, onGround);
                        VisualState expected;
                        if (sitting && !dashing) {
                            expected = VisualState.SLEEP;
                        } else if (dashing || !onGround) {
                            expected = VisualState.FLIGHT;
                        } else {
                            expected = VisualState.ANGER;
                        }
                        assertEquals(expected, actual, "Unexpected Kamikaze VisualState for " + label);
                    }));
                }
            }
        }
        return tests.stream();
    }

    @Test
    void fullCombatVisualLifecycleSleepToAngerToFlightAndRelanding() {
        // 1. Spawned sleeping on ground
        assertEquals(VisualState.SLEEP, KamikazeRendererSupport.resolveVisualState(true, false, true));
        // 2. Wakes up on ground right before jump impulse
        assertEquals(VisualState.ANGER, KamikazeRendererSupport.resolveVisualState(false, false, true));
        // 3. Exact launch tick (dashing turns true even if sitting hasn't synced off yet)
        assertEquals(VisualState.FLIGHT, KamikazeRendererSupport.resolveVisualState(true, true, true));
        // 4. Flat-dash straight flight or ballistic airborne arc
        assertEquals(VisualState.FLIGHT, KamikazeRendererSupport.resolveVisualState(false, true, false));
        assertEquals(VisualState.FLIGHT, KamikazeRendererSupport.resolveVisualState(false, false, false));
        // 5. Lands without detonating yet -> stays ANGER while waiting for re-leap
        assertEquals(VisualState.ANGER, KamikazeRendererSupport.resolveVisualState(false, false, true));
        // 6. Re-leaps toward dodging player -> back into FLIGHT
        assertEquals(VisualState.FLIGHT, KamikazeRendererSupport.resolveVisualState(false, true, false));
    }

    @Test
    void headYawTrackingDisabledDuringSleepAndClampedWhenAwake() {
        assertFalse(KamikazeRendererSupport.shouldApplyHeadYaw(VisualState.SLEEP));
        assertTrue(KamikazeRendererSupport.shouldApplyHeadYaw(VisualState.ANGER));
        assertTrue(KamikazeRendererSupport.shouldApplyHeadYaw(VisualState.FLIGHT));

        for (float deg = -360.0f; deg <= 360.0f; deg += 5.0f) {
            float clamped = KamikazeRendererSupport.clampHeadYaw(deg);
            assertTrue(clamped >= -KamikazeRendererSupport.MAX_HEAD_YAW_DEGREES
                    && clamped <= KamikazeRendererSupport.MAX_HEAD_YAW_DEGREES);
        }
        assertEquals(-35.0f, KamikazeRendererSupport.clampHeadYaw(-100.0f), 1e-6f);
        assertEquals(35.0f, KamikazeRendererSupport.clampHeadYaw(100.0f), 1e-6f);
    }

    @Test
    void geckoLibAnimatableAndModelContractMatchOnDiskResources() {
        KamikazeCamelGeoAnimatable animatable = new KamikazeCamelGeoAnimatable();
        assertEquals(EntityType.CAMEL, animatable.getReplacingEntityType());
        assertNotNull(animatable.getAnimatableInstanceCache());

        AnimatableManager<KamikazeCamelGeoAnimatable> manager = new AnimatableManager<>(animatable);
        assertEquals(1, manager.getAnimationControllers().size());
        assertTrue(manager.getAnimationControllers().containsKey("kamikaze_main"));

        KamikazeCamelGeoModel model = new KamikazeCamelGeoModel();
        Path assetsRoot = Path.of("src/client/resources/assets/isdeath");
        assertTrue(Files.isRegularFile(assetsRoot.resolve(model.getModelResource(animatable).getPath())));
        assertTrue(Files.isRegularFile(assetsRoot.resolve(model.getAnimationResource(animatable).getPath())));
        assertTrue(Files.isRegularFile(assetsRoot.resolve(model.getTextureResource(animatable).getPath())));
        assertFalse(KamikazeRendererSupport.isKamikaze(null));
    }
}
