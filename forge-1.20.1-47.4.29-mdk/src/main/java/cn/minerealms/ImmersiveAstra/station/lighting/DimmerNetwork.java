package cn.minerealms.ImmersiveAstra.station.lighting;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public final class DimmerNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "lighting"), () -> VERSION,
            VERSION::equals, VERSION::equals);

    private DimmerNetwork() {}

    static void register() {
        CHANNEL.messageBuilder(Apply.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> {
                    b.writeVarInt(m.menu());
                    b.writeInt(m.color());
                    b.writeByte(m.brightness());
                }).decoder(b -> new Apply(b.readVarInt(), b.readInt(), b.readUnsignedByte()))
                .consumerMainThread((m, ctx) -> {
                    var player = ctx.get().getSender();
                    if (player != null && player.containerMenu instanceof DimmerMenu menu && menu.containerId == m.menu())
                        menu.apply(player, m.color(), m.brightness());
                }).add();
    }

    public static void send(int menu, int rgb, int brightness) {
        CHANNEL.sendToServer(new Apply(menu, rgb, brightness));
    }

    private record Apply(int menu, int color, int brightness) {}
}
