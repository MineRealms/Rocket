package cn.minerealms.ImmersiveAstra.freight;

import net.minecraft.server.MinecraftServer;

/** Optional stock connector. Ordinary Forge item hatches work without a network connector. */
public final class FreightIntegration {
    interface Connector {
        int stock(MinecraftServer server, FreightPort port, FreightFilter filter);
        void supply(MinecraftServer server, FreightPort port, FreightFilter filter, int amount);
        int unload(MinecraftServer server, FreightPort port);
        boolean available(MinecraftServer server, FreightPort port);
        boolean sameNetwork(MinecraftServer server, FreightPort source, FreightPort target);
    }

    private static Connector connector;

    private FreightIntegration() {}

    static void install(Connector adapter) { connector = adapter; }

    static int stock(MinecraftServer server, FreightPort port, FreightFilter filter) {
        return connector == null ? 0 : connector.stock(server, port, filter);
    }

    static void supply(MinecraftServer server, FreightPort port, FreightFilter filter, int amount) {
        if (connector != null) connector.supply(server, port, filter, amount);
    }

    static int unload(MinecraftServer server, FreightPort port) {
        return connector == null ? 0 : connector.unload(server, port);
    }

    static boolean available(MinecraftServer server, FreightPort port) {
        return connector == null || connector.available(server, port);
    }

    static boolean sameNetwork(MinecraftServer server, FreightPort source, FreightPort target) {
        return connector != null && connector.sameNetwork(server, source, target);
    }
}
