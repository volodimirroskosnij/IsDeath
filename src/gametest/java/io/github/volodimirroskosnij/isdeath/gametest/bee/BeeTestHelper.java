package io.github.volodimirroskosnij.isdeath.gametest.bee;

import io.github.volodimirroskosnij.isdeath.module.MobModule;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeController;
import io.github.volodimirroskosnij.isdeath.module.bee.pufik.PufikBeeModule;
import io.github.volodimirroskosnij.isdeath.module.bee.tiny.TinyBeeModule;
import io.github.volodimirroskosnij.isdeath.spawn.MobModuleSpawnService;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Shared spawn and setup utilities for Bee GameTest suites.
 */
public final class BeeTestHelper {

    private BeeTestHelper() {
    }

    public static Bee spawnBee(
            ServerLevel level,
            double x,
            double y,
            double z,
            @Nullable MobModule module,
            boolean baby
    ) {
        Bee bee = EntityType.BEE.create(level);
        if (bee == null) {
            throw new IllegalStateException("Failed to create Bee");
        }
        bee.moveTo(x, y, z, 0.0f, 0.0f);
        bee.setBaby(baby);
        if (baby) {
            level.addFreshEntity(bee);
        } else {
            MobModuleSpawnService.spawnWithExplicitModule(bee, level, module);
        }
        return bee;
    }

    public static Bee spawnTiny(ServerLevel level, double x, double y, double z) {
        return spawnBee(level, x, y, z, new TinyBeeModule(), false);
    }

    public static Bee spawnPufik(ServerLevel level, double x, double y, double z) {
        return spawnBee(level, x, y, z, new PufikBeeModule(), false);
    }

    public static <T extends Mob> T spawnStationaryMob(
            ServerLevel level,
            EntityType<T> type,
            double x,
            double y,
            double z
    ) {
        T mob = type.create(level);
        if (mob == null) {
            throw new IllegalStateException("Failed to create " + type);
        }
        mob.moveTo(x, y, z, 0.0f, 0.0f);
        mob.setNoAi(true);
        MobModuleSpawnService.spawnWithExplicitModule(mob, level, null);
        return mob;
    }

    public static int tamePufikWithFlower(Bee pufik, ServerPlayer player, Item flowerItem) {
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(flowerItem, 16));
        int fed = 0;
        for (int i = 0; i < PufikBeeController.MAX_TAMING_FLOWERS && !PufikBeeModule.isTamed(pufik); i++) {
            pufik.interact(player, InteractionHand.MAIN_HAND);
            fed++;
        }
        return fed;
    }

    public static void equipSaddle(Bee pufik, ServerPlayer owner) {
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SADDLE, 1));
        pufik.interact(owner, InteractionHand.MAIN_HAND);
    }

    public static void fillBox(
            ServerLevel level,
            List<BlockPos> placed,
            BlockPos origin,
            int dxMin,
            int dxMax,
            int dyMin,
            int dyMax,
            int dzMin,
            int dzMax,
            BlockState state
    ) {
        for (int dx = dxMin; dx <= dxMax; dx++) {
            for (int dy = dyMin; dy <= dyMax; dy++) {
                for (int dz = dzMin; dz <= dzMax; dz++) {
                    BlockPos pos = origin.offset(dx, dy, dz);
                    level.setBlock(pos, state, 3);
                    placed.add(pos);
                }
            }
        }
    }
}
