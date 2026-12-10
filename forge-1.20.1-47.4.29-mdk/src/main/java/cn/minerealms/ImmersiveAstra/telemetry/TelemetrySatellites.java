package cn.minerealms.ImmersiveAstra.telemetry;

import argent_matter.gcyr.api.space.satellite.capability.SatelliteWorldSavedData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/** This class is linked only while the installed GCyR provider is available. */
final class TelemetrySatellites {
    private TelemetrySatellites() {}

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
