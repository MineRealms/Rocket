package cn.minerealms.astracivilization.bandfolk;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** A server-side snapshot for one ledger view or consent check. Never cache membership. */
record FtbParty(UUID id, Set<?> members) {
    private static final FtbParty NONE = new FtbParty(null, Set.of());
    private static final Access ACCESS = bind();
    private static boolean warned;

    private record Access(Method api, Method ready, Method manager, Method teamForPlayer,
                          Method isParty, Method id, Method members) {}

    // Bind only the public 1.20.1 API. Older/missing versions keep ordinary local invitations.
    private static Access bind() {
        if (!ModList.get().isLoaded("ftbteams")) return null;
        try {
            String prefix = "dev.ftb.mods.ftbteams.api.";
            Method api = Class.forName(prefix + "FTBTeamsAPI").getMethod("api");
            Method manager = api.getReturnType().getMethod("getManager");
            Class<?> team = Class.forName(prefix + "Team");
            return new Access(api, api.getReturnType().getMethod("isManagerLoaded"), manager,
                    manager.getReturnType().getMethod("getTeamForPlayerID", UUID.class),
                    team.getMethod("isPartyTeam"), team.getMethod("getId"), team.getMethod("getMembers"));
        } catch (ReflectiveOperationException | LinkageError ex) {
            warn(ex);
            return null;
        }
    }

    static FtbParty of(UUID commander) {
        if (ACCESS == null) return NONE;
        try {
            Object api = ACCESS.api.invoke(null);
            if (!(boolean) ACCESS.ready.invoke(api)) return NONE;
            Object manager = ACCESS.manager.invoke(api);
            Optional<?> team = (Optional<?>) ACCESS.teamForPlayer.invoke(manager, commander);
            if (team.isEmpty() || !(boolean) ACCESS.isParty.invoke(team.get())) return NONE;
            Set<?> members = (Set<?>) ACCESS.members.invoke(team.get());
            if (!members.contains(commander)) return NONE;
            return new FtbParty((UUID) ACCESS.id.invoke(team.get()), Set.copyOf(members));
        } catch (ReflectiveOperationException | LinkageError | ClassCastException ex) {
            warn(ex);
            return NONE;
        }
    }

    private static void warn(Throwable cause) {
        if (!warned) {
            warned = true;
            LogUtils.getLogger().warn("FTB Teams party invitations unavailable; local crew invitations remain available", cause);
        }
    }
}
