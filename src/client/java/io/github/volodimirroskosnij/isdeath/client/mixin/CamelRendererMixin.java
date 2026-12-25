package io.github.volodimirroskosnij.isdeath.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.volodimirroskosnij.isdeath.client.render.CustomMobRendererHook;
import io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze.KamikazeCamelGeoRenderer;
import io.github.volodimirroskosnij.isdeath.client.render.camel.kamikaze.KamikazeRendererSupport;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.CamelRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.camel.Camel;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CamelRenderer.class)
public abstract class CamelRendererMixin implements CustomMobRendererHook {

    @Unique
    @Nullable
    private KamikazeCamelGeoRenderer isdeath$kamikazeRenderer;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void isdeath$initKamikazeGeoRenderer(
            EntityRendererProvider.Context context,
            ModelLayerLocation layerLocation,
            CallbackInfo ci
    ) {
        this.isdeath$kamikazeRenderer = new KamikazeCamelGeoRenderer(context);
    }

    @Override
    public boolean isdeath$tryCustomRender(
            LivingEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        if (this.isdeath$kamikazeRenderer != null
                && entity instanceof Camel camel
                && KamikazeRendererSupport.isKamikaze(camel)) {
            this.isdeath$kamikazeRenderer.render(camel, entityYaw, partialTick, poseStack, bufferSource, packedLight);
            return true;
        }
        return false;
    }
}
