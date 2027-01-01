package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.stats.Stat;
import net.minecraft.world.damagesource.DamageSource;

/** Mounting and menus are disabled by NeoForge's FakePlayer. */
final class BandTestPlayer extends ServerPlayer {
    String lastMessage = "";
    BandTestPlayer(ServerLevel level, GameProfile profile) {
        super(level.getServer(), level, profile, ClientInformation.createDefault());
        connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND),
                this, CommonListenerCookie.createInitial(profile, false)) {
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
    }

    @Override public boolean isFakePlayer() { return true; }
    @Override public void sendSystemMessage(net.minecraft.network.chat.Component message) { lastMessage = message.getString(); }
    @Override public void awardStat(Stat<?> stat, int amount) {}
    @Override public void die(DamageSource source) {}
    @Override public void tick() {}
}
