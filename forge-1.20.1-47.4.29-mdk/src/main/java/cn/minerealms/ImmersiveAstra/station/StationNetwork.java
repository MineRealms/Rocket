package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.function.Consumer;
import cn.minerealms.ImmersiveAstra.core.celestial.CelestialView;
import cn.minerealms.ImmersiveAstra.platform.forge.CelestialService;
import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService;

/** Only the current owner's station summaries are sent; escrow and other owners stay server-side. */
public final class StationNetwork {
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID,"station"),()->"1","1"::equals,"1"::equals);
    private static volatile Consumer<CompoundTag> receiver=t->{};
    private StationNetwork(){}
    public static void register(){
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
    public static void sync(ServerPlayer player){
        CompoundTag root=new CompoundTag();ListTag list=new ListTag();
        for(var s:StationData.get(player.server).owned(player.getUUID())){
            CompoundTag t=s.save();t.remove("Escrow");t.remove("Docked");t.remove("ElevatorGuests");list.add(t);
        }
        root.put("Stations",list);var current=StationService.current(player);
        if(player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity cabin
                && cabin.distanceUp(cabin.getY()) >= 7600){
            putView(root,CelestialService.orbitalView("earth","earth",0),false,"earth");
        }else if(current!=null&&current.accessible(player.getUUID())){
            root.putUUID("Current",current.id);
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
                    double reference = binding.body().id().equals(cn.minerealms.ImmersiveAstra.core.body.BodyId.EARTH) ? 400_000 : 100_000;
                    putView(root, CelestialService.dimensionOrbitView(body, reference + player.getY() - binding.orbitEntryY()), false, body);
                }
            }
        }
        root.putString("Dimension",player.level().dimension().location().toString());
        root.putString("Host",StationService.host(player.server).location().toString());
        if(net.minecraftforge.fml.ModList.get().isLoaded("gtceu"))
            cn.minerealms.ImmersiveAstra.elevator.ElevatorTrips.appendVisuals(player,root);
        CHANNEL.send(PacketDistributor.PLAYER.with(()->player),new Snapshot(root));
    }
    private static void putView(CompoundTag root,CelestialView view,boolean surface,String body){
        if(view==null)return;CompoundTag t=new CompoundTag();
        t.putString("Body",body);t.putBoolean("Surface",surface);
        vector(t,"Sun",view.light().starDirection());vector(t,"Earth",view.earth());vector(t,"Moon",view.moon());
        vector(t,"LocalBody",view.localBody());t.putDouble("LocalRadius",view.localRadius());
        t.putDouble("SunRadius",view.light().starAngularRadius());t.putDouble("Light",view.light().visibleFraction());
        t.putDouble("Seconds",view.light().seconds());root.put("View",t);
    }
    private static void vector(CompoundTag tag,String key,org.hipparchus.geometry.euclidean.threed.Vector3D value){
        tag.putDouble(key+"X",value.getX());tag.putDouble(key+"Y",value.getY());tag.putDouble(key+"Z",value.getZ());
    }
    private record Snapshot(CompoundTag tag){}
    private record CabinControl(){}
}
