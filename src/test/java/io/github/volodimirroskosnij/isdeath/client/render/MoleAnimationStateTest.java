package io.github.volodimirroskosnij.isdeath.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleRendererSupport.AnimationAction;
import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleRendererSupport.LocomotionState;
import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleZombieGeoAnimatable;
import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleZombieGeoModel;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import software.bernie.geckolib.core.animation.AnimatableManager;

/**
 * Exhaustive state-machine, priority truth-table, multi-tick combat transition, flag-bitmask,
 * head-clamping, UUID texture distribution, and GeckoLib controller contract tests for Mole Zombie.
 */
class MoleAnimationStateTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @TestFactory
    Stream<DynamicTest> exhaustive64StateActionPriorityTruthTable() {
        List<DynamicTest> tests = new ArrayList<>(64);
        boolean[] bools = {false, true};
        for (boolean climb : bools) {
            for (boolean mining : bools) {
                for (boolean swing : bools) {
                    for (boolean atkPlaying : bools) {
                        for (boolean aggressive : bools) {
                            for (boolean moving : bools) {
                                String label = String.format(
                                        "climb=%b,mine=%b,swing=%b,atkRun=%b,aggro=%b,move=%b",
                                        climb, mining, swing, atkPlaying, aggressive, moving);
                                tests.add(DynamicTest.dynamicTest(label, () -> {
                                    AnimationAction actual = MoleRendererSupport.resolveEffectiveAction(
                                            climb, mining, swing, atkPlaying, aggressive, moving);
                                    AnimationAction expected;
                                    if (climb) {
                                        expected = AnimationAction.CLIMB;
                                    } else if (mining) {
                                        expected = AnimationAction.MINING;
                                    } else if (swing) {
                                        expected = atkPlaying
                                                ? AnimationAction.ATTACK_CONTINUE
                                                : AnimationAction.ATTACK_START;
                                    } else if (atkPlaying) {
                                        expected = AnimationAction.ATTACK_CONTINUE;
                                    } else if (moving && aggressive) {
                                        expected = AnimationAction.CHASE;
                                    } else if (moving) {
                                        expected = AnimationAction.WALK;
                                    } else {
                                        expected = AnimationAction.IDLE;
                                    }
                                    assertEquals(expected, actual, "Priority mismatch for " + label);
                                }));
                            }
                        }
                    }
                }
            }
        }
        return tests.stream();
    }

    @TestFactory
    Stream<DynamicTest> exhaustive16StateLocomotionTruthTable() {
        List<DynamicTest> tests = new ArrayList<>(16);
        boolean[] bools = {false, true};
        for (boolean climb : bools) {
            for (boolean mining : bools) {
                for (boolean aggressive : bools) {
                    for (boolean moving : bools) {
                        String label = String.format("loco:climb=%b,mine=%b,aggro=%b,move=%b",
                                climb, mining, aggressive, moving);
                        tests.add(DynamicTest.dynamicTest(label, () -> {
                            LocomotionState actual = MoleRendererSupport.resolveLocomotionState(
                                    climb, mining, aggressive, moving);
                            LocomotionState expected = climb ? LocomotionState.CLIMB
                                    : mining ? LocomotionState.MINING
                                    : (moving && aggressive) ? LocomotionState.CHASE
                                    : moving ? LocomotionState.WALK
                                    : LocomotionState.IDLE;
                            assertEquals(expected, actual);
                        }));
                    }
                }
            }
        }
        return tests.stream();
    }

    @Test
    void actionFlagsBitmaskIsolationAcrossAll256ByteValues() {
        for (int b = 0; b <= 255; b++) {
            byte flags = (byte) b;
            boolean expectedMining = (b & MoleModule.ACTION_FLAG_MINING) != 0;
            assertEquals(expectedMining, MoleRendererSupport.isMiningFlags(flags),
                    "Bit 0 mining mismatch for byte " + b);
            assertEquals(!expectedMining, MoleRendererSupport.isMeleeAttacking(true, flags),
                    "Mining must suppress melee swing detection for byte " + b);
            assertFalse(MoleRendererSupport.isMeleeAttacking(false, flags),
                    "Non-swinging entity must never report melee attacking");
        }
    }

    @Test
    void multiTickCombatAttackSequencePlaysCompletelyAndRepeatsCleanly() {
        // Simulate 60 ticks of standing face-to-face combat with hits at tick 5, 25, 45
        // Vanilla swing lasts 6 ticks; Mole attack animation lasts 9 ticks (0.44s)
        int attackTicksLeft = 0;
        int attackStarts = 0;

        for (int tick = 0; tick < 60; tick++) {
            boolean swinging = (tick >= 5 && tick < 11)
                    || (tick >= 25 && tick < 31)
                    || (tick >= 45 && tick < 51);
            boolean attackCurrentlyPlaying = attackTicksLeft > 0;
            AnimationAction action = MoleRendererSupport.resolveEffectiveAction(
                    false, false, swinging, attackCurrentlyPlaying, true, false);

            if (action == AnimationAction.ATTACK_START) {
                attackStarts++;
                attackTicksLeft = 9;
            }
            if (tick == 5 || tick == 25 || tick == 45) {
                assertEquals(AnimationAction.ATTACK_START, action, "Expected fresh attack start at tick " + tick);
            } else if ((tick > 5 && tick < 14) || (tick > 25 && tick < 34) || (tick > 45 && tick < 54)) {
                assertEquals(AnimationAction.ATTACK_CONTINUE, action,
                        "Attack must finish smoothly even after swinging turns false at tick " + tick);
            } else {
                assertEquals(AnimationAction.IDLE, action, "Expected return to IDLE between hits at tick " + tick);
            }
            if (attackTicksLeft > 0) {
                attackTicksLeft--;
            }
        }
        assertEquals(3, attackStarts, "Expected exactly 3 attack starts over 3 hits");
    }

    @Test
    void chaseIntoAttackIntoChaseAndImmediateInterruptionByLadderOrMining() {
        // Running chase
        assertEquals(AnimationAction.CHASE,
                MoleRendererSupport.resolveEffectiveAction(false, false, false, false, true, true));
        // Hit lands while chasing
        assertEquals(AnimationAction.ATTACK_START,
                MoleRendererSupport.resolveEffectiveAction(false, false, true, false, true, true));
        // Mid-attack follow-through
        assertEquals(AnimationAction.ATTACK_CONTINUE,
                MoleRendererSupport.resolveEffectiveAction(false, false, false, true, true, true));
        // Ladder immediately interrupts attack
        assertEquals(AnimationAction.CLIMB,
                MoleRendererSupport.resolveEffectiveAction(true, false, true, true, true, true));
        // Mining immediately interrupts attack
        assertEquals(AnimationAction.MINING,
                MoleRendererSupport.resolveEffectiveAction(false, true, true, true, true, true));
        // After attack completes, resumes chase
        assertEquals(AnimationAction.CHASE,
                MoleRendererSupport.resolveEffectiveAction(false, false, false, false, true, true));
    }

    @Test
    void movingThresholdCombinesControllerFlagAndLimbSwingAmount() {
        assertFalse(MoleRendererSupport.isEffectivelyMoving(false, 0.0f));
        assertFalse(MoleRendererSupport.isEffectivelyMoving(false, 0.079f));
        assertFalse(MoleRendererSupport.isEffectivelyMoving(false, MoleRendererSupport.MOVING_LIMB_THRESHOLD));
        assertTrue(MoleRendererSupport.isEffectivelyMoving(false, 0.081f));
        assertTrue(MoleRendererSupport.isEffectivelyMoving(false, 0.5f));
        assertTrue(MoleRendererSupport.isEffectivelyMoving(true, 0.0f));
    }

    @Test
    void headYawAndPitchClampingEnforcesBounds() {
        for (float deg = -360.0f; deg <= 360.0f; deg += 7.5f) {
            float yaw = MoleRendererSupport.clampHeadYaw(deg);
            float pitch = MoleRendererSupport.clampHeadPitch(deg);
            assertTrue(yaw >= -MoleRendererSupport.MAX_HEAD_YAW_DEGREES
                    && yaw <= MoleRendererSupport.MAX_HEAD_YAW_DEGREES);
            assertTrue(pitch >= -MoleRendererSupport.MAX_HEAD_PITCH_DEGREES
                    && pitch <= MoleRendererSupport.MAX_HEAD_PITCH_DEGREES);
        }
        assertEquals(-45.0f, MoleRendererSupport.clampHeadYaw(-120.0f), 1e-6f);
        assertEquals(45.0f, MoleRendererSupport.clampHeadYaw(120.0f), 1e-6f);
        assertEquals(-35.0f, MoleRendererSupport.clampHeadPitch(-90.0f), 1e-6f);
        assertEquals(35.0f, MoleRendererSupport.clampHeadPitch(90.0f), 1e-6f);
    }

    @Test
    void deterministicUuidTextureSelectionCoversAllThreeVariantsEvenly() {
        assertEquals(3, MoleRendererSupport.getTextureVariantCount());
        Map<ResourceLocation, Integer> counts = new HashMap<>();
        int total = 12_000;
        for (int i = 0; i < total; i++) {
            UUID uuid = new UUID(i * 6364136223846793005L + 1442695040888963407L,
                    i * 2862933555777941757L + 3037000493L);
            ResourceLocation tex = MoleRendererSupport.getTextureForUuid(uuid);
            assertEquals(tex, MoleRendererSupport.getTextureForUuid(uuid), "Texture selection must be deterministic");
            counts.merge(tex, 1, Integer::sum);
        }
        // Extreme UUID edge cases must not throw or produce negative indices
        assertNotNull(MoleRendererSupport.getTextureForUuid(new UUID(Long.MIN_VALUE, 0L)));
        assertNotNull(MoleRendererSupport.getTextureForUuid(new UUID(0L, Long.MIN_VALUE)));
        assertNotNull(MoleRendererSupport.getTextureForUuid(new UUID(Long.MAX_VALUE, Long.MAX_VALUE)));

        assertEquals(3, counts.size(), "All 3 Undead Miner outfit skins must be reachable");
        for (Map.Entry<ResourceLocation, Integer> entry : counts.entrySet()) {
            double share = (double) entry.getValue() / total;
            assertTrue(share >= 0.30 && share <= 0.37,
                    "Unexpected skew for " + entry.getKey() + ": share=" + share);
        }
    }

    @Test
    void geckoLibAnimatableAndModelContractMatchOnDiskResources() {
        MoleZombieGeoAnimatable animatable = new MoleZombieGeoAnimatable();
        assertEquals(EntityType.ZOMBIE, animatable.getReplacingEntityType());
        assertNotNull(animatable.getAnimatableInstanceCache());

        AnimatableManager<MoleZombieGeoAnimatable> manager = new AnimatableManager<>(animatable);
        assertEquals(1, manager.getAnimationControllers().size(),
                "Mole must use a single unified controller for pop-free transitions");
        assertTrue(manager.getAnimationControllers().containsKey("mole_main"));

        MoleZombieGeoModel model = new MoleZombieGeoModel();
        Path assetsRoot = Path.of("src/client/resources/assets/isdeath");
        assertTrue(Files.isRegularFile(assetsRoot.resolve(model.getModelResource(animatable).getPath())));
        assertTrue(Files.isRegularFile(assetsRoot.resolve(model.getAnimationResource(animatable).getPath())));
        assertTrue(Files.isRegularFile(assetsRoot.resolve(model.getTextureResource(animatable).getPath())));
        assertTrue(Files.isRegularFile(assetsRoot.resolve(MoleRendererSupport.HEADLAMP_GLOW_TEXTURE.getPath())));
        assertFalse(MoleRendererSupport.isMole(null));
    }
}
