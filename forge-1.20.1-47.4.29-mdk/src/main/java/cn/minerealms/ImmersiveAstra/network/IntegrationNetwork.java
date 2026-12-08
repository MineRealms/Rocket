package cn.minerealms.ImmersiveAstra.network;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.core.feature.IntegrationSnapshot;
import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

public final class IntegrationNetwork {
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, "integration"),
            () -> VERSION, VERSION::equals, VERSION::equals);
    private static volatile Consumer<IntegrationSnapshot> receiver = ignored -> {};

    private IntegrationNetwork() {}

    public static void register() {
        CHANNEL.messageBuilder(SnapshotMessage.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SnapshotMessage::encode).decoder(SnapshotMessage::decode)
                .consumerMainThread((message, context) -> receiver.accept(IntegrationSnapshot.load(message.data)))
                .add();
        CHANNEL.messageBuilder(Acknowledgement.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Acknowledgement::encode).decoder(Acknowledgement::decode)
                .consumerNetworkThread((message, context) -> {
                    var networkContext = context.get();
                    if (networkContext.getSender() != null && FlightNetwork.allowReply(networkContext.getNetworkManager())) {
                        networkContext.enqueueWork(() -> {
                            ServerPlayer sender = networkContext.getSender();
                            if (sender != null) IntegrationService.acknowledge(sender, message.epoch, message.revision, message.hash);
                        });
                    }
                    networkContext.setPacketHandled(true);
                }).add();
    }

    public static void setReceiver(Consumer<IntegrationSnapshot> handler) { receiver = Objects.requireNonNull(handler); }

    public static void send(ServerPlayer player, IntegrationSnapshot snapshot) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new SnapshotMessage(snapshot.save()));
    }

    public static void acknowledge(IntegrationSnapshot snapshot) {
        CHANNEL.sendToServer(new Acknowledgement(snapshot.epoch(), snapshot.revision(), snapshot.catalog().hash()));
    }

    private record Acknowledgement(UUID epoch, long revision, String hash) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeUUID(epoch);
            buffer.writeVarLong(revision);
            buffer.writeUtf(hash, 64);
        }

        static Acknowledgement decode(FriendlyByteBuf buffer) {
            return new Acknowledgement(buffer.readUUID(), buffer.readVarLong(), buffer.readUtf(64));
        }
    }

    private record SnapshotMessage(CompoundTag data) {
        void encode(FriendlyByteBuf buffer) { buffer.writeNbt(data); }
        static SnapshotMessage decode(FriendlyByteBuf buffer) {
            return new SnapshotMessage(Objects.requireNonNull(buffer.readNbt(), "Missing integration snapshot"));
        }
    }
}
