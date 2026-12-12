package cn.minerealms.astracivilization.bandfolk;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

final class BandNetwork {
    private static final Map<ServerPlayer, Long> LAST_TOGGLE = new WeakHashMap<>();

    private BandNetwork() {}

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(ToggleFollowCombat.TYPE, ToggleFollowCombat.CODEC, (packet, context) -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            long now = player.server.overworld().getGameTime();
            var last = LAST_TOGGLE.get(player);
            if (last != null && now - last < 8) return;
            LAST_TOGGLE.put(player, now);
            BandService.quickFollowCombat(player, packet.handId());
        });
    }

    static void toggleFollowCombat(int handId) {
        PacketDistributor.sendToServer(new ToggleFollowCombat(handId));
    }

    private record ToggleFollowCombat(int handId) implements CustomPacketPayload {
        static final Type<ToggleFollowCombat> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "orders"));
        static final StreamCodec<RegistryFriendlyByteBuf, ToggleFollowCombat> CODEC = StreamCodec.of(
                (buf, order) -> buf.writeVarInt(order.handId()), buf -> new ToggleFollowCombat(buf.readVarInt()));
        @Override public Type<ToggleFollowCombat> type() { return TYPE; }
    }
}
