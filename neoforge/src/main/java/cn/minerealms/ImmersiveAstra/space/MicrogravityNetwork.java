package cn.minerealms.ImmersiveAstra.space;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class MicrogravityNetwork {
    private MicrogravityNetwork() {}

    private record Forward(ResourceLocation dimension, boolean held) implements CustomPacketPayload {
        static final Type<Forward> TYPE = new Type<>(ResourceLocation.parse("immersiveastra:microgravity_forward"));
        static final StreamCodec<RegistryFriendlyByteBuf, Forward> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Forward::dimension, ByteBufCodecs.BOOL, Forward::held, Forward::new);
        @Override public Type<Forward> type() { return TYPE; }
    }

    public static void register(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").playToServer(
                Forward.TYPE, Forward.CODEC, (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player)
                        MicrogravityMotion.receive(player, packet.dimension(), packet.held());
                }));
    }

    public static void send(ResourceLocation dimension, boolean held) {
        PacketDistributor.sendToServer(new Forward(dimension, held));
    }
}
