package cn.minerealms.ImmersiveAstra.telemetry;

import net.neoforged.fml.ModList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/** This class is linked only while the installed GCyR provider is available. */
public final class TelemetrySatellites {
    private TelemetrySatellites() {}

    public record Reading(UUID id, String label, String status, int range, Long signals) {
        public Reading(UUID id, String label, String status, int range) { this(id, label, status, range, null); }
        public Reading(UUID id, String label, String status, int range, long signals) { this(id, label, status, range, Long.valueOf(signals)); }
    }

    private static boolean unavailable;

    private static Object call(Object obj, String name) throws ReflectiveOperationException {
        return obj.getClass().getMethod(name).invoke(obj);
    }

    public static List<Reading> readings(MinecraftServer server, Predicate<UUID> allowed) {
        var readings = new java.util.ArrayList<>(cn.minerealms.ImmersiveAstra.hv.L10Relays.readings(server, allowed));
        if (unavailable || !ModList.get().isLoaded("gcyr")) return readings;
        try {
            var api = Class.forName("argent_matter.gcyr.api.space.satellite.capability.SatelliteWorldSavedData");
            var get = api.getMethod("getOrCreate", net.minecraft.server.level.ServerLevel.class);
            for (var level : server.getAllLevels()) {
                var saved = get.invoke(null, level);
                if (saved == null) continue;
                for (var satellite : (Iterable<?>) call(saved, "getSatellites")) {
                    var data = call(satellite, "getData");
                    var owner = (UUID) call(data, "owner");
                    if (owner == null || !allowed.test(owner)) continue;
                    var pos = call(data, "locationInWorld");
                    var x = call(pos, "x");
                    var y = call(pos, "y");
                    String name = (String) call(call(satellite, "getType"), "toLangString");
                    String label = Component.translatable(name).getString() + " · " + x + " / " + y;
                    String identity = level.dimension().location() + "|" + x + "|" + y + "|" + name + "|" + owner;
                    UUID id = UUID.nameUUIDFromBytes(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    String status = (boolean) call(satellite, "isNeedsRepair") ? "repair"
                            : (boolean) call(satellite, "isJammed") ? "jammed" : "active";
                    readings.add(new Reading(id, label, status, ((Number) call(data, "range")).intValue()));
                }
            }
        } catch (ReflectiveOperationException | LinkageError | ClassCastException error) {
            unavailable = true;
            com.mojang.logging.LogUtils.getLogger().warn("GCYR satellite telemetry unavailable", error);
        }
        return readings;
    }
}
