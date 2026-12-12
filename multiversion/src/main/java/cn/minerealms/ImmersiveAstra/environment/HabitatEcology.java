package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.Astra;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.BlockGrowFeatureEvent;
import net.neoforged.neoforge.event.entity.player.BonemealEvent;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** Crop eligibility plus bounded irrigation for enclosed beds and open plots. */
@EventBusSubscriber(modid = Astra.MOD_ID)
public final class HabitatEcology {
    private HabitatEcology() {}

    static void irrigate(ServerLevel level, HabitatController machine) {
        if (machine.kind().needsSeal()) {
            var cells = machine.sealedCells().iterator();
            while (cells.hasNext()) {
                BlockPos below = BlockPos.of(cells.nextLong()).below();
                if (level.hasChunkAt(below)) hydrate(level, below);
            }
            return;
        }
        int radius = machine.radius() - 1;
        var center = machine.getBlockPos();
        var pos = new BlockPos.MutableBlockPos();
        for (int column = 0; column < 16; column++) {
            int range = column < 8 ? 6 : radius;
            int x = center.getX() + level.random.nextIntBetweenInclusive(-range, range);
            int z = center.getZ() + level.random.nextIntBetweenInclusive(-range, range);
            pos.set(x, center.getY(), z);
            if (!level.hasChunkAt(pos)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
            for (int depth = 0; depth < 3; depth++) {
                pos.setY(y - depth);
                if (machine.covers(pos.above()) && hydrate(level, pos)) break;
            }
        }
    }

    private static boolean hydrate(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof FarmBlock)) return false;
        if (state.getValue(FarmBlock.MOISTURE) < 7)
            level.setBlock(pos, state.setValue(FarmBlock.MOISTURE, 7), Block.UPDATE_CLIENTS);
        return true;
    }

    public static boolean canGrow(ServerLevel level, BlockPos pos) {
        return !Habitats.isMars(level) || Habitats.sample(level, pos).growing()
                || net.neoforged.fml.ModList.get().isLoaded("gcyr") && NativeOxygen.inDistributorBubble(level, pos);
    }

    private static final class NativeOxygen {
        private static boolean inDistributorBubble(ServerLevel level, BlockPos pos) {
            try {
                return (boolean) Class.forName("argent_matter.gcyr.common.entity.data.EntityOxygenSystem")
                        .getMethod("inDistributorBubble", net.minecraft.world.level.Level.class, BlockPos.class).invoke(null,level,pos);
            } catch (ReflectiveOperationException e) { return false; }
        }
    }

    @SubscribeEvent public static void crop(net.neoforged.neoforge.event.level.block.CropGrowEvent.Pre event) {
        if (event.getLevel() instanceof ServerLevel level && !canGrow(level, event.getPos()))
            event.setResult(net.neoforged.neoforge.event.level.block.CropGrowEvent.Pre.Result.DO_NOT_GROW);
    }

    @SubscribeEvent public static void sapling(BlockGrowFeatureEvent event) {
        if (event.getLevel() instanceof ServerLevel level && !canGrow(level, event.getPos()))
            event.setCanceled(true);
    }

    @SubscribeEvent public static void bonemeal(BonemealEvent event) {
        if (event.getLevel() instanceof ServerLevel level && !canGrow(level, event.getPos()))
            event.setCanceled(true);
    }

    @SubscribeEvent public static void offspring(BabyEntitySpawnEvent event) {
        if (event.getParentA().level() instanceof ServerLevel level
                && !canGrow(level, event.getParentA().blockPosition())) event.setCanceled(true);
    }
}
