package cn.minerealms.ImmersiveAstra.network;

import cn.minerealms.ImmersiveAstra.core.feature.IntegrationSnapshot;
import cn.minerealms.ImmersiveAstra.platform.neo.IntegrationService;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import net.minecraft.nbt.CompoundTag;
import cn.minerealms.ImmersiveAstra.platform.neo.CelestialService;
import cn.minerealms.ImmersiveAstra.core.celestial.CelestialView;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class IntegrationNetwork {
    private record Catalog(CompoundTag data) implements CustomPacketPayload {
        static final Type<Catalog> TYPE = new Type<>(ResourceLocation.parse("immersiveastra:catalog"));
        static final StreamCodec<RegistryFriendlyByteBuf,Catalog> CODEC =
                StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG,Catalog::data,Catalog::new);
        public Type<Catalog> type() { return TYPE; }
    }
    private record Ack(long high, long low, long revision, String hash) implements CustomPacketPayload {
        static final Type<Ack> TYPE = new Type<>(ResourceLocation.parse("immersiveastra:catalog_ack"));
        static final StreamCodec<RegistryFriendlyByteBuf,Ack> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_LONG,Ack::high, ByteBufCodecs.VAR_LONG,Ack::low,
                        ByteBufCodecs.VAR_LONG,Ack::revision,ByteBufCodecs.stringUtf8(64),Ack::hash,Ack::new);
        public Type<Ack> type() { return TYPE; }
    }
    public static void register(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> {
            var channel = event.registrar("1");
            channel.optional().playToClient(FlightBoundary.TYPE, FlightBoundary.CODEC,
                    (packet,ctx) -> cn.minerealms.ImmersiveAstra.client.flight.ClientFlightBoundary.receive(packet));
            channel.playToClient(Sky.TYPE, Sky.CODEC,
                    (packet,ctx) -> cn.minerealms.ImmersiveAstra.client.render.ClientStationScene.receive(packet.tag));
            channel.playToClient(Catalog.TYPE, Catalog.CODEC, (packet,ctx) -> {
                var snap = IntegrationSnapshot.load(packet.data);
                if (IntegrationService.acceptClient(snap)) {
                    cn.minerealms.ImmersiveAstra.space.SpaceRuntime.setClientHost(ResourceLocation.tryParse(packet.data.getString("StationHost")));
                    ctx.reply(new Ack(snap.epoch().getMostSignificantBits(),snap.epoch().getLeastSignificantBits(),
                            snap.revision(),snap.catalog().hash()));
                }
            });
            channel.playToServer(Ack.TYPE, Ack.CODEC, (packet,ctx) ->
                    IntegrationService.acknowledge((ServerPlayer) ctx.player(), new java.util.UUID(packet.high,packet.low),
                            packet.revision,packet.hash));
        });
    }
    public static void send(ServerPlayer player, IntegrationSnapshot snapshot) {
        var state = snapshot.save();
        state.putString("StationHost", cn.minerealms.ImmersiveAstra.space.SpaceRuntime.host().location().toString());
        PacketDistributor.sendToPlayer(player,new Catalog(state));
    }
    private record Sky(CompoundTag tag) implements CustomPacketPayload {
        static final Type<Sky> TYPE = new Type<>(ResourceLocation.parse("immersiveastra:orbit_view"));
        static final StreamCodec<RegistryFriendlyByteBuf,Sky> CODEC =
                StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG,Sky::tag,Sky::new);
        public Type<Sky> type() { return TYPE; }
    }

    // Server thread only. A dimension time or a mission clock can repeat or run backwards.
    private static long skySequence;

    public static void sendView(ServerPlayer player) {
        if (!IntegrationService.ready(player)) return;
        var level = player.serverLevel();
        var binding = IntegrationService.serverCatalog().binding(level.dimension());
        var cabin = player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity car ? car : null;
        if (level.dimension() == net.minecraft.world.level.Level.OVERWORLD && cabin == null) return;
        var root = new CompoundTag();
        var id = level.dimension().location();
        root.putLong("SkySequence", ++skySequence);
        root.putBoolean("InElevator", player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity);
        root.putString("Dimension", id.toString());
        root.putString("Host", cn.minerealms.ImmersiveAstra.space.SpaceRuntime.host().location().toString());
        var scene = StationSystems.writeScene(player, root);
        if (cabin != null) {
            if (level.dimension() != net.minecraft.world.level.Level.OVERWORLD || cabin.distanceUp(cabin.getY()) >= 7600) {
                double altitude = cn.minerealms.ImmersiveAstra.core.celestial.EarthViewScale.elevatorAltitudeMetres(
                        cabin.distanceUp(cabin.getY()), cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity.LENGTH);
                putView(root, CelestialService.surfaceView("immersiveastra:earth", altitude), false, "earth");
            }
        } else if (cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes.orbitalSiteAt(level, player.getX(), player.getZ())) {
            putView(root, CelestialService.surfaceView("immersiveastra:earth",
                    cn.minerealms.ImmersiveAstra.core.celestial.EarthViewScale.GEO_ALTITUDE_METRES), false, "earth");
        } else if (scene != null) {
            putView(root, scene.view(), false, scene.body());
        } else if (binding != null) {
            String body = binding.body().id().toString();
            double reference = binding.body().id().equals(cn.minerealms.ImmersiveAstra.core.body.BodyId.EARTH)
                    ? cn.minerealms.ImmersiveAstra.core.celestial.EarthViewScale.ISS_ALTITUDE_METRES : 100_000;
            var view = binding.surface() ? CelestialService.surfaceView(body, player.getY())
                    : CelestialService.dimensionOrbitView(body, reference + player.getY() - binding.orbitEntryY());
            putView(root, view, binding.surface(), body);
        }
        CelestialService.writeLighting(id, root);
        if (player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.freight.OrbitalFerry ferry && !ferry.freighter()) {
            var view=ferry.sky();
            if (view!=null) {
                root.putBoolean("InShuttle",true);
                putView(root,view,false,ferry.skyBody());
                cn.minerealms.ImmersiveAstra.freight.FerryFlight.light(root,view);
            }
        }
        PacketDistributor.sendToPlayer(player,new Sky(root));
    }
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
}
