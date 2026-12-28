package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

final class ArmoredVehicleNetwork {
    private ArmoredVehicleNetwork() {}

    static void register(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1")
                .playToServer(ToggleClimb.TYPE, ToggleClimb.CODEC, (message, context) -> {
                    if (context.player() instanceof ServerPlayer driver && driver.getVehicle() instanceof ArmoredVehicle vehicle
                            && vehicle.getId() == message.vehicleId()) vehicle.toggleClimbing(driver);
                })
                .playToServer(FlightInput.TYPE, FlightInput.CODEC, (message, context) -> {
                    if (!(context.player() instanceof ServerPlayer player)) return;
                    var mount = player.getVehicle();
                    if (mount == null || mount.getId() != message.id()) return;
                    if (mount instanceof Aircraft plane) plane.controls(player, message.flags());
                    else if (mount instanceof MountedGun gun) gun.controls(player, message.flags());
                    else if (mount instanceof ArmoredVehicle tank) tank.controls(player, message.flags());
                })
                .playToServer(Recover.TYPE, Recover.CODEC, (message, context) -> {
                    if (context.player() instanceof ServerPlayer player)
                        VehicleRecovery.recover(player.level().getEntity(message.id()), player);
                })
                .playToClient(Trace.TYPE, Trace.CODEC, (message, context) ->
                        TracerRenderer.add(message.start(), message.end(), message.color())));
    }

    static void toggle(int vehicleId) { PacketDistributor.sendToServer(new ToggleClimb(vehicleId)); }

    private record ToggleClimb(int vehicleId) implements CustomPacketPayload {
        static final Type<ToggleClimb> TYPE = new Type<>(ArmoredVehicles.id("armored_climb"));
        static final StreamCodec<ByteBuf, ToggleClimb> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, ToggleClimb::vehicleId, ToggleClimb::new);

        @Override public Type<ToggleClimb> type() { return TYPE; }
    }

    static void flight(int id, int flags) { PacketDistributor.sendToServer(new FlightInput(id, (byte) flags)); }
    static void recover(int id) { PacketDistributor.sendToServer(new Recover(id)); }
    static void trace(Entity mount, Vec3 start, Vec3 end, int color) {
        PacketDistributor.sendToPlayersTrackingEntity(mount, new Trace(start, end, color));
    }

    private record FlightInput(int id, byte flags) implements CustomPacketPayload {
        static final Type<FlightInput> TYPE = new Type<>(ArmoredVehicles.id("vehicle_input"));
        static final StreamCodec<ByteBuf, FlightInput> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, FlightInput::id, ByteBufCodecs.BYTE, FlightInput::flags, FlightInput::new);
        @Override public Type<FlightInput> type() { return TYPE; }
    }

    private record Recover(int id) implements CustomPacketPayload {
        static final Type<Recover> TYPE = new Type<>(ArmoredVehicles.id("vehicle_recover"));
        static final StreamCodec<ByteBuf, Recover> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, Recover::id, Recover::new);
        @Override public Type<Recover> type() { return TYPE; }
    }

    private record Trace(Vec3 start, Vec3 end, int color) implements CustomPacketPayload {
        static final Type<Trace> TYPE = new Type<>(ArmoredVehicles.id("vehicle_trace"));
        private static final StreamCodec<ByteBuf, Vec3> POINT = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, Vec3::x, ByteBufCodecs.DOUBLE, Vec3::y, ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new);
        static final StreamCodec<ByteBuf, Trace> CODEC = StreamCodec.composite(
                POINT, Trace::start, POINT, Trace::end, ByteBufCodecs.INT, Trace::color, Trace::new);
        @Override public Type<Trace> type() { return TYPE; }
    }
}
