package io.github.volodimirroskosnij.isdeath.module.cow.sektant;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.cow.CowModule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Cow module {@code sektant} ("Сектант"):
 * <ul>
 *   <li><b>1% — Sacred Cow ("Свята Корова")</b>: immortal via permanent {@code isdeath:totem_blessing},
 *       walks atop any liquid, emits holy sounds, blesses all eligible living entities within 10 blocks,
 *       curses attackers with a permanent Totem ban, flees players, 100% peaceful, drops 0 loot.</li>
 *   <li><b>99% — Guardian Cow ("Покровитель", 10 poor village variants)</b>: vanilla cow HP &amp; speed,
 *       wanders peacefully converting plain adult cows into Guardians (never Sacred) while searching for
 *       a Sacred Cow, then surrounds and defends her against the nearest non-Cow creature for 0.5 hearts.</li>
 * </ul>
 */
public final class SektantCowModule extends CowModule {

    public static final String ID = "sektant";

    @Override
    public String getId() {
        return ID;
    }

    public static boolean isSektantCow(@Nullable Entity entity) {
        return entity instanceof Cow
                && entity instanceof IsDeathMobData data
                && ID.equals(data.isdeath$getModuleId());
    }

    public static boolean isSacredCow(@Nullable Entity entity) {
        if (!isSektantCow(entity) || !(entity instanceof IsDeathMobData data)) {
            return false;
        }
        return isSacredData(entity, data);
    }

    public static boolean isGuardianCow(@Nullable Entity entity) {
        if (!isSektantCow(entity) || !(entity instanceof IsDeathMobData data)) {
            return false;
        }
        return !isSacredData(entity, data);
    }

    /**
     * Visual-only Sacred Cow check for client renderers (supports both real Sacred Cows and
     * phantom illusions disguised as a Sacred Cow).
     */
    public static boolean isVisualSacredCow(@Nullable Entity entity) {
        if (!(entity instanceof Cow) || !(entity instanceof IsDeathMobData data)
                || !ID.equals(data.isdeath$getVisualModuleId())) {
            return false;
        }
        if (entity.level().isClientSide || data.isdeath$isPhantom()) {
            return SektantCowMath.isSyncedSacred(data.isdeath$getModuleInt());
        }
        return isSacredData(entity, data);
    }

    /**
     * Visual-only Guardian Cow variant ({@code 0..9}) for client renderers (supports both real
     * Guardian Cows and phantom illusions disguised as a Guardian Cow).
     */
    public static int getVisualGuardianVariant(@Nullable Entity entity) {
        if (!(entity instanceof Cow) || !(entity instanceof IsDeathMobData data)
                || !ID.equals(data.isdeath$getVisualModuleId())) {
            return 0;
        }
        if (entity.level().isClientSide || data.isdeath$isPhantom()) {
            return SektantCowMath.isSyncedSacred(data.isdeath$getModuleInt())
                    ? 0
                    : SektantCowMath.decodeSyncedVariant(data.isdeath$getModuleInt());
        }
        return getGuardianVariant(entity);
    }

    public static int getGuardianVariant(@Nullable Entity entity) {
        if (!isSektantCow(entity) || !(entity instanceof IsDeathMobData data)) {
            return 0;
        }
        if (isSacredData(entity, data)) {
            return 0;
        }
        if (entity.level().isClientSide) {
            return SektantCowMath.decodeSyncedVariant(data.isdeath$getModuleInt());
        }
        SektantCowController.RuntimeState rt = SektantCowController.getExistingRuntime(data);
        if (rt != null && rt.roleResolved) {
            return rt.variant;
        }
        return SektantCowController.getStateVariant(data.isdeath$getModuleState());
    }

    private static boolean isSacredFast(@Nullable Mob mob) {
        return mob instanceof IsDeathMobData data && isSacredData(mob, data);
    }

    private static boolean isSacredData(Entity entity, IsDeathMobData data) {
        if (entity.level().isClientSide) {
            return SektantCowMath.isSyncedSacred(data.isdeath$getModuleInt());
        }
        SektantCowController.RuntimeState rt = SektantCowController.getExistingRuntime(data);
        if (rt != null && rt.roleResolved) {
            return rt.sacred;
        }
        return SektantCowController.isStateSacred(data.isdeath$getModuleState());
    }

    @Override
    public boolean shouldResetVanillaAi() {
        return true;
    }

    @Override
    public void onAttach(Mob mob, CompoundTag state, boolean initialSpawn) {
        if (mob instanceof Cow cow) {
            // Decide role & variant FIRST so applyAi installs the exact Sacred vs Guardian goals
            SektantCowController.onAttach(cow, state, initialSpawn);
        }
        super.onAttach(mob, state, initialSpawn);
    }

    @Override
    public void applyAi(Mob mob, CompoundTag state) {
        if (!(mob instanceof Cow cow) || !(mob instanceof IsDeathMobData data)) {
            return;
        }
        GoalSelector goals = data.isdeath$getGoalSelector();
        goals.addGoal(0, new FloatGoal(cow));
        if (SektantCowController.isStateSacred(state)) {
            goals.addGoal(1, new SacredCowFleePlayerGoal(cow));
            goals.addGoal(2, new RandomStrollGoal(cow, 1.0));
            goals.addGoal(3, new LookAtPlayerGoal(cow, Player.class, 8.0f));
            goals.addGoal(4, new RandomLookAroundGoal(cow));
        } else {
            goals.addGoal(1, new GuardianZealotAttackGoal(cow));
            goals.addGoal(2, new GuardianSearchAndEscortGoal(cow));
            goals.addGoal(3, new LookAtPlayerGoal(cow, Player.class, 8.0f));
            goals.addGoal(4, new RandomLookAroundGoal(cow));
        }
    }

    @Override
    public void onTick(Mob mob, CompoundTag state) {
        if (mob instanceof Cow cow) {
            SektantCowController.tick(cow, state);
        }
    }

    @Override
    @Nullable
    public Boolean interceptHurt(Mob mob, DamageSource source, float amount) {
        if (mob instanceof Cow cow) {
            return SektantCowController.handleHurt(cow, source, amount);
        }
        return null;
    }

    @Override
    @Nullable
    public InteractionResult onPlayerInteract(Mob mob, Player player, InteractionHand hand) {
        if (mob instanceof Cow cow) {
            return SektantCowController.handleInteract(cow, player, hand);
        }
        return null;
    }

    @Override
    public void onCleanup(Mob mob, CompoundTag state) {
        if (mob instanceof Cow cow) {
            SektantCowController.onCleanup(cow);
        }
    }

    @Override
    public boolean blocksTargetAcquisition(Mob mob) {
        return isSacredFast(mob);
    }

    @Override
    public boolean blocksPlayerInteraction(Mob mob) {
        return isSacredFast(mob);
    }

    @Override
    public boolean preventsAllDrops(Mob mob) {
        return true;
    }

    @Override
    public boolean preventsBreeding(Mob mob) {
        return true;
    }

    @Override
    public boolean canWalkOnAnyFluid(Mob mob) {
        return isSacredFast(mob);
    }

    @Override
    public boolean isImmuneToFireAndLava(Mob mob) {
        return isSacredFast(mob);
    }

    @Override
    public boolean isImmuneToDrowning(Mob mob) {
        return isSacredFast(mob);
    }

    @Override
    public boolean ignoresFluidMovementAndPush(Mob mob) {
        return isSacredFast(mob);
    }

    @Override
    public boolean onStartRidingVehicle(Mob mob, Entity vehicle) {
        return !isSacredFast(mob);
    }

    @Override
    public boolean playCustomAmbientSound(Mob mob) {
        if (mob instanceof Cow cow && isSacredFast(mob)) {
            SektantCowController.playSacredAmbientSound(cow);
            return true;
        }
        return false;
    }

    @Override
    public boolean playCustomHurtSound(Mob mob, DamageSource source) {
        if (mob instanceof Cow cow && isSacredFast(mob)) {
            SektantCowController.playSacredHurtSound(cow);
            return true;
        }
        return false;
    }

    @Override
    public void initPhantomVisualState(Mob mob) {
        if (!(mob instanceof Cow cow) || !(cow instanceof IsDeathMobData data)) {
            return;
        }
        CompoundTag state = data.isdeath$getModuleState();
        boolean sacred;
        int variant;
        if (state.getBoolean(SektantCowController.NBT_ROLE_DECIDED)) {
            sacred = SektantCowController.isStateSacred(state);
            variant = sacred ? 0 : SektantCowController.getStateVariant(state);
        } else {
            sacred = SektantCowMath.isSacredRoll(cow.getRandom().nextInt(SektantCowMath.ROLL_DENOMINATOR));
            variant = sacred ? 0 : cow.getRandom().nextInt(SektantCowMath.GUARDIAN_VARIANT_COUNT);
        }
        data.isdeath$setModuleInt(SektantCowMath.encodeSyncState(sacred, variant));
        state.getAllKeys().clear();
    }
}
