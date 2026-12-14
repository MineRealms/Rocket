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

    public static void sendView(ServerPlayer player) {
        if (!IntegrationService.ready(player)) return;
        var level = player.serverLevel();
        var binding = IntegrationService.serverCatalog().binding(level.dimension());
        if (level.dimension() == net.minecraft.world.level.Level.OVERWORLD) return;
        var root = new CompoundTag();
        var id = level.dimension().location();
        root.putString("Dimension", id.toString());
        root.putString("Host", cn.minerealms.ImmersiveAstra.space.SpaceRuntime.host().location().toString());
        var scene = StationSystems.writeScene(player, root);
        if (scene != null) {
            putView(root, scene.view(), false, scene.body());
        } else if (binding != null) {
            String body = binding.body().id().toString();
            var view = binding.surface() ? CelestialService.surfaceView(body, player.getY())
                    : CelestialService.dimensionOrbitView(body, 400_000);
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
