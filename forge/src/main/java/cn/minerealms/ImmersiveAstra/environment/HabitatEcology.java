package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.compat.GcyrCompatibility;
import cn.minerealms.ImmersiveAstra.frontier.agriculture.MartianAgriculture;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.living.BabyEntitySpawnEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.SaplingGrowTreeEvent;
import net.minecraftforge.event.entity.player.BonemealEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Crop eligibility plus bounded irrigation for enclosed beds and open plots. */
@Mod.EventBusSubscriber(modid = IA.MODID)
public final class HabitatEcology {
    private HabitatEcology() {}

    static void irrigate(ServerLevel level, HabitatController machine) {
        irrigate(level, machine, 0);
    }

    static int irrigate(ServerLevel level, HabitatController machine, int waterBudget) {
        int spent = 0;
        waterBudget = Math.max(0, waterBudget);
        if (machine.kind().needsSeal()) {
            var cells = machine.sealedCells().iterator();
            while (cells.hasNext()) {
                BlockPos below = BlockPos.of(cells.nextLong()).below();
                if (level.hasChunkAt(below)) {
                    spent += MartianAgriculture.irrigateBed(level, below, waterBudget - spent);
                    hydrate(level, below);
                }
            }
            return spent;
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
                if (machine.covers(pos.above())) {
                    spent += MartianAgriculture.irrigateBed(level, pos, waterBudget - spent);
                    if (hydrate(level, pos) || MartianAgriculture.isHydroponicBed(level.getBlockState(pos))) break;
                }
            }
        }
        return spent;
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
                || GcyrCompatibility.distributorAvailable() && NativeOxygen.inDistributorBubble(level, pos);
    }

    private static final class NativeOxygen {
        private static boolean inDistributorBubble(ServerLevel level, BlockPos pos) {
            return argent_matter.gcyr.common.entity.data.EntityOxygenSystem.inDistributorBubble(level, pos);
        }
    }

    @SubscribeEvent public static void crop(BlockEvent.CropGrowEvent.Pre event) {
        if (event.getLevel() instanceof ServerLevel level && !cropAllowed(level, event.getPos()))
            event.setResult(Event.Result.DENY);
    }

    @SubscribeEvent public static void grown(BlockEvent.CropGrowEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) MartianAgriculture.cropGrown(level, event.getPos());
    }

    private static boolean cropAllowed(ServerLevel level, BlockPos pos) {
        return MartianAgriculture.bedGrowthAllowed(level, pos)
                && (MartianAgriculture.nativeCavePlant(level, pos) || canGrow(level, pos));
    }

    @SubscribeEvent public static void sapling(SaplingGrowTreeEvent event) {
        if (event.getLevel() instanceof ServerLevel level && !canGrow(level, event.getPos()))
            event.setResult(Event.Result.DENY);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void bonemeal(BonemealEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var pos = event.getPos();
        if (!cropAllowed(level, pos)) {
            event.setCanceled(true);
            return;
        }
        var state = level.getBlockState(pos);
        if (event.getResult() != Event.Result.DEFAULT || !MartianAgriculture.isHydroponicBed(level.getBlockState(pos.below()))
                || !(state.getBlock() instanceof BonemealableBlock crop)) return;
        if (!crop.isValidBonemealTarget(level, pos, state, false)) {
            event.setCanceled(true);
            return;
        }
        // Finish and bill this growth before another packet can harvest the mature crop.
        if (crop.isBonemealSuccess(level, level.random, pos, state)) crop.performBonemeal(level, level.random, pos, state);
        MartianAgriculture.cropGrown(level, pos);
        event.setResult(Event.Result.ALLOW);
    }

    @SubscribeEvent public static void offspring(BabyEntitySpawnEvent event) {
        if (event.getParentA().level() instanceof ServerLevel level
                && !canGrow(level, event.getParentA().blockPosition())) event.setCanceled(true);
    }
}
