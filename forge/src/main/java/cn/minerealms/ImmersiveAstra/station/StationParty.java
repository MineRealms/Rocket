package cn.minerealms.ImmersiveAstra.station;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** A server-side snapshot for a station permission query. Never cache membership. */
record StationParty(UUID id, Set<UUID> members) {
    static UUID id(UUID player) {
        if (ACCESS == null) return null;
        try {
            Object team = ACCESS.party(player);
            return team == null ? null : (UUID) ACCESS.id.invoke(team);
        } catch (ReflectiveOperationException | LinkageError | ClassCastException ex) {
            warn(ex);
            return null;
        }
    }

    static boolean contains(UUID owner, UUID bound, UUID actor) {
        // Point lookups avoid enumerating the whole party during block use or menu validation.
        return bound.equals(id(owner)) && bound.equals(id(actor));
    }

    private static final StationParty NONE = new StationParty(null, Set.of());
    private static final Access ACCESS = bind();
    private static boolean warned;

    private record Access(Method api, Method ready, Method manager, Method teamForPlayer,
                          Method isParty, Method id, Method members) {
        Object party(UUID player) throws ReflectiveOperationException {
            Object apiInstance = api.invoke(null);
            if (!Boolean.TRUE.equals(ready.invoke(apiInstance))) return null;
            Object managerInstance = manager.invoke(apiInstance);
            var team = (Optional<?>) teamForPlayer.invoke(managerInstance, player);
            if (team.isEmpty() || !Boolean.TRUE.equals(isParty.invoke(team.get()))) return null;
            return team.get();
        }
    }

    // Bind only the public 1.20.1 API. Older/missing versions keep explicit station roles.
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

    // Team#getMembers in FTB Teams 2001 is a Set<UUID>. Copy before publishing to the packet thread.
    @SuppressWarnings("unchecked")
    static StationParty of(UUID owner) {
        if (ACCESS == null) return NONE;
        try {
            Object team = ACCESS.party(owner);
            if (team == null) return NONE;
            var members = (Set<UUID>) ACCESS.members.invoke(team);
            return new StationParty((UUID) ACCESS.id.invoke(team), Set.copyOf(members));
        } catch (ReflectiveOperationException | LinkageError | ClassCastException ex) {
            warn(ex);
            return NONE;
        }
    }

    private static void warn(Throwable cause) {
        if (!warned) {
            warned = true;
            LogUtils.getLogger().warn("FTB Teams station sharing unavailable", cause);
        }
    }
}
