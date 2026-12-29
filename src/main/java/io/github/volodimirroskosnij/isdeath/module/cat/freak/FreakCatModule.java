package io.github.volodimirroskosnij.isdeath.module.cat.freak;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.cat.CatModule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Adult Cat Freak module ({@code freak_cat}, "Фріки" / "Freak"):
 * disguises as a peaceful untameable, unbreedable vanilla Cat (10 HP) that flees from all creatures,
 * but if any living entity (other than Creative/Spectator players) approaches within 2.8 blocks,
 * unfolds into a tall bipedal cryptid in an invulnerable 1-scene cutscene that grabs the victim
 * sideways, rips it in half for an instant kill, and folds seamlessly back into a normal cat.
 */
public final class FreakCatModule extends CatModule {

    public static final String ID = "freak_cat";

    public FreakCatModule() {
        super(ID);
    }

    public static boolean isFreakCat(@Nullable Entity entity) {
        return entity instanceof Cat cat && FreakCatController.isMobFreakCat(cat);
    }

    public static FreakCatPhase getSyncedPhase(@Nullable Entity entity) {
        if (entity instanceof Cat cat && isFreakCat(cat) && cat instanceof IsDeathMobData data) {
            return FreakCatMath.unpackPhase(data.isdeath$getActionFlags());
        }
        return FreakCatPhase.DISGUISED;
    }

    public static float getSyncedPhaseProgress(@Nullable Entity entity) {
        if (entity instanceof Cat cat && isFreakCat(cat) && cat instanceof IsDeathMobData data) {
            return FreakCatMath.unpackProgress(data.isdeath$getActionFlags());
        }
        return 0.0f;
    }

    public static int getSyncedVictimId(@Nullable Entity entity) {
        if (entity instanceof Cat cat && isFreakCat(cat) && cat instanceof IsDeathMobData data) {
            return data.isdeath$getModuleInt();
        }
        return 0;
    }

    public static boolean isInCutscene(@Nullable Entity entity) {
        return getSyncedPhase(entity).isCutscene();
    }

    @Override
    public boolean shouldResetVanillaAi() {
        return true;
    }

    @Override
    public boolean blocksTargetAcquisition(Mob mob) {
        return true;
    }

    @Override
    public boolean blocksPlayerInteraction(Mob mob) {
        return true;
    }

    @Override
    public boolean preventsBreeding(Mob mob) {
        return true;
    }

    @Override
    public float getWidthScale(Mob mob) {
        return FreakCatMath.computeWidthScale(getSyncedPhase(mob));
    }

    @Override
    public float getHeightScale(Mob mob) {
        return FreakCatMath.computeHeightScale(getSyncedPhase(mob));
    }

    @Override
    public boolean isImmuneToKnockback(Mob mob) {
        return isInCutscene(mob);
    }

    @Override
    public boolean isPushableByEntities(Mob mob) {
        return !isInCutscene(mob);
    }

    @Override
    public boolean ignoresFluidMovementAndPush(Mob mob) {
        return isInCutscene(mob);
    }

    @Override
    public boolean isImmuneToFireAndLava(Mob mob) {
        return isInCutscene(mob);
    }

    @Override
    public boolean isImmuneToDrowning(Mob mob) {
        return isInCutscene(mob);
    }

    @Override
    public boolean preventsFallDamage(Mob mob) {
        return true;
    }

    @Override
    public boolean onStartRidingVehicle(Mob mob, Entity vehicle) {
        return !isInCutscene(mob);
    }

    @Override
    @Nullable
    public Boolean interceptHurt(Mob mob, DamageSource source, float amount) {
        return isInCutscene(mob) ? Boolean.FALSE : null;
    }

    @Override
    public boolean onInterceptLethalDamage(Mob mob, DamageSource source) {
        return mob instanceof Cat cat && FreakCatController.tryInterceptDeathForRevenge(cat, source);
    }

    @Override
    @Nullable
    public InteractionResult onPlayerInteract(Mob mob, Player player, InteractionHand hand) {
        // Untameable & unbreedable — ignore all right-click feeding/taming interactions
        return InteractionResult.PASS;
    }

    @Override
    public void onAttach(Mob mob, CompoundTag state, boolean initialSpawn) {
        super.onAttach(mob, state, initialSpawn);
        AttributeInstance maxHp = mob.getAttribute(Attributes.MAX_HEALTH);
        if (maxHp != null) {
            maxHp.setBaseValue(FreakCatMath.VANILLA_CAT_MAX_HEALTH);
        }
        if (initialSpawn || mob.getHealth() > (float) FreakCatMath.VANILLA_CAT_MAX_HEALTH) {
            mob.setHealth((float) FreakCatMath.VANILLA_CAT_MAX_HEALTH);
        }
        if (mob instanceof Cat cat) {
            FreakCatController.onAttach(cat, state, initialSpawn);
        }
    }

    @Override
    public void applyAi(Mob mob, CompoundTag state) {
        if (!(mob instanceof Cat cat) || !(mob instanceof IsDeathMobData data)) {
            return;
        }
        GoalSelector goals = data.isdeath$getGoalSelector();
        goals.addGoal(0, new FloatGoal(cat));
        goals.addGoal(1, new FreakCatFleeGoal(cat));
        goals.addGoal(2, new WaterAvoidingRandomStrollGoal(cat, 0.8));
        goals.addGoal(3, new LookAtPlayerGoal(cat, Player.class, 8.0f));
    }

    @Override
    public void onTick(Mob mob, CompoundTag state) {
        if (mob instanceof Cat cat) {
            FreakCatController.tick(cat, state);
        }
    }

    @Override
    public void onCleanup(Mob mob, CompoundTag state) {
        if (mob instanceof Cat cat) {
            FreakCatController.onCleanup(cat);
        }
    }

    @Override
    public int sanitizePhantomVisualModuleInt(Mob mob, int currentModuleInt) {
        return 0;
    }
}
