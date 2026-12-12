package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;

/** A permanent docking fixture on the north side of the west gangway. */
public final class StationLunarPort {
    private static final DeferredBlock<Block> COLLAR = Astra.BLOCKS.registerSimpleBlock("s0_lunar_collar",
            BlockBehaviour.Properties.of().strength(4, 10).requiresCorrectToolForDrops());
    private StationLunarPort() {}

    public static void register(IEventBus bus) {
        Astra.ITEMS.registerSimpleBlockItem(COLLAR);
    }

    public static Vec3 berth(BlockPos center) {
        return Vec3.atBottomCenterOf(center.offset(-10, 0, -8));
    }

    public static boolean ready(ServerLevel space, BlockPos center) {
        var pos = center.offset(-4, -1, -2);
        return space.hasChunkAt(pos) && space.getBlockState(pos).is(COLLAR.get())
                && space.getBlockState(pos.south()).is(StationSystems.DECK.get());
    }

    public static boolean install(ServerPlayer pilot, BlockPos center) {
        var level = pilot.serverLevel();
        if (ready(level, center)) return true;
        var station = StationSystems.stationAt(level, center);
        if (station == null || !station.granted(pilot.getUUID(), StationAccess.Role.ENGINEER)) return false;
        var pos = center.offset(-4,-1,-2);
        if (!level.isEmptyBlock(pos) || !pilot.mayBuild() || !level.mayInteract(pilot,pos)
                || !level.getBlockState(pos.south()).is(StationSystems.DECK.get())) return false;
        var snapshot = net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, pos);
        if (!level.setBlockAndUpdate(pos,COLLAR.get().defaultBlockState())) return false;
        if (net.neoforged.neoforge.event.EventHooks.onBlockPlace(pilot, snapshot, net.minecraft.core.Direction.NORTH)) {
            snapshot.restore(Block.UPDATE_ALL);
            return false;
        }
        return true;
    }
}
