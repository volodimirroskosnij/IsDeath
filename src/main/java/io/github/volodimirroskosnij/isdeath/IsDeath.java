package io.github.volodimirroskosnij.isdeath;

import io.github.volodimirroskosnij.isdeath.command.IsDeathCommand;
import io.github.volodimirroskosnij.isdeath.effect.IsDeathEffects;
import io.github.volodimirroskosnij.isdeath.module.ModuleRegistry;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikTamedRecallManager;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinySwarmHiveManager;
import io.github.volodimirroskosnij.isdeath.module.cat.freak.FreakCatVictimTracker;
import io.github.volodimirroskosnij.isdeath.module.chicken.magnet.MagnetPortalLocator;
import io.github.volodimirroskosnij.isdeath.module.chicken.phantom.PhantomChickenManager;
import io.github.volodimirroskosnij.isdeath.module.cow.sektant.SacredCowTracker;
import io.github.volodimirroskosnij.isdeath.module.spider.minmin.MinminHordeManager;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleSharedBreakPool;
import io.github.volodimirroskosnij.isdeath.module.zombie.mole.MoleTargetGoal;
import io.github.volodimirroskosnij.isdeath.spawn.PlayerEventsHandler;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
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
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            MinminHordeManager.onServerStopping(server);
            PhantomChickenManager.onServerStopping(server);
            MagnetPortalLocator.onServerStopping();
            SacredCowTracker.onServerStopping(server);
            PufikTamedRecallManager.onServerStopping(server);
            TinySwarmHiveManager.onServerStopping(server);
            FreakCatVictimTracker.onServerStopping(server);
            MoleTargetGoal.onServerStopping(server);
            MoleSharedBreakPool.onServerStopping(server);
        });
        CommandRegistrationCallback.EVENT.register(IsDeathCommand::register);
    }
}
