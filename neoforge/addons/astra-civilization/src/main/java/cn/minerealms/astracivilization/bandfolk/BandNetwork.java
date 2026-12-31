package cn.minerealms.astracivilization.bandfolk;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

final class BandNetwork {
    private static final Map<ServerPlayer, Long> LAST_TOGGLE = new WeakHashMap<>();

    private BandNetwork() {}

    static void register(RegisterPayloadHandlersEvent event) {
        var channel = event.registrar("1");
        channel.playToClient(Preview.TYPE, Preview.CODEC, (packet, context) -> LinePreview.show(packet));
        channel.playToServer(ToggleFollowCombat.TYPE, ToggleFollowCombat.CODEC, (packet, context) -> {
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

    static void preview(ServerPlayer p, String name, List<Marker> cells) {
        PacketDistributor.sendToPlayer(p, new Preview(p.level().dimension().location(), name, cells));
    }

    record Marker(BlockPos pos, BlockState state, int color, int links, Direction front, String issue) {}
    record Preview(ResourceLocation dimension, String name, List<Marker> cells) implements CustomPacketPayload {
        static final Type<Preview> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "preview"));
        static final StreamCodec<RegistryFriendlyByteBuf, Preview> CODEC = StreamCodec.of((buf, packet) -> {
            buf.writeResourceLocation(packet.dimension());
            buf.writeUtf(packet.name(), 96);
            buf.writeCollection(packet.cells(), (out, cell) -> {
                out.writeBlockPos(cell.pos());
                out.writeVarInt(Block.getId(cell.state()));
                out.writeInt(cell.color());
                out.writeByte(cell.links());
                out.writeEnum(cell.front());
                out.writeUtf(cell.issue(), 160);
            });
        }, buf -> new Preview(buf.readResourceLocation(), buf.readUtf(96), buf.readList(in ->
                new Marker(in.readBlockPos(), Block.stateById(in.readVarInt()), in.readInt(), in.readUnsignedByte(),
                        in.readEnum(Direction.class), in.readUtf(160)))));
        @Override public Type<Preview> type() { return TYPE; }
    }
    private record ToggleFollowCombat(int handId) implements CustomPacketPayload {
        static final Type<ToggleFollowCombat> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "orders"));
        static final StreamCodec<RegistryFriendlyByteBuf, ToggleFollowCombat> CODEC = StreamCodec.of(
                (buf, order) -> buf.writeVarInt(order.handId()), buf -> new ToggleFollowCombat(buf.readVarInt()));
        @Override public Type<ToggleFollowCombat> type() { return TYPE; }
    }
}
