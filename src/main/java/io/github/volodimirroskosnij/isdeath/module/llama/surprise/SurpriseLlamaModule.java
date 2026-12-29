package io.github.volodimirroskosnij.isdeath.module.llama.surprise;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.llama.LlamaModule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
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
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.LlamaSpit;
import org.jetbrains.annotations.Nullable;

/**
 * Surprise Llama module ({@code surprise}, "Нежданчик"):
 * <ul>
 *   <li>Cannot be mounted or ridden by players.</li>
 *   <li>Mad-alchemist Llama whose spit inflicts completely random potion effects (levels I-IV).</li>
 *   <li>Carries 4 visible side flasks (2 per side). While standing in combat, drops 1 flask every 10 seconds
 *       to the ground; on shatter, it buffs ONLY itself with a random beneficial potion effect and hides that
 *       flask on the 3D model. After all 4 flasks are consumed, they restock on the model and repeat.</li>
 * </ul>
 */
public final class SurpriseLlamaModule extends LlamaModule {

    public static final String ID = "surprise";

    public static final double FOLLOW_RANGE = 32.0;
    public static final int MAX_SIDE_FLASKS = 4;

    public static final byte ACTION_FLAG_CHARGING_SPIT = 1 << 0;
    public static final int ACTION_FLASKS_SHIFT = 1;
    public static final int ACTION_FLASKS_MASK = 0x07 << ACTION_FLASKS_SHIFT;
    public static final byte ACTION_FLAG_DROPPING_FLASK = 1 << 4;

    public SurpriseLlamaModule() {
        super(ID);
    }

    public static byte packActionFlags(boolean chargingSpit, int flasksRemaining, boolean droppingFlask) {
        int clampedFlasks = Mth.clamp(flasksRemaining, 0, MAX_SIDE_FLASKS);
        int flags = (clampedFlasks << ACTION_FLASKS_SHIFT) & ACTION_FLASKS_MASK;
        if (chargingSpit) {
            flags |= ACTION_FLAG_CHARGING_SPIT;
        }
        if (droppingFlask) {
            flags |= ACTION_FLAG_DROPPING_FLASK;
        }
        return (byte) flags;
    }

    public static boolean isSurpriseLlama(@Nullable Entity entity) {
        return entity instanceof Llama llama && SurpriseLlamaController.isMobSurpriseLlama(llama);
    }

    public static boolean isChargingSpit(@Nullable Entity entity) {
        return entity instanceof Llama llama
                && isSurpriseLlama(llama)
                && llama instanceof IsDeathMobData data
                && (data.isdeath$getActionFlags() & ACTION_FLAG_CHARGING_SPIT) != 0;
    }

    public static int getFlasksRemaining(@Nullable Entity entity) {
        if (!(entity instanceof Llama llama) || !isSurpriseLlama(llama) || !(llama instanceof IsDeathMobData data)) {
            return MAX_SIDE_FLASKS;
        }
        int raw = (data.isdeath$getActionFlags() & ACTION_FLASKS_MASK) >>> ACTION_FLASKS_SHIFT;
        return Mth.clamp(raw, 0, MAX_SIDE_FLASKS);
    }

    public static boolean isDroppingFlask(@Nullable Entity entity) {
        return entity instanceof Llama llama
                && isSurpriseLlama(llama)
                && llama instanceof IsDeathMobData data
                && (data.isdeath$getActionFlags() & ACTION_FLAG_DROPPING_FLASK) != 0;
    }

    /**
     * Returns the 0-based index ({@code 0..3}) of the side flask currently falling toward the ground,
     * or {@code -1} if no flask is currently dropping.
     */
    public static int getDroppingFlaskIndex(boolean droppingFlask, int flasksRemaining) {
        if (!droppingFlask || flasksRemaining < 1 || flasksRemaining > MAX_SIDE_FLASKS) {
            return -1;
        }
        return MAX_SIDE_FLASKS - flasksRemaining;
    }

    public static int getDroppingFlaskIndex(@Nullable Entity entity) {
        return getDroppingFlaskIndex(isDroppingFlask(entity), getFlasksRemaining(entity));
    }

    /**
     * Returns whether side flask {@code flaskIndex} ({@code 0..3}) should currently be visible on the 3D model.
     * Flasks are consumed sequentially {@code 0 -> 1 -> 2 -> 3} and restock all at once when count resets to 4.
     */
    public static boolean isFlaskVisible(int flasksRemaining, int flaskIndex) {
        if (flaskIndex < 0 || flaskIndex >= MAX_SIDE_FLASKS) {
            return false;
        }
        int consumed = MAX_SIDE_FLASKS - Mth.clamp(flasksRemaining, 0, MAX_SIDE_FLASKS);
        return flaskIndex >= consumed;
    }

    @Override
    public boolean shouldResetVanillaAi() {
        return true;
    }

    @Override
    public boolean canAcceptPassenger(Mob mob, Entity passenger) {
        return false;
    }

    @Override
    @Nullable
    public InteractionResult onPlayerInteract(Mob mob, Player player, InteractionHand hand) {
        // Block mounting, taming, carpet equipping, and llama inventory opening completely
        return InteractionResult.PASS;
    }

    @Override
    public void onAttach(Mob mob, CompoundTag state, boolean initialSpawn) {
        super.onAttach(mob, state, initialSpawn);
        AttributeInstance followRange = mob.getAttribute(Attributes.FOLLOW_RANGE);
        if (followRange != null && followRange.getBaseValue() < FOLLOW_RANGE) {
            followRange.setBaseValue(FOLLOW_RANGE);
        }
        if (mob.isVehicle()) {
            mob.ejectPassengers();
        }
        if (mob instanceof Llama llama) {
            SurpriseLlamaController.initState(llama, state, initialSpawn);
        }
    }

    @Override
    public void applyAi(Mob mob, CompoundTag state) {
        if (!(mob instanceof Llama llama) || !(mob instanceof IsDeathMobData data)) {
            return;
        }
        GoalSelector goals = data.isdeath$getGoalSelector();
        goals.addGoal(0, new FloatGoal(llama));
        goals.addGoal(1, new SurpriseLlamaAttackGoal(llama));
        goals.addGoal(2, new WaterAvoidingRandomStrollGoal(llama, 0.75));
        goals.addGoal(3, new LookAtPlayerGoal(llama, Player.class, 10.0f));
        goals.addGoal(4, new RandomLookAroundGoal(llama));

        GoalSelector targets = data.isdeath$getTargetSelector();
        targets.addGoal(1, new HurtByTargetGoal(llama));
    }

    @Override
    @Nullable
    public Boolean interceptHurt(Mob mob, DamageSource source, float amount) {
        if (mob instanceof Llama llama) {
            SurpriseLlamaController.onProvoked(llama, source);
        }
        return null;
    }

    @Override
    public void onTick(Mob mob, CompoundTag state) {
        if (mob instanceof Llama llama) {
            SurpriseLlamaController.tick(llama, state);
        }
    }

    @Override
    public boolean onLlamaSpitHitEntity(Mob owner, LlamaSpit spit, Entity target) {
        if (owner instanceof Llama llama) {
            return SurpriseLlamaController.handleSpitImpact(llama, spit, target);
        }
        return false;
    }

    @Override
    public void onLlamaSpitTick(Mob owner, LlamaSpit spit) {
        SurpriseLlamaController.tickSpitTrail(spit);
    }

    @Override
    public void initPhantomVisualState(Mob mob) {
        if (mob instanceof IsDeathMobData data) {
            data.isdeath$setActionFlags(packActionFlags(false, MAX_SIDE_FLASKS, false));
        }
    }

    @Override
    public byte sanitizePhantomVisualActionFlags(Mob mob, byte currentFlags) {
        return (byte) (currentFlags & ACTION_FLASKS_MASK);
    }
}
