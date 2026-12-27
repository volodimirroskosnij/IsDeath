package io.github.volodimirroskosnij.isdeath.effect;

import io.github.volodimirroskosnij.isdeath.module.IsDeathLivingData;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SektantCowModule;
import java.util.List;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jetbrains.annotations.Nullable;

/**
 * Manages the custom {@link IsDeathEffects#TOTEM_BLESSING} status effect and the permanent
 * sacrilege curse that strips and forbids all Totems &amp; blessings from anyone who harms a Sacred Cow.
 */
public final class TotemBlessingService {

    public static final int REVIVE_REGEN_TICKS = 900;
    public static final int REVIVE_ABSORPTION_TICKS = 100;
    public static final int REVIVE_FIRE_RES_TICKS = 800;
    public static final int CURSE_DARKNESS_TICKS = 45;
    public static final byte ENTITY_EVENT_TOTEM_POP = 35;

    private static final double FORCED_PARTICLE_RANGE_SQR = 48.0 * 48.0;
    private static final int CURSE_RING_POINTS = 16;

    private TotemBlessingService() {
    }

    public static boolean isTotemBlessingEffect(@Nullable MobEffectInstance effect) {
        return effect != null && effect.getEffect() == IsDeathEffects.TOTEM_BLESSING;
    }

    public static boolean isTotemBanned(@Nullable LivingEntity entity) {
        return entity instanceof IsDeathLivingData data && data.isdeath$isTotemBanned();
    }

    /**
     * Permanently bans {@code entity} from ever receiving {@link IsDeathEffects#TOTEM_BLESSING}
     * or using any Totem of Undying (including vanilla hand-held totems), playing unmistakable
     * curse audio, forced-visible dark-gold shatter particles, and a brief Darkness vignette.
     */
    public static void banFromTotems(@Nullable LivingEntity entity) {
        if (entity == null || !(entity instanceof IsDeathLivingData data)) {
            return;
        }
        if (entity instanceof Mob mob && SektantCowModule.isSacredCow(mob)) {
            return;
        }
        boolean newlyBanned = !data.isdeath$isTotemBanned();
        data.isdeath$setTotemBanned(true);
        if (entity.hasEffect(IsDeathEffects.TOTEM_BLESSING)) {
            entity.removeEffect(IsDeathEffects.TOTEM_BLESSING);
        }
        if (entity.level() instanceof ServerLevel level) {
            if (newlyBanned) {
                playInitialCurseEffects(level, entity);
            } else {
                playCurseReminderEffects(level, entity);
            }
        }
    }

    private static void playInitialCurseEffects(ServerLevel level, LivingEntity entity) {
        level.playSound(null, entity.blockPosition(), SoundEvents.ELDER_GUARDIAN_CURSE,
                SoundSource.HOSTILE, 0.95f, 0.85f);
        level.playSound(null, entity.blockPosition(), SoundEvents.TOTEM_USE,
                SoundSource.HOSTILE, 0.75f, 0.45f);
        level.playSound(null, entity.blockPosition(), SoundEvents.BELL_RESONATE,
                SoundSource.HOSTILE, 0.85f, 0.50f);

        List<ServerPlayer> players = level.players();
        if (!players.isEmpty()) {
            double cx = entity.getX();
            double cy = entity.getY() + entity.getBbHeight() * 0.55;
            double cz = entity.getZ();
            for (ServerPlayer viewer : players) {
                if (viewer.distanceToSqr(cx, cy, cz) > FORCED_PARTICLE_RANGE_SQR) {
                    continue;
                }
                for (int i = 0; i < CURSE_RING_POINTS; i++) {
                    double angle = (Math.PI * 2.0 * i) / CURSE_RING_POINTS;
                    double rx = cx + Math.cos(angle) * 1.15;
                    double rz = cz + Math.sin(angle) * 1.15;
                    level.sendParticles(viewer, ParticleTypes.SOUL, true, rx, cy, rz, 1, 0.04, 0.12, 0.04, 0.03);
                    level.sendParticles(viewer, ParticleTypes.WITCH, true, rx, cy + 0.15, rz,
                            1, 0.05, 0.10, 0.05, 0.02);
                }
                level.sendParticles(viewer, ParticleTypes.SCULK_SOUL, true, cx, cy + 0.2, cz,
                        14, 0.45, 0.55, 0.45, 0.05);
                level.sendParticles(viewer, ParticleTypes.LARGE_SMOKE, true, cx, cy, cz,
                        12, 0.40, 0.40, 0.40, 0.03);
                level.sendParticles(viewer, ParticleTypes.TOTEM_OF_UNDYING, true, cx, cy + 0.25, cz,
                        16, 0.50, 0.45, 0.50, 0.12);
            }
        }

        if (entity instanceof ServerPlayer player) {
            player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, CURSE_DARKNESS_TICKS, 0, false, false, false));
        }
    }

    private static void playCurseReminderEffects(ServerLevel level, LivingEntity entity) {
        level.playSound(null, entity.blockPosition(), SoundEvents.GLASS_BREAK,
                SoundSource.HOSTILE, 0.65f, 0.55f);
        spawnDarkCurseBurst(level, entity, 8, 6);
    }

    private static void playCurseDenialEffects(ServerLevel level, LivingEntity entity) {
        level.playSound(null, entity.blockPosition(), SoundEvents.GLASS_BREAK,
                SoundSource.HOSTILE, 0.85f, 0.50f);
        level.playSound(null, entity.blockPosition(), SoundEvents.BELL_RESONATE,
                SoundSource.HOSTILE, 0.55f, 0.45f);
        spawnDarkCurseBurst(level, entity, 12, 10);
    }

    private static void spawnDarkCurseBurst(ServerLevel level, LivingEntity entity, int soulCount, int smokeCount) {
        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) {
            return;
        }
        double cx = entity.getX();
        double cy = entity.getY() + entity.getBbHeight() * 0.58;
        double cz = entity.getZ();
        for (ServerPlayer viewer : players) {
            if (viewer.distanceToSqr(cx, cy, cz) <= FORCED_PARTICLE_RANGE_SQR) {
                sendForced(level, viewer, ParticleTypes.SOUL, cx, cy, cz, soulCount, 0.38, 0.04);
                sendForced(level, viewer, ParticleTypes.LARGE_SMOKE, cx, cy, cz, smokeCount, 0.33, 0.03);
            }
        }
    }

    private static void sendForced(
            ServerLevel level,
            ServerPlayer viewer,
            ParticleOptions particle,
            double x,
            double y,
            double z,
            int count,
            double spread,
            double speed
    ) {
        level.sendParticles(viewer, particle, true, x, y, z, count, spread, spread, spread, speed);
    }

    /**
     * Applies infinite-duration {@link IsDeathEffects#TOTEM_BLESSING} to {@code target} if eligible.
     * Does nothing if {@code target} already has the effect or is permanently Totem-banned.
     */
    public static boolean applyTotemBlessingIfEligible(@Nullable LivingEntity target, boolean playVisuals) {
        if (target == null || !target.isAlive() || target.isSpectator() || isTotemBanned(target)) {
            return false;
        }
        if (target.hasEffect(IsDeathEffects.TOTEM_BLESSING)) {
            return false;
        }
        boolean added = target.addEffect(createInfiniteTotemBlessing());
        if (added && playVisuals && target.level() instanceof ServerLevel level) {
            level.playSound(null, target.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.NEUTRAL, 0.65f, 1.55f);
            level.playSound(null, target.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP,
                    SoundSource.NEUTRAL, 0.30f, 1.65f);
            level.sendParticles(
                    ParticleTypes.TOTEM_OF_UNDYING,
                    target.getX(), target.getY() + target.getBbHeight() * 0.7, target.getZ(),
                    10, 0.35, 0.35, 0.35, 0.08
            );
            level.sendParticles(
                    ParticleTypes.END_ROD,
                    target.getX(), target.getY() + target.getBbHeight() * 0.8, target.getZ(),
                    6, 0.30, 0.30, 0.30, 0.04
            );
        }
        return added;
    }

    /**
     * Keeps the Sacred Cow permanently protected by {@link IsDeathEffects#TOTEM_BLESSING}.
     */
    public static void ensurePermanentSacredTotem(LivingEntity sacredCow) {
        if (!sacredCow.hasEffect(IsDeathEffects.TOTEM_BLESSING)) {
            sacredCow.addEffect(createInfiniteTotemBlessing());
        }
    }

    public static MobEffectInstance createInfiniteTotemBlessing() {
        return new MobEffectInstance(
                IsDeathEffects.TOTEM_BLESSING,
                MobEffectInstance.INFINITE_DURATION,
                0,
                false,
                true,
                true
        );
    }

    /**
     * Intercepts {@code LivingEntity.checkTotemDeathProtection(DamageSource)}:
     * <ul>
     *   <li>{@code BYPASSES_INVULNERABILITY} (/kill, void) -> returns {@code null} (allows lethal death).</li>
     *   <li>Totem-banned entity -> plays denial FX &amp; returns {@code Boolean.FALSE} (blocks vanilla Totems!).</li>
     *   <li>Sacred Cow -> revives and immediately restores permanent {@code TOTEM_BLESSING}.</li>
     *   <li>Any living entity with {@code TOTEM_BLESSING} -> revives and consumes the effect.</li>
     *   <li>Otherwise -> returns {@code null} (vanilla Totem check proceeds normally).</li>
     * </ul>
     */
    @Nullable
    public static Boolean tryConsumeTotemProtection(LivingEntity entity, DamageSource source) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return null;
        }
        if (isTotemBanned(entity)) {
            if (entity.level() instanceof ServerLevel level) {
                playCurseDenialEffects(level, entity);
            }
            return Boolean.FALSE;
        }
        boolean isSacred = entity instanceof Mob mob && SektantCowModule.isSacredCow(mob);
        if (isSacred) {
            triggerTotemRevival(entity, true);
            return Boolean.TRUE;
        }
        if (entity.hasEffect(IsDeathEffects.TOTEM_BLESSING)) {
            triggerTotemRevival(entity, false);
            return Boolean.TRUE;
        }
        return null;
    }

    private static void triggerTotemRevival(LivingEntity entity, boolean keepPermanentBlessing) {
        entity.setHealth(1.0f);
        entity.removeAllEffects();
        if (keepPermanentBlessing) {
            entity.addEffect(createInfiniteTotemBlessing());
        }
        entity.addEffect(new MobEffectInstance(MobEffects.REGENERATION, REVIVE_REGEN_TICKS, 1));
        entity.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, REVIVE_ABSORPTION_TICKS, 1));
        entity.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, REVIVE_FIRE_RES_TICKS, 0));
        entity.level().broadcastEntityEvent(entity, ENTITY_EVENT_TOTEM_POP);
    }
}
