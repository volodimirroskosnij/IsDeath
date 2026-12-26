package io.github.volodimirroskosnij.isdeath.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.volodimirroskosnij.isdeath.client.render.CustomMobRendererHook;
import io.github.volodimirroskosnij.isdeath.client.render.llama.minigun.MinigunLlamaGeoRenderer;
import io.github.volodimirroskosnij.isdeath.client.render.llama.surprise.SurpriseLlamaGeoRenderer;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.llama.minigun.MinigunLlamaModule;
import io.github.volodimirroskosnij.isdeath.module.llama.surprise.SurpriseLlamaModule;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LlamaRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.horse.Llama;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Delegates rendering of Minigun Llama and Surprise Llama to their GeckoLib 4 renderers via a single
 * cached {@link ModuleRegistry#getActiveModule} dispatch while leaving regular/stub llamas on vanilla.
 */
@Mixin(LlamaRenderer.class)
public abstract class LlamaRendererMixin implements CustomMobRendererHook {

    @Unique
    @Nullable
    private MinigunLlamaGeoRenderer isdeath$minigunRenderer;

    @Unique
    @Nullable
    private SurpriseLlamaGeoRenderer isdeath$surpriseRenderer;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void isdeath$initLlamaGeoRenderers(
            EntityRendererProvider.Context context,
            ModelLayerLocation layerLocation,
            CallbackInfo ci
    ) {
        this.isdeath$minigunRenderer = new MinigunLlamaGeoRenderer(context);
        this.isdeath$surpriseRenderer = new SurpriseLlamaGeoRenderer(context);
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
        if (!(entity instanceof Llama llama)) {
            return false;
        }
        MobModule active = ModuleRegistry.getActiveModule(llama);
        if (active instanceof MinigunLlamaModule && this.isdeath$minigunRenderer != null) {
            this.isdeath$minigunRenderer.render(llama, entityYaw, partialTick, poseStack, bufferSource, packedLight);
            return true;
        }
        if (active instanceof SurpriseLlamaModule && this.isdeath$surpriseRenderer != null) {
            this.isdeath$surpriseRenderer.render(llama, entityYaw, partialTick, poseStack, bufferSource, packedLight);
            return true;
        }
        return false;
    }
}
