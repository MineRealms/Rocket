package cn.minerealms.ImmersiveAstra.freight;

import net.minecraft.server.MinecraftServer;

/** Optional stock connector. Ordinary Forge item hatches work without a network connector. */
public final class FreightIntegration {
    public record CraftRequest(boolean accepted, String status) {}
    public record CraftView(String status, long remaining) {}

    interface Connector {
        int stock(MinecraftServer server, FreightPort port, FreightFilter filter);
        void supply(MinecraftServer server, FreightPort port, FreightFilter filter, int amount);
        int unload(MinecraftServer server, FreightPort port);
        boolean available(MinecraftServer server, FreightPort port);
        boolean sameNetwork(MinecraftServer server, FreightPort source, FreightPort target);

        default boolean craftingAvailable(MinecraftServer server, FreightPort port) { return false; }
        default CraftRequest requestCraft(MinecraftServer server, FreightPort port, java.util.UUID actor,
                                          java.util.UUID operation, String item, int amount) {
            return new CraftRequest(false, "crafting_unavailable");
        }
        default CraftView craftStatus(MinecraftServer server, java.util.UUID operation, java.util.UUID actor) {
            return null;
        }
    }

    private static Connector connector;

    private FreightIntegration() {}

    static void install(Connector adapter) { connector = adapter; }

    static int stock(MinecraftServer server, FreightPort port, FreightFilter filter) {
        return connector == null || !port.publicAccess() ? 0 : connector.stock(server, port, filter);
    }

    /** The local buffer and the attached grid share one reserve. Shuttles use only the buffer. */
    static long dispatchable(MinecraftServer server, FreightPort source, FreightFilter filter, boolean network) {
        long available = source.count(filter);
        if (network) available += stock(server, source, filter);
        return Math.max(0, available - source.keep);
    }

    static void supply(MinecraftServer server, FreightPort port, FreightFilter filter, int amount) {
        if (connector != null && port.sending && port.publicAccess() && FreightData.online(server, port))
            connector.supply(server, port, filter, amount);
    }

    static int unload(MinecraftServer server, FreightPort port) {
        return connector == null || port.sending || !port.publicAccess() || !FreightData.online(server, port)
                ? 0 : connector.unload(server, port);
    }

    static boolean available(MinecraftServer server, FreightPort port) {
        return port.present && (connector == null || port.sealed || connector.available(server, port));
    }

    static boolean sameNetwork(MinecraftServer server, FreightPort source, FreightPort target) {
        return connector != null && source.publicAccess() && target.publicAccess()
                && connector.sameNetwork(server, source, target);
    }

    public static boolean craftingAvailable(MinecraftServer server, java.util.UUID portId) {
        var port = FreightData.get(server).port(portId);
        return connector != null && port != null && port.publicAccess() && FreightData.online(server, port)
                && connector.craftingAvailable(server, port);
    }

    public static CraftRequest requestCraft(MinecraftServer server, java.util.UUID portId, java.util.UUID actor,
                                            java.util.UUID operation, String item, int amount) {
        var port = FreightData.get(server).port(portId);
        return connector == null || port == null || !port.publicAccess() || !port.authorizes(actor)
                || !FreightData.online(server, port)
                ? new CraftRequest(false, "crafting_unavailable")
                : connector.requestCraft(server, port, actor, operation, item, amount);
    }

    public static CraftView craftStatus(MinecraftServer server, java.util.UUID operation, java.util.UUID actor) {
        return connector == null ? null : connector.craftStatus(server, operation, actor);
    }
}
