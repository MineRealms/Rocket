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
    private static final boolean LUNAR=Boolean.getBoolean("astra.lunarDrill");
    private static final String DRILL="cn.minerealms.astracivilization.bandfolk.LunarDisruption";
    private static final BlockPos RECEIVER=new BlockPos(820,208,820);
    private final UUID owner=UUID.randomUUID(), ship=UUID.randomUUID();
    private final ServerLevel space,moon;
    private final FreightPort origin,target,backup;
    private final boolean expand=Boolean.getBoolean("astra.expansionTrial");
    private boolean blocked,rerouted,heldLot;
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
        origin.filter=FreightFilter.parse(LUNAR?"gtceu:copper_single_wire":"minecraft:iron_block");
        origin.keep=LUNAR?0:1; // Lunar keeps one wire in the depot, not a second wire in the bus.
        backup=expand?bus(space,a.south(),true):null;
        if (expand) {
            backup.filter=origin.filter;
            backup.keep=1;
            target.keep=1;
        } else {
        if(!data.linkFreighter(server,origin,target,owner,ship))throw new IllegalStateException("link failed "+a+" "+b);
        route=data.route(target.id);
        route.low=1;route.target=10;route.minimum=10;route.waitSeconds=300;route.enabled=true;
        if (LUNAR) route.target=route.minimum=16;
        }
        data.setDirty();
        // One block retained at origin, ten from local stock, one manufactured before departure.
        crew=Class.forName(LUNAR?DRILL:"cn.minerealms.astracivilization.bandfolk.BaseTrial")
                .getConstructor(ServerLevel.class,ServerLevel.class,UUID.class,BlockPos.class,BlockPos.class)
                .newInstance(space,moon,owner,a,b);
        var floor=a.west(2).below();
        space.setBlockAndUpdate(floor,cn.minerealms.ImmersiveAstra.space.SpaceDevices.GRAVITY_EV.get().defaultBlockState());
        gravity=space.getBlockEntity(floor).getCapability(com.gregtechceu.gtceu.api.capability.forge.GTCapability.CAPABILITY_ENERGY_CONTAINER)
                .orElseThrow(IllegalStateException::new);
        previous=station.energy;
        LogUtils.getLogger().info("PLANET14_SETUP source={} destination={} travel={}",space.dimension(),moon.dimension(),expand?0:route.freighter.travelTicks(server));
    }

    public static void cityDock(ServerLevel level,BlockPos pos,UUID owner) {
        level.setBlockAndUpdate(pos,FreightBlocks.RECEIVE.get().defaultBlockState());
        ((FreightPortBlockEntity)level.getBlockEntity(pos)).claim(owner);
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

    private static int revisit=-1;

    // Second JVM, same save. No respawning crew, restoring stock, issuing orders or topping up the ship.
    public static boolean resume(ServerLevel level,int tick) {
        if (LUNAR) return secondVisit(level,tick);
        var server=level.getServer();
        var lunar=server.getLevel(StationService.moon(server));
        var b=new BlockPos(820,208,820);
        var data=FreightData.get(server);
        var receiver=data.port(new FreightAddress(lunar,b));
        var route=data.route(receiver.id);
        var station=StationData.get(server).all().stream().filter(s->s.name.equals("Freight QA")).findFirst().orElseThrow();
        if ((tick==35 || tick%200==0) && route.freighter!=null && !route.sources.isEmpty()) {
            var plan=route.freighter;
            var vessel=OrbitalVessels.find(server.overworld(),plan.ship());
            var src=data.port(route.sources.iterator().next());
            LogUtils.getLogger().info("COLONY16_CHECK station={} visit={} access={} ship={} home={} src={} dst={} sends={} active={}/{} actor={} own={} seal={}/{}",
                    station.status,station.canVisit(),station.canAccessCargo(route.owner),InterplanetaryFreight.eligible(vessel,route.owner),
                    vessel!=null && plan.home().equals(vessel.station()),
                    plan.source().equals(InterplanetaryFreight.endpoint(server,src.address,route.owner)),
                    plan.target().equals(InterplanetaryFreight.endpoint(server,receiver.address,route.owner)),
                    src.sending,src.present,receiver.present,src.authorizes(route.owner),receiver.owner.equals(route.owner),src.sealed,receiver.sealed);
        }
        if (tick==35 || tick%200==0) LogUtils.getLogger().info("COLONY16_RESUME tick={} state={} signed={} trips={} fuel={} oxidizer={}",
                tick,route.status,route.delivered,route.trips,station.fuel,station.oxidizer);
        if (tick>2500 || route.delivered>10 || route.trips>1 || station.fuel!=7180 || station.oxidizer!=14524)
            throw new IllegalStateException("lost shipment or duplicate departure "+route.status);
        if (route.delivered!=10 || route.freighter!=null || receiver.count(route.filter)!=1) return false;
        for (var p:BlockPos.betweenClosed(b.south(4).west(),b.south(6).east()))
            if (!lunar.getBlockState(p).is(net.minecraft.world.level.block.Blocks.IRON_BLOCK)) return false;
        if (Boolean.getBoolean("astra.settlementTrial")) {
            // An empty orbit unloads when the freighter returns. Visit both sides of
            // the chunk boundary *after* the build and wait for asynchronous entity IO.
            var home=server.getLevel(StationService.host(server));
            var dock=new ChunkPos(station.anchor().offset(45,18,0));
            if (revisit<0) {
                revisit=tick;
                LogUtils.getLogger().info("SETTLEMENT18_VISIT afterBuild=true loaded={}",home.hasChunk(dock.x,dock.z));
                for (int z=dock.z-1;z<=dock.z;z++) home.setChunkForced(dock.x,z,true);
                return false;
            }
            if (tick-revisit<80) return false;
            reloaded(level);
            for (int z=dock.z-1;z<=dock.z;z++) home.setChunkForced(dock.x,z,false);
        } else reloaded(level);
        LogUtils.getLogger().info("COLONY16_RESTART_OK trips=1 signed=10 retained=1 built=9");
        return true;
    }

    public boolean step() throws ReflectiveOperationException {
        ticks++;
        gravity.changeEnergy(2048);
        if (LUNAR) {
            // Reading the remote barrel after releasing its lease would load the chunk again.
            boolean close=!origin.sealed && (boolean)crew.getClass().getMethod("interrupted",int.class,int.class)
                    .invoke(crew,ticks,origin.count(route.filter));
            if (close && !origin.sealed) {
                origin.sealed=true;
                // Pausing the route also stops its ordinary 80-tick destination lease.
                route.enabled=false;
                FreightData.get(space.getServer()).setDirty();
                LogUtils.getLogger().info("LUNAR_INTERRUPT sealed=true staged={}",origin.count(route.filter));
                for (int x=-1;x<=1;x++) for (int z=-1;z<=1;z++)
                    moon.setChunkForced((RECEIVER.getX()>>4)+x,(RECEIVER.getZ()>>4)+z,false);
            }
            if (origin.sealed && !moon.hasChunkAt(RECEIVER)) {
                if (route.delivered!=0 || route.trips!=0) throw new AssertionError("departed during outage");
                LogUtils.getLogger().info("LUNAR_UNLOADED moon=false staged={} signed=0",origin.count(route.filter));
                return true;
            }
            if (ticks>(Boolean.getBoolean("astra.campusDrill")?5400:2400)) throw new AssertionError("no safe checkpoint "+route.status);
            return false;
        }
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
                // Compress only the grace period. The real freight engine still has
                // to decline a 9/10 lot and wait for the compressor to finish.
                if (Boolean.getBoolean("astra.contractTrial")) route.waitSeconds=1;
                LogUtils.getLogger().info("COLONY15_SWITCH_OK backup bound, no duplicate order");
            }
        }
        int source=(expand?backup:origin).count(route.filter), received=target.count(route.filter);
        if (!state.equals(route.status)||ticks%200==0) {
            state=route.status;
            LogUtils.getLogger().info("PLANET14_ROUTE tick={} state={} stock={} receiver={} signed={} trips={} drive={} fuel={} EU={}",
                    ticks,state,source,received,route.delivered,route.trips,charge,station.fuel,station.energy);
        }
        if (Boolean.getBoolean("astra.contractTrial") && rerouted && !heldLot && source==10
                && route.shortageSince>=0 && space.getGameTime()-route.shortageSince>route.waitSeconds*20L+40) {
            if (route.signedLimit!=10 || !route.status.equals("waiting_supply") || route.trips!=0 || route.delivered!=0)
                throw new IllegalStateException("Contract left short "+route.status);
            heldLot=true;
            LogUtils.getLogger().info("CONTRACT50_HOLD_OK tick={} available=9 reserve=1 requested=10",ticks);
        }
        boolean built=(boolean)crew.getClass().getMethod("step",int.class).invoke(crew,ticks);
        if(state.equals("freighter_cruise") && source==1 && received==0 && charge<1000 && previous-station.energy>120000) {
            flew=true;
            if (Boolean.getBoolean("astra.colonyTrial") && Boolean.getBoolean("astra.flightOnly")) {
                LogUtils.getLogger().info("COLONY16_SAVE_IN_FLIGHT signed={} trips={} fuel={} oxidizer={}",
                        route.delivered,route.trips,station.fuel,station.oxidizer);
                return true;
            }
            LogUtils.getLogger().info("PLANET14_DEBIT before={} after={} bank={}",previous,station.energy,charge);
        }
        previous=station.energy;
        if(state.equals("freighter_returning") && route.delivered==10)returning=true;
        if(ticks>(expand?3100:2250) || route.delivered>10)throw new IllegalStateException("freight timeout/duplicate "+state);
        if(!built || !returning || !state.equals("stocked") && !(expand && state.equals("paused")) || route.replenishing)return false;
        if (Boolean.getBoolean("astra.contractTrial") && !heldLot) throw new AssertionError("Short lot not exercised");
        if (expand && (!rerouted || !origin.empty())) throw new IllegalStateException("failed failover");
        if(!flew || source!=1 || received!=1 || route.trips!=1 || station.fuel>=8000 || station.oxidizer>=16000)
            throw new IllegalStateException("wrong balance "+flew+" "+source+" "+received);
        LogUtils.getLogger().info("PLANET14_FLIGHT_OK duration={} signed={} stock={} drive={} fuel={} oxidizer={}",
                ticks,route.delivered,source,charge,station.fuel,station.oxidizer);
        return true;
    }

    private static boolean returningAfterReceipt;

    private static boolean secondVisit(ServerLevel earth,int tick) {
        var server=earth.getServer();
        var moon=server.getLevel(StationService.moon(server));
        var space=server.getLevel(StationService.host(server));
        var station=StationData.get(server).all().stream().filter(s->s.name.equals("Freight QA")).findFirst().orElseThrow();
        var a=station.anchor().offset(45,18,0);
        var data=FreightData.get(server);
        var receiver=data.port(new FreightAddress(moon,RECEIVER));
        var sender=data.port(new FreightAddress(space,a));
        var route=data.route(receiver.id);
        if (tick==35) {
            returningAfterReceipt=false;
            if (!sender.sealed || route.delivered!=0 || route.enabled) throw new AssertionError("port state lost");
            for (int x=-1;x<=1;x++) for (int z=-1;z<=1;z++)
                moon.setChunkForced((RECEIVER.getX()>>4)+x,(RECEIVER.getZ()>>4)+z,true);
            LogUtils.getLogger().info("LUNAR_RESTART sealed=true staged={}",sender.count(route.filter));
        }
        if (tick<110) return false;
        space.getBlockEntity(a.west(2).below()).getCapability(com.gregtechceu.gtceu.api.capability.forge.GTCapability.CAPABILITY_ENERGY_CONTAINER)
                .orElseThrow(IllegalStateException::new).changeEnergy(2048);
        if (tick==160) {
            sender.sealed=false;
            route.enabled=true;
            data.setDirty();
        }
        if (tick%200==0) LogUtils.getLogger().info("LUNAR_ROUTE tick={} source={} state={} signed={} trips={}",
                tick,sender.count(route.filter),route.status,route.delivered,route.trips);
        if (route.trips>1 || route.delivered>16 || tick>3600) throw new AssertionError("flight or receipt "+route.status);
        if (route.delivered==16 && "freighter_returning".equals(route.status)) returningAfterReceipt=true;
        try {
            var complete=(boolean)Class.forName(DRILL).getMethod("resume",ServerLevel.class,ServerLevel.class,
                    UUID.class,BlockPos.class,BlockPos.class,int.class).invoke(null,space,moon,receiver.owner,a,RECEIVER,tick);
            // A permanent ship assignment survives docking. Check the actual trip instead.
            if (!complete || !returningAfterReceipt || !"waiting_supply".equals(route.status)
                    && !"stocked".equals(route.status)) return false;
            if (route.trips!=1 || route.delivered!=16 || sender.count(route.filter)!=0 || !receiver.empty()
                    || station.fuel>=8000 || station.oxidizer>=16000) throw new AssertionError("incorrect inventory");
            LogUtils.getLogger().info("LUNAR_COMPLETE signed=16 retained=1 trips=1 fuel={} oxidizer={}",station.fuel,station.oxidizer);
            return true;
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
}
