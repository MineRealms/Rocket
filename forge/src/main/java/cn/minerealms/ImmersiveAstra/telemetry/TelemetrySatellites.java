package cn.minerealms.ImmersiveAstra.telemetry;

import argent_matter.gcyr.api.space.satellite.capability.SatelliteWorldSavedData;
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

    public static List<Reading> readings(MinecraftServer server, Predicate<UUID> allowed) {
        var readings = new java.util.ArrayList<Reading>();
        for (var level : server.getAllLevels()) {
            var saved = SatelliteWorldSavedData.getOrCreate(level);
            if (saved == null) continue;
            for (var satellite : saved.getSatellites()) {
                var data = satellite.getData();
                if (!allowed.test(data.owner())) continue;
                var pos = data.locationInWorld();
                String label = Component.translatable(satellite.getType().toLangString()).getString()
                        + " · " + pos.x() + " / " + pos.y();
                String identity = level.dimension().location() + "|" + pos.x() + "|" + pos.y() + "|"
                        + satellite.getType().toLangString() + "|" + data.owner();
                UUID id = UUID.nameUUIDFromBytes(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                readings.add(new Reading(id, label,
                        satellite.isNeedsRepair() ? "repair" : satellite.isJammed() ? "jammed" : "active", data.range()));
            }
        }
        return readings;
    }

    static void append(MinecraftServer server, Predicate<UUID> allowed, List<TelemetryAssets.Row> rows) {
        for (var level : server.getAllLevels()) {
            var saved = SatelliteWorldSavedData.getOrCreate(level);
            if (saved == null) continue;
            for (var satellite : saved.getSatellites()) {
                var data = satellite.getData();
                if (!allowed.test(data.owner())) continue;
                var pos = data.locationInWorld();
                var label = Component.translatable("immersiveastra.telemetry.located",
                        Component.translatable(satellite.getType().toLangString()), level.dimension().location(),
                        pos.x() + " / " + pos.y());
                rows.add(new TelemetryAssets.Row("satellite", label,
                        TelemetryAssets.status(satellite.isNeedsRepair() ? "repair" : satellite.isJammed() ? "jammed" : "active")));
            }
        }
    }
}
