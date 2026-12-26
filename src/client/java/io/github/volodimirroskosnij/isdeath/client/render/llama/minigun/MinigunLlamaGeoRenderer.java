package io.github.volodimirroskosnij.isdeath.client.render.llama.minigun;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.horse.Llama;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;

/**
 * GeckoLib 4 renderer for Minigun Llama with full-bright emissive {@link MinigunLlamaGlowLayer}
 * and smooth 360-degree full-body turret rotation toward its combat target while spinning up or firing.
 */
public final class MinigunLlamaGeoRenderer extends GeoReplacedEntityRenderer<Llama, MinigunLlamaGeoAnimatable> {

    public MinigunLlamaGeoRenderer(EntityRendererProvider.Context renderManager) {
        super(renderManager, new MinigunLlamaGeoModel(), new MinigunLlamaGeoAnimatable());
        this.shadowRadius = 0.7f;
        addRenderLayer(new MinigunLlamaGlowLayer(this));
    }

    @Override
    protected void applyRotations(
            MinigunLlamaGeoAnimatable animatable,
            PoseStack poseStack,
            float ageInTicks,
            float rotationYaw,
            float partialTick
    ) {
        float effectiveYaw = rotationYaw;
        Llama llama = this.currentEntity;
        if (llama instanceof IsDeathMobData data
                && MinigunLlamaRendererSupport.shouldSpinFullBodyWithHead(data.isdeath$getActionFlags())) {
            // Rotate the ENTIRE body seamlessly with head yaw while aiming/firing like a mounted Gatling turret!
            effectiveYaw = Mth.rotLerp(partialTick, llama.yHeadRotO, llama.yHeadRot);
        }
        super.applyRotations(animatable, poseStack, ageInTicks, effectiveYaw, partialTick);
    }
}
