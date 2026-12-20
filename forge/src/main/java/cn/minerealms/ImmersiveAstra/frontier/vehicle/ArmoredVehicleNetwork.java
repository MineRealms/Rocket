package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

final class ArmoredVehicleNetwork {
    private static final String PROTOCOL = "4";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ArmoredVehicles.id("armored_drive"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    private ArmoredVehicleNetwork() {}

    static void register() {
        CHANNEL.messageBuilder(ToggleClimb.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((message, buffer) -> buffer.writeVarInt(message.vehicleId()))
                .decoder(buffer -> new ToggleClimb(buffer.readVarInt()))
                .consumerMainThread((message, context) -> {
                    var driver = context.get().getSender();
                    if (driver != null && driver.getVehicle() instanceof ArmoredVehicle vehicle
                            && vehicle.getId() == message.vehicleId()) vehicle.toggleClimbing(driver);
                }).add();
        CHANNEL.messageBuilder(FlightInput.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder((message, buffer) -> buffer.writeVarInt(message.id()).writeByte(message.flags()))
                .decoder(buffer -> new FlightInput(buffer.readVarInt(), buffer.readUnsignedByte()))
                .consumerMainThread((message, context) -> {
                    var player = context.get().getSender();
                    if (player == null || player.getVehicle() == null || player.getVehicle().getId() != message.id()) return;
                    if (player.getVehicle() instanceof Aircraft plane) plane.controls(player, message.flags());
                    if (player.getVehicle() instanceof MountedGun gun) gun.controls(player, message.flags());
                    if (player.getVehicle() instanceof ArmoredVehicle tank) tank.controls(player, message.flags());
                }).add();
        CHANNEL.messageBuilder(Recover.class, 2, NetworkDirection.PLAY_TO_SERVER)
                .encoder((message, buf) -> buf.writeVarInt(message.id()))
                .decoder(buf -> new Recover(buf.readVarInt()))
                .consumerMainThread((message, context) -> {
                    var player = context.get().getSender();
                    if (player != null) VehicleRecovery.recover(player.level().getEntity(message.id()), player);
                }).add();
        CHANNEL.messageBuilder(Trace.class, 3, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> b.writeDouble(m.start.x).writeDouble(m.start.y).writeDouble(m.start.z)
                        .writeDouble(m.end.x).writeDouble(m.end.y).writeDouble(m.end.z).writeInt(m.color))
                .decoder(b -> new Trace(new Vec3(b.readDouble(), b.readDouble(), b.readDouble()),
                        new Vec3(b.readDouble(), b.readDouble(), b.readDouble()), b.readInt()))
                .consumerMainThread((message, context) -> TracerRenderer.add(message.start, message.end, message.color)).add();
    }

    static void toggle(int vehicleId) { CHANNEL.sendToServer(new ToggleClimb(vehicleId)); }

    static void flight(int id, int flags) { CHANNEL.sendToServer(new FlightInput(id, flags)); }

    static void recover(int id) { CHANNEL.sendToServer(new Recover(id)); }

    static void trace(Entity mount, Vec3 start, Vec3 end, int color) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> mount), new Trace(start, end, color));
    }

    private record Trace(Vec3 start, Vec3 end, int color) {}
    private record Recover(int id) {}
    private record FlightInput(int id, int flags) {}
    private record ToggleClimb(int vehicleId) {}
}
