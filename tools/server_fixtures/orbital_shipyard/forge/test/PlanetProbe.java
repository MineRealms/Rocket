package test;
import cn.minerealms.ImmersiveAstra.station.*;
import cn.minerealms.ImmersiveAstra.shipyard.*;
import cn.minerealms.ImmersiveAstra.freight.LiftPassengerShuttle;

import cn.minerealms.ImmersiveAstra.planetary.shared.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="immersiveastra")
public class PlanetProbe {
    @SubscribeEvent public static void ready(net.minecraftforge.event.TickEvent.ServerTickEvent event) {
        if (!Boolean.getBoolean("astra.planet.probe")) return;
        var server=event.getServer();
        if(server.getTickCount()!=24) return;
        if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
        try {
            YardProbe.run(server);
            run(server);
            System.out.println("IA_PLANET_PROBE_OK");
        } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("IA_PLANET_PROBE_FAILED "+t);
        } finally { server.halt(false); }
    }
    static void run(MinecraftServer server) throws Exception {
        var recipes=new TreeSet<String>();
        for(var r:server.getRecipeManager().getRecipes()){
            var key=r.getId();
            if(key.getPath().contains("orbital_shipyard/"))recipes.add(key.toString());
        }
        System.out.println("IA_59_RECIPES "+recipes);
        var site=server.getLevel(cn.minerealms.ImmersiveAstra.station.StationService.host(server));
        if(site==null)throw new AssertionError("orbit missing");
        System.out.println("IA_59_ORBIT "+site.dimension().location());
        var pos=new BlockPos(64,96,64);
        site.getChunkAt(pos);
        for(var yard:cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardTier.values()){
            var key=ResourceLocation.parse("immersiveastra:"+yard.id());
            if(!BuiltInRegistries.BLOCK.containsKey(key))throw new AssertionError("missing "+key);
            var def=BuiltInRegistries.BLOCK.get(key);
            site.setBlockAndUpdate(pos,def.defaultBlockState());
            if(site.getBlockEntity(pos)==null)throw new AssertionError("controller not created "+key);
            System.out.println("IA_59_BLOCK "+key+" "+site.getBlockEntity(pos));
        }
        var ship=new cn.minerealms.ImmersiveAstra.freight.OrbitalFerry(site);
        ship.setPos(64,112,64);
        if(!site.addFreshEntity(ship) || ship.shouldBeSaved() || ship.freighter())throw new AssertionError("ferry setup");
        var player=FakePlayerFactory.getMinecraft(site);
        player.setPos(64,112,64);
        var method=ship.getClass().getDeclaredMethod("leg",UUID.class,int.class);
        method.setAccessible(true);
        method.invoke(ship,player.getUUID(),0);
        if(!player.startRiding(ship,true))throw new AssertionError("mount");
        for(int t=0;t<=900;t++){
            double rise=cn.minerealms.ImmersiveAstra.freight.FerryFlight.elevation(t);
            if(rise<0 || rise>84)throw new AssertionError("height");
            method.invoke(ship,player.getUUID(),t);
            ship.setPos(64,112+rise,64);ship.positionRider(player);
            if(Math.abs(player.getY()-112.36-rise)>.001)throw new AssertionError("seat");
        }
        player.stopRiding();
        ship.freighter(true);
        if(!ship.freighter() || player.startRiding(ship,true))throw new AssertionError("freight cabin allows rider");
        ship.discard();
        System.out.println("IA_59_FERRY 901 seat samples and cargo lock");
        player.setPos(65.5,98,65.5);
        player.tickCount=5;
        var dim=site.dimension().location();
        cn.minerealms.ImmersiveAstra.space.MicrogravityMotion.receive(player,dim,true);
        player.tickCount++;
        cn.minerealms.ImmersiveAstra.space.MicrogravityMotion.receive(player,dim,false);
        player.tickCount++;
        cn.minerealms.ImmersiveAstra.space.MicrogravityMotion.receive(player,dim,true);
        if(!cn.minerealms.ImmersiveAstra.space.MicrogravityMotion.updatePose(player))throw new AssertionError("manual pose");
        site.setBlockAndUpdate(player.blockPosition().above(),net.minecraft.world.level.block.Blocks.IRON_BLOCK.defaultBlockState());
        player.tickCount++;
        cn.minerealms.ImmersiveAstra.space.MicrogravityMotion.receive(player,dim,false);
        if(!cn.minerealms.ImmersiveAstra.space.MicrogravityMotion.updatePose(player))throw new AssertionError("short passage");
        site.removeBlock(player.blockPosition().above(),false);
        if(cn.minerealms.ImmersiveAstra.space.MicrogravityMotion.updatePose(player))throw new AssertionError("pose stuck");
        System.out.println("IA_59_MOVEMENT double-tap, short passage and release");
        var pilot=new net.minecraft.server.level.ServerPlayer(server,site,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"OrbitPilot"));
        pilot.connection=new net.minecraft.server.network.ServerGamePacketListenerImpl(server,
            new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND),pilot);
        var stations=StationData.get(server);
        var earth=stations.reserve(pilot.getUUID(),"甲","earth");
        var moon=stations.reserve(pilot.getUUID(),"乙","moon");
        for(var st:List.of(earth,moon)){
            var base=st.anchor();
            for(int a=-2;a<=2;a++)for(int b=-2;b<=2;b++)site.getChunkAt(base.offset(a*16,0,b*16));
            for(var cell:StationTemplate.cells(st)){
                if(cell.state().is(net.minecraft.world.level.block.Blocks.LADDER))throw new AssertionError("ladder");
                var target=base.offset(cell.local());
                site.setBlock(target,cell.state(),2);
                var machine=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(site,target);
                if(machine!=null)machine.setFrontFacing(net.minecraft.core.Direction.NORTH);
            }
            st.status=StationData.Status.READY;
            st.commissioned=true;
            st.energy=500000;st.fuel=5000;st.oxidizer=6000;st.oxygen=10000;st.absorber=10000;
            System.out.println("IA_59_SITE "+st.label()+" "+st.anchor()+" "+st.body+" cells="+StationTemplate.cells(st).size()+" matches="+StationTemplate.matches(site,st));
        }
        var uuid=UUID.randomUUID();
        var depart=Arrays.stream(OrbitalVessels.class.getDeclaredMethods()).filter(m->m.getName().equals("depart")).findFirst().get();
        depart.setAccessible(true);depart.invoke(null,site,uuid,earth.anchor(),earth.id,pilot.getUUID(),"earth",OrbitalShipyardTier.Hull.SHUTTLE);
        var ready=OrbitalVessels.class.getDeclaredMethod("enterService",net.minecraft.server.level.ServerLevel.class,UUID.class);
        ready.setAccessible(true);ready.invoke(null,site,uuid);
        var manager=LiftPassengerShuttle.class;
        var getter=manager.getDeclaredMethod("get",MinecraftServer.class);getter.setAccessible(true);
        var desk=getter.invoke(null,server);
        var trips=manager.getDeclaredField("trips");trips.setAccessible(true);
        var map=(Map<?,?>)trips.get(desk);
        var validate=Arrays.stream(manager.getDeclaredMethods()).filter(m->m.getName().equals("validate")).findFirst().get();
        validate.setAccessible(true);
        var arrival=Arrays.stream(manager.getDeclaredMethods()).filter(m->m.getName().equals("arrival")).findFirst().get();
        arrival.setAccessible(true);
        var endpoint=Class.forName("cn.minerealms.ImmersiveAstra.freight.OrbitalFreight$Endpoint").getDeclaredConstructors()[0];
        endpoint.setAccessible(true);
        var pos0=(net.minecraft.world.phys.Vec3)arrival.invoke(null,site,endpoint.newInstance(earth),pilot);
        if(pos0==null)throw new AssertionError("no habitable origin");
        pilot.setPos(pos0);
        site.addNewPlayer(pilot);
        var tickets=manager.getDeclaredField("tickets");
        tickets.setAccessible(true);
        var openTickets=(Map<?,?>)tickets.get(desk);
        for(var dest:List.of(moon,earth)){
            var origin=StationService.current(pilot);
            System.out.println("IA_59_CHOICES "+LiftPassengerShuttle.destinations(pilot));
            if(!LiftPassengerShuttle.book(pilot,dest.id))throw new AssertionError("booking");
            long t=server.overworld().getGameTime();
            // The first call queues station tickets. Give the chunk manager time to promote
            // the two remote stations before the synthetic flight begins.
            validate.invoke(desk,pilot,map.get(pilot.getUUID()),t);
            var berthChunks = new ArrayList<BlockPos>();
            for (var stop : List.of(origin, dest)) {
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    berthChunks.add(stop.anchor().offset(16 * dx, 0, 16 * dz));
                }
            }
            long deadline=System.nanoTime()+30_000_000_000L;
            while (berthChunks.stream().anyMatch(pos1 -> !site.isPositionEntityTicking(pos1))) {
                if (System.nanoTime()>deadline)throw new AssertionError("ferry tickets did not activate");
                if (!site.getChunkSource().pollTask())java.util.concurrent.locks.LockSupport.parkNanos(100_000);
            }
            net.minecraft.world.entity.Entity vehicle=null;
            var sceneField=cn.minerealms.ImmersiveAstra.freight.OrbitalFerry.class.getDeclaredField("lastScene");
            sceneField.setAccessible(true);
            int[] initialScene=null;
            BlockPos marker=dest.anchor().offset(16,24,16);
            for(int tick=0;tick<=900;tick++){
                var trip=map.get(pilot.getUUID());
                if(trip==null)throw new AssertionError("flight gone at "+tick);
                var success=validate.invoke(desk,pilot,trip,t+tick);
                if(tick==0||tick==320||tick==449||tick==450||tick==460||tick==900)System.out.println("IA_59_TRANSFER "+tick+" "+pilot.position()+" result="+success+" mounted="+pilot.isPassenger());
                if(tick<900){
                    if(!(pilot.getVehicle() instanceof cn.minerealms.ImmersiveAstra.freight.OrbitalFerry ferry)
                            || ferry.elapsed()!=tick || vehicle!=null && ferry!=vehicle)throw new AssertionError("ferry continuity");
                    vehicle=ferry;
                    if(tick==320)initialScene=(int[])sceneField.get(ferry);
                    if(tick==340) {
                        if(!site.getBlockState(marker).isAir())throw new AssertionError("marker position");
                        site.setBlockAndUpdate(marker,net.minecraft.world.level.block.Blocks.IRON_BLOCK.defaultBlockState());
                    }
                    if(tick==365) {
                        if(initialScene==null || Arrays.equals(initialScene,(int[])sceneField.get(ferry)))
                            throw new AssertionError("missing destination refresh");
                        site.removeBlock(marker,false);
                    }
                    if(tick==420) {
                        if(!Arrays.equals(initialScene,(int[])sceneField.get(ferry)))throw new AssertionError("stale destination");
                        System.out.println("IA_60_SCENE_REFRESH_OK");
                    }
                    if(tick==450 && sceneField.get(ferry)!=null)throw new AssertionError("server preview leaked");
                    if(tick==320){
                        var gate=Arrays.stream(manager.getDeclaredMethods()).filter(m->m.getName().equals("gate")).findFirst().orElseThrow();
                        gate.setAccessible(true);
                        var center=(BlockPos)gate.invoke(null,endpoint.newInstance(dest));
                        var snapshot=Class.forName("cn.minerealms.ImmersiveAstra.freight.FerryFlight")
                            .getDeclaredMethod("preview",net.minecraft.server.level.ServerLevel.class,BlockPos.class,ferry.getClass());
                        snapshot.setAccessible(true);
                        var tag=(net.minecraft.nbt.CompoundTag)snapshot.invoke(null,site,center,ferry);
                        var samples=tag.getIntArray("FerryScene");
                        if(!tag.getUUID("Flight").equals(ferry.getUUID())||samples.length==0||samples.length>11070||
                            !tag.getAllKeys().equals(Set.of("Flight","FerryScene","dx","dy","dz")))throw new AssertionError("scene envelope");
                        int side=0;
                        for(int j=0;j<samples.length;j+=2){
                            int word=samples[j];
                            int x=(word&63)-20,y=(word>>6&63)-15,z=(word>>12&63)-20;
                            var state=site.getBlockState(center.offset(x,y,z));
                            if(state.hasBlockEntity()||state.isAir()||net.minecraft.world.level.block.Block.getId(state)!=samples[j+1])
                                throw new AssertionError("bad scene cell");
                            if((word>>18&6)!=0)side++;
                        }
                        if(side==0)throw new AssertionError("no side walls");
                        System.out.println("IA_60_PREVIEW solids="+samples.length/2+" sides="+side);
                    }
                    var at=StationService.current(pilot);
                    if(at!=(tick<450?origin:dest))throw new AssertionError("wrong local frame at "+tick);
                }
            }
            if(StationService.current(pilot)!=dest || pilot.isPassenger() || !map.isEmpty() || !openTickets.isEmpty()
                    || vehicle==null || !vehicle.isRemoved())throw new AssertionError("did not dock or clean up");
            var berths=StationBerths.get(server);
            if(berths.claim(origin.id, StationBerths.Port.P1)!=null || berths.claim(dest.id, StationBerths.Port.P1)!=null)
                throw new AssertionError("passenger berth leaked");
        }
        if(earth.fuel!=4760 || moon.fuel!=4760)throw new AssertionError("fuel double payment");
        System.out.println("IA_59_ROUNDTRIP_OK");
        if(recipes.size()<15)throw new AssertionError("recipe count "+recipes.size());
    }
}
