package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.IsDeathPlayerData;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetHeadSnapshot;
import io.github.volodimirroskosnij.isdeath.random.NoneChanceService;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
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
    private static final String ISDEATH_NBT_HEAD_MAGNET = "headMagnet";
    @Unique
    private static final String ISDEATH_NBT_PENDING_RESPAWN_MAGNET = "pendingRespawnMagnet";

    @Unique
    private int isdeath$nonePercent = NoneChanceService.BASE_PERCENT;
    @Unique
    @Nullable
    private MagnetHeadSnapshot isdeath$headMagnet;
    @Unique
    @Nullable
    private MagnetHeadSnapshot isdeath$pendingRespawnMagnet;

    @Inject(method = "addAdditionalSaveData", at = @At("RETURN"))
    private void isdeath$writePlayerNbt(CompoundTag tag, CallbackInfo ci) {
        CompoundTag root = new CompoundTag();
        root.putInt(ISDEATH_NBT_NONE_PERCENT, NoneChanceService.clampPercent(this.isdeath$nonePercent));
        if (this.isdeath$headMagnet != null) {
            root.put(ISDEATH_NBT_HEAD_MAGNET, this.isdeath$headMagnet.toNbt());
        }
        if (this.isdeath$pendingRespawnMagnet != null) {
            root.put(ISDEATH_NBT_PENDING_RESPAWN_MAGNET, this.isdeath$pendingRespawnMagnet.toNbt());
        }
        tag.put(ISDEATH_NBT_ROOT, root);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("RETURN"))
    private void isdeath$readPlayerNbt(CompoundTag tag, CallbackInfo ci) {
        this.isdeath$nonePercent = NoneChanceService.BASE_PERCENT;
        this.isdeath$headMagnet = null;
        this.isdeath$pendingRespawnMagnet = null;
        if (tag.contains(ISDEATH_NBT_ROOT, Tag.TAG_COMPOUND)) {
            CompoundTag root = tag.getCompound(ISDEATH_NBT_ROOT);
            if (root.contains(ISDEATH_NBT_NONE_PERCENT, Tag.TAG_INT)) {
                this.isdeath$nonePercent = NoneChanceService.clampPercent(root.getInt(ISDEATH_NBT_NONE_PERCENT));
            }
            if (root.contains(ISDEATH_NBT_HEAD_MAGNET, Tag.TAG_COMPOUND)) {
                this.isdeath$headMagnet = MagnetHeadSnapshot.fromNbt(root.getCompound(ISDEATH_NBT_HEAD_MAGNET));
            }
            if (root.contains(ISDEATH_NBT_PENDING_RESPAWN_MAGNET, Tag.TAG_COMPOUND)) {
                this.isdeath$pendingRespawnMagnet = MagnetHeadSnapshot.fromNbt(
                        root.getCompound(ISDEATH_NBT_PENDING_RESPAWN_MAGNET)
                );
            }
        }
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

    @Override
    @Nullable
    public MagnetHeadSnapshot isdeath$getHeadMagnet() {
        return this.isdeath$headMagnet;
    }

    @Override
    public void isdeath$setHeadMagnet(@Nullable MagnetHeadSnapshot snapshot) {
        this.isdeath$headMagnet = snapshot;
    }

    @Override
    @Nullable
    public MagnetHeadSnapshot isdeath$getPendingRespawnMagnet() {
        return this.isdeath$pendingRespawnMagnet;
    }

    @Override
    public void isdeath$setPendingRespawnMagnet(@Nullable MagnetHeadSnapshot snapshot) {
        this.isdeath$pendingRespawnMagnet = snapshot;
    }
}
