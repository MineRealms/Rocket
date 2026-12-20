package cn.minerealms.ImmersiveAstra.freight;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import java.util.UUID;

final class AccessFixturePlayers {
    private AccessFixturePlayers() {}

    static ServerPlayer create(MinecraftServer server, ServerLevel level, UUID id, String name) {
        var actor = new ServerPlayer(server, level, new GameProfile(id, name));
        actor.connection = new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND) {
            private final EmbeddedChannel channel = new EmbeddedChannel();
            @Override public io.netty.channel.Channel channel() { return channel; }
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        }, actor) {
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        return actor;
    }
}
