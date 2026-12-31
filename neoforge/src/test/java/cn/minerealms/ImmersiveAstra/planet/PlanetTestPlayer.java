package cn.minerealms.ImmersiveAstra.planet;

import com.mojang.authlib.GameProfile;
import io.netty.channel.Channel;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.GameType;

import java.util.UUID;

/**
 * A real ServerPlayer for GameTests that need riding, death, menus, or ownership.
 * NeoForge's FakePlayer deliberately disables those paths.
 */
public class PlanetTestPlayer extends ServerPlayer {
    public PlanetTestPlayer(ServerLevel level, GameProfile profile) {
        super(level.getServer(), level, profile, ClientInformation.createDefault());
        this.connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND) {
            private final Channel local = new EmbeddedChannel();

            @Override public Channel channel() { return local; }
        }, this, CommonListenerCookie.createInitial(profile, false)) {
            @Override public void send(Packet<?> packet) {}
        };
    }

    public static PlanetTestPlayer create(ServerLevel level, String name) {
        var player = new PlanetTestPlayer(level, new GameProfile(UUID.randomUUID(), name));
        player.setGameMode(GameType.SURVIVAL);
        level.addNewPlayer(player);
        return player;
    }
}
