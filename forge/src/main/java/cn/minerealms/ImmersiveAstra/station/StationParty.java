package cn.minerealms.ImmersiveAstra.station;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** A server-side snapshot for a station permission query. Never cache membership. */
record StationParty(UUID id, Set<UUID> members) {
    private static final StationParty NONE = new StationParty(null, Set.of());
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

    static UUID leader(UUID bound) {
        if (ACCESS == null || bound == null) return null;
        try {
            Object team = ACCESS.boundParty(bound);
            return team == null ? null : (UUID) ACCESS.owner.invoke(team);
        } catch (ReflectiveOperationException | LinkageError | ClassCastException ex) {
            warn(ex);
            return null;
        }
    }

    static boolean contains(UUID bound, UUID actor) {
        // A member must currently belong to the specific server-side party bound to this station.
        return bound != null && bound.equals(id(actor));
    }

    private static final Access ACCESS = bind();
    private static boolean warned;

    private record Access(Method api, Method ready, Method manager, Method teamForPlayer,
                          Method isParty, Method id, Method members, Method byId, Method owner) {
        Object boundParty(UUID bound) throws ReflectiveOperationException {
            Object instance = api.invoke(null);
            if (!Boolean.TRUE.equals(ready.invoke(instance))) return null;
            var team = (Optional<?>) byId.invoke(manager.invoke(instance),bound);
            return team.isPresent() && Boolean.TRUE.equals(isParty.invoke(team.get())) ? team.get() : null;
        }

        Object party(UUID player) throws ReflectiveOperationException {
            Object apiInstance = api.invoke(null);
            if (!Boolean.TRUE.equals(ready.invoke(apiInstance))) return null;
            Object managerInstance = manager.invoke(apiInstance);
            var team = (Optional<?>) teamForPlayer.invoke(managerInstance, player);
            if (team.isEmpty() || !Boolean.TRUE.equals(isParty.invoke(team.get()))) return null;
            // The player-to-party index can lag behind a kick or a party dissolution.
            var current = boundParty((UUID)id.invoke(team.get()));
            return current != null && inRoster(members.invoke(current), player) ? current : null;
        }
    }

    // Bind only the public 1.20.1 API. Older/missing versions keep explicit station roles.
    private static Access bind() {
        var mods = ModList.get();
        if (mods == null || !mods.isLoaded("ftbteams")) return null;
        try {
            String prefix = "dev.ftb.mods.ftbteams.api.";
            Method api = Class.forName(prefix + "FTBTeamsAPI").getMethod("api");
            Method manager = api.getReturnType().getMethod("getManager");
            Class<?> team = Class.forName(prefix + "Team");
            return new Access(api, api.getReturnType().getMethod("isManagerLoaded"), manager,
                    manager.getReturnType().getMethod("getTeamForPlayerID", UUID.class),
                    team.getMethod("isPartyTeam"), team.getMethod("getId"), team.getMethod("getMembers"),
                    manager.getReturnType().getMethod("getTeamByID", UUID.class), team.getMethod("getOwner"));
        } catch (ReflectiveOperationException | LinkageError ex) {
            warn(ex);
            return null;
        }
    }

    // Immutable copy for the outbound packet filter, published on the server thread.
    @SuppressWarnings("unchecked")
    static StationParty of(UUID bound) {
        if (ACCESS == null || bound == null) return NONE;
        try {
            var team = ACCESS.boundParty(bound);
            if (team == null) return NONE;
            var members = (Set<UUID>) ACCESS.members.invoke(team);
            return new StationParty((UUID) ACCESS.id.invoke(team), Set.copyOf(members));
        } catch (ReflectiveOperationException | LinkageError | ClassCastException ex) {
            warn(ex);
            return NONE;
        }
    }

    static boolean inRoster(Object roster, UUID player) {
        return roster instanceof Set<?> ids && ids.contains(player);
    }

    private static void warn(Throwable cause) {
        if (!warned) {
            warned = true;
            LogUtils.getLogger().warn("FTB Teams station sharing unavailable", cause);
        }
    }
}
