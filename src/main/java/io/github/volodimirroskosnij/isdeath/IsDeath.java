package io.github.volodimirroskosnij.isdeath;

import io.github.volodimirroskosnij.isdeath.command.IsDeathCommand;
import io.github.volodimirroskosnij.isdeath.effect.IsDeathEffects;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.spawn.PlayerEventsHandler;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.bernie.geckolib.GeckoLib;

/**
 * Main entrypoint for the Is Death mod.
 */
public final class IsDeath implements ModInitializer {

    public static final String MOD_ID = "isdeath";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        GeckoLib.initialize();
        IsDeathEffects.register();
        ModuleRegistry.registerDefaultModules();
        PlayerEventsHandler.register();
        CommandRegistrationCallback.EVENT.register(IsDeathCommand::register);
    }
}
