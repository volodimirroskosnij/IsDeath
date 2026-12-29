package io.github.volodimirroskosnij.isdeath.client.render.chicken.magnet;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.EquipmentSlot;

/**
 * Player render layer that perches the dedicated head-seated 3D {@code magnet} Chicken model
 * cleanly on top of the player's skull or helmet without occupying armor or passenger slots.
 */
public final class MagnetHeadFeatureRenderer
        extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    private final MagnetHeadGeoRenderer geoRenderer = new MagnetHeadGeoRenderer();
    private final MagnetHeadGeoAnimatable animatable = new MagnetHeadGeoAnimatable();

    public MagnetHeadFeatureRenderer(
            RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent
    ) {
        super(parent);
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            AbstractClientPlayer player,
            float limbSwing,
            float limbSwingAmount,
            float partialTick,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        if (!MagnetClientState.hasAnyHeadVisuals() || player.isInvisible() || player.isSpectator()) {
            return;
        }
        MagnetClientState.HeadVisual visual = MagnetClientState.getHeadVisual(player.getId());
        if (visual == null) {
            return;
        }

        // Alternate lively alert pose when player sprints/moves briskly or periodically every ~6s
        boolean movingFast = player.isSprinting() || limbSwingAmount > 0.35f;
        boolean periodicAlert = (player.tickCount % 120) >= 92;
        this.animatable.updateRenderContext(
                visual.pole(),
                visual.charged(),
                movingFast || periodicAlert,
                ageInTicks
        );

        boolean hasHelmet = !player.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
        poseStack.pushPose();
        getParentModel().getHead().translateAndRotate(poseStack);
        // Top of player head cube is -0.50 blocks in EntityModel (+Y down); lift slightly above helmet
        poseStack.translate(0.0f, hasHelmet ? -0.56f : -0.50f, 0.0f);
        // Rotate 180 deg around Z: maps GeckoLib +Y up to EntityModel -Y up while keeping -Z forward!
        poseStack.mulPose(Axis.ZP.rotationDegrees(180.0f));

        RenderType renderType = RenderType.entityCutoutNoCull(
                MagnetChickenRendererSupport.getTexture(visual.pole()));
        this.geoRenderer.render(
                poseStack,
                this.animatable,
                bufferSource,
                renderType,
                bufferSource.getBuffer(renderType),
                packedLight
        );
        poseStack.popPose();
    }
}
