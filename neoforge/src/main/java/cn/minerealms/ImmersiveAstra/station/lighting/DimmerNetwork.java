package cn.minerealms.ImmersiveAstra.station.lighting;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class DimmerNetwork {
    private DimmerNetwork() {}

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(Apply.TYPE, Apply.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player && player.containerMenu instanceof DimmerMenu menu
                    && menu.containerId == payload.menu) menu.apply(player, payload.color, payload.brightness);
        });
    }

    public static void send(int menu, int rgb, int brightness) {
        PacketDistributor.sendToServer(new Apply(menu, rgb, brightness));
    }

    private record Apply(int menu, int color, int brightness) implements CustomPacketPayload {
        static final Type<Apply> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("immersiveastra", "lighting"));
        static final StreamCodec<io.netty.buffer.ByteBuf, Apply> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Apply::menu, ByteBufCodecs.INT, Apply::color,
                ByteBufCodecs.VAR_INT, Apply::brightness, Apply::new);
        @Override public Type<Apply> type() { return TYPE; }
    }
}
