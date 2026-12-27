package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatVictimTracker;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Mob.class)
public abstract class MobMixin implements IsDeathMobData {

    @Unique
    private static final String ISDEATH_NBT_ROOT = "isdeath";
    @Unique
    private static final String ISDEATH_NBT_ROLLED = "rolled";
    @Unique
    private static final String ISDEATH_NBT_MODULE = "module";
    @Unique
    private static final String ISDEATH_NBT_STATE = "state";

    @Unique
    private static final EntityDataAccessor<String> ISDEATH_DATA_MODULE_ID =
            SynchedEntityData.defineId(Mob.class, EntityDataSerializers.STRING);

    @Unique
    private static final EntityDataAccessor<Byte> ISDEATH_DATA_ACTION_FLAGS =
            SynchedEntityData.defineId(Mob.class, EntityDataSerializers.BYTE);

    @Unique
    private static final EntityDataAccessor<Integer> ISDEATH_DATA_MODULE_INT =
            SynchedEntityData.defineId(Mob.class, EntityDataSerializers.INT);

    @Shadow
    @Final
    protected GoalSelector goalSelector;

    @Shadow
    @Final
    protected GoalSelector targetSelector;

    @Shadow
    protected PathNavigation navigation;

    @Unique
    private boolean isdeath$rolled;
    @Unique
    @Nullable
    private String isdeath$moduleId;
    @Unique
    private CompoundTag isdeath$moduleState = new CompoundTag();
    @Unique
    private boolean isdeath$aiApplied;
    @Unique
    @Nullable
    private transient Object isdeath$runtimeData;
    @Unique
    @Nullable
    private transient MobModule isdeath$cachedModule;
    @Unique
    private transient int isdeath$cachedModuleGeneration = -1;
    @Unique
    private transient boolean isdeath$cachedSupportsValid;
    @Unique
    private transient boolean isdeath$cachedSupportsResult;
    @Unique
    private transient String isdeath$syncedModuleId = "";
    @Unique
    private transient byte isdeath$cachedActionFlags;
    @Unique
    private transient int isdeath$cachedModuleInt;

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    private void isdeath$defineSyncedModuleData(CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        self.getEntityData().define(ISDEATH_DATA_MODULE_ID, "");
        self.getEntityData().define(ISDEATH_DATA_ACTION_FLAGS, (byte) 0);
        self.getEntityData().define(ISDEATH_DATA_MODULE_INT, 0);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void isdeath$writeModuleNbt(CompoundTag tag, CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        if (!self.level().isClientSide) {
            MobModule module = ModuleRegistry.getActiveModule(self);
            if (module != null) {
                module.onBeforeSave(self, this.isdeath$moduleState);
            }
        }
        if (!this.isdeath$rolled
                && (this.isdeath$moduleId == null || this.isdeath$moduleId.isEmpty())
                && this.isdeath$moduleState.isEmpty()) {
            return;
        }
        CompoundTag root = new CompoundTag();
        root.putBoolean(ISDEATH_NBT_ROLLED, this.isdeath$rolled);
        if (this.isdeath$moduleId != null && !this.isdeath$moduleId.isEmpty()) {
            root.putString(ISDEATH_NBT_MODULE, this.isdeath$moduleId);
        }
        if (!this.isdeath$moduleState.isEmpty()) {
            root.put(ISDEATH_NBT_STATE, this.isdeath$moduleState.copy());
        }
        tag.put(ISDEATH_NBT_ROOT, root);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void isdeath$readModuleNbt(CompoundTag tag, CallbackInfo ci) {
        this.isdeath$aiApplied = false;
        this.isdeath$runtimeData = null;
        this.isdeath$cachedModule = null;
        this.isdeath$cachedModuleGeneration = -1;
        this.isdeath$cachedSupportsValid = false;
        if (!tag.contains(ISDEATH_NBT_ROOT, Tag.TAG_COMPOUND)) {
            this.isdeath$rolled = false;
            this.isdeath$moduleId = null;
            this.isdeath$moduleState = new CompoundTag();
            isdeath$syncModuleId(null);
            return;
        }
        CompoundTag root = tag.getCompound(ISDEATH_NBT_ROOT);
        this.isdeath$rolled = root.getBoolean(ISDEATH_NBT_ROLLED);
        String loadedModule = root.contains(ISDEATH_NBT_MODULE, Tag.TAG_STRING)
                ? root.getString(ISDEATH_NBT_MODULE)
                : null;
        this.isdeath$moduleId = (loadedModule == null || loadedModule.isEmpty()) ? null : loadedModule;
        isdeath$syncModuleId(this.isdeath$moduleId);
        this.isdeath$moduleState = root.contains(ISDEATH_NBT_STATE, Tag.TAG_COMPOUND)
                ? root.getCompound(ISDEATH_NBT_STATE).copy()
                : new CompoundTag();
        this.isdeath$cachedModule = null;
        this.isdeath$cachedModuleGeneration = -1;
    }

    @Inject(method = "aiStep", at = @At("TAIL"))
    private void isdeath$tickActiveModule(CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        if (self.level().isClientSide || !self.isAlive()) {
            return;
        }
        if (this.isdeath$moduleId != null && !this.isdeath$moduleId.equals(this.isdeath$syncedModuleId)) {
            isdeath$syncModuleId(this.isdeath$moduleId);
        }
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null) {
            module.onTick(self, this.isdeath$moduleState);
        }
    }

    @Inject(method = "isSunBurnTick", at = @At("HEAD"), cancellable = true)
    private void isdeath$preventSunBurn(CallbackInfoReturnable<Boolean> cir) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.preventsSunBurn(self)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "getMaxFallDistance", at = @At("RETURN"), cancellable = true)
    private void isdeath$adjustMaxFallDistance(CallbackInfoReturnable<Integer> cir) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null) {
            int vanilla = cir.getReturnValueI();
            int updated = module.getMaxFallDistance(self, vanilla);
            if (updated != vanilla) {
                cir.setReturnValue(updated);
            }
        }
    }

    @Inject(method = "startRiding(Lnet/minecraft/world/entity/Entity;Z)Z", at = @At("HEAD"), cancellable = true)
    private void isdeath$onStartRiding(Entity vehicle, boolean force, CallbackInfoReturnable<Boolean> cir) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && !module.onStartRidingVehicle(self, vehicle)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "canBeLeashed", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlLeashing(Player player, CallbackInfoReturnable<Boolean> cir) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.blocksPlayerInteraction(self)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "canTakeItem", at = @At("HEAD"), cancellable = true)
    private void isdeath$controlItemEquipping(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && !module.canPickUpOrEquipItem(self, stack)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(
            method = "interact",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Mob;mobInteract("
                            + "Lnet/minecraft/world/entity/player/Player;"
                            + "Lnet/minecraft/world/InteractionHand;)"
                            + "Lnet/minecraft/world/InteractionResult;"
            ),
            cancellable = true
    )
    private void isdeath$handleModuleInteract(
            Player player,
            InteractionHand hand,
            CallbackInfoReturnable<InteractionResult> cir
    ) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null) {
            InteractionResult result = module.onPlayerInteract(self, player, hand);
            if (result != null) {
                if (result.consumesAction()) {
                    self.gameEvent(GameEvent.ENTITY_INTERACT, player);
                }
                cir.setReturnValue(result);
            }
        }
    }

    @Inject(method = "getControllingPassenger", at = @At("HEAD"), cancellable = true)
    private void isdeath$customControllingPassenger(CallbackInfoReturnable<LivingEntity> cir) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null) {
            LivingEntity controller = module.getCustomControllingPassenger(self);
            if (controller != null) {
                cir.setReturnValue(controller);
            }
        }
    }

    @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
    private void isdeath$blockPeacefulTarget(@Nullable LivingEntity target, CallbackInfo ci) {
        if (target == null) {
            return;
        }
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.blocksTargetAcquisition(self)) {
            ci.cancel();
        }
    }

    @Inject(method = "playAmbientSound", at = @At("HEAD"), cancellable = true)
    private void isdeath$playCustomAmbientSound(CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.playCustomAmbientSound(self)) {
            ci.cancel();
        }
    }

    @Inject(method = "dropCustomDeathLoot", at = @At("TAIL"))
    private void isdeath$dropModuleDeathLoot(
            DamageSource source,
            int lootingLevel,
            boolean hitByPlayer,
            CallbackInfo ci
    ) {
        Mob self = (Mob) (Object) this;
        if (self.level().isClientSide) {
            return;
        }
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null) {
            module.onCustomDeathLoot(self, source, lootingLevel, hitByPlayer);
        }
    }

    @Override
    public boolean isdeath$isRolled() {
        return this.isdeath$rolled;
    }

    @Override
    public void isdeath$setRolled(boolean rolled) {
        this.isdeath$rolled = rolled;
    }

    @Override
    @Nullable
    public String isdeath$getModuleId() {
        if (this.isdeath$moduleId != null) {
            return this.isdeath$moduleId;
        }
        Mob self = (Mob) (Object) this;
        if (!self.level().isClientSide) {
            return null;
        }
        return this.isdeath$syncedModuleId.isEmpty() ? null : this.isdeath$syncedModuleId;
    }

    @Override
    public void isdeath$setModuleId(@Nullable String moduleId) {
        this.isdeath$moduleId = (moduleId == null || moduleId.isEmpty()) ? null : moduleId;
        this.isdeath$runtimeData = null;
        this.isdeath$cachedModule = null;
        this.isdeath$cachedModuleGeneration = -1;
        this.isdeath$cachedSupportsValid = false;
        isdeath$syncModuleId(this.isdeath$moduleId);
        isdeath$setActionFlags((byte) 0);
        isdeath$setModuleInt(0);
        ((Mob) (Object) this).refreshDimensions();
    }

    @Override
    @Nullable
    public MobModule isdeath$resolveActiveModule(Mob mob) {
        String activeId = mob.level().isClientSide ? this.isdeath$syncedModuleId : this.isdeath$moduleId;
        if (activeId == null || activeId.isEmpty()) {
            return null;
        }
        int currentGen = ModuleRegistry.getGeneration();
        if (this.isdeath$cachedModuleGeneration != currentGen) {
            this.isdeath$cachedModule = ModuleRegistry.get(activeId);
            this.isdeath$cachedModuleGeneration = currentGen;
            this.isdeath$cachedSupportsValid = false;
        }
        MobModule cached = this.isdeath$cachedModule;
        if (cached == null) {
            return null;
        }
        if (!this.isdeath$cachedSupportsValid) {
            this.isdeath$cachedSupportsResult = cached.supports(mob);
            this.isdeath$cachedSupportsValid = true;
        }
        return this.isdeath$cachedSupportsResult ? cached : null;
    }

    @Unique
    private void isdeath$syncModuleId(@Nullable String moduleId) {
        Mob self = (Mob) (Object) this;
        String value = moduleId == null ? "" : moduleId;
        this.isdeath$syncedModuleId = value;
        self.getEntityData().set(ISDEATH_DATA_MODULE_ID, value, !value.isEmpty());
    }

    @Override
    public CompoundTag isdeath$getModuleState() {
        return this.isdeath$moduleState;
    }

    @Override
    public boolean isdeath$isAiApplied() {
        return this.isdeath$aiApplied;
    }

    @Override
    public void isdeath$setAiApplied(boolean applied) {
        this.isdeath$aiApplied = applied;
    }

    @Override
    public void isdeath$resetAi() {
        this.goalSelector.removeAllGoals(goal -> true);
        this.targetSelector.removeAllGoals(goal -> true);
    }

    @Override
    public GoalSelector isdeath$getGoalSelector() {
        return this.goalSelector;
    }

    @Override
    public GoalSelector isdeath$getTargetSelector() {
        return this.targetSelector;
    }

    @Override
    public void isdeath$setNavigation(PathNavigation newNavigation) {
        this.navigation = newNavigation;
    }

    @Override
    @Nullable
    public Object isdeath$getRuntimeData() {
        return this.isdeath$runtimeData;
    }

    @Override
    public void isdeath$setRuntimeData(@Nullable Object runtimeData) {
        this.isdeath$runtimeData = runtimeData;
    }

    @Override
    public byte isdeath$getActionFlags() {
        return this.isdeath$cachedActionFlags;
    }

    @Override
    public void isdeath$setActionFlags(byte flags) {
        if (this.isdeath$cachedActionFlags != flags) {
            this.isdeath$cachedActionFlags = flags;
            ((Mob) (Object) this).getEntityData().set(ISDEATH_DATA_ACTION_FLAGS, flags);
        }
    }

    @Override
    public int isdeath$getModuleInt() {
        return this.isdeath$cachedModuleInt;
    }

    @Override
    public void isdeath$setModuleInt(int value) {
        if (this.isdeath$cachedModuleInt != value) {
            this.isdeath$cachedModuleInt = value;
            ((Mob) (Object) this).getEntityData().set(ISDEATH_DATA_MODULE_INT, value);
        }
    }

    @Override
    public boolean isdeath$isModuleIdDataKey(EntityDataAccessor<?> key) {
        return ISDEATH_DATA_MODULE_ID.equals(key);
    }

    @Override
    public boolean isdeath$isDimensionSyncDataKey(EntityDataAccessor<?> key) {
        return ISDEATH_DATA_MODULE_ID.equals(key) || ISDEATH_DATA_MODULE_INT.equals(key);
    }

    @Override
    public void isdeath$onSyncedDataUpdated(Mob mob, EntityDataAccessor<?> key) {
        if (ISDEATH_DATA_MODULE_ID.equals(key)) {
            String synced = mob.getEntityData().get(ISDEATH_DATA_MODULE_ID);
            this.isdeath$syncedModuleId = synced != null ? synced : "";
            this.isdeath$cachedModule = null;
            this.isdeath$cachedModuleGeneration = -1;
            this.isdeath$cachedSupportsValid = false;
            mob.refreshDimensions();
        } else if (ISDEATH_DATA_MODULE_INT.equals(key)) {
            this.isdeath$cachedModuleInt = mob.getEntityData().get(ISDEATH_DATA_MODULE_INT);
            if (mob instanceof Sheep) {
                mob.refreshDimensions();
            }
            if (mob.level().isClientSide && mob instanceof Cat cat) {
                FreakCatVictimTracker.updateClientGrabState(cat);
            }
        } else if (ISDEATH_DATA_ACTION_FLAGS.equals(key)) {
            byte prevFlags = this.isdeath$cachedActionFlags;
            byte nextFlags = mob.getEntityData().get(ISDEATH_DATA_ACTION_FLAGS);
            this.isdeath$cachedActionFlags = nextFlags;
            if (mob.level().isClientSide && mob instanceof Cat cat) {
                FreakCatVictimTracker.updateClientGrabState(cat);
                boolean prevCutscene = (prevFlags & 0x07) != 0;
                boolean nextCutscene = (nextFlags & 0x07) != 0;
                if (prevCutscene != nextCutscene) {
                    mob.refreshDimensions();
                }
            }
        } else {
            // Invalidate cached supports() on vanilla synced data changes (e.g. DATA_BABY_ID)
            this.isdeath$cachedSupportsValid = false;
        }
    }
}
