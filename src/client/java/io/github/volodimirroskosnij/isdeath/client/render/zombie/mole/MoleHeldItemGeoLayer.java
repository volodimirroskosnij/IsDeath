package io.github.volodimirroskosnij.isdeath.client.render.zombie.mole;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.layer.BlockAndItemGeoLayer;

/**
 * Renders the Mole Zombie's held main-hand item (iron pickaxe) anchored to the {@code right_hand_item}
 * child bone of {@code right_arm} so the tool moves with every GeckoLib animation.
 */
public final class MoleHeldItemGeoLayer extends BlockAndItemGeoLayer<MoleZombieGeoAnimatable> {

    private final MoleZombieGeoRenderer moleRenderer;

    public MoleHeldItemGeoLayer(MoleZombieGeoRenderer renderer) {
        super(renderer);
        this.moleRenderer = renderer;
    }

    @Override
    @Nullable
    protected ItemStack getStackForBone(GeoBone bone, MoleZombieGeoAnimatable animatable) {
        if (!MoleRendererSupport.RIGHT_HAND_ITEM_BONE.equals(bone.getName())) {
            return null;
        }
        Zombie zombie = this.moleRenderer.getCurrentEntity();
        if (zombie == null || zombie.isInvisible()) {
            return null;
        }
        ItemStack mainHand = zombie.getMainHandItem();
        return mainHand.isEmpty() ? null : mainHand;
    }

    @Override
    protected ItemDisplayContext getTransformTypeForStack(
            GeoBone bone,
            ItemStack stack,
            MoleZombieGeoAnimatable animatable
    ) {
        return ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
    }

    @Override
    protected void renderStackForBone(
            PoseStack poseStack,
            GeoBone bone,
            ItemStack stack,
            MoleZombieGeoAnimatable animatable,
            MultiBufferSource bufferSource,
            float partialTick,
            int packedLight,
            int packedOverlay
    ) {
        Zombie zombie = this.moleRenderer.getCurrentEntity();
        if (zombie == null) {
            return;
        }
        poseStack.mulPose(Axis.XP.rotationDegrees(-90.0f));
        Minecraft.getInstance().getItemRenderer().renderStatic(
                zombie,
                stack,
                getTransformTypeForStack(bone, stack, animatable),
                false,
                poseStack,
                bufferSource,
                zombie.level(),
                packedLight,
                packedOverlay,
                zombie.getId()
        );
    }
}
