package io.github.volodimirroskosnij.isdeath.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.volodimirroskosnij.isdeath.client.render.CustomMobRendererHook;
import io.github.volodimirroskosnij.isdeath.client.render.spider.minmin.MinminSpiderGeoRenderer;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminSpiderModule;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.CaveSpiderRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.CaveSpider;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CaveSpiderRenderer.class)
public abstract class CaveSpiderRendererMixin implements CustomMobRendererHook {

    @Unique
    @Nullable
    private MinminSpiderGeoRenderer isdeath$minminRenderer;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void isdeath$initMinminGeoRenderer(EntityRendererProvider.Context context, CallbackInfo ci) {
        this.isdeath$minminRenderer = new MinminSpiderGeoRenderer(context);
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
        if (this.isdeath$minminRenderer != null
                && entity instanceof CaveSpider spider
                && ModuleRegistry.getVisualModule(spider) instanceof MinminSpiderModule) {
            this.isdeath$minminRenderer.render(spider, entityYaw, partialTick, poseStack, bufferSource, packedLight);
            return true;
        }
        return false;
    }
}
