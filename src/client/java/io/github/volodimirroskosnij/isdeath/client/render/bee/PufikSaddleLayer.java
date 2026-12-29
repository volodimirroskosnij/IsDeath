package io.github.volodimirroskosnij.isdeath.client.render.bee;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.client.mixin.BeeModelAccessor;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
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
 * Renders a 3D leather saddle welded directly to {@link BeeModel}'s animated {@code bone}
 * whenever a {@link PufikBeeModule} has a saddle equipped.
 */
public final class PufikSaddleLayer extends RenderLayer<Bee, BeeModel<Bee>> {

    public static final ResourceLocation SADDLE_TEXTURE =
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/bee/pufik_saddle.png");

    private final ModelPart saddleRoot;

    public PufikSaddleLayer(RenderLayerParent<Bee, BeeModel<Bee>> parent) {
        super(parent);
        this.saddleRoot = createSaddleLayer().bakeRoot();
    }

    public static LayerDefinition createSaddleLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Leather belly girth strap wrapping around the bee body (7x7x10 at [-3.5, -4, -5])
        root.addOrReplaceChild(
                "girth_strap",
                CubeListBuilder.create()
                        .texOffs(0, 0)
                        .addBox(-3.5f, -4.0f, -1.5f, 7.0f, 7.0f, 3.0f, new CubeDeformation(0.22f)),
                PartPose.ZERO
        );

        // Padded leather saddle cushion sitting flush on Pufik's back (top at 14.25px = 2.4375 blocks at 4x)
        root.addOrReplaceChild(
                "seat_cushion",
                CubeListBuilder.create()
                        .texOffs(0, 12)
                        .addBox(-3.0f, -4.65f, -2.5f, 6.0f, 1.0f, 5.0f, new CubeDeformation(0.10f)),
                PartPose.ZERO
        );

        // Low front pommel rim positioned forward so seated knees rest cleanly over the cushion
        root.addOrReplaceChild(
                "pommel",
                CubeListBuilder.create()
                        .texOffs(24, 0)
                        .addBox(-2.5f, -5.15f, -3.2f, 5.0f, 1.0f, 1.0f, new CubeDeformation(0.05f)),
                PartPose.ZERO
        );

        // Rear cantle backrest supporting the rider's lower back
        root.addOrReplaceChild(
                "cantle",
                CubeListBuilder.create()
                        .texOffs(24, 4)
                        .addBox(-2.5f, -5.55f, 2.0f, 5.0f, 1.0f, 1.0f, new CubeDeformation(0.05f)),
                PartPose.ZERO
        );

        // Left & right saddle flaps with brass stirrup detail
        root.addOrReplaceChild(
                "left_flap",
                CubeListBuilder.create()
                        .texOffs(24, 10)
                        .addBox(3.35f, -3.6f, -1.5f, 1.0f, 4.0f, 3.0f),
                PartPose.ZERO
        );
        root.addOrReplaceChild(
                "right_flap",
                CubeListBuilder.create()
                        .texOffs(24, 10)
                        .addBox(-4.35f, -3.6f, -1.5f, 1.0f, 4.0f, 3.0f),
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
                || !PufikBeeModule.ID.equals(data.isdeath$getVisualModuleId())
                || (data.isdeath$getActionFlags() & PufikBeeModule.ACTION_FLAG_SADDLED) == 0) {
            return;
        }
        poseStack.pushPose();
        ((BeeModelAccessor) this.getParentModel()).isdeath$getBone().translateAndRotate(poseStack);
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(SADDLE_TEXTURE));
        int overlay = LivingEntityRenderer.getOverlayCoords(bee, 0.0f);
        this.saddleRoot.render(poseStack, consumer, packedLight, overlay);
        poseStack.popPose();
    }
}
