package cn.minerealms.ImmersiveAstra.station;
import static cn.minerealms.ImmersiveAstra.station.WarpAudit.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;

@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid="immersiveastra")
public final class WarpTestSite {
    static Block part(char id){
        return switch(id){
                case 'D' -> GTMachines.ENERGY_OUTPUT_HATCH[8].getBlock();
                case 'E' -> GTMachines.ENERGY_INPUT_HATCH[8].getBlock();
                case 'I' -> GTMachines.ITEM_IMPORT_BUS[8].getBlock();
                case 'M' -> GTMachines.MAINTENANCE_HATCH.getBlock();
                case 'H' -> GTBlocks.HIGH_POWER_CASING.get();
                case 'T' -> GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get();
                default -> throw new AssertionError(id);
        };
    }
    static BlockPos prepare(MinecraftServer server){
        world=server.getLevel(StationService.host(server));
        var s=resume?StationData.get(server).owned(owner).iterator().next():StationData.get(server).reserve(owner,"Warp audit");
        s.status=StationData.Status.READY;
        var c=s.anchor();
        return c;
    }
    static void online(){
    }
    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void tick(net.minecraftforge.event.TickEvent.ServerTickEvent e){
        if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
        WarpAudit.tick(e.getServer());
    }
}
