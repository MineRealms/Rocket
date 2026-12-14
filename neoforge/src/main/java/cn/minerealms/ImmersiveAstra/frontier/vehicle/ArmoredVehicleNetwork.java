package cn.minerealms.ImmersiveAstra.frontier.vehicle;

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
                }));
    }

    static void toggle(int vehicleId) { PacketDistributor.sendToServer(new ToggleClimb(vehicleId)); }

    private record ToggleClimb(int vehicleId) implements CustomPacketPayload {
        static final Type<ToggleClimb> TYPE = new Type<>(ArmoredVehicles.id("armored_climb"));
        static final StreamCodec<ByteBuf, ToggleClimb> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, ToggleClimb::vehicleId, ToggleClimb::new);

        @Override public Type<ToggleClimb> type() { return TYPE; }
    }
}
