package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.station.StationTemplate;
import cn.minerealms.ImmersiveAstra.station.StationVisibility;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Objects;

/** Loader adapter. Sets up the ordinary commissioned station used by the navigation fixture. */
final class DockTripSite {
    static ServerLevel level(MinecraftServer server){return Objects.requireNonNull(server.getLevel(StationService.host(server)));}

    static BlockPos setup(ServerLevel level,ServerPlayer pilot){
        var server=level.getServer();
        var data=StationData.get(server);
        var site=data.reserve(pilot.getUUID(),"Vessel navigation audit","earth");
        // GT may inspect adjacent chunks immediately when a controller changes facing.
        for(var cell:StationTemplate.cells(site))level.getChunkAt(site.anchor().offset(cell.local()));
        for(var cell:StationTemplate.cells(site)){
            var p=site.anchor().offset(cell.local());
            level.setBlock(p,cell.state(),2);
            var machine=MetaMachine.getMachine(level,p);
            if(machine!=null&&machine.getFrontFacing()!=Direction.NORTH)machine.setFrontFacing(Direction.NORTH);
        }
        site.status=StationData.Status.READY;
        site.commissioned=true;site.berthGuide=true;
        site.energy=2_000_000;site.oxygen=50_000;site.absorber=50_000;
        if(!StationTemplate.matches(level,site))throw new AssertionError("Uncommissioned navigation fixture station");
        data.setDirty();
        StationVisibility.publish(server);
        StationService.allowSiteTransition(pilot);
        return site.anchor();
    }
}
