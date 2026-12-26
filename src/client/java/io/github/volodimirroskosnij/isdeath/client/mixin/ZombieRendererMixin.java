package io.github.volodimirroskosnij.isdeath.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.volodimirroskosnij.isdeath.client.render.CustomMobRendererHook;
import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleRendererSupport;
import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleZombieGeoRenderer;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ZombieRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ZombieRenderer.class)
public abstract class ZombieRendererMixin implements CustomMobRendererHook {

    @Unique
    @Nullable
    private MoleZombieGeoRenderer isdeath$moleRenderer;

    @Inject(
            method = "<init>(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;"
                    + "Lnet/minecraft/client/model/geom/ModelLayerLocation;"
                    + "Lnet/minecraft/client/model/geom/ModelLayerLocation;"
                    + "Lnet/minecraft/client/model/geom/ModelLayerLocation;)V",
            at = @At("TAIL")
    )
    private void isdeath$initMoleGeoRenderer(
            EntityRendererProvider.Context context,
            ModelLayerLocation layer,
            ModelLayerLocation innerArmor,
            ModelLayerLocation outerArmor,
            CallbackInfo ci
    ) {
        if (((Object) this).getClass() == ZombieRenderer.class) {
            this.isdeath$moleRenderer = new MoleZombieGeoRenderer(context);
        }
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
        if (this.isdeath$moleRenderer != null
                && entity instanceof Zombie zombie
                && MoleRendererSupport.isMole(zombie)) {
            this.isdeath$moleRenderer.render(zombie, entityYaw, partialTick, poseStack, bufferSource, packedLight);
            return true;
        }
        return false;
    }
}
