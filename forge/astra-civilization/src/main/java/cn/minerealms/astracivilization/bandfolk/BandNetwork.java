package cn.minerealms.astracivilization.bandfolk;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

final class BandNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "orders"), () -> "1", "1"::equals, "1"::equals);
    private static final Map<ServerPlayer, Long> LAST_TOGGLE = new WeakHashMap<>();

    private BandNetwork() {}

    static void register() {
        CHANNEL.messageBuilder(ToggleFollowCombat.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((packet, buffer) -> buffer.writeVarInt(packet.handId()))
                .decoder(buffer -> new ToggleFollowCombat(buffer.readVarInt()))
                .consumerMainThread((packet, context) -> {
                    var player = context.get().getSender();
                    if (player == null) return;
                    long now = player.getServer().overworld().getGameTime();
                    var last = LAST_TOGGLE.get(player);
                    if (last != null && now - last < 8) return;
                    LAST_TOGGLE.put(player, now);
                    BandService.quickFollowCombat(player, packet.handId());
                }).add();
    }

    static void toggleFollowCombat(int handId) {
        CHANNEL.sendToServer(new ToggleFollowCombat(handId));
    }

    private record ToggleFollowCombat(int handId) {}
}
