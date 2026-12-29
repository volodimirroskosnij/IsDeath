package io.github.volodimirroskosnij.isdeath.module.chicken.magnet;

import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.level.Level;

/**
 * Pure constants, damage-resistance math, synced action-flag packing, and 3D HUD arrow
 * camera-space projection math for {@link MagnetChickenModule}.
 */
public final class MagnetChickenMath {

    /** Half of vanilla chicken dimensions and render scale (2x smaller). */
    public static final float SCALE = 0.5f;
    public static final double MAX_HEALTH = 20.0;
    public static final float IRON_HEAL_AMOUNT = 2.0f;
    public static final float PHYSICAL_DAMAGE_MULTIPLIER = 0.5f;
    public static final double MIN_RENDER_DISTANCE = 48.0;

    public static final double WILD_PAIR_TETHER_START_DIST = 4.5;
    public static final double WILD_PAIR_TETHER_STOP_DIST = 2.2;
    public static final double FOLLOW_START_DIST = 5.0;
    public static final double FOLLOW_STOP_DIST = 2.5;
    public static final double FOLLOW_TELEPORT_DIST = 18.0;
    public static final float DISMOUNT_LOOK_UP_MAX_PITCH = -45.0f;
    public static final int SUPPRESSED_EGG_TIME = 6000;

    public static final byte FLAG_POLE_BLUE = 1 << 0;
    public static final byte FLAG_TAMED = 1 << 1;
    public static final byte FLAG_CHARGED = 1 << 2;
    public static final byte FLAG_FLYING = 1 << 3;

    public static final byte DIM_OVERWORLD = 0;
    public static final byte DIM_NETHER = 1;
    public static final byte DIM_END = 2;

    public static final byte PORTAL_SEARCH_NONE = 0;
    public static final byte PORTAL_SEARCH_NETHER = 1;
    public static final byte PORTAL_SEARCH_END = 2;

    /** Static HUD arrow orientation when partner is in another dimension and no portal exists nearby. */
    public static final float STATIC_PORTAL_ARROW_YAW_DEG = 0.0f;
    public static final float STATIC_PORTAL_ARROW_PITCH_DEG = 0.0f;

    /**
     * Camera-relative 3D direction of the partner Magnet Chicken for HUD rendering.
     *
     * @param localRight   horizontal screen-right component ({@code +1} = right, {@code -1} = left)
     * @param localUp      vertical screen-up component ({@code +1} = above crosshair, {@code -1} = below)
     * @param localForward forward depth component ({@code +1} = ahead, {@code -1} = behind)
     * @param relYawDeg    horizontal azimuth relative to camera forward ({@code 0°} = ahead, {@code +90°} = right)
     * @param relPitchDeg  vertical elevation relative to camera horizon ({@code +90°} = straight up)
     * @param distance     Euclidean 3D distance in blocks
     */
    public record ArrowDirection3D(
            float localRight,
            float localUp,
            float localForward,
            float relYawDeg,
            float relPitchDeg,
            double distance
    ) {
    }

    private MagnetChickenMath() {
    }

    public static byte packActionFlags(MagnetPole pole, boolean tamed, boolean charged, boolean flying) {
        byte flags = 0;
        if (pole == MagnetPole.BLUE) {
            flags |= FLAG_POLE_BLUE;
        }
        if (tamed) {
            flags |= FLAG_TAMED;
        }
        if (charged) {
            flags |= FLAG_CHARGED;
        }
        if (flying) {
            flags |= FLAG_FLYING;
        }
        return flags;
    }

    public static MagnetPole unpackPole(byte flags) {
        return (flags & FLAG_POLE_BLUE) != 0 ? MagnetPole.BLUE : MagnetPole.RED;
    }

    public static boolean isTamedFlag(byte flags) {
        return (flags & FLAG_TAMED) != 0;
    }

    public static boolean isChargedFlag(byte flags) {
        return (flags & FLAG_CHARGED) != 0;
    }

    public static boolean isFlyingFlag(byte flags) {
        return (flags & FLAG_FLYING) != 0;
    }

    /**
     * Returns {@code true} when {@code source} represents physical/kinetic damage (melee, arrows,
     * tridents, fall, wall, anvil, explosion, thorns, cactus, cramming) subject to the {@code -50%}
     * physical resistance; returns {@code false} for elemental, magic, poison, wither, fire, lava,
     * drowning, freezing, lightning, or void/{@code /kill} damage.
     */
    public static boolean isPhysicalDamage(DamageSource source) {
        if (source == null) {
            return false;
        }
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || source.is(DamageTypeTags.IS_FIRE)
                || source.is(DamageTypeTags.IS_DROWNING)
                || source.is(DamageTypeTags.IS_LIGHTNING)
                || source.is(DamageTypeTags.IS_FREEZING)
                || source.is(DamageTypeTags.WITCH_RESISTANT_TO)) {
            return false;
        }
        return !source.is(DamageTypes.MAGIC)
                && !source.is(DamageTypes.INDIRECT_MAGIC)
                && !source.is(DamageTypes.WITHER)
                && !source.is(DamageTypes.DRAGON_BREATH)
                && !source.is(DamageTypes.SONIC_BOOM)
                && !source.is(DamageTypes.STARVE)
                && !source.is(DamageTypes.DRY_OUT);
    }

    public static float applyPhysicalResistance(DamageSource source, float incomingDamage) {
        if (incomingDamage <= 0.0f) {
            return 0.0f;
        }
        return isPhysicalDamage(source) ? incomingDamage * PHYSICAL_DAMAGE_MULTIPLIER : incomingDamage;
    }

    public static boolean isLookingUpForDismount(float pitchDeg) {
        return pitchDeg <= DISMOUNT_LOOK_UP_MAX_PITCH;
    }

    public static byte encodeDimensionKind(ResourceKey<Level> dimension) {
        if (Level.NETHER.equals(dimension)) {
            return DIM_NETHER;
        }
        if (Level.END.equals(dimension)) {
            return DIM_END;
        }
        return DIM_OVERWORLD;
    }

    /**
     * Resolves which portal type in the player's current dimension leads toward {@code partnerDimKind}.
     */
    public static byte resolveCrossDimensionPortalType(byte currentDimKind, byte partnerDimKind) {
        if (currentDimKind == partnerDimKind) {
            return PORTAL_SEARCH_NONE;
        }
        if (currentDimKind == DIM_NETHER) {
            return PORTAL_SEARCH_NETHER;
        }
        if (currentDimKind == DIM_END) {
            return PORTAL_SEARCH_END;
        }
        return partnerDimKind == DIM_END ? PORTAL_SEARCH_END : PORTAL_SEARCH_NETHER;
    }

    /**
     * Projects the world displacement {@code (target - eye)} into the player camera's orthonormal
     * right/up/forward basis so the HUD 3D arrow points accurately in full 3D across all yaw/pitch angles.
     */
    public static ArrowDirection3D computeArrowDirection3D(
            double eyeX,
            double eyeY,
            double eyeZ,
            float cameraYawDeg,
            float cameraPitchDeg,
            double targetX,
            double targetY,
            double targetZ
    ) {
        double dx = targetX - eyeX;
        double dy = targetY - eyeY;
        double dz = targetZ - eyeZ;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist < 1.0e-5) {
            return new ArrowDirection3D(0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0);
        }
        double nx = dx / dist;
        double ny = dy / dist;
        double nz = dz / dist;

        double yawRad = Math.toRadians(cameraYawDeg);
        double pitchRad = Math.toRadians(cameraPitchDeg);
        double sinY = Math.sin(yawRad);
        double cosY = Math.cos(yawRad);
        double sinP = Math.sin(pitchRad);
        double cosP = Math.cos(pitchRad);

        // Minecraft camera basis: yaw=0 -> South (+Z), yaw=90 -> West (-X), pitch=-90 -> Up (+Y)
        double fwdX = -sinY * cosP;
        double fwdY = -sinP;
        double fwdZ = cosY * cosP;

        double rightX = -cosY;
        double rightZ = -sinY;

        double upX = -sinY * sinP;
        double upY = cosP;
        double upZ = cosY * sinP;

        float localRight = (float) (nx * rightX + nz * rightZ);
        float localUp = (float) (nx * upX + ny * upY + nz * upZ);
        float localForward = (float) (nx * fwdX + ny * fwdY + nz * fwdZ);

        float relYawDeg = (float) Math.toDegrees(Math.atan2(localRight, localForward));
        float relPitchDeg = (float) Math.toDegrees(Math.asin(Mth.clamp(localUp, -1.0f, 1.0f)));
        return new ArrowDirection3D(localRight, localUp, localForward, relYawDeg, relPitchDeg, dist);
    }
}
