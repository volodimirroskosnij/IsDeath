package io.github.volodimirroskosnij.isdeath.effect;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * Custom status effects registered by Is Death.
 */
public final class IsDeathEffects {

    public static final ResourceLocation TOTEM_BLESSING_ID = new ResourceLocation(IsDeath.MOD_ID, "totem_blessing");
    public static final int TOTEM_BLESSING_COLOR = 0x3CE86E;

    public static final MobEffect TOTEM_BLESSING = new TotemBlessingEffect();

    private static boolean registered;

    private IsDeathEffects() {
    }

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        if (!BuiltInRegistries.MOB_EFFECT.containsKey(TOTEM_BLESSING_ID)) {
            Registry.register(BuiltInRegistries.MOB_EFFECT, TOTEM_BLESSING_ID, TOTEM_BLESSING);
        }
    }

    private static final class TotemBlessingEffect extends MobEffect {

        private TotemBlessingEffect() {
            super(MobEffectCategory.BENEFICIAL, TOTEM_BLESSING_COLOR);
        }
    }
}
