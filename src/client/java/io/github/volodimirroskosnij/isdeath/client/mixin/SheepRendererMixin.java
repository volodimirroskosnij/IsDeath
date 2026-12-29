package io.github.volodimirroskosnij.isdeath.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.volodimirroskosnij.isdeath.client.render.CustomMobRendererHook;
import io.github.volodimirroskosnij.isdeath.client.render.sheep.fat.FatSheepGeoRenderer;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepController;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepGrowthMath;
import io.github.volodimirroskosnij.isdeath.module.sheep.fat.FatSheepModule;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.SheepRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Sheep;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Delegates rendering of Fat Sheep ("Жирич") to its stage-appropriate GeckoLib 4 renderer
 * (Stage 1 normal -> Stage 2 fat -> Stage 3 immobile max) while keeping regular and stub sheep on vanilla.
 */
@Mixin(SheepRenderer.class)
public abstract class SheepRendererMixin implements CustomMobRendererHook {

    @Unique
    @Nullable
    private FatSheepGeoRenderer isdeath$stage1Renderer;

    @Unique
    @Nullable
    private FatSheepGeoRenderer isdeath$stage2Renderer;

    @Unique
    @Nullable
    private FatSheepGeoRenderer isdeath$stage3Renderer;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void isdeath$initFatSheepRenderers(EntityRendererProvider.Context context, CallbackInfo ci) {
        this.isdeath$stage1Renderer = new FatSheepGeoRenderer(context, 1);
        this.isdeath$stage2Renderer = new FatSheepGeoRenderer(context, 2);
        this.isdeath$stage3Renderer = new FatSheepGeoRenderer(context, 3);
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
        if (!(entity instanceof Sheep sheep)) {
            return false;
        }
        MobModule visual = ModuleRegistry.getVisualModule(sheep);
        if (!(visual instanceof FatSheepModule)) {
            return false;
        }
        int stage = FatSheepGrowthMath.resolveStage(FatSheepController.getSyncedEatCount(sheep));
        FatSheepGeoRenderer renderer = switch (stage) {
            case 3 -> this.isdeath$stage3Renderer;
            case 2 -> this.isdeath$stage2Renderer;
            default -> this.isdeath$stage1Renderer;
        };
        if (renderer == null) {
            return false;
        }
        renderer.render(sheep, entityYaw, partialTick, poseStack, bufferSource, packedLight);
        return true;
    }
}
