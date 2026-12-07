package cn.minerealms.ImmersiveAstra.network;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.UUID;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

public final class FlightNetwork {
    private static final String VERSION = "5";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "flight"), () -> VERSION, VERSION::equals, VERSION::equals);
    public static final UUID NONE = new UUID(0, 0);
    public static final long MAX_REPLY_SEQUENCE = 512;
    private static final int REPLY_BURST = 16;
    private static final double REPLIES_PER_SECOND = 8.0;
    private static final Map<Connection, ReplyBudget> REPLY_BUDGETS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile Consumer<ServerMessage> clientReceiver = message -> {};
    private static volatile BiPredicate<Player, ResourceKey<Level>> clientGate = (player, destination) -> false;
    private static volatile Consumer<ArrivalChunk> arrivalReceiver = message -> {};
    private static volatile Consumer<TransferCommit> commitReceiver = message -> {};
    private static volatile Consumer<SceneDescription> sceneReceiver = message -> {};

    private FlightNetwork() {}

    public static void register() {
        CHANNEL.messageBuilder(ServerMessage.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ServerMessage::encode).decoder(ServerMessage::decode)
                .consumerMainThread((message, context) -> clientReceiver.accept(message)).add();
        CHANNEL.messageBuilder(ClientReply.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ClientReply::encode).decoder(ClientReply::decode)
                .consumerNetworkThread((message, context) -> {
                    var networkContext = context.get();
                    if (networkContext.getSender() != null && allowReply(networkContext.getNetworkManager())) {
                        networkContext.enqueueWork(() -> {
                            ServerPlayer sender = networkContext.getSender();
                            if (sender != null) FlightTransferCoordinator.onReply(sender, message);
                        });
                    }
                    networkContext.setPacketHandled(true);
                }).add();
        CHANNEL.messageBuilder(ArrivalChunk.class, 2, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ArrivalChunk::encode).decoder(ArrivalChunk::decode)
                .consumerMainThread((message, context) -> arrivalReceiver.accept(message)).add();
        CHANNEL.messageBuilder(TransferCommit.class, 3, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(TransferCommit::encode).decoder(TransferCommit::decode)
                .consumerMainThread((message, context) -> commitReceiver.accept(message)).add();
        CHANNEL.messageBuilder(SceneDescription.class, 4, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SceneDescription::encode).decoder(SceneDescription::decode)
                .consumerMainThread((message, context) -> sceneReceiver.accept(message)).add();
    }

    public static void setClientHandlers(Consumer<ServerMessage> receiver,
                                         BiPredicate<Player, ResourceKey<Level>> gate) {
        clientReceiver = receiver;
        clientGate = gate;
    }

    public static boolean clientCanCross(Player player, ResourceKey<Level> destination) {
        return clientGate.test(player, destination);
    }

    public static void setArrivalHandlers(Consumer<ArrivalChunk> chunks, Consumer<TransferCommit> commits) {
        arrivalReceiver = chunks;
        commitReceiver = commits;
    }

    public static void setSceneHandler(Consumer<SceneDescription> scenes) { sceneReceiver = scenes; }

    public static void sendScene(ServerPlayer player, SceneDescription message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static void send(ServerPlayer player, ServerMessage message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static void reply(ClientReply message) { CHANNEL.sendToServer(message); }

    public static void sendArrival(ServerPlayer player, ArrivalChunk message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static void sendCommit(ServerPlayer player, TransferCommit message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    private static boolean allowReply(Connection connection) {
        long now = System.nanoTime();
        synchronized (REPLY_BUDGETS) {
            ReplyBudget budget = REPLY_BUDGETS.computeIfAbsent(connection, ignored -> new ReplyBudget(now));
            budget.tokens = Math.min(REPLY_BURST,
                    budget.tokens + (now - budget.lastNanos) * REPLIES_PER_SECOND / 1_000_000_000.0);
            budget.lastNanos = now;
            if (budget.tokens < 1.0) return false;
            budget.tokens -= 1.0;
            return true;
        }
    }

    private static final class ReplyBudget {
        double tokens = REPLY_BURST;
        long lastNanos;

        ReplyBudget(long now) { lastNanos = now; }
    }

    public enum Kind { CONFIG, PREPARE, ARMED, CONFIRM, ABORT, SNAPSHOT }

    public record SceneDescription(UUID id, long revision, ClientboundRespawnPacket packet) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeUUID(id);
            buffer.writeVarLong(revision);
            packet.write(buffer);
        }

        static SceneDescription decode(FriendlyByteBuf buffer) {
            return new SceneDescription(buffer.readUUID(), buffer.readVarLong(), new ClientboundRespawnPacket(buffer));
        }
    }

    public record ArrivalChunk(UUID id, long revision, ClientboundLevelChunkWithLightPacket packet) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeUUID(id);
            buffer.writeVarLong(revision);
            packet.write(buffer);
        }

        static ArrivalChunk decode(FriendlyByteBuf buffer) {
            return new ArrivalChunk(buffer.readUUID(), buffer.readVarLong(), new ClientboundLevelChunkWithLightPacket(buffer));
        }
    }

    public record TransferCommit(UUID id, long revision, ResourceKey<Level> target, Vec3 playerPosition,
                                 Vec3 velocity, float yaw, float pitch, boolean fallFlying,
                                 int vehicleEntityId, CompoundTag vehicleData) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeUUID(id);
            buffer.writeVarLong(revision);
            buffer.writeResourceLocation(target.location());
            buffer.writeDouble(playerPosition.x);
            buffer.writeDouble(playerPosition.y);
            buffer.writeDouble(playerPosition.z);
            buffer.writeDouble(velocity.x);
            buffer.writeDouble(velocity.y);
            buffer.writeDouble(velocity.z);
            buffer.writeFloat(yaw);
            buffer.writeFloat(pitch);
            buffer.writeBoolean(fallFlying);
            buffer.writeInt(vehicleEntityId);
            buffer.writeNbt(vehicleData);
        }

        static TransferCommit decode(FriendlyByteBuf buffer) {
            return new TransferCommit(buffer.readUUID(), buffer.readVarLong(),
                    ResourceKey.create(Registries.DIMENSION, buffer.readResourceLocation()),
                    new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()),
                    new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()),
                    buffer.readFloat(), buffer.readFloat(), buffer.readBoolean(), buffer.readInt(), buffer.readNbt());
        }
    }

    public record ServerMessage(Kind kind, UUID id, long sequence, long revision, boolean enabled,
                                double threshold, ResourceKey<Level> source, ResourceKey<Level> target,
                                int chunkX, int chunkZ, int radius, double sourceY, boolean ascending, double targetY, double altitude,
                                int phase, String detail) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeEnum(kind);
            buffer.writeUUID(id);
            buffer.writeVarLong(sequence);
            buffer.writeVarLong(revision);
            buffer.writeBoolean(enabled);
            buffer.writeDouble(threshold);
            buffer.writeResourceLocation(source.location());
            buffer.writeResourceLocation(target.location());
            buffer.writeInt(chunkX);
            buffer.writeInt(chunkZ);
            buffer.writeVarInt(radius);
            buffer.writeDouble(sourceY);
            buffer.writeBoolean(ascending);
            buffer.writeDouble(targetY);
            buffer.writeDouble(altitude);
            buffer.writeVarInt(phase);
            buffer.writeUtf(detail, 256);
        }

        static ServerMessage decode(FriendlyByteBuf buffer) {
            return new ServerMessage(buffer.readEnum(Kind.class), buffer.readUUID(), buffer.readVarLong(),
                    buffer.readVarLong(), buffer.readBoolean(), buffer.readDouble(),
                    ResourceKey.create(Registries.DIMENSION, buffer.readResourceLocation()),
                    ResourceKey.create(Registries.DIMENSION, buffer.readResourceLocation()), buffer.readInt(),
                    buffer.readInt(), buffer.readVarInt(), buffer.readDouble(), buffer.readBoolean(), buffer.readDouble(), buffer.readDouble(),
                    buffer.readVarInt(), buffer.readUtf(256));
        }
    }

    public record ClientReply(UUID id, long sequence, long revision, boolean ready, boolean confirmed, String detail) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeUUID(id);
            buffer.writeVarLong(sequence);
            buffer.writeVarLong(revision);
            buffer.writeBoolean(ready);
            buffer.writeBoolean(confirmed);
            buffer.writeUtf(detail, 256);
        }

        static ClientReply decode(FriendlyByteBuf buffer) {
            return new ClientReply(buffer.readUUID(), buffer.readVarLong(), buffer.readVarLong(),
                    buffer.readBoolean(), buffer.readBoolean(), buffer.readUtf(256));
        }
    }
}
