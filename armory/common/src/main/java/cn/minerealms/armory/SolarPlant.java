package cn.minerealms.armory;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;

/** The 3x3 platform is physical. The projected collector retracts if its volume is obstructed. */
abstract class SolarPlant extends WorkshopBlock implements EntityBlock {
    static final int PERIOD = 8;
    private static final ResourceLocation CASING = ResourceLocation.parse("gtceu:high_power_casing");

    SolarPlant() { super(Gear.UV_HELIOSTAT); }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Collector(pos,state);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != Platform.SOLAR.get()) return null;
        return (world,pos,current,tile) -> {
            if (world instanceof ServerLevel server && Math.floorMod(server.getGameTime()+pos.hashCode(), PERIOD)==0) {
                int mode = update(server,pos);
                if (current.getValue(POWER)!=mode && world.getBlockEntity(pos)==tile)
                    world.setBlock(pos,current.setValue(POWER,mode),3);
            }
        };
    }

    static final class Collector extends BlockEntity {
        Collector(BlockPos pos, BlockState state) { super(Platform.SOLAR.get(), pos, state); }
    }

    static boolean replaced() {
        return Platform.loaded("immersiveastra") && BuiltInRegistries.BLOCK.containsKey(
                ResourceLocation.parse("immersiveastra:warp_field_generator"));
    }

    static InteractionResult report(Player player, BlockState state) {
        if (!player.level().isClientSide)
            player.displayClientMessage(Component.translatable(replaced() ? "ia.warp.legacy" : "mrarmory.solar."+state.getValue(POWER)),true);
        return InteractionResult.SUCCESS;
    }

    static boolean formed(ServerLevel level, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos.above(3)) || !level.hasChunksAt(pos.offset(-1,0,-1),pos.offset(1,3,1))) return false;
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1,0,-1),pos.offset(1,0,1))) {
            if (!p.equals(pos) && !CASING.equals(BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()))) return false;
            for (int i=1;i<=3;i++) if (!level.isEmptyBlock(p.above(i))) return false;
        }
        return true;
    }

    static int update(ServerLevel level, BlockPos pos) {
        if (replaced() || !formed(level,pos)) return 0;
        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasFixedTime()
                || !level.isDay() || level.isRaining()) return 1;
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1,3,-1),pos.offset(1,3,1)))
            if (!level.canSeeSky(p)) return 1;
        var sink=GTCapabilityHelper.getEnergyContainer(level,pos.below(),Direction.UP);
        long packet=GTValues.V[GTValues.UV];
        if (sink==null || !sink.inputsEnergy(Direction.UP) || sink.getInputVoltage()<packet) return 2;
        return sink.acceptEnergyFromNetwork(Direction.UP,packet,1)>0 ? 3 : 2;
    }
}
