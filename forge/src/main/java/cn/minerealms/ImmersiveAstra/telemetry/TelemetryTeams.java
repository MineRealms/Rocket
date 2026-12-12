package cn.minerealms.ImmersiveAstra.telemetry;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.UUID;

/** Resolve membership on the server at query time so a player leaving a team loses access immediately. */
final class TelemetryTeams {
    private TelemetryTeams() {}

    static boolean available() { return ModList.get().isLoaded("ftbteams") && Bridge.INSTANCE != null; }

    static boolean sameTeam(UUID viewer, UUID owner) {
        if (viewer.equals(owner)) return true;
        if (!available()) return false;
        var bridge = Bridge.INSTANCE;
        try {
            var manager = bridge.manager.invoke(bridge.api.invoke(null));
            return manager != null && Boolean.TRUE.equals(bridge.sameTeam.invoke(manager, viewer, owner));
        } catch (ReflectiveOperationException | LinkageError error) {
            return false;
        }
    }

    private record Bridge(Method api, Method manager, Method sameTeam) {
        private static final Bridge INSTANCE = bind();

        private static Bridge bind() {
            try {
                String prefix = "dev.ftb.mods.ftbteams.api.";
                var api = Class.forName(prefix + "FTBTeamsAPI").getMethod("api");
                return new Bridge(api, api.getReturnType().getMethod("getManager"),
                        Class.forName(prefix + "TeamManager").getMethod("arePlayersInSameTeam", UUID.class, UUID.class));
            } catch (ReflectiveOperationException | LinkageError error) {
                LogUtils.getLogger().warn("FTB Teams telemetry integration unavailable", error);
                return null;
            }
        }
    }
}
