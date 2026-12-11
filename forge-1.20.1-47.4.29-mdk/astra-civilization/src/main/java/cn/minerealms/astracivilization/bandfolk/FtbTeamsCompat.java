package cn.minerealms.astracivilization.bandfolk;

import com.mojang.logging.LogUtils;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.ModList;

final class FtbTeamsCompat {
    private static boolean unavailable;

    private FtbTeamsCompat() {}

    static boolean sameParty(MinecraftServer server, UUID first, UUID second) {
        if (unavailable || !ModList.get().isLoaded("ftbteams")) return false;
        try {
            return Loaded.sameParty(server, first, second);
        } catch (LinkageError error) {
            unavailable = true;
            LogUtils.getLogger().warn("FTB Teams does not expose the supported team API. Astra Civilization will use its own crew roster.", error);
            return false;
        }
    }

    // Forge can load the rest of Bandfolk without resolving any FTB classes.
    private static final class Loaded {
        private static boolean sameParty(MinecraftServer server, UUID first, UUID second) {
            var api = FTBTeamsAPI.api();
            if (!api.isManagerLoaded()) return false;
            var manager = api.getManager();
            return manager.getServer() == server && manager.arePlayersInSameTeam(first, second);
        }
    }
}
