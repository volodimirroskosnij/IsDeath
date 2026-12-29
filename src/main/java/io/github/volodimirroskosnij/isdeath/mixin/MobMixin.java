package io.github.volodimirroskosnij.isdeath.mixin;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatVictimTracker;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenController;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import io.github.volodimirroskosnij.isdeath.network.IsDeathNetworking;
import java.util.UUID;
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
    private static final String ISDEATH_NBT_PHANTOM_OWNER = "phantomOwner";
    @Unique
    private static final String ISDEATH_NBT_VISUAL_MODULE = "visualModule";
    @Unique
    private static final String ISDEATH_NBT_VISUAL_INT = "visualInt";
    @Unique
    private static final String ISDEATH_NBT_VISUAL_FLAGS = "visualFlags";

    @Unique
    private static final EntityDataAccessor<String> ISDEATH_DATA_MODULE_ID =
            SynchedEntityData.defineId(Mob.class, EntityDataSerializers.STRING);

    @Unique
    private static final EntityDataAccessor<Byte> ISDEATH_DATA_ACTION_FLAGS =
            SynchedEntityData.defineId(Mob.class, EntityDataSerializers.BYTE);

    @Unique
    private static final EntityDataAccessor<Integer> ISDEATH_DATA_MODULE_INT =
            SynchedEntityData.defineId(Mob.class, EntityDataSerializers.INT);

    @Unique
    private static final EntityDataAccessor<Boolean> ISDEATH_DATA_PHANTOM =
            SynchedEntityData.defineId(Mob.class, EntityDataSerializers.BOOLEAN);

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
    @Unique
    private boolean isdeath$phantom;
    @Unique
    @Nullable
    private UUID isdeath$phantomOwner;
    @Unique
    @Nullable
    private String isdeath$phantomVisualModuleId;
    @Unique
    @Nullable
    private transient MobModule isdeath$cachedVisualModule;
    @Unique
    private transient int isdeath$cachedVisualGeneration = -1;
    @Unique
    private transient boolean isdeath$cachedVisualSupportsValid;
    @Unique
    private transient boolean isdeath$cachedVisualSupportsResult;
    @Unique
    private transient boolean isdeath$suppressNetworkBroadcast;

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    private void isdeath$defineSyncedModuleData(CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        self.getEntityData().define(ISDEATH_DATA_MODULE_ID, "");
        self.getEntityData().define(ISDEATH_DATA_ACTION_FLAGS, (byte) 0);
        self.getEntityData().define(ISDEATH_DATA_MODULE_INT, 0);
        self.getEntityData().define(ISDEATH_DATA_PHANTOM, false);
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
                && this.isdeath$moduleState.isEmpty()
                && !this.isdeath$phantom) {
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
        if (this.isdeath$phantom && this.isdeath$phantomOwner != null) {
            root.putUUID(ISDEATH_NBT_PHANTOM_OWNER, this.isdeath$phantomOwner);
            if (this.isdeath$phantomVisualModuleId != null && !this.isdeath$phantomVisualModuleId.isEmpty()) {
                root.putString(ISDEATH_NBT_VISUAL_MODULE, this.isdeath$phantomVisualModuleId);
                if (this.isdeath$cachedModuleInt != 0) {
                    root.putInt(ISDEATH_NBT_VISUAL_INT, this.isdeath$cachedModuleInt);
                }
                if (this.isdeath$cachedActionFlags != 0) {
                    root.putByte(ISDEATH_NBT_VISUAL_FLAGS, this.isdeath$cachedActionFlags);
                }
            }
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
        this.isdeath$cachedVisualModule = null;
        this.isdeath$cachedVisualGeneration = -1;
        this.isdeath$cachedVisualSupportsValid = false;
        if (!tag.contains(ISDEATH_NBT_ROOT, Tag.TAG_COMPOUND)) {
            this.isdeath$rolled = false;
            this.isdeath$moduleId = null;
            this.isdeath$moduleState = new CompoundTag();
            this.isdeath$phantom = false;
            this.isdeath$phantomOwner = null;
            this.isdeath$phantomVisualModuleId = null;
            isdeath$syncPhantomFlag(false);
            isdeath$syncModuleId(null);
            return;
        }
        CompoundTag root = tag.getCompound(ISDEATH_NBT_ROOT);
        this.isdeath$rolled = root.getBoolean(ISDEATH_NBT_ROLLED);
        String loadedModule = root.contains(ISDEATH_NBT_MODULE, Tag.TAG_STRING)
                ? root.getString(ISDEATH_NBT_MODULE)
                : null;
        this.isdeath$moduleId = (loadedModule == null || loadedModule.isEmpty()) ? null : loadedModule;
        this.isdeath$moduleState = root.contains(ISDEATH_NBT_STATE, Tag.TAG_COMPOUND)
                ? root.getCompound(ISDEATH_NBT_STATE).copy()
                : new CompoundTag();
        if (root.hasUUID(ISDEATH_NBT_PHANTOM_OWNER)) {
            this.isdeath$phantomOwner = root.getUUID(ISDEATH_NBT_PHANTOM_OWNER);
            this.isdeath$phantom = true;
            this.isdeath$moduleId = null;
            String loadedVisual = root.contains(ISDEATH_NBT_VISUAL_MODULE, Tag.TAG_STRING)
                    ? root.getString(ISDEATH_NBT_VISUAL_MODULE)
                    : null;
            this.isdeath$phantomVisualModuleId = (loadedVisual == null || loadedVisual.isEmpty()) ? null : loadedVisual;
            isdeath$syncPhantomFlag(true);
            isdeath$syncModuleId(this.isdeath$phantomVisualModuleId);
            isdeath$setModuleInt(root.getInt(ISDEATH_NBT_VISUAL_INT));
            isdeath$setActionFlags(root.getByte(ISDEATH_NBT_VISUAL_FLAGS));
            ((Mob) (Object) this).refreshDimensions();
        } else {
            this.isdeath$phantomOwner = null;
            this.isdeath$phantom = false;
            this.isdeath$phantomVisualModuleId = null;
            isdeath$syncPhantomFlag(false);
            isdeath$syncModuleId(this.isdeath$moduleId);
        }
        this.isdeath$cachedModule = null;
        this.isdeath$cachedModuleGeneration = -1;
    }

    @Inject(method = "aiStep", at = @At("TAIL"))
    private void isdeath$tickActiveModule(CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        if (self.level().isClientSide || !self.isAlive()) {
            return;
        }
        String desiredSyncId = this.isdeath$phantom ? this.isdeath$phantomVisualModuleId : this.isdeath$moduleId;
        if (desiredSyncId != null && !desiredSyncId.equals(this.isdeath$syncedModuleId)) {
            isdeath$syncModuleId(desiredSyncId);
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
        if (this.isdeath$phantom) {
            cir.setReturnValue(false);
            return;
        }
        Mob self = (Mob) (Object) this;
        MobModule module = ModuleRegistry.getActiveModule(self);
        if (module != null && module.blocksPlayerInteraction(self)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void isdeath$vanishPhantomOnInteract(
            Player player,
            InteractionHand hand,
            CallbackInfoReturnable<InteractionResult> cir
    ) {
        if (!this.isdeath$phantom) {
            return;
        }
        Mob self = (Mob) (Object) this;
        if (!self.level().isClientSide
                && self.isAlive()
                && PhantomChickenController.shouldVanishOnPlayerInteract(self, player, hand)) {
            PhantomChickenManager.vanishPhantom(self);
            cir.setReturnValue(InteractionResult.CONSUME);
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
        if (this.isdeath$phantom) {
            return null;
        }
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
    @Nullable
    public String isdeath$getVisualModuleId() {
        if (!this.isdeath$phantom) {
            return isdeath$getModuleId();
        }
        Mob self = (Mob) (Object) this;
        if (self.level().isClientSide) {
            return this.isdeath$syncedModuleId.isEmpty() ? null : this.isdeath$syncedModuleId;
        }
        return this.isdeath$phantomVisualModuleId;
    }

    @Override
    public void isdeath$setModuleId(@Nullable String moduleId) {
        String normalized = (moduleId == null || moduleId.isEmpty()) ? null : moduleId;
        // Structural invariant: a phantom mob can never have any module attached to it
        if (this.isdeath$phantom && normalized != null) {
            return;
        }
        this.isdeath$moduleId = normalized;
        this.isdeath$runtimeData = null;
        this.isdeath$cachedModule = null;
        this.isdeath$cachedModuleGeneration = -1;
        this.isdeath$cachedSupportsValid = false;
        if (!this.isdeath$phantom) {
            this.isdeath$suppressNetworkBroadcast = true;
            try {
                isdeath$syncModuleId(this.isdeath$moduleId);
                isdeath$setActionFlags((byte) 0);
                isdeath$setModuleInt(0);
            } finally {
                this.isdeath$suppressNetworkBroadcast = false;
            }
            Mob self = (Mob) (Object) this;
            self.refreshDimensions();
            IsDeathNetworking.broadcastMobSyncToTracking(self);
        }
    }

    @Override
    @Nullable
    public MobModule isdeath$resolveActiveModule(Mob mob) {
        if (this.isdeath$phantom) {
            return null;
        }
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

    @Override
    @Nullable
    public MobModule isdeath$resolveVisualModule(Mob mob) {
        if (!this.isdeath$phantom) {
            return isdeath$resolveActiveModule(mob);
        }
        String visualId = mob.level().isClientSide ? this.isdeath$syncedModuleId : this.isdeath$phantomVisualModuleId;
        if (visualId == null || visualId.isEmpty()) {
            return null;
        }
        int currentGen = ModuleRegistry.getGeneration();
        if (this.isdeath$cachedVisualGeneration != currentGen) {
            this.isdeath$cachedVisualModule = ModuleRegistry.get(visualId);
            this.isdeath$cachedVisualGeneration = currentGen;
            this.isdeath$cachedVisualSupportsValid = false;
        }
        MobModule cached = this.isdeath$cachedVisualModule;
        if (cached == null) {
            return null;
        }
        if (!this.isdeath$cachedVisualSupportsValid) {
            this.isdeath$cachedVisualSupportsResult = cached.supports(mob);
            this.isdeath$cachedVisualSupportsValid = true;
        }
        return this.isdeath$cachedVisualSupportsResult ? cached : null;
    }

    @Unique
    private void isdeath$syncModuleId(@Nullable String moduleId) {
        Mob self = (Mob) (Object) this;
        String value = moduleId == null ? "" : moduleId;
        boolean changed = !value.equals(this.isdeath$syncedModuleId);
        this.isdeath$syncedModuleId = value;
        self.getEntityData().set(ISDEATH_DATA_MODULE_ID, value, !value.isEmpty());
        if (changed && !this.isdeath$suppressNetworkBroadcast) {
            IsDeathNetworking.broadcastMobSyncToTracking(self);
        }
    }

    @Unique
    private void isdeath$syncPhantomFlag(boolean phantom) {
        Mob self = (Mob) (Object) this;
        self.getEntityData().set(ISDEATH_DATA_PHANTOM, phantom, phantom);
        if (!this.isdeath$suppressNetworkBroadcast) {
            IsDeathNetworking.broadcastMobSyncToTracking(self);
        }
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
            Mob self = (Mob) (Object) this;
            self.getEntityData().set(ISDEATH_DATA_ACTION_FLAGS, flags);
            if (!this.isdeath$suppressNetworkBroadcast) {
                IsDeathNetworking.broadcastMobSyncToTracking(self);
            }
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
            Mob self = (Mob) (Object) this;
            self.getEntityData().set(ISDEATH_DATA_MODULE_INT, value);
            if (!this.isdeath$suppressNetworkBroadcast) {
                IsDeathNetworking.broadcastMobSyncToTracking(self);
            }
        }
    }

    @Override
    public void isdeath$onSyncedDataUpdated(Mob mob, EntityDataAccessor<?> key) {
        if (ISDEATH_DATA_MODULE_ID.equals(key)) {
            String synced = mob.getEntityData().get(ISDEATH_DATA_MODULE_ID);
            this.isdeath$syncedModuleId = synced != null ? synced : "";
            this.isdeath$cachedModule = null;
            this.isdeath$cachedModuleGeneration = -1;
            this.isdeath$cachedSupportsValid = false;
            this.isdeath$cachedVisualModule = null;
            this.isdeath$cachedVisualGeneration = -1;
            this.isdeath$cachedVisualSupportsValid = false;
            mob.refreshDimensions();
            if (mob.level().isClientSide && mob instanceof Cat cat) {
                FreakCatVictimTracker.updateClientGrabState(cat);
            }
        } else if (ISDEATH_DATA_PHANTOM.equals(key)) {
            this.isdeath$phantom = Boolean.TRUE.equals(mob.getEntityData().get(ISDEATH_DATA_PHANTOM));
            this.isdeath$cachedModule = null;
            this.isdeath$cachedModuleGeneration = -1;
            this.isdeath$cachedSupportsValid = false;
            this.isdeath$cachedVisualModule = null;
            this.isdeath$cachedVisualGeneration = -1;
            this.isdeath$cachedVisualSupportsValid = false;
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
            this.isdeath$cachedVisualSupportsValid = false;
        }
    }

    @Override
    public boolean isdeath$isPhantom() {
        return this.isdeath$phantom;
    }

    @Override
    @Nullable
    public UUID isdeath$getPhantomOwner() {
        return this.isdeath$phantomOwner;
    }

    @Override
    public void isdeath$setPhantomOwner(@Nullable UUID ownerUuid) {
        boolean nextPhantom = ownerUuid != null;
        if (nextPhantom && this.isdeath$moduleId != null) {
            this.isdeath$moduleId = null;
            this.isdeath$runtimeData = null;
            this.isdeath$cachedModule = null;
            this.isdeath$cachedModuleGeneration = -1;
            this.isdeath$cachedSupportsValid = false;
        }
        this.isdeath$phantomOwner = ownerUuid;
        this.isdeath$phantom = nextPhantom;
        this.isdeath$suppressNetworkBroadcast = true;
        try {
            if (!nextPhantom) {
                this.isdeath$phantomVisualModuleId = null;
                this.isdeath$cachedVisualModule = null;
                this.isdeath$cachedVisualGeneration = -1;
                this.isdeath$cachedVisualSupportsValid = false;
                isdeath$syncModuleId(this.isdeath$moduleId);
            } else {
                isdeath$syncModuleId(this.isdeath$phantomVisualModuleId);
            }
            isdeath$syncPhantomFlag(nextPhantom);
        } finally {
            this.isdeath$suppressNetworkBroadcast = false;
        }
        IsDeathNetworking.broadcastMobSyncToTracking((Mob) (Object) this);
    }

    @Override
    public void isdeath$setPhantomVisualDisguise(
            @Nullable String visualModuleId,
            int visualInt,
            byte visualFlags
    ) {
        String normalized = (visualModuleId == null || visualModuleId.isEmpty() || visualModuleId.contains(".stub."))
                ? null
                : visualModuleId;
        this.isdeath$phantomVisualModuleId = normalized;
        this.isdeath$cachedVisualModule = null;
        this.isdeath$cachedVisualGeneration = -1;
        this.isdeath$cachedVisualSupportsValid = false;
        this.isdeath$suppressNetworkBroadcast = true;
        try {
            isdeath$syncModuleId(normalized);
            isdeath$setModuleInt(visualInt);
            isdeath$setActionFlags(visualFlags);
        } finally {
            this.isdeath$suppressNetworkBroadcast = false;
        }
        Mob self = (Mob) (Object) this;
        self.refreshDimensions();
        IsDeathNetworking.broadcastMobSyncToTracking(self);
    }

    @Override
    public void isdeath$applyNetworkSync(
            Mob mob,
            String visualModuleId,
            boolean phantom,
            int moduleInt,
            byte actionFlags
    ) {
        String normalized = visualModuleId != null ? visualModuleId : "";
        boolean moduleOrPhantomChanged = !normalized.equals(this.isdeath$syncedModuleId)
                || this.isdeath$phantom != phantom;
        int prevModuleInt = this.isdeath$cachedModuleInt;
        byte prevFlags = this.isdeath$cachedActionFlags;

        this.isdeath$syncedModuleId = normalized;
        this.isdeath$phantom = phantom;
        this.isdeath$cachedModuleInt = moduleInt;
        this.isdeath$cachedActionFlags = actionFlags;

        if (moduleOrPhantomChanged) {
            this.isdeath$cachedModule = null;
            this.isdeath$cachedModuleGeneration = -1;
            this.isdeath$cachedSupportsValid = false;
            this.isdeath$cachedVisualModule = null;
            this.isdeath$cachedVisualGeneration = -1;
            this.isdeath$cachedVisualSupportsValid = false;
        }

        boolean needDimensionsRefresh = moduleOrPhantomChanged
                || (mob instanceof Sheep && prevModuleInt != moduleInt)
                || (mob instanceof Cat && ((prevFlags & 0x07) != (actionFlags & 0x07)));
        if (needDimensionsRefresh) {
            mob.refreshDimensions();
        }
        if (mob.level().isClientSide && mob instanceof Cat cat) {
            FreakCatVictimTracker.updateClientGrabState(cat);
        }
    }
}
