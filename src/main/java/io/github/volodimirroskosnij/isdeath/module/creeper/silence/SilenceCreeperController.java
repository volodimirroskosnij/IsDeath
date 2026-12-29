package io.github.volodimirroskosnij.isdeath.module.creeper.silence;

import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameRules;
import org.jetbrains.annotations.Nullable;

/**
 * Server-side controller for the {@code silence} Creeper:
 * zero-allocation {@code O(P)} LOD player scanning, door-compatible navigation setup,
 * invulnerability enforcement (void, {@code /kill}, and self-detonation only), and silent
 * {@code 3.0f} explosions without {@code ClientboundExplodePacket} audio.
 */
public final class SilenceCreeperController {

    private static final ThreadLocal<Integer> SELF_DETONATING_ENTITY_ID = new ThreadLocal<>();

    private SilenceCreeperController() {
    }

    public static boolean isMobSilenceCreeper(@Nullable Mob mob) {
        return mob instanceof IsDeathMobData data && SilenceCreeperModule.ID.equals(data.isdeath$getModuleId());
    }

    static SilenceRuntimeState getOrCreateRuntimeState(Creeper creeper) {
        if (creeper instanceof IsDeathMobData data) {
            if (data.isdeath$getRuntimeData() instanceof SilenceRuntimeState existing) {
                return existing;
            }
            SilenceRuntimeState created = new SilenceRuntimeState();
            data.isdeath$setRuntimeData(created);
            return created;
        }
        return new SilenceRuntimeState();
    }

    public static boolean isSelfDetonating(@Nullable Mob mob) {
        if (mob == null) {
            return false;
        }
        Integer activeId = SELF_DETONATING_ENTITY_ID.get();
        return activeId != null && activeId == mob.getId();
    }

    /**
     * Returns {@code true} when this damage source must be completely ignored by {@code silence}.
     * Only void ({@link DamageTypes#FELL_OUT_OF_WORLD}), {@code /kill} ({@link DamageTypes#GENERIC_KILL}),
     * and the creeper's own self-detonation are permitted.
     */
    public static boolean isInvulnerableTo(Mob mob, @Nullable DamageSource source) {
        if (isSelfDetonating(mob)) {
            return false;
        }
        if (source != null
                && (source.is(DamageTypes.FELL_OUT_OF_WORLD) || source.is(DamageTypes.GENERIC_KILL))) {
            return false;
        }
        return true;
    }

    static boolean isValidPlayerTarget(@Nullable Player player) {
        return player != null
                && player.isAlive()
                && !player.isRemoved()
                && !player.isCreative()
                && !player.isSpectator();
    }

    public static void onAttach(Creeper creeper, CompoundTag state, boolean initialSpawn) {
        creeper.setSilent(true);
        creeper.setInvisible(true);
        creeper.clearFire();
        creeper.removeAllEffects();
        if (creeper.getNavigation() instanceof GroundPathNavigation groundNav) {
            groundNav.setCanPassDoors(true);
        }
        SilenceRuntimeState runtime = getOrCreateRuntimeState(creeper);
        runtime.detonated = false;
        runtime.initialScanDone = false;
        runtime.nextScanTick = 0;
        runtime.repathCooldown = 0;
        runtime.failedRepathBackoff = 0;
        runtime.hasLastTargetPos = false;
        creeper.refreshDimensions();
    }

    public static void tick(Creeper creeper, CompoundTag state) {
        if (!(creeper.level() instanceof ServerLevel level) || !creeper.isAlive() || creeper.isRemoved()) {
            return;
        }
        if (!creeper.isInvisible()) {
            creeper.setInvisible(true);
        }
        if (creeper.isOnFire()) {
            creeper.clearFire();
        }
        if (!creeper.getActiveEffects().isEmpty()) {
            creeper.removeAllEffects();
        }

        SilenceRuntimeState runtime = getOrCreateRuntimeState(creeper);
        if (runtime.detonated) {
            creeper.discard();
            return;
        }
        if (creeper.tickCount < runtime.nextScanTick) {
            return;
        }

        double cx = creeper.getX();
        double cy = creeper.getY() + creeper.getBbHeight() * 0.5;
        double cz = creeper.getZ();

        List<ServerPlayer> players = level.players();
        ServerPlayer nearest = null;
        double nearestDistSqr = Double.POSITIVE_INFINITY;

        for (int i = 0, size = players.size(); i < size; i++) {
            ServerPlayer player = players.get(i);
            if (!isValidPlayerTarget(player)) {
                continue;
            }
            double px = player.getX();
            double py = player.getY() + player.getBbHeight() * 0.5;
            double pz = player.getZ();
            double dx = px - cx;
            double dy = py - cy;
            double dz = pz - cz;
            double distSqr = dx * dx + dy * dy + dz * dz;
            if (distSqr <= SilenceCreeperMath.TRIGGER_RADIUS_SQR) {
                detonate(level, creeper, runtime);
                return;
            }
            if (distSqr < nearestDistSqr) {
                nearestDistSqr = distSqr;
                nearest = player;
            }
        }

        if (nearest != null && nearestDistSqr <= SilenceCreeperMath.FOLLOW_RANGE_SQR) {
            if (creeper.getTarget() != nearest) {
                creeper.setTarget(nearest);
            }
        } else if (creeper.getTarget() != null) {
            creeper.setTarget(null);
        }

        int interval = SilenceCreeperMath.computeScanInterval(nearestDistSqr);
        if (!runtime.initialScanDone) {
            runtime.initialScanDone = true;
            runtime.nextScanTick = creeper.tickCount
                    + SilenceCreeperMath.computeInitialStagger(creeper.getId(), interval);
        } else {
            runtime.nextScanTick = creeper.tickCount + interval;
        }
    }

    /**
     * Executes an instant, completely silent {@code 3.0f} explosion without sending
     * {@code ClientboundExplodePacket} (preventing client-side {@code GENERIC_EXPLODE} audio),
     * syncs blast knockback to affected players, and discards the creeper with zero drops or clouds.
     */
    static void detonate(ServerLevel level, Creeper creeper, SilenceRuntimeState runtime) {
        if (runtime.detonated || creeper.isRemoved()) {
            return;
        }
        runtime.detonated = true;
        SELF_DETONATING_ENTITY_ID.set(creeper.getId());
        try {
            Explosion.BlockInteraction interaction = level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
                    ? Explosion.BlockInteraction.DESTROY_WITH_DECAY
                    : Explosion.BlockInteraction.KEEP;
            Explosion explosion = new Explosion(
                    level,
                    creeper,
                    null,
                    null,
                    creeper.getX(),
                    creeper.getY() + creeper.getBbHeight() * 0.35,
                    creeper.getZ(),
                    SilenceCreeperMath.EXPLOSION_POWER,
                    false,
                    interaction
            );
            explosion.explode();
            explosion.finalizeExplosion(false);
            for (Player hitPlayer : explosion.getHitPlayers().keySet()) {
                if (hitPlayer instanceof ServerPlayer serverPlayer) {
                    serverPlayer.hurtMarked = true;
                }
            }
            creeper.discard();
        } finally {
            SELF_DETONATING_ENTITY_ID.remove();
        }
    }
}
