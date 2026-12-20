package cn.minerealms.ImmersiveAstra.storage;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Path;

/** Vanilla owns player persistence, including the integrated host's Data.Player.
 * Vanilla can log and swallow I/O failures, so each caller must verify its receipt. */
public final class PlayerCheckpoint {
    private static final Method SAVE_RECIPIENT = findSaveRecipient();

    private PlayerCheckpoint() {}

    public static Path file(ServerPlayer player) {
        var server = player.serverLevel().getServer();
        return server.isSingleplayerOwner(player.getGameProfile())
                ? server.getWorldPath(LevelResource.LEVEL_DATA_FILE)
                : server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getStringUUID() + ".dat");
    }

    private static Method findSaveRecipient() {
        // The Forge release uses SRG for PlayerList.save; development and NeoForge use its official name.
        for (String name : new String[]{"save", "m_6765_"}) {
            try {
                var method = PlayerList.class.getDeclaredMethod(name, ServerPlayer.class);
                if (method.trySetAccessible()) return method;
            } catch (NoSuchMethodException ignored) {
                // Try the other mapping.
            }
        }
        return null;
    }

    public static void save(ServerPlayer player) throws IOException {
        var server = player.serverLevel().getServer();
        if (server.isSingleplayerOwner(player.getGameProfile())) {
            // The host's authoritative inventory is written with the world metadata.
            server.saveEverything(true, false, false);
        } else if (SAVE_RECIPIENT == null) {
            server.getPlayerList().saveAll();
        } else try {
            SAVE_RECIPIENT.invoke(server.getPlayerList(), player);
        } catch (ReflectiveOperationException error) {
            throw new IOException("Could not save player " + player.getUUID(), error);
        }
    }

}
