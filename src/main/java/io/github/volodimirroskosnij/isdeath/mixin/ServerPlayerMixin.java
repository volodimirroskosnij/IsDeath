package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.IsDeathPlayerData;
import io.github.volodimirroskosnij.isdeath.random.NoneChanceService;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin implements IsDeathPlayerData {

    @Unique
    private static final String ISDEATH_NBT_ROOT = "isdeath";
    @Unique
    private static final String ISDEATH_NBT_NONE_PERCENT = "nonePercent";

    @Unique
    private int isdeath$nonePercent = NoneChanceService.BASE_PERCENT;

    @Inject(method = "addAdditionalSaveData", at = @At("RETURN"))
    private void isdeath$writePlayerNbt(CompoundTag tag, CallbackInfo ci) {
        CompoundTag root = new CompoundTag();
        root.putInt(ISDEATH_NBT_NONE_PERCENT, NoneChanceService.clampPercent(this.isdeath$nonePercent));
        tag.put(ISDEATH_NBT_ROOT, root);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("RETURN"))
    private void isdeath$readPlayerNbt(CompoundTag tag, CallbackInfo ci) {
        if (tag.contains(ISDEATH_NBT_ROOT, Tag.TAG_COMPOUND)) {
            CompoundTag root = tag.getCompound(ISDEATH_NBT_ROOT);
            if (root.contains(ISDEATH_NBT_NONE_PERCENT, Tag.TAG_INT)) {
                this.isdeath$nonePercent = NoneChanceService.clampPercent(root.getInt(ISDEATH_NBT_NONE_PERCENT));
                return;
            }
        }
        this.isdeath$nonePercent = NoneChanceService.BASE_PERCENT;
    }

    @Override
    public int isdeath$getNonePercent() {
        return NoneChanceService.clampPercent(this.isdeath$nonePercent);
    }

    @Override
    public void isdeath$setNonePercent(int percent) {
        this.isdeath$nonePercent = NoneChanceService.clampPercent(percent);
    }

    @Override
    public void isdeath$resetNonePercent() {
        this.isdeath$nonePercent = NoneChanceService.BASE_PERCENT;
    }

    @Override
    public void isdeath$incrementNonePercent() {
        this.isdeath$nonePercent = NoneChanceService.clampPercent(
                this.isdeath$nonePercent + NoneChanceService.JOIN_INCREMENT_PERCENT
        );
    }
}
