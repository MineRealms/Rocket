package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public final class MicrogravityNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(IA.MODID, "microgravity"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    private MicrogravityNetwork() {}

    private record Forward(ResourceLocation dimension, boolean held) {
        void encode(FriendlyByteBuf buf) { buf.writeResourceLocation(dimension); buf.writeBoolean(held); }
        static Forward decode(FriendlyByteBuf buf) { return new Forward(buf.readResourceLocation(), buf.readBoolean()); }
    }

    public static void register() {
        CHANNEL.messageBuilder(Forward.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Forward::encode).decoder(Forward::decode)
                .consumerMainThread((packet, context) -> {
                    var player = context.get().getSender();
                    if (player != null) MicrogravityMotion.receive(player, packet.dimension(), packet.held());
                }).add();
    }

    public static void send(ResourceLocation dimension, boolean held) {
        CHANNEL.sendToServer(new Forward(dimension, held));
    }
}
