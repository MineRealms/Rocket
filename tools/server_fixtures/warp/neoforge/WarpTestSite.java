package cn.minerealms.ImmersiveAstra.station;
import static cn.minerealms.ImmersiveAstra.station.WarpAudit.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import com.gregtechceu.gtceu.data.block.GTBlocks;
import com.gregtechceu.gtceu.data.machine.GTMachines;

@net.neoforged.fml.common.EventBusSubscriber(modid="immersiveastra")
public final class WarpTestSite {
    static Block part(char id){
        return switch(id){
                case 'D' -> Block.byItem(GTMachines.ENERGY_OUTPUT_HATCH[8].asStack().getItem());
                case 'E' -> Block.byItem(GTMachines.ENERGY_INPUT_HATCH[8].asStack().getItem());
                case 'I' -> Block.byItem(GTMachines.ITEM_IMPORT_BUS[8].asStack().getItem());
                case 'M' -> Block.byItem(GTMachines.MAINTENANCE_HATCH.asStack().getItem());
                case 'H' -> GTBlocks.HIGH_POWER_CASING.get();
                case 'T' -> GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get();
                default -> throw new AssertionError(id);
        };
    }
    static BlockPos prepare(MinecraftServer server){
        for(var level:server.getAllLevels())if(cn.minerealms.ImmersiveAstra.space.SpaceRuntime.inSpace(level))world=level;
        var index=StationIndex.get(world);
        var c=StationIndex.anchor(0);
        check(resume || index.claim(owner,c),"station reserved");
        index.local(c).backbone=true;
        return c;
    }
    static void online(){
        var station=StationIndex.get(world).local(StationIndex.anchor(0));
        station.backbone=true;
        station.online=true;
        station.sealed=false;
    }
    @net.neoforged.bus.api.SubscribeEvent
    public static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e){
        WarpAudit.tick(e.getServer());
    }
}
