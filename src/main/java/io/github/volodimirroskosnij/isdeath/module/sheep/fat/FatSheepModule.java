package io.github.volodimirroskosnij.isdeath.module.sheep.fat;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.sheep.SheepModule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Fat Sheep ("Жирич") adult sheep module ({@code fat_sheep}):
 * <ul>
 *   <li>Starts at 10 hearts ({@code 20 HP}) with normal adult sheep dimensions (Stage 1).</li>
 *   <li>Devours grassy turf (leaving plain dirt), farmland, crops, reachable leaves, hay bales,
 *       flowers, and dropped/hand-fed food at high speed.</li>
 *   <li>Gains {@code +0.5} heart per regular meal and {@code +1} heart per hay bale, growing model
 *       and hitbox smoothly across 3 stages up to {@code 5x5} blocks over 80 meals.</li>
 *   <li>Movement speed decreases with every meal until completely immobile at {@code 5x5}, where it
 *       starves to death unless sheared smaller or fed directly in front of its snout.</li>
 *   <li>Full knockback immunity and {@code 4x} incoming fire damage.</li>
 *   <li>Shearing shrinks model, hitbox, and max HP back down, restores speed, drops 1-2 dyed wool,
 *       and carries an escalating chance ({@code 5% -> 60%}) to shatter shears instantly.</li>
 * </ul>
 */
public final class FatSheepModule extends SheepModule {

    public static final String ID = "fat_sheep";

    public static final byte ACTION_FLAG_EATING = 1 << 0;
    public static final byte ACTION_FLAG_IMMOBILE = 1 << 1;
    public static final byte ACTION_FLAG_STARVING = 1 << 2;

    public FatSheepModule() {
        super(ID);
    }

    public static boolean isFatSheep(@Nullable Entity entity) {
        return entity instanceof Sheep sheep && FatSheepController.isMobFatSheep(sheep);
    }

    public static boolean isImmobile(@Nullable Entity entity) {
        return entity instanceof Sheep sheep
                && isFatSheep(sheep)
                && sheep instanceof IsDeathMobData data
                && ((data.isdeath$getActionFlags() & ACTION_FLAG_IMMOBILE) != 0
                || FatSheepGrowthMath.isImmobile(data.isdeath$getModuleInt()));
    }

    public static boolean isStarving(@Nullable Entity entity) {
        return entity instanceof Sheep sheep
                && isFatSheep(sheep)
                && sheep instanceof IsDeathMobData data
                && (data.isdeath$getActionFlags() & ACTION_FLAG_STARVING) != 0;
    }

    @Override
    public boolean shouldResetVanillaAi() {
        return true;
    }

    @Override
    public boolean isImmuneToKnockback(Mob mob) {
        return mob instanceof Sheep sheep
                && FatSheepGrowthMath.isImmobile(FatSheepController.getSyncedEatCount(sheep));
    }

    @Override
    public boolean ignoresExplosionKnockback(Mob mob) {
        return mob instanceof Sheep sheep
                && FatSheepGrowthMath.isImmobile(FatSheepController.getSyncedEatCount(sheep));
    }

    @Override
    public boolean isPushableByEntities(Mob mob) {
        if (mob instanceof Sheep sheep) {
            return !FatSheepGrowthMath.isImmobile(FatSheepController.getSyncedEatCount(sheep));
        }
        return true;
    }

    @Override
    public boolean canJumpFromGround(Mob mob) {
        if (mob instanceof Sheep sheep) {
            return !FatSheepGrowthMath.isImmobile(FatSheepController.getSyncedEatCount(sheep));
        }
        return true;
    }

    @Override
    public float adjustIncomingDamageAfterMagic(Mob mob, DamageSource source, float damage) {
        if (damage > 0.0f && source != null && source.is(DamageTypeTags.IS_FIRE)) {
            return damage * FatSheepGrowthMath.FIRE_DAMAGE_MULTIPLIER;
        }
        return damage;
    }

    @Override
    public float getWidthScale(Mob mob) {
        if (mob instanceof Sheep sheep) {
            return FatSheepGrowthMath.computeWidthScale(FatSheepController.getSyncedEatCount(sheep));
        }
        return 1.0f;
    }

    @Override
    public float getHeightScale(Mob mob) {
        if (mob instanceof Sheep sheep) {
            return FatSheepGrowthMath.computeHeightScale(FatSheepController.getSyncedEatCount(sheep));
        }
        return 1.0f;
    }

    @Override
    public float getShadowScale(Mob mob) {
        return getWidthScale(mob);
    }

    @Override
    public void onAttach(Mob mob, CompoundTag state, boolean initialSpawn) {
        super.onAttach(mob, state, initialSpawn);
        if (mob instanceof Sheep sheep) {
            FatSheepController.onAttach(sheep, state, initialSpawn);
        }
    }

    @Override
    public void applyAi(Mob mob, CompoundTag state) {
        if (!(mob instanceof Sheep sheep) || !(mob instanceof IsDeathMobData data)) {
            return;
        }
        GoalSelector goals = data.isdeath$getGoalSelector();
        goals.addGoal(0, new FloatGoal(sheep));
        goals.addGoal(1, new FatSheepEatGoal(sheep));
        goals.addGoal(2, new FatSheepWanderGoal(sheep));
        goals.addGoal(3, new LookAtPlayerGoal(sheep, Player.class, 8.0f));
        goals.addGoal(4, new RandomLookAroundGoal(sheep));
    }

    @Override
    public void onTick(Mob mob, CompoundTag state) {
        if (mob instanceof Sheep sheep) {
            FatSheepController.tick(sheep, state);
        }
    }

    @Override
    @Nullable
    public InteractionResult onPlayerInteract(Mob mob, Player player, InteractionHand hand) {
        if (mob instanceof Sheep sheep) {
            return FatSheepController.handlePlayerInteract(sheep, player, hand);
        }
        return null;
    }

    @Override
    public void onPermanentRemoval(Mob mob, CompoundTag state, @Nullable DamageSource deathSource) {
        if (deathSource != null
                && mob instanceof Sheep sheep
                && sheep.hasCustomName()
                && "jeb_".equals(sheep.getName().getString())) {
            sheep.setColor(FatSheepController.resolveShearWoolColor(sheep));
        }
    }

    @Override
    public byte sanitizePhantomVisualActionFlags(Mob mob, byte currentFlags) {
        if (mob instanceof Sheep sheep
                && FatSheepGrowthMath.isImmobile(FatSheepController.getSyncedEatCount(sheep))) {
            return ACTION_FLAG_IMMOBILE;
        }
        return 0;
    }
}
