package io.github.volodimirroskosnij.isdeath.module.chicken.magnet;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatController;
import io.github.volodimirroskosnij.isdeath.module.chicken.ChickenModule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * Paired Magnet Chicken module ({@code magnet}, "Магніт"):
 * spawns in Red + Blue 0.5x mini pairs (20 HP, -50% physical damage resistance, no breeding,
 * no eggs, zero loot), tames and heals (+1 heart) with Iron Ingots, mounts onto top of a player's
 * head via {@code Shift + Right-Click} (without occupying helmet/vehicle slots) to project a live
 * 3D HUD tracking arrow + distance + miniature dimension portals toward its twin, charges BOTH
 * halves into golden-glint invulnerability upon lightning strike (killable only by Freak Cat),
 * and links paired mortality.
 */
public final class MagnetChickenModule extends ChickenModule {

    public static final String ID = "magnet";

    public MagnetChickenModule() {
        super(ID);
    }

    public static boolean isMagnetChicken(@Nullable Entity entity) {
        return entity instanceof Chicken chicken && MagnetChickenController.isMobMagnetChicken(chicken);
    }

    public static MagnetPole getPole(@Nullable Entity entity) {
        if (entity instanceof Chicken chicken && chicken instanceof IsDeathMobData data) {
            return MagnetChickenMath.unpackPole(data.isdeath$getActionFlags());
        }
        return MagnetPole.RED;
    }

    public static boolean isTamed(@Nullable Entity entity) {
        return entity instanceof Chicken chicken
                && isMagnetChicken(chicken)
                && chicken instanceof IsDeathMobData data
                && MagnetChickenMath.isTamedFlag(data.isdeath$getActionFlags());
    }

    public static boolean isCharged(@Nullable Entity entity) {
        return entity instanceof Chicken chicken
                && isMagnetChicken(chicken)
                && chicken instanceof IsDeathMobData data
                && MagnetChickenMath.isChargedFlag(data.isdeath$getActionFlags());
    }

    public static boolean isFlyingVisual(@Nullable Entity entity) {
        return entity instanceof Chicken chicken
                && chicken instanceof IsDeathMobData data
                && MagnetChickenMath.isFlyingFlag(data.isdeath$getActionFlags());
    }

    @Override
    public float getWidthScale(Mob mob) {
        return MagnetChickenMath.SCALE;
    }

    @Override
    public float getHeightScale(Mob mob) {
        return MagnetChickenMath.SCALE;
    }

    @Override
    public double getMinRenderDistance(Mob mob) {
        return MagnetChickenMath.MIN_RENDER_DISTANCE;
    }

    @Override
    public boolean preventsBreeding(Mob mob) {
        return true;
    }

    @Override
    public boolean preventsAllDrops(Mob mob) {
        return true;
    }

    @Override
    public boolean shouldResetVanillaAi() {
        return true;
    }

    @Override
    public boolean isProtectedFromPhantomization(Mob mob) {
        if (isTamed(mob) || isCharged(mob)) {
            return true;
        }
        if (mob instanceof IsDeathMobData data) {
            CompoundTag state = data.isdeath$getModuleState();
            return state.getBoolean(MagnetChickenController.TAG_TAMED)
                    || state.getBoolean(MagnetChickenController.TAG_CHARGED);
        }
        return false;
    }

    @Override
    public void initPhantomVisualState(Mob mob) {
        if (mob instanceof IsDeathMobData data) {
            MagnetPole pole = mob.getRandom().nextBoolean() ? MagnetPole.BLUE : MagnetPole.RED;
            data.isdeath$setActionFlags(MagnetChickenMath.packActionFlags(pole, false, false, false));
        }
    }

    @Override
    public byte sanitizePhantomVisualActionFlags(Mob mob, byte currentFlags) {
        return (byte) (currentFlags & MagnetChickenMath.FLAG_POLE_BLUE);
    }

    @Override
    public boolean isImmuneToFireAndLava(Mob mob) {
        return isCharged(mob);
    }

    @Override
    public boolean isImmuneToDrowning(Mob mob) {
        return isCharged(mob);
    }

    @Override
    public boolean preventsFallDamage(Mob mob) {
        return true;
    }

    @Override
    public boolean isImmuneToAllEffects(Mob mob) {
        return isCharged(mob);
    }

    @Override
    public boolean isInvulnerableToDamageSource(Mob mob, DamageSource source) {
        if (source.is(DamageTypeTags.IS_FALL)) {
            return true;
        }
        if (!isCharged(mob)) {
            return false;
        }
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }
        if (FreakCatController.isAnyDeliveringRipKill()) {
            return false;
        }
        if (mob instanceof Chicken chicken && MagnetChickenController.isDyingFromPairLink(chicken)) {
            return false;
        }
        return true;
    }

    @Override
    @Nullable
    public Boolean interceptHurt(Mob mob, DamageSource source, float amount) {
        if (source.is(DamageTypeTags.IS_LIGHTNING) || source.is(DamageTypeTags.IS_FALL)) {
            return Boolean.FALSE;
        }
        if (isInvulnerableToDamageSource(mob, source)) {
            return Boolean.FALSE;
        }
        return null;
    }

    @Override
    public float adjustIncomingDamageAfterMagic(Mob mob, DamageSource source, float damage) {
        if (isCharged(mob)
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && !FreakCatController.isAnyDeliveringRipKill()) {
            return 0.0f;
        }
        return MagnetChickenMath.applyPhysicalResistance(source, damage);
    }

    @Override
    public boolean onStruckByLightning(Mob mob, ServerLevel level, LightningBolt lightning) {
        if (mob instanceof Chicken chicken && mob instanceof IsDeathMobData data) {
            return MagnetChickenController.onStruckByLightning(
                    chicken, level, lightning, data.isdeath$getModuleState());
        }
        return false;
    }

    @Override
    public void onAttach(Mob mob, CompoundTag state, boolean initialSpawn) {
        super.onAttach(mob, state, initialSpawn);
        applyStats(mob, initialSpawn);
        mob.refreshDimensions();
        if (mob instanceof Chicken chicken) {
            MagnetChickenController.onAttach(chicken, state, initialSpawn);
        }
    }

    @Override
    public void applyAi(Mob mob, CompoundTag state) {
        if (!(mob instanceof Chicken chicken) || !(mob instanceof IsDeathMobData data)) {
            return;
        }
        GoalSelector goals = data.isdeath$getGoalSelector();
        goals.addGoal(0, new FloatGoal(chicken));
        goals.addGoal(1, new PanicGoal(chicken, 1.35) {
            @Override
            public boolean canUse() {
                return !isCharged(chicken) && super.canUse();
            }
        });
        goals.addGoal(2, new MagnetFollowOwnerGoal(chicken));
        goals.addGoal(3, new MagnetPairStayTogetherGoal(chicken));
        goals.addGoal(4, new WaterAvoidingRandomStrollGoal(chicken, 1.0) {
            @Override
            public boolean canUse() {
                if (isTamed(chicken)
                        && chicken.level() instanceof ServerLevel srv
                        && MagnetChickenController.isOwnerOffline(srv, chicken)) {
                    return false;
                }
                return super.canUse();
            }
        });
        goals.addGoal(5, new LookAtPlayerGoal(chicken, Player.class, 6.0f));
        goals.addGoal(6, new RandomLookAroundGoal(chicken));
    }

    @Override
    public void onTick(Mob mob, CompoundTag state) {
        if (mob instanceof Chicken chicken) {
            MagnetChickenController.tick(chicken, state);
        }
    }

    @Override
    public void onBeforeSave(Mob mob, CompoundTag state) {
        if (mob instanceof Chicken chicken) {
            MagnetChickenController.onBeforeSave(chicken, state);
        }
    }

    @Override
    public void onPermanentRemoval(Mob mob, CompoundTag state, @Nullable DamageSource deathSource) {
        if (mob instanceof Chicken chicken) {
            MagnetChickenController.onPermanentRemoval(chicken, state, deathSource);
        }
    }

    @Override
    @Nullable
    public InteractionResult onPlayerInteract(Mob mob, Player player, InteractionHand hand) {
        if (mob instanceof Chicken chicken && mob instanceof IsDeathMobData data) {
            return MagnetChickenController.handleInteract(chicken, player, hand, data.isdeath$getModuleState());
        }
        return null;
    }

    private static void applyStats(Mob mob, boolean initialSpawn) {
        AttributeInstance maxHealth = mob.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(MagnetChickenMath.MAX_HEALTH);
        }
        if (initialSpawn || mob.getHealth() > (float) MagnetChickenMath.MAX_HEALTH) {
            mob.setHealth((float) MagnetChickenMath.MAX_HEALTH);
        }
    }
}
