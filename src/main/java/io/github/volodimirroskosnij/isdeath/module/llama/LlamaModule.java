package io.github.volodimirroskosnij.isdeath.module.llama;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatModule;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatVictimTracker;
import io.github.volodimirroskosnij.isdeath.module.creeper.silence.SilenceCreeperModule;
import java.util.Objects;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Base class for adult regular Llama modules ({@link EntityType#LLAMA} only, excluding Trader Llama).
 */
public abstract class LlamaModule implements MobModule {

    private final String id;

    protected LlamaModule(String id) {
        this.id = Objects.requireNonNull(id, "id");
    }

    @Override
    public String getId() {
        return this.id;
    }

    @Override
    public boolean supportsEntityType(EntityType<?> entityType) {
        return entityType == EntityType.LLAMA;
    }

    @Override
    public boolean supports(Mob mob) {
        return mob != null
                && mob.getType() == EntityType.LLAMA
                && mob instanceof Llama llama
                && !llama.isBaby();
    }

    /**
     * Computes the exact world-space spit emission point at the tip of the llama's face / barrel
     * along its current head yaw and pitch.
     */
    public static Vec3 computeMuzzlePosition(Llama llama, double forwardDistance, double eyeOffsetY) {
        float yawRad = llama.yHeadRot * Mth.DEG_TO_RAD;
        float pitchRad = Mth.clamp(llama.getXRot(), -45.0f, 45.0f) * Mth.DEG_TO_RAD;
        double cosPitch = Math.cos(pitchRad);
        double dirX = -Math.sin(yawRad) * cosPitch;
        double dirY = -Math.sin(pitchRad);
        double dirZ = Math.cos(yawRad) * cosPitch;
        return new Vec3(
                llama.getX() + dirX * forwardDistance,
                llama.getEyeY() + eyeOffsetY + dirY * forwardDistance,
                llama.getZ() + dirZ * forwardDistance
        );
    }

    public static boolean isValidRetaliationTarget(Llama attacker, @Nullable LivingEntity candidate) {
        if (candidate == null
                || candidate == attacker
                || !candidate.isAlive()
                || candidate.isRemoved()
                || candidate.isSpectator()
                || candidate.isInvulnerable()
                || SilenceCreeperModule.isSilenceCreeper(candidate)
                || FreakCatModule.isInCutscene(candidate)
                || FreakCatVictimTracker.isVictimProtectedInCutscene(candidate)) {
            return false;
        }
        if (candidate instanceof ArmorStand) {
            return false;
        }
        return !(candidate instanceof Player player && (player.isCreative() || player.isSpectator()));
    }
}
