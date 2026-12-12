package cn.minerealms.ImmersiveAstra.network;


import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import java.util.function.Consumer;

public final class TerrainNetwork {
    private static volatile Consumer<Tile> clientReceiver = tile -> {};
    public static void register(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").playToClient(
                Tile.TYPE,net.minecraft.network.codec.StreamCodec.ofMember(Tile::encode,Tile::decode),
                (tile,ctx) -> clientReceiver.accept(tile)));
    }

    public static void setClientReceiver(Consumer<Tile> receiver) { clientReceiver = receiver; }

    public static void send(net.minecraft.server.level.ServerPlayer player, Tile tile) {
        PacketDistributor.sendToPlayer(player,tile);
    }

    public record Tile(int originX, int originZ, int width, int cellSize, int startX, int startZ,
                       int tileWidth, int tileHeight, byte[] rgba, String status, boolean reset) implements CustomPacketPayload {
        static final Type<Tile> TYPE = new Type<>(ResourceLocation.parse("immersiveastra:terrain"));
        public Type<Tile> type(){ return TYPE; }
        public boolean valid() {
            return width == 128 && cellSize == 256 && originX % cellSize == 0 && originZ % cellSize == 0
                    && startX >= 0 && startZ >= 0 && tileWidth >= 1 && tileHeight >= 1
                    && tileWidth <= 16 && tileHeight <= 16 && startX + tileWidth <= width
                    && startZ + tileHeight <= width && rgba != null && rgba.length == tileWidth * tileHeight * 4
                    && status != null && status.length() <= 128
                    && (!reset || startX == 0 && startZ == 0 && tileWidth == 1 && tileHeight == 1);
        }
        void encode(FriendlyByteBuf buffer) {
            buffer.writeInt(originX); buffer.writeInt(originZ); buffer.writeVarInt(width);
            buffer.writeVarInt(cellSize); buffer.writeVarInt(startX); buffer.writeVarInt(startZ);
            buffer.writeVarInt(tileWidth); buffer.writeVarInt(tileHeight);
            buffer.writeByteArray(rgba); buffer.writeUtf(status, 128); buffer.writeBoolean(reset);
        }

        static Tile decode(FriendlyByteBuf buffer) {
            int ox = buffer.readInt(), oz = buffer.readInt(), width = buffer.readVarInt();
            int cell = buffer.readVarInt(), sx = buffer.readVarInt(), sz = buffer.readVarInt();
            int tw = buffer.readVarInt(), th = buffer.readVarInt();
            byte[] pixels = buffer.readByteArray(16 * 16 * 4);
            String status = buffer.readUtf(128);
            Tile tile = new Tile(ox, oz, width, cell, sx, sz, tw, th, pixels, status, buffer.readBoolean());
            if (!tile.valid()) throw new IllegalArgumentException("Invalid terrain tile layout");
            return tile;
        }
    }
}
