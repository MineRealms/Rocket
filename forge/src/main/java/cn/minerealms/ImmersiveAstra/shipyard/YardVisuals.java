package cn.minerealms.ImmersiveAstra.shipyard;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import com.gregtechceu.gtceu.api.machine.MetaMachine;

/** Only visual state goes to chunk watchers. Never transmit crew, reserves, owners or target UUIDs. */
public final class YardVisuals {
    private YardVisuals() {}

    static void publish(ServerLevel level, BlockPos pos, int... frame) {
        if (!level.hasChunkAt(pos)) return;
        var tag=new CompoundTag();
        tag.putString("World",level.dimension().location().toString());
        tag.putLong("Controller",pos.asLong());
        tag.putIntArray("Frame",frame);
        cn.minerealms.ImmersiveAstra.station.StationNetwork.sendYard(level,pos,tag);
    }

    public static void receive(Level level, CompoundTag tag) {
        if(level==null || !level.isClientSide() || tag==null
                || !level.dimension().location().toString().equals(tag.getString("World")))return;
        BlockPos pos=BlockPos.of(tag.getLong("Controller"));
        if(!level.hasChunkAt(pos))return;
        var machine=MetaMachine.getMachine(level,pos);
        int[] data=tag.getIntArray("Frame");
        if(machine instanceof DriveBayMachine bay && data.length==1)bay.preview(data[0]);
        if(machine instanceof OrbitalShipyardMachine yard && data.length==6)yard.preview(data);
    }
}
