package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LiquidBlock.class)
public abstract class LiquidBlockMixin {

    @Unique
    private static final VoxelShape[] ISDEATH_FLUID_SURFACE_SHAPES = isdeath$buildFluidSurfaceShapes();

    @Unique
    private static VoxelShape[] isdeath$buildFluidSurfaceShapes() {
        VoxelShape[] shapes = new VoxelShape[9];
        for (int amount = 0; amount <= 8; amount++) {
            double h = Math.max(0.5, amount / 9.0);
            shapes[amount] = Shapes.box(0.0, 0.0, 0.0, 1.0, h, 1.0);
        }
        return shapes;
    }

    @Inject(method = "getCollisionShape", at = @At("HEAD"), cancellable = true)
    private void isdeath$allowFluidSurfaceWalk(
            BlockState state,
            BlockGetter level,
            BlockPos pos,
            CollisionContext context,
            CallbackInfoReturnable<VoxelShape> cir
    ) {
        if (!(context instanceof EntityCollisionContext entityContext)
                || !(entityContext.getEntity() instanceof Mob mob)) {
            return;
        }
        MobModule module = ModuleRegistry.getActiveModule(mob);
        if (module == null || !module.canWalkOnAnyFluid(mob)) {
            return;
        }
        FluidState fluid = state.getFluidState();
        if (fluid.isEmpty()) {
            return;
        }
        int amount = Math.max(0, Math.min(8, fluid.getAmount()));
        VoxelShape surface = ISDEATH_FLUID_SURFACE_SHAPES[amount];
        // Check isAbove BEFORE pos.above() so non-top collisions avoid BlockPos allocation & chunk lookup
        if (context.isAbove(surface, pos, true) && level.getFluidState(pos.above()).isEmpty()) {
            cir.setReturnValue(surface);
        }
    }
}
