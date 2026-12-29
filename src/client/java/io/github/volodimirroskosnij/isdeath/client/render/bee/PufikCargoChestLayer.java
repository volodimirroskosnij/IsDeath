package io.github.volodimirroskosnij.isdeath.client.render.bee;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.client.mixin.BeeModelAccessor;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikCargoHelper;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikChestSide;
import java.util.WeakHashMap;
import net.minecraft.client.model.BeeModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.Bee;

/**
 * Renders compact, wing-safe 3D wooden cargo chests strapped to the lower flanks of
 * {@link BeeModel}'s animated {@code bone} for {@link PufikBeeModule}:
 * 1 chest per flank renders centered; 2 chests merge into a compact unified double chest;
 * each chest features a hinged top lid + clasp that smoothly animates open and closed.
 */
public final class PufikCargoChestLayer extends RenderLayer<Bee, BeeModel<Bee>> {

    public static final ResourceLocation CHEST_TEXTURE =
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/bee/pufik_cargo_chest.png");

    private static final class LidAnimState {
        float leftProgress;
        float rightProgress;
        float lastAgeInTicks = -1.0f;
    }

    private final ModelPart leftSingle;
    private final ModelPart leftSingleLid;
    private final ModelPart leftDouble;
    private final ModelPart leftDoubleLid;
    private final ModelPart rightSingle;
    private final ModelPart rightSingleLid;
    private final ModelPart rightDouble;
    private final ModelPart rightDoubleLid;
    private final WeakHashMap<Bee, LidAnimState> lidStates = new WeakHashMap<>();

    public PufikCargoChestLayer(RenderLayerParent<Bee, BeeModel<Bee>> parent) {
        super(parent);
        ModelPart root = createCargoLayer().bakeRoot();
        this.leftSingle = root.getChild("left_single");
        this.leftSingleLid = this.leftSingle.getChild("lid");
        this.leftDouble = root.getChild("left_double");
        this.leftDoubleLid = this.leftDouble.getChild("lid");
        this.rightSingle = root.getChild("right_single");
        this.rightSingleLid = this.rightSingle.getChild("lid");
        this.rightDouble = root.getChild("right_double");
        this.rightDoubleLid = this.rightDouble.getChild("lid");
    }

    public static LayerDefinition createCargoLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        float innerX = PufikCargoHelper.MODEL_CHEST_INNER_X;
        float depthX = PufikCargoHelper.MODEL_CHEST_DEPTH_X;
        float hingeY = PufikCargoHelper.MODEL_CHEST_TOP_Y + PufikCargoHelper.MODEL_CHEST_LID_HEIGHT_Y;
        CubeDeformation lidDeform = new CubeDeformation(0.0f, -0.15f, 0.0f);
        CubeDeformation singleLatchDeform = new CubeDeformation(-0.28f);
        CubeDeformation doubleLatchDeform = new CubeDeformation(-0.28f, -0.28f, -0.35f);
        CubeDeformation strapDeform = new CubeDeformation(-0.25f);

        // Left flank (+X in BeeModel space): compact centered single chest (below flapping wings!)
        PartDefinition leftSingle = root.addOrReplaceChild("left_single", CubeListBuilder.create(), PartPose.ZERO);
        leftSingle.addOrReplaceChild(
                "base",
                CubeListBuilder.create()
                        .texOffs(0, 0)
                        .addBox(innerX, hingeY, -1.5f, depthX, 2.0f, 3.0f)
                        .texOffs(28, 0)
                        .addBox(innerX - 0.1f, hingeY + 1.85f, -0.5f, depthX, 1.0f, 1.0f, strapDeform),
                PartPose.ZERO
        );
        PartDefinition leftSingleLid = leftSingle.addOrReplaceChild(
                "lid",
                CubeListBuilder.create()
                        .texOffs(0, 6)
                        .addBox(0.0f, -0.85f, -1.5f, depthX, 1.0f, 3.0f, lidDeform),
                PartPose.offset(innerX, hingeY, 0.0f)
        );
        leftSingleLid.addOrReplaceChild(
                "latch",
                CubeListBuilder.create()
                        .texOffs(20, 0)
                        .addBox(depthX - 0.15f, -0.45f, -0.5f, 1.0f, 1.0f, 1.0f, singleLatchDeform),
                PartPose.ZERO
        );

        // Left flank (+X): compact merged double chest (2 chests)
        PartDefinition leftDouble = root.addOrReplaceChild("left_double", CubeListBuilder.create(), PartPose.ZERO);
        leftDouble.addOrReplaceChild(
                "base",
                CubeListBuilder.create()
                        .texOffs(0, 12)
                        .addBox(innerX, hingeY, -3.0f, depthX, 2.0f, 6.0f)
                        .texOffs(28, 0)
                        .addBox(innerX - 0.1f, hingeY + 1.85f, -2.0f, depthX, 1.0f, 1.0f, strapDeform)
                        .texOffs(28, 0)
                        .addBox(innerX - 0.1f, hingeY + 1.85f, 1.0f, depthX, 1.0f, 1.0f, strapDeform),
                PartPose.ZERO
        );
        PartDefinition leftDoubleLid = leftDouble.addOrReplaceChild(
                "lid",
                CubeListBuilder.create()
                        .texOffs(0, 21)
                        .addBox(0.0f, -0.85f, -3.0f, depthX, 1.0f, 6.0f, lidDeform),
                PartPose.offset(innerX, hingeY, 0.0f)
        );
        leftDoubleLid.addOrReplaceChild(
                "latch",
                CubeListBuilder.create()
                        .texOffs(20, 4)
                        .addBox(depthX - 0.15f, -0.45f, -1.0f, 1.0f, 1.0f, 2.0f, doubleLatchDeform),
                PartPose.ZERO
        );

        // Right flank (-X in BeeModel space): compact centered single chest
        PartDefinition rightSingle = root.addOrReplaceChild("right_single", CubeListBuilder.create(), PartPose.ZERO);
        rightSingle.addOrReplaceChild(
                "base",
                CubeListBuilder.create()
                        .texOffs(0, 0)
                        .addBox(-(innerX + depthX), hingeY, -1.5f, depthX, 2.0f, 3.0f)
                        .texOffs(28, 0)
                        .addBox(-(innerX + depthX - 0.1f), hingeY + 1.85f, -0.5f, depthX, 1.0f, 1.0f, strapDeform),
                PartPose.ZERO
        );
        PartDefinition rightSingleLid = rightSingle.addOrReplaceChild(
                "lid",
                CubeListBuilder.create()
                        .texOffs(0, 6)
                        .addBox(-depthX, -0.85f, -1.5f, depthX, 1.0f, 3.0f, lidDeform),
                PartPose.offset(-innerX, hingeY, 0.0f)
        );
        rightSingleLid.addOrReplaceChild(
                "latch",
                CubeListBuilder.create()
                        .texOffs(20, 0)
                        .addBox(-(depthX + 0.85f), -0.45f, -0.5f, 1.0f, 1.0f, 1.0f, singleLatchDeform),
                PartPose.ZERO
        );

        // Right flank (-X): compact merged double chest (2 chests)
        PartDefinition rightDouble = root.addOrReplaceChild("right_double", CubeListBuilder.create(), PartPose.ZERO);
        rightDouble.addOrReplaceChild(
                "base",
                CubeListBuilder.create()
                        .texOffs(0, 12)
                        .addBox(-(innerX + depthX), hingeY, -3.0f, depthX, 2.0f, 6.0f)
                        .texOffs(28, 0)
                        .addBox(-(innerX + depthX - 0.1f), hingeY + 1.85f, -2.0f, depthX, 1.0f, 1.0f, strapDeform)
                        .texOffs(28, 0)
                        .addBox(-(innerX + depthX - 0.1f), hingeY + 1.85f, 1.0f, depthX, 1.0f, 1.0f, strapDeform),
                PartPose.ZERO
        );
        PartDefinition rightDoubleLid = rightDouble.addOrReplaceChild(
                "lid",
                CubeListBuilder.create()
                        .texOffs(0, 21)
                        .addBox(-depthX, -0.85f, -3.0f, depthX, 1.0f, 6.0f, lidDeform),
                PartPose.offset(-innerX, hingeY, 0.0f)
        );
        rightDoubleLid.addOrReplaceChild(
                "latch",
                CubeListBuilder.create()
                        .texOffs(20, 4)
                        .addBox(-(depthX + 0.85f), -0.45f, -1.0f, 1.0f, 1.0f, 2.0f, doubleLatchDeform),
                PartPose.ZERO
        );

        return LayerDefinition.create(mesh, 64, 32);
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            Bee bee,
            float limbSwing,
            float limbSwingAmount,
            float partialTick,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        if (bee.isInvisible()
                || !(bee instanceof IsDeathMobData data)
                || !PufikBeeModule.ID.equals(data.isdeath$getVisualModuleId())) {
            return;
        }
        int packed = data.isdeath$getModuleInt();
        int leftChests = PufikCargoHelper.unpackLeftChests(packed);
        int rightChests = PufikCargoHelper.unpackRightChests(packed);
        if (leftChests <= 0 && rightChests <= 0) {
            return;
        }

        byte flags = data.isdeath$getActionFlags();
        boolean leftOpen = leftChests > 0 && (flags & PufikBeeModule.ACTION_FLAG_LEFT_CHEST_OPEN) != 0;
        boolean rightOpen = rightChests > 0 && (flags & PufikBeeModule.ACTION_FLAG_RIGHT_CHEST_OPEN) != 0;

        float leftProgress = 0.0f;
        float rightProgress = 0.0f;
        LidAnimState anim = this.lidStates.get(bee);
        if (anim != null || leftOpen || rightOpen) {
            if (anim == null) {
                anim = new LidAnimState();
                this.lidStates.put(bee, anim);
            }
            float dt = anim.lastAgeInTicks < 0.0f ? 0.0f : Math.max(0.0f, ageInTicks - anim.lastAgeInTicks);
            anim.lastAgeInTicks = ageInTicks;
            anim.leftProgress = PufikCargoHelper.stepLidProgress(anim.leftProgress, leftOpen, dt);
            anim.rightProgress = PufikCargoHelper.stepLidProgress(anim.rightProgress, rightOpen, dt);
            leftProgress = anim.leftProgress;
            rightProgress = anim.rightProgress;
            if (!leftOpen && !rightOpen && leftProgress <= 0.0f && rightProgress <= 0.0f) {
                this.lidStates.remove(bee);
            }
        }

        float leftAngle = PufikCargoHelper.computeLidAngleRadians(leftProgress, PufikChestSide.LEFT);
        float rightAngle = PufikCargoHelper.computeLidAngleRadians(rightProgress, PufikChestSide.RIGHT);

        poseStack.pushPose();
        ((BeeModelAccessor) this.getParentModel()).isdeath$getBone().translateAndRotate(poseStack);
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(CHEST_TEXTURE));
        int overlay = LivingEntityRenderer.getOverlayCoords(bee, 0.0f);

        if (leftChests == 1) {
            this.leftSingleLid.zRot = leftAngle;
            this.leftSingle.render(poseStack, consumer, packedLight, overlay);
        } else if (leftChests >= 2) {
            this.leftDoubleLid.zRot = leftAngle;
            this.leftDouble.render(poseStack, consumer, packedLight, overlay);
        }

        if (rightChests == 1) {
            this.rightSingleLid.zRot = rightAngle;
            this.rightSingle.render(poseStack, consumer, packedLight, overlay);
        } else if (rightChests >= 2) {
            this.rightDoubleLid.zRot = rightAngle;
            this.rightDouble.render(poseStack, consumer, packedLight, overlay);
        }

        poseStack.popPose();
    }
}
