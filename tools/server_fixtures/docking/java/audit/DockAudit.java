package audit;

import cn.minerealms.ImmersiveAstra.station.*;
import cn.minerealms.ImmersiveAstra.station.StationData.Station;
import cn.minerealms.ImmersiveAstra.station.StationData.Role;
import cn.minerealms.ImmersiveAstra.station.StationBerths.Port;
import cn.minerealms.ImmersiveAstra.shipyard.*;
import cn.minerealms.ImmersiveAstra.hv.*;
import cn.minerealms.ImmersiveAstra.rocket.MissionPhase;
import cn.minerealms.ImmersiveAstra.rocket.OrbitalNavigation;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import cn.minerealms.ImmersiveAstra.rocket.RocketRegistry;
import cn.minerealms.ImmersiveAstra.freight.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

@Mod.EventBusSubscriber(modid="immersiveastra")
public class DockAudit {
    static int failures;
    static void check(boolean ok,String label){
        System.out.println("DOCK_AUDIT "+(ok?"PASS ":"FAIL ")+label);
        if(!ok)failures++;
    }
    static void require(boolean ok,String label){ if(!ok)throw new AssertionError(label); }
    static Object invoke(Class<?> type,Object obj,String name,Object... args) throws Exception {
        for(var m:type.getDeclaredMethods())if(m.getName().equals(name)&&m.getParameterCount()==args.length){
            m.setAccessible(true);return m.invoke(obj,args);
        }
        throw new NoSuchMethodException(name);
    }
    static Map<?,?> field(Object o,String name)throws Exception {
        var f=o.getClass().getDeclaredField(name);f.setAccessible(true);return (Map<?,?>)f.get(o);
    }
    static MinecraftServer server;
    static ServerLevel level;
    static StationData sites;
    static StationBerths claims;
    static Object desk;
    static Station a,b,m;
    static ServerPlayer pilot,other;
    static UUID shuttle;
    static Class<LiftPassengerShuttle> api=LiftPassengerShuttle.class;
    static ServerPlayer passenger(String name){
        var p=new ServerPlayer(server,level,new GameProfile(UUID.randomUUID(),name));
        p.connection=new net.minecraft.server.network.ServerGamePacketListenerImpl(server,
                new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND),p);
        return p;
    }
    static void place(ServerPlayer p,Station site)throws Exception {
        var ctor=Class.forName("cn.minerealms.ImmersiveAstra.freight.OrbitalFreight$Endpoint").getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var spot=(Vec3)invoke(api,null,"arrival",level,ctor.newInstance(site),p);
        require(spot!=null,"Missing habitable area at "+site.label());
        StationService.allowSiteTransition(p);
        p.setPos(spot);
    }
    static boolean denied(ServerPlayer p, BlockPos pos){
        var e=new BlockEvent.BreakEvent(level,pos,level.getBlockState(pos),p);
        return net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(e);
    }
    static void bootstrap() throws Exception {
        level=Objects.requireNonNull(server.getLevel(StationService.host(server)));
        sites=StationData.get(server);claims=StationBerths.get(server);
        desk=invoke(api,null,"get",server);
        pilot=passenger("FlightA");other=passenger("FlightB");
        a=sites.reserve(pilot.getUUID(),"A","earth");
        b=sites.reserve(other.getUUID(),"B","earth");
        m=sites.reserve(pilot.getUUID(),"M","moon");
        for(var st:List.of(a,b,m)){
            for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)level.getChunkAt(st.anchor().offset(x*16,0,z*16));
            for(var c:StationTemplate.cells(st)){
                var pos=st.anchor().offset(c.local());
                level.setBlock(pos,c.state(),2);
                var mach=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,pos);
                if(mach!=null)mach.setFrontFacing(Direction.NORTH);
            }
            st.status=StationData.Status.READY;st.commissioned=true;st.berthGuide=true;
            st.energy=2_000_000;st.fuel=50_000;st.oxidizer=60_000;st.oxygen=50000;st.absorber=50000;
            require(StationTemplate.matches(level,st),"station mismatch "+st.label());
        }
        StationVisibility.publish(server);
        shuttle=UUID.randomUUID();
        invoke(OrbitalVessels.class,null,"depart",level,shuttle,a.anchor(),a.id,pilot.getUUID(),"earth",OrbitalShipyardTier.Hull.SHUTTLE);
        invoke(OrbitalVessels.class,null,"enterService",level,shuttle);
        invoke(OrbitalVessels.class,null,"fit",level,shuttle,1);
        place(pilot,a);place(other,b);
        level.addNewPlayer(pilot); level.addNewPlayer(other);
    }
    static void charge()throws Exception{
        for(int j=0;j<4;j++)invoke(OrbitalVessels.class,null,"supply",level,shuttle,1);
    }
    static void tick(ServerPlayer p,long time)throws Exception{
        Object trip=field(desk,"trips").get(p.getUUID());
        require(trip!=null,"trip vanished at "+time);
        invoke(api,desk,"validate",p,trip,time);
    }
    static void clear(String label)throws Exception{
        check(field(desk,"trips").isEmpty()&&field(desk,"tickets").isEmpty()&&field(desk,"cabins").isEmpty()
                && !pilot.isPassenger()&&!other.isPassenger() && !claims.active(a.id)&&!claims.active(b.id)&&!claims.active(m.id),label+" cleared trips, tickets, entities and locks");
    }
    static BlockPos panel(Station st){
        return st.anchor().offset(2,1,st.stacked()?-3:0);
    }
    static long begin(Station dest)throws Exception{
        charge();
        long t=server.overworld().getGameTime();
        Station src=StationService.current(pilot);
        require(LiftPassengerShuttle.book(pilot,dest.id),"book failed "+src.label()+"->"+dest.label());
        tick(pilot,t);
        long deadline=System.nanoTime()+30_000_000_000L;
        for(var st:List.of(src,dest))for(int i=-1;i<2;i++)for(int j=-1;j<2;j++){
            var pos=st.anchor().offset(i*16,0,j*16);
            while(!level.isPositionEntityTicking(pos)){
                require(System.nanoTime()<deadline,"ticket timeout");
                if(!level.getChunkSource().pollTask())java.util.concurrent.locks.LockSupport.parkNanos(100_000);
            }
        }
        if(!pilot.isPassenger())tick(pilot,t);
        require(pilot.getVehicle() instanceof OrbitalFerry,"no ferry");
        return t;
    }
    static void flight(Station dest, String mode)throws Exception{
        var src=StationService.current(pilot);
        double energy=src.energy,fuel=src.fuel,oxygen=src.oxidizer;
        long now=begin(dest);
        var cabin=(OrbitalFerry)pilot.getVehicle();
        int duration=cabin.duration();
        check(src.energy==energy-32000&&src.fuel==fuel-240&&src.oxidizer==oxygen-432,"single departure debit "+mode);
        int limit=duration;
        if(mode.equals("revoke"))limit=duration/2+3;
        if(mode.equals("disconnect"))limit=45;
        if(mode.equals("cancelAfterCrossing"))limit=duration/2+5;

        var panel=panel(dest);var state=level.getBlockState(panel);
        boolean damaged=mode.equals("broken")||mode.equals("final");
        if(mode.equals("broken"))limit=duration/2;
        for(int i=1;i<=limit;i++){
            if(i==limit&&mode.equals("revoke"))sites.setRole(b,other.getUUID(),pilot.getUUID(),Role.VISITOR,false);
            if(i==limit&&mode.equals("blackout"))dest.energy=0;
            if(i==limit&&damaged){
                level.removeBlock(panel,false);
                check(!StationTemplate.matches(level,dest),"broken collar detected by structural check");
            }
            if(i==limit&&mode.equals("cancelAfterCrossing"))LiftPassengerShuttle.cancel(pilot);
            else if(i==limit&&mode.equals("disconnect"))LiftPassengerShuttle.disconnect(new net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(pilot));
            else tick(pilot,now+i);
            if(i<limit)require(pilot.getVehicle()==cabin && !cabin.isRemoved(),"lost ferry at "+i+"/"+duration+" "+mode);
        }
        if(mode.equals("revoke"))sites.setRole(b,other.getUUID(),pilot.getUUID(),Role.VISITOR,true);
        check(!pilot.isPassenger()&&StationService.current(pilot)==(mode.equals("ok")?dest:src),
                mode+" "+src.label()+" -> "+dest.label()+" ticks="+limit+" landed="+pilot.position());
        if(pilot.isPassenger())LiftPassengerShuttle.cancel(pilot);
        if(damaged)level.setBlockAndUpdate(panel,state);
        if(mode.equals("blackout"))dest.energy=1_000_000;
        clear(mode);
        if(!mode.equals("ok"))place(pilot,src);
    }
    // Inject only the orbit entry point. Approach, hard capture and abort run on the rocket itself.
    static HvRocketEntity approach(String mode)throws Exception {
        var ship=Objects.requireNonNull(HvEntities.ROCKET.get().create(level));
        ship.initialize(HvVehicle.C20,pilot.getUUID(),new BlockPos(30,81,0),Vec3.atBottomCenterOf(a.anchor()),180);
        var home=HvRocketEntity.class.getDeclaredField("home");
        home.setAccessible(true);home.set(ship,server.overworld().dimension());
        Station st=mode.equals("revoke")?b:a;
        if(st==b)sites.setRole(b,other.getUUID(),pilot.getUUID(),Role.CREW,true);
        require(ship.configureStation(pilot.getUUID(),st.id,false),"C20 configuration");
        Port expected=mode.equals("second")?Port.P2:Port.P1;
        require(StationPassengerPorts.reserve(server.overworld(),st,ship)==expected,"C20 "+expected);
        invoke(HvFlightComputer.class,ship.computer(),"enter",HvFlightComputer.Phase.ORBIT);
        var berth=(Vec3)invoke(HvRocketEntity.class,ship,"orbitBerth",st);
        ship.setPos(berth.add(0,0,-24));
        require(level.addFreshEntity(ship),"add C20");
        var panel=panel(st);var original=level.getBlockState(panel);
        var obstacle=BlockPos.containing(berth).above();
        require(level.getBlockState(obstacle).isAir(),"C20 incoming lane is not clear");
        int ticks=0;
        while(++ticks<=2450 && !ship.docked() && ship.computer().phase()==HvFlightComputer.Phase.ORBIT){
            if(ticks==25 && mode.equals("breach"))level.removeBlock(panel,false);
            if(ticks==25 && mode.startsWith("obstacle"))level.setBlockAndUpdate(obstacle,Blocks.STONE.defaultBlockState());
            if(ticks==125 && mode.equals("obstacleCleared"))level.removeBlock(obstacle,false);
            if(ticks==25 && mode.equals("revoke"))sites.setRole(b,other.getUUID(),pilot.getUUID(),Role.CREW,false);
            invoke(HvRocketEntity.class,ship,"advance",.05);
        }
        if(mode.equals("first") || mode.equals("second")){
            require(ship.docked() && claims.claim(st.id,expected).moored(),"C20 "+mode+" did not capture after "+ticks);
            return ship;
        }
        if(mode.equals("ok") || mode.equals("obstacleCleared")){
            check(ship.docked() && claims.claim(st.id,Port.P1).moored(),"C20 capture ticks="+ticks);
            var restored=(StationBerths)invoke(StationBerths.class,null,"load",claims.save(new net.minecraft.nbt.CompoundTag()));
            var claim=restored.claim(st.id,Port.P1);
            check(claim!=null&&claim.moored()&&claim.ship().equals(ship.getUUID()),"moored claim persists");
            invoke(HvRocketEntity.class,ship,"returnAutomatically",level,st);
        }
        check(!ship.docked() && !claims.active(st.id) && ship.computer().phase()==HvFlightComputer.Phase.DEORBIT
                && (!(mode.equals("breach")||mode.equals("obstacle"))||ticks>=2400),"C20 "+mode+" return with berth released ticks="+ticks);
        if(mode.equals("breach"))level.setBlockAndUpdate(panel,original);
        if(mode.equals("obstacle"))level.removeBlock(obstacle,false);
        ship.discard();
        return null;
    }
    static void revokedCaptain() throws Exception {
        var ship = Objects.requireNonNull(RocketRegistry.ROCKET.get().create(level));
        ship.setPos(StationPassengerPorts.heavyPosition(b));
        var captain = RocketEntity.class.getDeclaredField("driver");
        captain.setAccessible(true);
        captain.set(ship, pilot.getUUID());
        var navigation = RocketEntity.class.getDeclaredField("navigation");
        navigation.setAccessible(true);
        ((OrbitalNavigation) navigation.get(ship)).circularOrbit(300_000);
        invoke(RocketEntity.class, ship, "phase", MissionPhase.ORBIT);
        var dock = RocketEntity.class.getDeclaredField("crewStation");
        dock.setAccessible(true);
        dock.set(ship, b.id);
        require(sites.setRole(b, other.getUUID(), pilot.getUUID(), Role.CREW, true), "grant S50 captain");
        require(claims.reserve(b.id, ship.getUUID(), Port.P3) == Port.P3, "reserve S50");
        claims.moor(b.id, ship.getUUID());
        b.dock(ship.getUUID(), 20_000);
        ship.tick();
        require(ship.phase() == MissionPhase.ORBIT && claims.moored(b.id, ship.getUUID(), Port.P3),
                "unoccupied S50 stays while the captain is authorized");
        require(sites.setRole(b, other.getUUID(), pilot.getUUID(), Role.CREW, false), "revoke S50 captain");
        ship.tick();
        check(ship.phase() == MissionPhase.SPS_SETTLE && !claims.active(b.id) && !b.docked.contains(ship.getUUID())
                && !ship.boardCrew(pilot), "revoked absent captain releases P3 and starts return");
        ship.discard();
    }

    static void signedTankerReturn() throws Exception {
        var ship = Objects.requireNonNull(HvEntities.ROCKET.get().create(level));
        ship.initialize(HvVehicle.C20, pilot.getUUID(), new BlockPos(30,81,0), Vec3.atBottomCenterOf(b.anchor()), 180);
        var home = HvRocketEntity.class.getDeclaredField("home");
        home.setAccessible(true);
        home.set(ship, server.overworld().dimension());
        require(sites.setRole(b, other.getUUID(), pilot.getUUID(), Role.CARGO, true)
                && ship.configureStation(pilot.getUUID(), b.id, HvMissionPurpose.TANKER), "grant tanker access");
        var root = new net.minecraft.nbt.CompoundTag();
        root.putInt("Schema", 1);
        var row = new net.minecraft.nbt.CompoundTag();
        row.putUUID("Ship", ship.getUUID());
        row.putUUID("Station", b.id);
        row.putUUID("Owner", pilot.getUUID());
        row.putString("Purpose", "TANKER");
        row.putString("Phase", "DELIVERED");
        row.putString("FuelId", TankerDepot.FUEL);
        row.putInt("Fuel", TankerDepot.FUEL_MB);
        row.putInt("Oxidizer", TankerDepot.LOX_MB);
        row.putLong("Energy", TankerDepot.POWER);
        row.put("Cargo", new net.minecraftforge.items.ItemStackHandler(64).serializeNBT());
        var rows = new net.minecraft.nbt.ListTag();
        rows.add(row);
        root.put("Shipments", rows);
        var stale = (StationLogistics) invoke(StationLogistics.class, null, "load", root);
        require(!stale.refundResources(ship, null, null, null), "unsigned cargo needs real return hatches");
        require(claims.reserve(b.id, ship.getUUID(), Port.F1) == Port.F1, "reserve fuel berth");
        claims.moor(b.id, ship.getUUID());
        require(claims.transferFuel(b.id, ship.getUUID(), null), "receive tanker batch");
        claims.release(b.id, ship.getUUID());
        require(sites.setRole(b, other.getUUID(), pilot.getUUID(), Role.CARGO, false), "revoke tanker access");
        check(stale.refundResources(ship, null, null, null) && stale.payloadMass(ship) == HvCargo.BUS_MASS
                && claims.tankerStock(b.id) == 1, "signed tanker reload does not refund a spent batch");
        ship.discard();
    }

    static void run()throws Exception{
        bootstrap();
        check(!LiftPassengerShuttle.book(pilot,b.id)&&!LiftPassengerShuttle.book(pilot,a.id),"deny unauthorized and self route");
        check(!sites.setRole(a,other.getUUID(),other.getUUID(),Role.ENGINEER,true),"no self elevation");
        sites.setRole(a,pilot.getUUID(),other.getUUID(),Role.VISITOR,true);
        sites.setRole(b,other.getUUID(),pilot.getUUID(),Role.VISITOR,true);
        check(!LiftPassengerShuttle.book(pilot,b.id),"empty engine");
        charge();
        place(other,a);
        check(denied(other,panel(a))&&!a.canDock(other.getUUID())&&!a.canAccessCargo(other.getUUID()),"visitor cannot break, pilot C20 or open freight");
        sites.setRole(a,pilot.getUUID(),other.getUUID(),Role.ENGINEER,true);
        check(!denied(other,panel(a))&&denied(other,panel(b)),"engineer access confined to current station");
        sites.setRole(a,pilot.getUUID(),other.getUUID(),Role.ENGINEER,false);
        place(other,b);
        check(LiftPassengerShuttle.book(pilot,b.id)&&!LiftPassengerShuttle.book(other,a.id)&&!LiftPassengerShuttle.book(pilot,m.id),"simultaneous opposite booking and double-click");
        check(denied(pilot,panel(a))&&denied(other,panel(b)),"claimed P1 protected from station owners");
        LiftPassengerShuttle.cancel(pilot);clear("cancel");
        check(!denied(pilot,panel(a)),"normal maintenance restored after cancellation");
        double fuel=a.fuel;
        require(LiftPassengerShuttle.book(pilot,b.id),"preflight damage test");
        var panel=panel(b);
        var saved=level.getBlockState(panel);
        level.removeBlock(panel,false);
        boolean rejected=false;
        long now=server.overworld().getGameTime(),deadline=System.nanoTime()+15_000_000_000L;
        while(System.nanoTime()<deadline){
            tick(pilot,now);
            if(!claims.active(b.id)){rejected=true;break;}
            if(pilot.isPassenger())break;
            for(int i=0;i<100;i++)level.getChunkSource().pollTask();
        }
        check(rejected&&a.fuel==fuel,"pre-departure breach cancels without charging");
        if(!rejected)LiftPassengerShuttle.cancel(pilot);
        level.setBlockAndUpdate(panel,saved);
        clear("preflight breach");
        UUID blocker=UUID.randomUUID();
        claims.reserve(b.id,blocker,Port.P1);claims.moor(b.id,blocker);
        check(!LiftPassengerShuttle.book(pilot,b.id)&&!claims.active(a.id)&&claims.claim(b.id,Port.P1).ship().equals(blocker),"occupied destination rollback preserves incumbent");
        claims.release(b.id,blocker);
        var p2=StationPassengerPorts.secondMarker(a);
        for(var pos:List.of(p2,p2.east(),p2.west()))level.setBlockAndUpdate(pos,StationBlocks.CASING.get().defaultBlockState());
        var first=HvEntities.ROCKET.get().create(level);
        var second=HvEntities.ROCKET.get().create(level);
        var third=HvEntities.ROCKET.get().create(level);
        check(StationPassengerPorts.reserve(server.overworld(),a,first)==Port.P1
                &&StationPassengerPorts.reserve(server.overworld(),a,second)==Port.P2
                &&StationPassengerPorts.reserve(server.overworld(),a,third)==null,"C20 P1/P2 overflow");
        check(denied(pilot,p2),"reserved P2 marker protected");
        level.removeBlock(p2,false);
        check(!StationPassengerPorts.secondClear(level,a,second),"broken P2 blocks approach");
        claims.release(a.id,first.getUUID());claims.release(a.id,second.getUUID());claims.release(a.id,third.getUUID());
        place(other,b);other.setPos(other.position().add(5,0,4));
        flight(b,"ok");flight(a,"ok");flight(m,"ok");flight(a,"ok");
        flight(b,"disconnect");flight(b,"revoke");flight(b,"broken");flight(b,"final");
        flight(b,"blackout");flight(b,"cancelAfterCrossing");flight(b,"ok");
        approach("breach");approach("revoke");approach("obstacle");approach("obstacleCleared");approach("ok");
        revokedCaptain();
        signedTankerReturn();
        level.setBlockAndUpdate(p2,StationBlocks.CASING.get().defaultBlockState());
        var primary=approach("first");
        var secondary=approach("second");
        check(primary.docked()&&secondary.docked()&&primary.position().distanceTo(secondary.position())>8,
                "P1 and P2 simultaneously moored in separate locations");
        if (a.stacked()) {
            require(StationTemplate.openCrewCollar(level, a, true), "open sealed P1 collar");
            check(!StationPassengerPorts.crewReady(level, a, primary, Port.P1)
                    && StationPassengerPorts.crewReady(level, a, primary, Port.P1, true),
                    "P1 stays sealed during a pilot crossing and cannot admit another crossing");
            require(StationTemplate.openCrewCollar(level, a, false), "close sealed P1 collar");
        }
        invoke(HvRocketEntity.class,primary,"returnAutomatically",level,a);
        check(claims.claim(a.id,Port.P1)==null&&claims.claim(a.id,Port.P2).ship().equals(secondary.getUUID()),
                "P1 departure preserves P2");
        invoke(HvRocketEntity.class,secondary,"returnAutomatically",level,a);
        primary.discard();secondary.discard();
        clear("simultaneous C20");
    }
    @SubscribeEvent public static void ready(TickEvent.ServerTickEvent event) {
        if(!"flight".equals(System.getProperty("astra.audit.mode"))||event.phase!=TickEvent.Phase.END
                ||event.getServer().getTickCount()!=24)return;
        server=event.getServer();
        try{run();System.out.println("DOCK_AUDIT COMPLETE failures="+failures);}
        catch(Throwable ex){ex.printStackTrace();System.out.println("DOCK_AUDIT EXCEPTION "+ex);}
        finally{server.halt(false);}
    }
}
