package io.github.volodimirroskosnij.isdeath.client.render.zombie.mole;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.module.IsDeathMobData;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleModule;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;

/**
 * Client-side helpers for detecting Mole zombies and picking their deterministic outfit texture.
 */
public final class MoleRendererSupport {

    private static final ResourceLocation[] MOLE_TEXTURES = new ResourceLocation[] {
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/mole/undeadminer_a.png"),
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/mole/undeadminer_b.png"),
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/mole/undeadminer_c.png")
    };

    public static final ResourceLocation HEADLAMP_GLOW_TEXTURE =
            new ResourceLocation(IsDeath.MOD_ID, "textures/entity/mole/mole_headlamp_glow.png");

    private MoleRendererSupport() {
    }

    public static boolean isMole(Zombie zombie) {
        return zombie != null
                && zombie.getType() == EntityType.ZOMBIE
                && !zombie.isBaby()
                && zombie instanceof IsDeathMobData data
                && MoleModule.ID.equals(data.isdeath$getModuleId());
    }

    public static ResourceLocation getTextureForUuid(UUID uuid) {
        long hash = uuid.getMostSignificantBits() ^ uuid.getLeastSignificantBits();
        int index = Math.floorMod(hash, MOLE_TEXTURES.length);
        return MOLE_TEXTURES[index];
    }
}
