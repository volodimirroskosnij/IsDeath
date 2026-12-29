package io.github.volodimirroskosnij.isdeath.module;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import org.jetbrains.annotations.Nullable;

/**
 * Mixin-backed persistence and runtime state accessor for module-capable mobs.
 */
public interface IsDeathMobData {

    boolean isdeath$isRolled();

    void isdeath$setRolled(boolean rolled);

    @Nullable
    String isdeath$getModuleId();

    void isdeath$setModuleId(@Nullable String moduleId);

    CompoundTag isdeath$getModuleState();

    boolean isdeath$isAiApplied();

    void isdeath$setAiApplied(boolean applied);

    void isdeath$resetAi();

    GoalSelector isdeath$getGoalSelector();

    GoalSelector isdeath$getTargetSelector();

    default void isdeath$setNavigation(PathNavigation navigation) {
    }

    @Nullable
    default MobModule isdeath$resolveActiveModule(net.minecraft.world.entity.Mob mob) {
        MobModule module = ModuleRegistry.get(isdeath$getModuleId());
        return module != null && module.supports(mob) ? module : null;
    }

    @Nullable
    Object isdeath$getRuntimeData();

    void isdeath$setRuntimeData(@Nullable Object runtimeData);

    default byte isdeath$getActionFlags() {
        return 0;
    }

    default void isdeath$setActionFlags(byte flags) {
    }

    default int isdeath$getModuleInt() {
        return 0;
    }

    default void isdeath$setModuleInt(int value) {
    }

    default void isdeath$onSyncedDataUpdated(
            net.minecraft.world.entity.Mob mob,
            net.minecraft.network.syncher.EntityDataAccessor<?> key
    ) {
    }

    default boolean isdeath$isPhantom() {
        return false;
    }

    @Nullable
    default UUID isdeath$getPhantomOwner() {
        return null;
    }

    default void isdeath$setPhantomOwner(@Nullable UUID ownerUuid) {
    }

    /**
     * Returns the module ID responsible for this mob's 3D model, texture, scale, and hitbox.
     * Equals {@link #isdeath$getModuleId()} for normal mobs, and returns the preserved visual
     * disguise module ID (or {@code null} for plain vanilla phantoms) for phantom illusions.
     */
    @Nullable
    default String isdeath$getVisualModuleId() {
        return isdeath$getModuleId();
    }

    /**
     * Attaches a pure visual-and-hitbox module disguise to a phantom mob (synced to clients via
     * existing {@code SynchedEntityData} fields while keeping the active server module {@code null}).
     */
    default void isdeath$setPhantomVisualDisguise(
            @Nullable String visualModuleId,
            int visualInt,
            byte visualFlags
    ) {
    }

    @Nullable
    default MobModule isdeath$resolveVisualModule(net.minecraft.world.entity.Mob mob) {
        return isdeath$resolveActiveModule(mob);
    }

    /**
     * Applies an authoritative S2C {@code isdeath:mob_sync} snapshot on the client, updating
     * visual module ID, phantom flag, integer payload, action flags, dimensions, and client trackers.
     */
    default void isdeath$applyNetworkSync(
            net.minecraft.world.entity.Mob mob,
            String visualModuleId,
            boolean phantom,
            int moduleInt,
            byte actionFlags
    ) {
    }
}
