package audit;

import cn.minerealms.ImmersiveAstra.expedition.*;
import cn.minerealms.ImmersiveAstra.belt.salvage.Salvage;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import cn.minerealms.ImmersiveAstra.freight.OrbitalFerry;
import cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;
import java.lang.reflect.Method;
import net.minecraft.world.level.block.Blocks;

import java.util.*;

import static audit.DockAudit.*;

/** A dedicated world only. Advances the real expedition tick logic on simulated server players. */
public final class BeltFlightAudit {
    private static void pass(boolean ok,String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("BELT_FLIGHT PASS "+what);
    }
    private static void action(ServerPlayer player,String label) {
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack(),"ia expedition "+label);
    }
    private static void warm(ServerLevel world,BlockPos pos) {
        var start=System.nanoTime();
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++) {
            var spot=pos.offset(16*dx,0,16*dz);
            world.getChunkAt(spot);
            world.setChunkForced(spot.getX()>>4,spot.getZ()>>4,true);
        }
        while(!world.isPositionEntityTicking(pos)){
            require(System.nanoTime()-start<45_000_000_000L,"belt ticket timeout");
            if(!world.getChunkSource().pollTask())java.util.concurrent.locks.LockSupport.parkNanos(100_000);
        }
    }
    private static void advance(int n) throws Exception {
        var tick=BeltFlights.class.getDeclaredMethod("tick",MinecraftServer.class);
        tick.setAccessible(true);
        for(int i=0;i<n;i++)tick.invoke(null,server);
    }
    /** Isolated cost of the server sweep, excluding worldgen, full ticks and networking. */
    private static void sweepBench(ServerLevel belt) throws Exception {
        Method probe=Class.forName("cn.minerealms.ImmersiveAstra.expedition.BeltNavigation").getDeclaredMethod(
                "limit",ServerLevel.class,Entity.class,AABB.class,Vec3.class,double.class,UUID.class,boolean.class);
        probe.setAccessible(true);
        for(int x=3;x<=13;x++)for(int z=-1;z<=0;z++)belt.getChunk(x,z);
        var ferry=new OrbitalFerry(belt);
        var body=new AABB(58.75,218,-5.25,69.25,222,5.25);
        var speed=new Vec3(3.6,0,0);
        var marker=new BlockPos(72,219,0);
        var old=belt.getBlockState(marker);
        belt.setBlockAndUpdate(marker,Blocks.STONE.defaultBlockState());
        var slowed=(Vec3)probe.invoke(null,belt,ferry,body,speed,.06,pilot.getUUID(),true);
        pass(slowed.x<1 && slowed.x>=0,"full-speed sweep sees placed solid");
        belt.setBlockAndUpdate(marker,old);
        var pos=other.position();
        other.setPos(72,219,0);
        try {
            var playerBrake=(Vec3)probe.invoke(null,belt,ferry,body,speed,.06,pilot.getUUID(),true);
            pass(playerBrake.x<1 && playerBrake.x>=0 && other.isAlive(),"full-speed sweep brakes before other player");
        } finally {other.setPos(pos);}
        var off=new AABB(19000,218,19000,19010,222,19010);
        pass(((Vec3)probe.invoke(null,belt,ferry,off,speed,.06,pilot.getUUID(),true)).lengthSqr()==0
                && !belt.hasChunkAt(new BlockPos(19000,219,19000)),"unloaded boundary is not generated");
        for(int users:new int[]{1,4,8}){
            long[] samples=new long[200];
            for(int i=-100;i<samples.length;i++){
                long start=System.nanoTime();
                for(int k=0;k<users;k++){
                    var result=(Vec3)probe.invoke(null,belt,ferry,body.move(k,0,0),speed,.06,pilot.getUUID(),true);
                    require(result.x>3.59,"unexpected obstacle "+result);
                }
                if(i>=0)samples[i]=System.nanoTime()-start;
            }
            Arrays.sort(samples);
            System.out.printf(Locale.ROOT,"BELT_FLIGHT BENCH empty-116m sweeps=%d p50=%.3fms p95=%.3fms%n",
                    users,samples[99]/1e6,samples[189]/1e6);
        }
    }
    private static void salvage(String action) {
        server.getCommands().performPrefixedCommand(pilot.createCommandSourceStack(),"ia salvage "+action);
    }
    private static void aim(Vec3 target){
        pilot.setPos(target.add(0,0,4.5));
        pilot.setYRot(180);pilot.setXRot(1.52f);pilot.setOldPosAndRot();
    }
    /** Separate charter, after the passenger/berth tests. West pallet is reserved for SalvageAudit. */
    private static void freightRoundtrip(ServerLevel belt) throws Exception {
        place(pilot,a);charge();
        action(pilot,"depart");advance(3000);
        pass(pilot.level()==belt && !pilot.isPassenger() && BeltFlights.returnGrade(pilot)==1,
                "solo cargo flight arrived with IV tow clearance");
        var east=new BlockPos(19,125,68);
        aim(Vec3.atBottomCenterOf(east));
        salvage("cut");
        var hulls=belt.getEntities(pilot,new AABB(east).inflate(5),e->Salvage.isTowOf(e,pilot.getUUID()));
        pass(hulls.size()==1 && Salvage.towing(pilot) && belt.getBlockState(east.above()).isAir(),
                "east pallet detached into one owned hull");
        var id=hulls.get(0).getUUID();
        salvage("hold");salvage("cargo");
        pass(pilot.containerMenu!=pilot.inventoryMenu,"captain opened manifest in belt");
        pilot.containerMenu.getSlot(0).set(new ItemStack(Items.COPPER_INGOT,1));
        pilot.containerMenu.broadcastChanges();pilot.closeContainer();
        salvage("tow");
        pass(Salvage.towing(pilot),"cargo reattached before boarding");
        action(pilot,"return");advance(1);
        pass(pilot.isPassenger() && Salvage.towing(pilot) && belt.getEntity(id)==null && level.getEntity(id)==null,
                "return seals one manifest before climbing");
        salvage("unload");salvage("place");
        pass(Salvage.towing(pilot)&&belt.getEntity(id)==null&&level.getEntity(id)==null,
                "passenger cannot unseal or land cargo during climb");
        advance(1499);
        pass(pilot.level()==level && pilot.isPassenger() && belt.getEntity(id)==null && level.getEntity(id)==null,
                "no mobile copy on either side of dimension handoff");
        advance(1500);
        var landed=level.getEntity(id);
        pass(StationService.current(pilot)==a && !pilot.isPassenger() && !Salvage.towing(pilot)
                && landed!=null && landed.distanceToSqr(pilot)<32*32 && belt.getEntity(id)==null,
                "same hull UUID released once near home berth");
        var dock=pilot.position();
        aim(landed.position());salvage("cargo");
        pass(pilot.containerMenu!=pilot.inventoryMenu,"station manifest reopened");
        var slot=pilot.containerMenu.getSlot(0);
        pass(slot.getItem().is(Items.COPPER_INGOT)&&slot.getItem().getCount()==1,"one copper survived physical round trip");
        slot.remove(1);pilot.containerMenu.broadcastChanges();pilot.closeContainer();
        salvage("unload");salvage("cargo");
        pass(pilot.containerMenu!=pilot.inventoryMenu && pilot.containerMenu.getSlot(0).getItem().isEmpty()
                && level.getEntity(id)==landed,"retry cannot duplicate item or mobile hull");
        pilot.closeContainer();salvage("tow");pilot.setPos(dock);
        legacyRoundtrip(belt,landed);
    }
    private static void legacyRoundtrip(ServerLevel belt,Entity hull)throws Exception {
        var busy=Expeditions.class.getDeclaredMethod("busy",ServerPlayer.class);
        var tick=Expeditions.class.getDeclaredMethod("tick",MinecraftServer.class);
        busy.setAccessible(true);tick.setAccessible(true);
        action(pilot,"belt_survey");
        pass(Salvage.towing(pilot) && !(boolean)busy.invoke(null,pilot),"legacy quick route blocks an attached hull");
        salvage("hold");
        warm(belt,new BlockPos(0,124,0));
        var clock=server.getWorldData().overworldData();long now=clock.getGameTime();
        try {
            action(pilot,"belt_survey");
            clock.setGameTime(now+200);
            tick.invoke(null,server);
            pass(pilot.level()==belt && !pilot.isPassenger() && level.getEntity(hull.getUUID())==hull,
                    "quick survey keeps mobile freight at station");
            action(pilot,"return");
            clock.setGameTime(now+300);
            tick.invoke(null,server);
            pass(StationService.current(pilot)==a && !(boolean)busy.invoke(null,pilot),
                    "quick return still reads legacy ticket");
        } finally {clock.setGameTime(now);}
    }
    private static int bank(){return OrbitalVessels.bank(level,shuttle);}
    @SuppressWarnings("unchecked")
    public static void run(MinecraftServer host)throws Exception {
        DockAudit.server=host;
        bootstrap();
        var lookup=PlayerList.class.getDeclaredField("playersByUUID");
        lookup.setAccessible(true);
        var idMap=(Map<UUID,ServerPlayer>)lookup.get(server.getPlayerList());
        var names=PlayerList.class.getDeclaredField("players");
        names.setAccessible(true);
        var active=(List<ServerPlayer>)names.get(server.getPlayerList());
        active.add(pilot);active.add(other);
        idMap.put(pilot.getUUID(),pilot);idMap.put(other.getUUID(),other);
        try {
            var belt=Objects.requireNonNull(host.getLevel(Expeditions.BELT));
            warm(level,a.anchor());
            warm(belt,new BlockPos(0,126,76));
            pilot.setGameMode(GameType.CREATIVE);other.setGameMode(GameType.CREATIVE);
            sites.setRole(a,pilot.getUUID(),other.getUUID(),StationData.Role.VISITOR,true);
            cn.minerealms.ImmersiveAstra.station.StationVisibility.publish(server);
            place(other,a);
            other.setPos(pilot.position().add(1,0,0));
            charge();
            int full=bank();double fuel=a.fuel;
            action(other,"depart");
            pass(!other.isPassenger() && bank()==full,"visitor denied helm without debit");
            action(pilot,"invite "+other.getGameProfile().getName());
            action(other,"join");
            action(pilot,"depart");
            pass(pilot.getVehicle() instanceof OrbitalFerry && pilot.getVehicle()==other.getVehicle(),
                    "reciprocal invitation and two occupied seats");
            pass(bank()>=full-338 && bank()<=full-304 && a.fuel==fuel-240 && claims.active(a.id),
                    "one station debit and escrow");
            pass(OrbitalVessels.find(level,shuttle).phase()==OrbitalVessels.Phase.BELT,"exclusive vessel lock");
            var saved=OrbitalVessels.expeditions(level);var root=new CompoundTag();saved.write(root);
            var copy=new BeltFlights();copy.read(root);var roundtrip=new CompoundTag();copy.write(roundtrip);
            pass(root.equals(roundtrip),"captain, station, grade and crew saved");
            int debit=bank();
            advance(1501);
            pass(pilot.level()==belt && other.level()==belt && pilot.getVehicle()==other.getVehicle() && pilot.isPassenger(),
                    "two players cross into belt on one craft");
            advance(1499);
            pass(!pilot.isPassenger()&&!other.isPassenger()&&!claims.active(a.id)&&bank()==debit,
                    "relay arrival releases P1 without double billing");
            pass(BeltFlights.returnGrade(pilot)==1 && BeltFlights.returnGrade(other)==0,"captain-only IV towing");
            sweepBench(belt);
            action(pilot,"helm");
            pass(pilot.isPassenger() && pilot.getVehicle()==other.getVehicle(),"local helm boarding");
            pilot.setYRot(0);pilot.setXRot(0);
            var wall=new BlockPos(0,126,88);
            var old=belt.getBlockState(wall);
            belt.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
            action(pilot,"helm");advance(60);
            pass(pilot.getZ()>76.5 && pilot.getZ()<83 && belt.getBlockState(wall).is(Blocks.STONE),
                    "swept braking before obstacle without destruction");
            belt.setBlockAndUpdate(wall,old);
            action(pilot,"cancel");advance(30);
            if(pilot.isPassenger())action(pilot,"cancel");
            action(pilot,"return");advance(20);
            pass(pilot.isPassenger()&&other.getVehicle()==pilot.getVehicle(),"return flight begins");
            var panel=panel(a);var state=level.getBlockState(panel);level.removeBlock(panel,false);
            advance(1480);
            pass(!pilot.isPassenger() && !other.isPassenger() && !claims.active(a.id) && bank()==debit
                    && pilot.level()==belt && other.level()==belt,"breached station rejects crew and preserves escrow");
            level.setBlockAndUpdate(panel,state);
            action(pilot,"return");advance(1499);
            require(pilot.isPassenger()&&other.isPassenger(),"pre-handoff");
            sites.setRole(a,pilot.getUUID(),other.getUUID(),StationData.Role.VISITOR,false);
            advance(1);
            pass(!pilot.isPassenger() && !other.isPassenger() && pilot.level()==belt && other.level()==belt
                    && !claims.active(a.id) && bank()==debit,"revocation at handoff returns both crew to belt without charge");
            sites.setRole(a,pilot.getUUID(),other.getUUID(),StationData.Role.VISITOR,true);
            action(pilot,"return");advance(3000);
            pass(!pilot.isPassenger()&&!other.isPassenger()&&StationService.current(pilot)==a
                    && StationService.current(other)==a&&!claims.active(a.id),"repaired station returns both crew");
            pass(bank()>=debit && bank()<=debit+34 && OrbitalVessels.find(level,shuttle).phase()==OrbitalVessels.Phase.IN_SERVICE,
                    "actual return charge settled once and ship released");
            action(pilot,"depart");advance(80);
            pass(pilot.isPassenger(),"new expedition can rebook");
            idMap.remove(pilot.getUUID());advance(1);idMap.put(pilot.getUUID(),pilot);
            pass(!claims.active(a.id) && OrbitalVessels.find(level,shuttle).phase()==OrbitalVessels.Phase.IN_SERVICE,
                    "disconnect releases departure reservation");
            var clock=server.getWorldData().overworldData();long now=clock.getGameTime();
            try {clock.setGameTime(now-now%10);advance(1);}
            finally {clock.setGameTime(now);}
            pass(!pilot.isPassenger() && StationService.current(pilot)==a && a.anchor().closerThan(pilot.blockPosition(),10),
                    "disconnected pilot re-enters a breathable home cell");
            freightRoundtrip(belt);
        } finally {
            active.remove(pilot);active.remove(other);
            idMap.remove(pilot.getUUID(),pilot);
            idMap.remove(other.getUUID(),other);
        }
    }
}
