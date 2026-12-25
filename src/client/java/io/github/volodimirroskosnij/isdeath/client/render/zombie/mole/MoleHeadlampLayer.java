package io.github.volodimirroskosnij.isdeath.client.render.zombie.mole;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ZombieModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.world.entity.monster.Zombie;

/**
 * Emissive render layer illuminating only the Mole miner's headlamp bulb in dark caves.
 */
public final class MoleHeadlampLayer extends EyesLayer<Zombie, ZombieModel<Zombie>> {

    private static final RenderType HEADLAMP_GLOW =
            RenderType.eyes(MoleRendererSupport.HEADLAMP_GLOW_TEXTURE);

    public MoleHeadlampLayer(RenderLayerParent<Zombie, ZombieModel<Zombie>> parent) {
        super(parent);
    }

    @Override
    public RenderType renderType() {
        return HEADLAMP_GLOW;
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            Zombie zombie,
            float limbSwing,
            float limbSwingAmount,
            float partialTick,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        if (!MoleRendererSupport.isMole(zombie) || zombie.isInvisible()) {
            return;
        }
        super.render(
                poseStack,
                bufferSource,
                packedLight,
                zombie,
                limbSwing,
                limbSwingAmount,
                partialTick,
                ageInTicks,
                netHeadYaw,
                headPitch
        );
    }
}
