package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

final class ArmoredVehicleNetwork {
    private ArmoredVehicleNetwork() {}

    static void register(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> {
            var channel = event.registrar("4");
            channel.playToServer(ToggleClimb.TYPE, ToggleClimb.CODEC, (message, context) -> {
                    if (context.player() instanceof ServerPlayer driver && driver.getVehicle() instanceof ArmoredVehicle vehicle
                            && vehicle.getId() == message.vehicleId()) vehicle.toggleClimbing(driver);
                });
            channel.playToServer(FlightInput.TYPE, FlightInput.CODEC, (packet, context) -> {
                if (!(context.player() instanceof ServerPlayer driver) || driver.getVehicle() == null
                        || driver.getVehicle().getId() != packet.id()) return;
                if (driver.getVehicle() instanceof Aircraft plane) plane.controls(driver, packet.flags());
                if (driver.getVehicle() instanceof MountedGun gun) gun.controls(driver, packet.flags());
                if (driver.getVehicle() instanceof ArmoredVehicle tank) tank.controls(driver, packet.flags());
            });
            channel.playToServer(Recover.TYPE, Recover.CODEC, (packet, context) -> {
                if (context.player() instanceof ServerPlayer driver)
                    VehicleRecovery.recover(driver.level().getEntity(packet.id()), driver);
            });
            channel.playToClient(Trace.TYPE, Trace.CODEC,
                    (packet, context) -> TracerRenderer.add(packet.start(), packet.end(), packet.color()));
        });
    }

    static void toggle(int vehicleId) { PacketDistributor.sendToServer(new ToggleClimb(vehicleId)); }
    static void flight(int id, int flags) { PacketDistributor.sendToServer(new FlightInput(id, flags)); }
    static void recover(int id) { PacketDistributor.sendToServer(new Recover(id)); }
    static void trace(Entity mount, Vec3 start, Vec3 end, int color) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(mount, new Trace(start, end, color));
    }

    private record FlightInput(int id, int flags) implements CustomPacketPayload {
        static final Type<FlightInput> TYPE = new Type<>(ArmoredVehicles.id("flight_input"));
        static final StreamCodec<ByteBuf, FlightInput> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, FlightInput::id, ByteBufCodecs.VAR_INT, FlightInput::flags, FlightInput::new);
        @Override public Type<FlightInput> type() { return TYPE; }
    }

    private record Recover(int id) implements CustomPacketPayload {
        static final Type<Recover> TYPE = new Type<>(ArmoredVehicles.id("recover_vehicle"));
        static final StreamCodec<ByteBuf, Recover> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Recover::id, Recover::new);
        @Override public Type<Recover> type() { return TYPE; }
    }

    private record Trace(Vec3 start, Vec3 end, int color) implements CustomPacketPayload {
        static final Type<Trace> TYPE = new Type<>(ArmoredVehicles.id("weapon_trace"));
        static final StreamCodec<ByteBuf, Trace> CODEC = new StreamCodec<>() {
            @Override public Trace decode(ByteBuf buffer) {
                return new Trace(new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()),
                        new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()), buffer.readInt());
            }
            @Override public void encode(ByteBuf buffer, Trace value) {
                buffer.writeDouble(value.start.x).writeDouble(value.start.y).writeDouble(value.start.z);
                buffer.writeDouble(value.end.x).writeDouble(value.end.y).writeDouble(value.end.z).writeInt(value.color);
            }
        };
        @Override public Type<Trace> type() { return TYPE; }
    }

    private record ToggleClimb(int vehicleId) implements CustomPacketPayload {
        static final Type<ToggleClimb> TYPE = new Type<>(ArmoredVehicles.id("armored_climb"));
        static final StreamCodec<ByteBuf, ToggleClimb> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, ToggleClimb::vehicleId, ToggleClimb::new);

        @Override public Type<ToggleClimb> type() { return TYPE; }
    }
}
