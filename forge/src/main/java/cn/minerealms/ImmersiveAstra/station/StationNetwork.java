package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.core.station.StationRegions;
import net.minecraft.nbt.*;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.function.Consumer;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import cn.minerealms.ImmersiveAstra.core.celestial.CelestialView;
import cn.minerealms.ImmersiveAstra.platform.forge.CelestialService;
import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService;

/** Only the current owner's station summaries are sent; escrow and other owners stay server-side. */
@Mod.EventBusSubscriber(modid=IA.MODID)
public final class StationNetwork {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(ResourceLocation.fromNamespaceAndPath(IA.MODID,"station"),()->"1","1"::equals,"1"::equals);
    private static volatile Consumer<CompoundTag> receiver=t->{};
    private record Scope(ResourceLocation dimension,int slot){}
    private static final Map<UUID,Scope> lastSent=new HashMap<>();
    private StationNetwork(){}
    private record Draft(CompoundTag tag){}
    private record Response(CompoundTag tag){}
    static void edit(CompoundTag tag){CHANNEL.sendToServer(new Draft(tag));}
    static void planner(ServerPlayer p, CompoundTag tag){CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new Response(tag));}
    private record Yard(CompoundTag tag){}
    // Isolate ClientLevel from verification of the common packet registrar on a dedicated server.
    private static final class YardClient {
        static void receive(CompoundTag tag) {
            cn.minerealms.ImmersiveAstra.shipyard.YardVisuals.receive(
                    net.minecraft.client.Minecraft.getInstance().level,tag);
        }
    }
    public static void sendYard(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, CompoundTag tag){
        CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(()->level.getChunkAt(pos)),new Yard(tag));
    }
    public static void register(){
        CHANNEL.messageBuilder(Yard.class,4,NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m,b)->b.writeNbt(m.tag)).decoder(b->new Yard(b.readNbt()))
                .consumerMainThread((m,c)->YardClient.receive(m.tag)).add();
        CHANNEL.messageBuilder(Draft.class,2,NetworkDirection.PLAY_TO_SERVER)
                .encoder((m,b)->b.writeNbt(m.tag)).decoder(b->new Draft(b.readNbt()))
                .consumerMainThread((m,c)->{var p=c.get().getSender(); if(p!=null && m.tag!=null)CabinYard.handle(p,m.tag);}).add();
        CHANNEL.messageBuilder(Response.class,3,NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m,b)->b.writeNbt(m.tag)).decoder(b->new Response(b.readNbt()))
                .consumerMainThread((m,c)->{if(m.tag!=null)CabinScreen.receive(m.tag);}).add();
        CHANNEL.messageBuilder(Snapshot.class,0,NetworkDirection.PLAY_TO_CLIENT).encoder((m,b)->b.writeNbt(m.tag)).decoder(b->new Snapshot(b.readNbt())).consumerMainThread((m,c)->{if(m.tag!=null)receiver.accept(m.tag);}).add();
        CHANNEL.messageBuilder(CabinControl.class,1,NetworkDirection.PLAY_TO_SERVER)
                .encoder((m,b)->{}).decoder(b->new CabinControl())
                .consumerMainThread((m,c)->{
                    var player = c.get().getSender();
                    if (player != null && player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity cabin)
                        cabin.useControls(player);
                }).add();
    }
    public static void sendCabinControl() { CHANNEL.sendToServer(new CabinControl()); }
    public static void receiver(Consumer<CompoundTag> next){receiver=next;}
    // Server thread only. A dimension time or a mission clock can repeat or run backwards.
    private static long skySequence;

    public static void sync(ServerPlayer player,boolean periodic){
        var current=StationService.current(player);
        if(current!=null&&!current.accessible(player.getUUID()))current=null;
        var scope=new Scope(player.level().dimension().location(),current==null?-1:current.slot);
        var previous=lastSent.get(player.getUUID());
        if(!periodic&&scope.equals(previous))return;
        lastSent.put(player.getUUID(),scope);
        if(previous!=null&&previous.dimension().equals(scope.dimension())&&previous.slot()!=scope.slot())
            refreshBoundaryChunks(player,previous.slot(),scope.slot());
        CompoundTag root=new CompoundTag();ListTag list=new ListTag();
        for(var s:StationData.get(player.server).owned(player.getUUID()))list.add(s.clientSummary());
        root.put("Stations",list);
        if(current!=null){
            cn.minerealms.ImmersiveAstra.space.SpaceFields.writeStation(player.level(),current.anchor(),root);
            root.putUUID("Current",current.id);
            root.putInt("CurrentSlot",current.slot);
            if (!current.isElevator() && (current.status == StationData.Status.READY || current.status == StationData.Status.DAMAGED)
                    && net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) {
                var station = current;
                int decks = station.phased() ? station.completedDecks : station.stacked() ? 2 : 0;
                StationTrimSnapshot.write(root, station.anchor(), station.layout(), decks, station.openPassages,
                        station.compositeShell, station.solarPedestals,
                        module -> StationModules.formedAtPort(player.serverLevel(), station, module), station.annexes);
            }
            if (current.stacked() && current.commissioned && !current.isElevator()) {
                root.putLong("ArrayOrigin",current.anchor().asLong());
                root.putBoolean("ArrayDrives",current.phased() && current.openPassages && current.compositeShell && current.solarPedestals);
                root.putInt("ArrayStart",current.layout() == StationLayout.EXTENDED ? 7 : current.phased() ? 2 : 1);
            }
            root.putString("CurrentBody",current.body);
            root.putLong("Revision",current.revision);
        }
        if(player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity cabin
                && (!cabin.ground() || cabin.distanceUp(cabin.getY())>=7600)){
            double altitude = cn.minerealms.ImmersiveAstra.core.celestial.EarthViewScale.elevatorAltitudeMetres(
                    cabin.distanceUp(cabin.getY()), cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity.LENGTH);
            putView(root,CelestialService.surfaceView("immersiveastra:earth",altitude),false,"earth");
        }else if(current!=null){
            putView(root,StationService.view(current),false,current.body);
        }else{
            var binding=IntegrationService.serverCatalog().binding(player.level().dimension());
            if (binding != null && (!binding.surface() || !binding.body().id().equals(cn.minerealms.ImmersiveAstra.core.body.BodyId.EARTH))) {
                String body = binding.body().id().toString();
                if (binding.surface()) {
                    double altitude = player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity lander
                            ? lander.altitude() : Math.max(1, player.getY() - player.serverLevel().getHeight(
                            net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                            player.blockPosition().getX(), player.blockPosition().getZ()));
                    putView(root, CelestialService.surfaceView(body, altitude), true, body);
                } else {
                    double reference = binding.body().id().equals(cn.minerealms.ImmersiveAstra.core.body.BodyId.EARTH)
                            ? cn.minerealms.ImmersiveAstra.core.celestial.EarthViewScale.ISS_ALTITUDE_METRES : 100_000;
                    putView(root, CelestialService.dimensionOrbitView(body, reference + player.getY() - binding.orbitEntryY()), false, body);
                }
            }
        }
        CelestialService.writeLighting(player.level().dimension().location(),root);
        if (player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.freight.OrbitalFerry ferry && !ferry.freighter()) {
            var view=ferry.sky();
            if (view!=null) {
                root.putBoolean("InShuttle",true);
                putView(root,view,false,ferry.skyBody());
                cn.minerealms.ImmersiveAstra.freight.FerryFlight.light(root,view);
            }
        }
        root.putLong("SkySequence", ++skySequence);
        root.putBoolean("InElevator", player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity);
        root.putString("Dimension",player.level().dimension().location().toString());
        root.putString("Host",StationService.host(player.server).location().toString());
        if(net.minecraftforge.fml.ModList.get().isLoaded("gtceu"))
            cn.minerealms.ImmersiveAstra.elevator.ElevatorTrips.appendVisuals(player,root);
        CHANNEL.send(PacketDistributor.PLAYER.with(()->player),new Snapshot(root));
    }
    private static void refreshBoundaryChunks(ServerPlayer player,int previous,int current){
        // Chunks could already be in vanilla's watch set when the region allowed to send them changes.
        var chunks=player.serverLevel().getChunkSource();
        var center=player.chunkPosition();
        int distance=player.server.getPlayerList().getViewDistance()+1;
        for(int x=center.x-distance;x<=center.x+distance;x++)for(int z=center.z-distance;z<=center.z+distance;z++){
            int slot=StationRegions.slotAt(x*16d+8,z*16d+8);
            if(slot<0||slot!=previous&&slot!=current)continue;
            var pos=new ChunkPos(x,z);
            if(!chunks.chunkMap.getPlayers(pos,false).contains(player))continue;
            if(slot==previous)player.connection.send(new ClientboundForgetLevelChunkPacket(x,z));
            else{
                var chunk=chunks.getChunkNow(x,z);
                if(chunk!=null&&chunk.isLightCorrect())
                    player.connection.send(new ClientboundLevelChunkWithLightPacket(chunk,chunks.getLightEngine(),null,null));
            }
        }
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event){
        lastSent.remove(event.getEntity().getUUID());
    }
    static void clear(){lastSent.clear();}
    private static void putView(CompoundTag root,CelestialView view,boolean surface,String body){
        if(view==null)return;CompoundTag t=new CompoundTag();
        t.putString("Body",body);t.putBoolean("Surface",surface);
        vector(t,"Sun",view.light().starDirection());vector(t,"Earth",view.earth());vector(t,"Moon",view.moon());
        vector(t,"LocalBody",view.localBody());t.putDouble("LocalRadius",view.localRadius());
        t.putDouble("SunRadius",view.light().starAngularRadius());t.putDouble("Light",view.light().visibleFraction());
        t.putDouble("GroundLight",CelestialService.photovoltaicPower(view,1,1)/1361);
        t.putDouble("Seconds",view.light().seconds());root.put("View",t);
    }
    private static void vector(CompoundTag tag,String key,org.hipparchus.geometry.euclidean.threed.Vector3D value){
        tag.putDouble(key+"X",value.getX());tag.putDouble(key+"Y",value.getY());tag.putDouble(key+"Z",value.getZ());
    }
    private record Snapshot(CompoundTag tag){}
    private record CabinControl(){}
}
