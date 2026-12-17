package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

final class ArmoredVehicleNetwork {
    private static final String PROTOCOL = "2";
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
                    if (player != null && player.getVehicle() instanceof Aircraft plane && plane.getId() == message.id())
                        plane.controls(player, message.flags());
                }).add();
    }

    static void toggle(int vehicleId) { CHANNEL.sendToServer(new ToggleClimb(vehicleId)); }

    static void flight(int id, int flags) { CHANNEL.sendToServer(new FlightInput(id, flags)); }

    private record FlightInput(int id, int flags) {}
    private record ToggleClimb(int vehicleId) {}
}
