package io.github.volodimirroskosnij.isdeath.client.render.cat.freak;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatMath;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatPhase;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cat;

/**
 * Pure Blaze3D client helper that turns any grabbed {@link LivingEntity} completely sideways
 * ({@code 90°}) across the Freak Cat's outstretched paws, stretches it under ripping tension,
 * and splits it cleanly into two separated halves flying apart on the snap frame (100% macOS
 * OpenGL Core Profile compatible — zero legacy clip planes).
 */
public final class FreakCatVictimRenderHelper {

    public static final float TARGET_PAW_CENTER_OFFSET_Y = 0.35f;
    public static final float SPLIT_HALF_TILT_DEG = 18.0f;
    public static final float FALLBACK_HALF_LENGTH_SCALE = 0.54f;
    public static final float DISTINCT_HALF_LENGTH_SCALE = 0.94f;

    private static final Set<String> UPPER_PART_NAMES = Set.of(
            "head", "hat", "body", "right_arm", "left_arm",
            "shoulders", "center_head", "right_head", "left_head", "neck", "torso"
    );

    private static final Set<String> LOWER_PART_NAMES = Set.of(
            "right_leg", "left_leg", "right_hind_leg", "left_hind_leg",
            "right_front_leg", "left_front_leg", "tail", "ribcage"
    );

    private FreakCatVictimRenderHelper() {
    }

    /**
     * Applies smooth sideways rotation, paw-height centering, tension jitter, and progressive
     * body-length stretch during {@code RISING}, {@code GRABBING}, and pre-snap {@code RIPPING}.
     */
    public static void applyGrabbedPose(
            LivingEntity victim,
            Cat grabber,
            FreakCatPhase phase,
            float progress,
            float partialTick,
            PoseStack poseStack
    ) {
        float catYaw = Mth.rotLerp(partialTick, grabber.yBodyRotO, grabber.yBodyRot);
        float centerY = computeVictimCenterY(victim.getBbHeight());
        float rollDeg = FreakCatMath.computeVictimSidewaysRollDeg(phase, progress);
        float rollFrac = Mth.clamp(rollDeg / 90.0f, 0.0f, 1.0f);
        float targetCenterY = Mth.lerp(rollFrac, centerY, TARGET_PAW_CENTER_OFFSET_Y);

        float stretch = FreakCatMath.computeVictimTensionStretch(phase, progress);
        float waistScale = computeWaistScale(stretch);
        float jitter = computeTensionJitter(victim.tickCount + partialTick, phase, progress);

        poseStack.translate(0.0, targetCenterY + jitter, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(-catYaw));
        poseStack.mulPose(Axis.ZP.rotationDegrees(rollDeg));
        poseStack.scale(waistScale, stretch, waistScale);
        poseStack.mulPose(Axis.YP.rotationDegrees(catYaw));
        poseStack.translate(0.0, -centerY, 0.0);
    }

    /**
     * Applies the sideways split-in-half transform for either the upper/head half (pulled toward
     * the Freak Cat's right paw, {@code -X}) or the lower/legs half (pulled toward the Freak Cat's
     * left paw, {@code +X}).
     */
    public static void applySplitHalfPose(
            LivingEntity victim,
            Cat grabber,
            float progress,
            float partialTick,
            PoseStack poseStack,
            boolean upperHalf,
            boolean hasDistinctHalfParts
    ) {
        float catYaw = Mth.rotLerp(partialTick, grabber.yBodyRotO, grabber.yBodyRot);
        float centerY = computeVictimCenterY(victim.getBbHeight());
        float splitT = computeSplitNormalizedT(progress);
        float splitOffset = (float) FreakCatMath.computeSplitHalfOffsetBlocks(progress);

        float localSplitX = upperHalf ? -splitOffset : splitOffset;
        float localLiftY = 0.08f * splitT;
        float rollDeg = 90.0f + (upperHalf ? SPLIT_HALF_TILT_DEG : -SPLIT_HALF_TILT_DEG) * splitT;
        float lengthScale = hasDistinctHalfParts ? DISTINCT_HALF_LENGTH_SCALE : FALLBACK_HALF_LENGTH_SCALE;

        poseStack.translate(0.0, TARGET_PAW_CENTER_OFFSET_Y + localLiftY, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(-catYaw));
        poseStack.translate(localSplitX, 0.0f, 0.0f);
        poseStack.mulPose(Axis.ZP.rotationDegrees(rollDeg));
        poseStack.scale(1.0f, lengthScale, 1.0f);
        poseStack.mulPose(Axis.YP.rotationDegrees(catYaw));
        poseStack.translate(0.0, -centerY, 0.0);
    }

    /**
     * Temporarily hides either the lower half or upper half {@link ModelPart}s on supported
     * {@link HumanoidModel} / {@link PlayerModel} / {@link HierarchicalModel} instances so the
     * victim visually tears into distinct head+torso vs legs halves. Always invoke
     * {@link PartVisibilitySnapshot#restore()} inside a {@code finally} block.
     */
    public static PartVisibilitySnapshot hidePartsForSplitHalf(EntityModel<?> model, boolean upperHalf) {
        if (model instanceof HumanoidModel<?> hm) {
            List<SavedVisibility> saved = new ArrayList<>(10);
            if (upperHalf) {
                hidePart(hm.leftLeg, saved);
                hidePart(hm.rightLeg, saved);
                if (hm instanceof PlayerModel<?> pm) {
                    hidePart(pm.leftPants, saved);
                    hidePart(pm.rightPants, saved);
                }
            } else {
                hidePart(hm.head, saved);
                hidePart(hm.hat, saved);
                hidePart(hm.body, saved);
                hidePart(hm.leftArm, saved);
                hidePart(hm.rightArm, saved);
                if (hm instanceof PlayerModel<?> pm) {
                    hidePart(pm.jacket, saved);
                    hidePart(pm.leftSleeve, saved);
                    hidePart(pm.rightSleeve, saved);
                }
            }
            return new PartVisibilitySnapshot(saved, true);
        }

        if (model instanceof HierarchicalModel<?> hierarchical) {
            ModelPart root = hierarchical.root();
            ModelPart container = root.hasChild("bone") ? root.getChild("bone") : root;
            List<ModelPart> upperParts = collectNamedChildren(container, UPPER_PART_NAMES);
            List<ModelPart> lowerParts = collectNamedChildren(container, LOWER_PART_NAMES);
            if (!upperParts.isEmpty() && !lowerParts.isEmpty()) {
                List<ModelPart> toHide = upperHalf ? lowerParts : upperParts;
                List<SavedVisibility> saved = new ArrayList<>(toHide.size());
                for (ModelPart part : toHide) {
                    hidePart(part, saved);
                }
                return new PartVisibilitySnapshot(saved, true);
            }
        }

        return PartVisibilitySnapshot.EMPTY;
    }

    public static float computeVictimCenterY(float bbHeight) {
        return Mth.clamp(bbHeight, 0.6f, 2.8f) * 0.5f;
    }

    public static float computeWaistScale(float stretch) {
        float maxExtra = Math.max(0.01f, FreakCatMath.MAX_TENSION_STRETCH - 1.0f);
        float ratio = Mth.clamp((stretch - 1.0f) / maxExtra, 0.0f, 1.0f);
        return 1.0f - 0.16f * ratio;
    }

    public static float computeSplitNormalizedT(float progress) {
        if (progress < FreakCatMath.RIP_SNAP_PROGRESS) {
            return 0.0f;
        }
        return Mth.clamp(
                (progress - FreakCatMath.RIP_SNAP_PROGRESS) / (1.0f - FreakCatMath.RIP_SNAP_PROGRESS),
                0.0f,
                1.0f
        );
    }

    public static float computeTensionJitter(float ageInTicks, FreakCatPhase phase, float progress) {
        if (phase == FreakCatPhase.RISING) {
            return Mth.sin(ageInTicks * 2.2f) * 0.012f;
        }
        if (phase == FreakCatPhase.APPROACHING) {
            return progress > FreakCatMath.APPROACH_GRAB_PROGRESS
                    ? Mth.sin(ageInTicks * 2.8f) * 0.018f
                    : Mth.sin(ageInTicks * 2.5f) * 0.012f;
        }
        if (phase == FreakCatPhase.FLIPPING) {
            return Mth.sin(ageInTicks * 3.2f) * 0.02f;
        }
        if (phase == FreakCatPhase.RIPPING && progress < FreakCatMath.RIP_SNAP_PROGRESS) {
            float tension = Mth.clamp(progress / FreakCatMath.RIP_SNAP_PROGRESS, 0.0f, 1.0f);
            return Mth.sin(ageInTicks * 5.8f) * (0.018f + 0.042f * tension);
        }
        return 0.0f;
    }

    private static List<ModelPart> collectNamedChildren(ModelPart parent, Set<String> names) {
        List<ModelPart> found = new ArrayList<>();
        for (String name : names) {
            if (parent.hasChild(name)) {
                found.add(parent.getChild(name));
            }
        }
        return found;
    }

    private static void hidePart(ModelPart part, List<SavedVisibility> saved) {
        if (part != null) {
            saved.add(new SavedVisibility(part, part.visible));
            part.visible = false;
        }
    }

    private record SavedVisibility(ModelPart part, boolean previousVisible) {
    }

    public static final class PartVisibilitySnapshot {

        public static final PartVisibilitySnapshot EMPTY = new PartVisibilitySnapshot(List.of(), false);

        private final List<SavedVisibility> saved;
        private final boolean distinctHalfParts;

        private PartVisibilitySnapshot(List<SavedVisibility> saved, boolean distinctHalfParts) {
            this.saved = saved;
            this.distinctHalfParts = distinctHalfParts;
        }

        public boolean hasDistinctHalfParts() {
            return this.distinctHalfParts;
        }

        public void restore() {
            for (SavedVisibility entry : this.saved) {
                entry.part.visible = entry.previousVisible;
            }
        }
    }
}
