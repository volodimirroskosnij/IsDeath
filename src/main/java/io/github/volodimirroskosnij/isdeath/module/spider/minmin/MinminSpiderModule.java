package io.github.volodimirroskosnij.isdeath.module.spider.minmin;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.spider.CaveSpiderModule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Cave Spider module {@code minmin}:
 * <ul>
 *   <li>Exact {@code x0.10} scale ({@code 0.07 x 0.05} hitbox) and {@code 0.5 HP}.</li>
 *   <li>Agile ({@code 0.34} speed), wall-climbing, pouncing, fall-damage immune, avoids water/lava,
 *       silent footsteps, drops zero items and zero XP.</li>
 *   <li>Always moves in a cohesive horde of {@code 5..30} spiders bound exclusively to one
 *       {@code minecraft:cobweb} nest (max 1 horde per cobweb, 10-block tether, automatic hatching
 *       every 4 seconds up to the horde's rolled cap, 3-stage pillar climb into elevated webs).</li>
 *   <li>Always aggressive (24/7, 10-block radius) toward every living mob (including other spiders),
 *       never attacking any {@code minmin}; every point-blank bite deals {@code 0.1} direct damage
 *       with zero camera shake, zero knockback, and zero i-frames plus 4s lethal basic Poison I
 *       that bypasses spider and undead immunities.</li>
 * </ul>
 */
public final class MinminSpiderModule extends CaveSpiderModule {

    public static final String ID = "minmin";

    public MinminSpiderModule() {
        super(ID);
    }

    public static boolean isMinminSpider(@Nullable Entity entity) {
        return entity instanceof CaveSpider spider && MinminSpiderController.isMobMinminSpider(spider);
    }

    public static boolean isClimbingSynced(@Nullable Entity entity) {
        return entity instanceof CaveSpider spider
                && isMinminSpider(spider)
                && spider instanceof IsDeathMobData data
                && (data.isdeath$getActionFlags() & MinminSpiderMath.ACTION_FLAG_CLIMBING) != 0;
    }

    @Override
    public boolean shouldResetVanillaAi() {
        return true;
    }

    @Override
    public float getWidthScale(Mob mob) {
        return MinminSpiderMath.SCALE;
    }

    @Override
    public float getHeightScale(Mob mob) {
        return MinminSpiderMath.SCALE;
    }

    @Override
    public float getShadowScale(Mob mob) {
        return MinminSpiderMath.SCALE;
    }

    @Override
    public double getMinRenderDistance(Mob mob) {
        return MinminSpiderMath.MIN_RENDER_DISTANCE;
    }

    @Override
    public boolean preventsFallDamage(Mob mob) {
        return true;
    }

    @Override
    public int getMaxFallDistance(Mob mob, int vanillaMaxFallDistance) {
        return 32;
    }

    @Override
    public boolean isPushableByEntities(Mob mob) {
        return false;
    }

    @Override
    public boolean preventsStepSound(Mob mob) {
        return true;
    }

    @Override
    public float adjustMeleeDamageToPlayer(Mob attacker, Player player, DamageSource source, float amount) {
        if (player.level().getDifficulty() == Difficulty.HARD) {
            return amount * (2.0f / 3.0f);
        }
        return amount;
    }

    @Override
    public boolean playCustomAmbientSound(Mob mob) {
        if (mob.getRandom().nextInt(6) == 0) {
            mob.playSound(SoundEvents.SPIDER_AMBIENT, 0.14f, 2.0f + mob.getRandom().nextFloat() * 0.30f);
        }
        return true;
    }

    @Override
    public boolean playCustomHurtSound(Mob mob, DamageSource source) {
        mob.playSound(SoundEvents.SPIDER_HURT, 0.24f, 2.0f + mob.getRandom().nextFloat() * 0.25f);
        return true;
    }

    @Override
    public boolean preventsAllDrops(Mob mob) {
        return true;
    }

    @Override
    public void onAttach(Mob mob, CompoundTag state, boolean initialSpawn) {
        super.onAttach(mob, state, initialSpawn);
        AttributeInstance maxHealth = mob.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null && maxHealth.getBaseValue() != MinminSpiderMath.MAX_HEALTH) {
            maxHealth.setBaseValue(MinminSpiderMath.MAX_HEALTH);
        }
        if (initialSpawn || mob.getHealth() > (float) MinminSpiderMath.MAX_HEALTH) {
            mob.setHealth((float) MinminSpiderMath.MAX_HEALTH);
        }
        AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.getBaseValue() != MinminSpiderMath.MOVEMENT_SPEED) {
            speed.setBaseValue(MinminSpiderMath.MOVEMENT_SPEED);
        }
        AttributeInstance followRange = mob.getAttribute(Attributes.FOLLOW_RANGE);
        if (followRange != null && followRange.getBaseValue() < MinminSpiderMath.FOLLOW_RANGE) {
            followRange.setBaseValue(MinminSpiderMath.FOLLOW_RANGE);
        }
        AttributeInstance attackDamage = mob.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attackDamage != null && attackDamage.getBaseValue() != MinminSpiderMath.BITE_DAMAGE) {
            attackDamage.setBaseValue(MinminSpiderMath.BITE_DAMAGE);
        }
        mob.refreshDimensions();
        if (mob instanceof CaveSpider spider) {
            if (mob instanceof IsDeathMobData data) {
                data.isdeath$setNavigation(new MinminWallClimberNavigation(spider, spider.level()));
            }
            MinminSpiderController.onAttach(spider, state, initialSpawn);
        }
    }

    @Override
    public void applyAi(Mob mob, CompoundTag state) {
        if (!(mob instanceof CaveSpider spider) || !(mob instanceof IsDeathMobData data)) {
            return;
        }
        GoalSelector goals = data.isdeath$getGoalSelector();
        goals.addGoal(0, new FloatGoal(spider));
        goals.addGoal(1, new MinminAttackGoal(spider));
        goals.addGoal(2, new MinminHordeMoveAndCobwebGoal(spider));
        goals.addGoal(3, new RandomLookAroundGoal(spider));

        GoalSelector targets = data.isdeath$getTargetSelector();
        targets.addGoal(1, new MinminNearestEnemyTargetGoal(spider));
    }

    @Override
    public void onTick(Mob mob, CompoundTag state) {
        if (mob instanceof CaveSpider spider) {
            MinminSpiderController.tick(spider, state);
        }
    }

    @Override
    public void onBeforeSave(Mob mob, CompoundTag state) {
        if (mob instanceof CaveSpider spider) {
            MinminSpiderController.onBeforeSave(spider, state);
        }
    }

    @Override
    public void onCleanup(Mob mob, CompoundTag state) {
        if (mob instanceof CaveSpider spider) {
            MinminSpiderController.onCleanup(spider);
        }
    }

    @Override
    @Nullable
    public Boolean handleCustomCaveSpiderAttack(Mob mob, Entity target) {
        if (mob instanceof CaveSpider spider) {
            return MinminSpiderController.executeMinminBite(spider, target);
        }
        return null;
    }
}
