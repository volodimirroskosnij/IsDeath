package io.github.volodimirroskosnij.isdeath.client;

import io.github.volodimirroskosnij.isdeath.IsDeath;
import io.github.volodimirroskosnij.isdeath.client.render.zombie.mole.MoleZombieModel;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.resources.ResourceLocation;

/**
 * Client entrypoint for Is Death visual layers and custom mob models.
 */
public final class IsDeathClient implements ClientModInitializer {

    public static final ModelLayerLocation MOLE_MODEL_LAYER =
            new ModelLayerLocation(new ResourceLocation(IsDeath.MOD_ID, "mole"), "main");

    @Override
    public void onInitializeClient() {
        EntityModelLayerRegistry.registerModelLayer(MOLE_MODEL_LAYER, MoleZombieModel::createLayerDefinition);
    }
}
