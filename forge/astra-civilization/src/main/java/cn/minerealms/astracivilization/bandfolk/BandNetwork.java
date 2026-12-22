package cn.minerealms.astracivilization.bandfolk;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.PacketDistributor;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

final class BandNetwork {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "orders"), () -> "3", "3"::equals, "3"::equals);
    private static final Map<ServerPlayer, Long> LAST_TOGGLE = new WeakHashMap<>();

    private BandNetwork() {}

    static void register() {
        CHANNEL.messageBuilder(Preview.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet,buf) -> {
                    buf.writeResourceLocation(packet.dimension());
                    buf.writeUtf(packet.name(), 96);
                    buf.writeCollection(packet.cells(),(out,cell) -> {
                        out.writeBlockPos(cell.pos());
                        out.writeVarInt(Block.getId(cell.state()));
                        out.writeInt(cell.color());
                        out.writeByte(cell.links());
                        out.writeEnum(cell.front());
                        out.writeUtf(cell.issue(), 160);
                    });
                }).decoder(buf -> new Preview(buf.readResourceLocation(),buf.readUtf(96),buf.readList(in ->
                        new Marker(in.readBlockPos(),Block.stateById(in.readVarInt()),in.readInt(),in.readUnsignedByte(),
                                in.readEnum(Direction.class),in.readUtf(160)))))
                .consumerMainThread((packet,context)-> LinePreview.show(packet))
                .add();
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

    static void preview(ServerPlayer p,String name,List<Marker> cells) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p),new Preview(p.level().dimension().location(),name,cells));
    }

    record Marker(BlockPos pos,BlockState state,int color,int links,Direction front,String issue) {}
    record Preview(ResourceLocation dimension,String name,List<Marker> cells) {}
    private record ToggleFollowCombat(int handId) {}
}
