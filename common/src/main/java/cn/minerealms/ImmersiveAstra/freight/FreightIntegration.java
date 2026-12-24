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
        return connector == null || port.sealed ? 0 : connector.stock(server, port, filter);
    }

    static void supply(MinecraftServer server, FreightPort port, FreightFilter filter, int amount) {
        if (connector != null && !port.sealed) connector.supply(server, port, filter, amount);
    }

    static int unload(MinecraftServer server, FreightPort port) {
        return connector == null || port.sealed ? 0 : connector.unload(server, port);
    }

    static boolean available(MinecraftServer server, FreightPort port) {
        return connector == null || port.sealed || connector.available(server, port);
    }

    static boolean sameNetwork(MinecraftServer server, FreightPort source, FreightPort target) {
        return connector != null && !source.sealed && !target.sealed && connector.sameNetwork(server, source, target);
    }

    public static boolean craftingAvailable(MinecraftServer server, java.util.UUID portId) {
        var port = FreightData.get(server).port(portId);
        return connector != null && port != null && port.present && connector.craftingAvailable(server, port);
    }

    public static CraftRequest requestCraft(MinecraftServer server, java.util.UUID portId, java.util.UUID actor,
                                            java.util.UUID operation, String item, int amount) {
        var port = FreightData.get(server).port(portId);
        return connector == null || port == null || !port.present || !port.authorizes(actor)
                ? new CraftRequest(false, "crafting_unavailable")
                : connector.requestCraft(server, port, actor, operation, item, amount);
    }

    public static CraftView craftStatus(MinecraftServer server, java.util.UUID operation, java.util.UUID actor) {
        return connector == null ? null : connector.craftStatus(server, operation, actor);
    }
}
