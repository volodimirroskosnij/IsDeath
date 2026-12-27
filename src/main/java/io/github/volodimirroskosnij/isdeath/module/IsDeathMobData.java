package io.github.volodimirroskosnij.isdeath.module;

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

    default boolean isdeath$isModuleIdDataKey(net.minecraft.network.syncher.EntityDataAccessor<?> key) {
        return false;
    }

    default boolean isdeath$isDimensionSyncDataKey(net.minecraft.network.syncher.EntityDataAccessor<?> key) {
        return isdeath$isModuleIdDataKey(key);
    }

    default void isdeath$onSyncedDataUpdated(
            net.minecraft.world.entity.Mob mob,
            net.minecraft.network.syncher.EntityDataAccessor<?> key
    ) {
        if (isdeath$isDimensionSyncDataKey(key)) {
            mob.refreshDimensions();
        }
    }
}
