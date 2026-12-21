package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.shipyard.*;
import cn.minerealms.ImmersiveAstra.station.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import java.util.UUID;
import com.mojang.logging.LogUtils;

public final class PlanetTrial {
    private final UUID owner=UUID.randomUUID(), ship=UUID.randomUUID();
    private final ServerLevel space,moon;
    private final FreightPort origin,target,backup;
    private final boolean expand=Boolean.getBoolean("astra.expansionTrial");
    private boolean blocked,rerouted;
    private final StationData.Station station;
    private FreightData.Route route;
    private String state="";
    private int ticks;
    private boolean flew,returning;
    private double previous;
    private final Object crew;
    private final com.gregtechceu.gtceu.api.capability.IEnergyContainer gravity;

    public PlanetTrial(ServerLevel level) throws ReflectiveOperationException {
        var server=level.getServer();
        space=server.getLevel(StationService.host(server));
        moon=server.getLevel(StationService.moon(server));
        station=StationData.get(server).reserve(owner,"Freight QA");
        for (var cell:StationTemplate.cells(station)) space.setBlock(station.anchor().offset(cell.local()),cell.state(),2);
        station.cursor=StationTemplate.cells(station).size();
        station.commissioned=true;
        if (!StationTemplate.matches(space,station)) throw new IllegalStateException("station shell incomplete");
        station.status=StationData.Status.READY;
        station.energy=800000;station.fuel=8000;station.oxidizer=16000;
        station.oxygen=30000;station.absorber=30000;
        var a=station.anchor().offset(45,18,0);
        var b=new BlockPos(820,208,820);
        origin=bus(space,a,true);
        target=bus(moon,b,false);
        TrialShip.install(space,ship,a.west(8),station.id,owner);
        var data=FreightData.get(server);
        origin.filter=FreightFilter.parse("minecraft:iron_block");
        origin.keep=1;
        backup=expand?bus(space,a.south(),true):null;
        if (expand) {
            backup.filter=origin.filter;
            backup.keep=1;
            target.keep=1;
        } else {
        if(!data.linkFreighter(server,origin,target,owner,ship))throw new IllegalStateException("link failed "+a+" "+b);
        route=data.route(target.id);
        route.low=1;route.target=10;route.minimum=10;route.waitSeconds=300;route.enabled=true;
        }
        data.setDirty();
        // One block retained at origin, ten from local stock, one manufactured before departure.
        crew=Class.forName("cn.minerealms.astracivilization.bandfolk.BaseTrial")
                .getConstructor(ServerLevel.class,ServerLevel.class,UUID.class,BlockPos.class,BlockPos.class)
                .newInstance(space,moon,owner,a,b);
        var floor=a.west(2).below();
        space.setBlockAndUpdate(floor,cn.minerealms.ImmersiveAstra.space.SpaceDevices.GRAVITY_EV.get().defaultBlockState());
        gravity=space.getBlockEntity(floor).getCapability(com.gregtechceu.gtceu.api.capability.forge.GTCapability.CAPABILITY_ENERGY_CONTAINER)
                .orElseThrow(IllegalStateException::new);
        previous=station.energy;
        LogUtils.getLogger().info("PLANET14_SETUP source={} destination={} travel={}",space.dimension(),moon.dimension(),expand?0:route.freighter.travelTicks(server));
    }

    private FreightPort bus(ServerLevel level,BlockPos pos,boolean send) {
        var chunk=new ChunkPos(pos);
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)level.setChunkForced(chunk.x+x,chunk.z+z,true);
        level.setBlockAndUpdate(pos,(send?FreightBlocks.SEND:FreightBlocks.RECEIVE).get().defaultBlockState());
        var tile=(FreightPortBlockEntity)level.getBlockEntity(pos);
        tile.claim(owner);
        return tile.port();
    }

    public static void reloaded(ServerLevel level) {
        var server=level.getServer();
        var lunar=server.getLevel(StationService.moon(server));
        var b=new BlockPos(820,208,820);
        var data=FreightData.get(server);
        var receiver=data.port(new FreightAddress(lunar,b));
        var route=data.route(receiver.id);
        var sender=Boolean.getBoolean("astra.expansionTrial")?data.port(new FreightAddress(
                server.getLevel(StationService.host(server)),StationData.get(server).all().stream()
                    .filter(s->s.name.equals("Freight QA")).findFirst().orElseThrow().anchor().offset(45,18,1)))
                :data.port(route.sources.iterator().next());
        if (receiver.count(route.filter)!=1 || sender.count(route.filter)!=1 || route.trips!=1 || route.delivered!=10)
            throw new IllegalStateException("inventory or trip tally changed across restart");
        try {
            Class.forName("cn.minerealms.astracivilization.bandfolk.BaseTrial")
                    .getMethod("reloaded",ServerLevel.class,UUID.class,BlockPos.class).invoke(null,lunar,receiver.owner,b);
        } catch (ReflectiveOperationException ex) { throw new IllegalStateException(ex); }
        LogUtils.getLogger().info("PLANET14_RELOAD_OK trips=1 signed=10 retained=1 port=1 built=9");
    }

    public boolean step() throws ReflectiveOperationException {
        ticks++;
        gravity.changeEnergy(2048);
        int charge=OrbitalVessels.bank(space,ship);
        if (expand) {
            route=FreightData.get(space.getServer()).route(target.id);
            if (route==null) {
                if (ticks>250) throw new IllegalStateException("automatic link missing");
                return false;
            }
            if (!blocked) {
                if (!route.sources.contains(origin.id)) throw new IllegalStateException("wrong primary sender");
                blocked=true;
                origin.sealed=true;
                LogUtils.getLogger().info("COLONY15_INTERRUPTION primary closed before loading");
            } else if (!rerouted && route.sources.contains(backup.id)) {
                rerouted=true;
                LogUtils.getLogger().info("COLONY15_SWITCH_OK backup bound, no duplicate order");
            }
        }
        int source=(expand?backup:origin).count(route.filter), received=target.count(route.filter);
        if (!state.equals(route.status)||ticks%200==0) {
            state=route.status;
            LogUtils.getLogger().info("PLANET14_ROUTE tick={} state={} stock={} receiver={} signed={} trips={} drive={} fuel={} EU={}",
                    ticks,state,source,received,route.delivered,route.trips,charge,station.fuel,station.energy);
        }
        boolean built=(boolean)crew.getClass().getMethod("step",int.class).invoke(crew,ticks);
        if(state.equals("freighter_cruise") && source==1 && received==0 && charge<1000 && previous-station.energy>120000) {
            flew=true;
            LogUtils.getLogger().info("PLANET14_DEBIT before={} after={} bank={}",previous,station.energy,charge);
        }
        previous=station.energy;
        if(state.equals("freighter_returning") && route.delivered==10)returning=true;
        if(ticks>(expand?3100:2250) || route.delivered>10)throw new IllegalStateException("freight timeout/duplicate "+state);
        if(!built || !returning || !state.equals("stocked") && !(expand && state.equals("paused")) || route.replenishing)return false;
        if (expand && (!rerouted || !origin.empty())) throw new IllegalStateException("failed failover");
        if(!flew || source!=1 || received!=1 || route.trips!=1 || station.fuel>=8000 || station.oxidizer>=16000)
            throw new IllegalStateException("wrong balance "+flew+" "+source+" "+received);
        LogUtils.getLogger().info("PLANET14_FLIGHT_OK duration={} signed={} stock={} drive={} fuel={} oxidizer={}",
                ticks,route.delivered,source,charge,station.fuel,station.oxidizer);
        return true;
    }
}
