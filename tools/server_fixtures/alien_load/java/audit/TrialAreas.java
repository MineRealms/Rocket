package audit;

import cn.minerealms.ImmersiveAstra.core.station.StationRegions;
import cn.minerealms.ImmersiveAstra.station.StationService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

/** Asynchronous setup of test pads, never used by the mod. Release before unloading/reconciliation. */
final class TrialAreas {
    private record Pad(ServerLevel level,ChunkPos chunk,int radius) {}
    private static final TicketType<ChunkPos> KEY=TicketType.create("resident_setup",
            Comparator.comparingLong(p->p.toLong()),1800);
    private static final List<Pad> pads=new ArrayList<>();
    private static int cursor;

    private static void add(ServerLevel level,int x,int z,int radius) {
        pads.add(new Pad(level,new ChunkPos(x>>4,z>>4),radius));
    }

    static void warm(ServerLevel ground) {
        if (pads.isEmpty()) {
            var server=ground.getServer();
            var moon=server.getLevel(StationService.moon(server));
            for (int x:new int[]{408,440,472,504,552}) add(ground,x,408,1);
            add(moon,808,808,1);
            add(moon,808,878,2);
            add(moon,555,406,1);
            // Constructing a FakePlayer also looks for the spawn area.
            pads.add(new Pad(moon,new ChunkPos(moon.getSharedSpawnPos()),2));
            if (Boolean.getBoolean("astra.growthTrial")) add(ground,-1320,1256,1);
            if (Boolean.getBoolean("astra.settlementTrial")) add(ground,-1288,1288,1);
            if (Boolean.getBoolean("astra.planetTrial")) {
                if (Boolean.getBoolean("astra.colonyTrial")) add(ground,712,712,1);
                var space=server.getLevel(StationService.host(server));
                var start=StationRegions.at(0);
                add(space,start.x(),start.z(),1);
                add(space,start.x()+45,start.z(),1);
                pads.add(new Pad(space,new ChunkPos(space.getSharedSpawnPos()),1));
                add(moon,820,820,1);
            }
        }
        if (cursor>=pads.size()) return;
        var pad=pads.get(cursor++);
        pad.level.getChunkSource().addRegionTicket(KEY,pad.chunk,pad.radius,pad.chunk);
    }

    static void release() {
        for (var pad:pads) pad.level.getChunkSource().removeRegionTicket(KEY,pad.chunk,pad.radius,pad.chunk);
        pads.clear();
    }
}
