package io.github.volodimirroskosnij.isdeath.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.volodimirroskosnij.isdeath.client.render.CustomMobRendererHook;
import io.github.volodimirroskosnij.isdeath.client.render.cow.CowGuardianGeoRenderer;
import io.github.volodimirroskosnij.isdeath.client.render.cow.SacredCowGeoRenderer;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowModule;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.CowRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Delegates rendering of {@code sektant} Cows to either {@link SacredCowGeoRenderer} (Sacred Cow)
 * or {@link CowGuardianGeoRenderer} (10 poor village Guardian Cow variants), keeping plain &amp; stub cows vanilla.
 */
@Mixin(CowRenderer.class)
public abstract class CowRendererMixin implements CustomMobRendererHook {

    @Unique
    @Nullable
    private SacredCowGeoRenderer isdeath$sacredCowRenderer;

    @Unique
    @Nullable
    private CowGuardianGeoRenderer isdeath$guardianCowRenderer;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void isdeath$initSektantCowRenderers(EntityRendererProvider.Context context, CallbackInfo ci) {
        this.isdeath$sacredCowRenderer = new SacredCowGeoRenderer(context);
        this.isdeath$guardianCowRenderer = new CowGuardianGeoRenderer(context);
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
        if (!(entity instanceof Cow cow)) {
            return false;
        }
        MobModule visual = ModuleRegistry.getVisualModule(cow);
        if (!(visual instanceof SektantCowModule)) {
            return false;
        }
        if (SektantCowModule.isVisualSacredCow(cow)) {
            if (this.isdeath$sacredCowRenderer == null) {
                return false;
            }
            this.isdeath$sacredCowRenderer.render(cow, entityYaw, partialTick, poseStack, bufferSource, packedLight);
            return true;
        }
        if (this.isdeath$guardianCowRenderer == null) {
            return false;
        }
        this.isdeath$guardianCowRenderer.render(cow, entityYaw, partialTick, poseStack, bufferSource, packedLight);
        return true;
    }
}
