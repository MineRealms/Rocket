package cn.minerealms.ImmersiveAstra.telemetry;

import cn.minerealms.ImmersiveAstra.board.shared.Readings;
import cn.minerealms.ImmersiveAstra.environment.industry.Industry;
import cn.minerealms.ImmersiveAstra.environment.weather.PlanetWeather;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Server-side sampling only. Sources must come from the center's authorized asset list. */
public final class EnvironmentTelemetry {
    private EnvironmentTelemetry() {}

    public static final class Source {
        private final ServerLevel level;
        private final BlockPos pos;
        private final UUID owner;
        private PlanetWeather.Forecast forecast;

        public Source(ServerLevel level, BlockPos pos, UUID owner) {
            this.level = level;
            this.pos = pos;
            this.owner = owner;
        }

        public Long read(String key) {
            if (!level.hasChunkAt(pos) || !EnvironmentMetrics.KEYS.contains(key)) return null;
            int sample = Industry.metric(level, pos, owner, key);
            // A new site can forecast local conditions before it has an industrial ledger.
            if (sample == -1 && (key.equals("env_weather") || key.equals("env_light")
                    || key.equals("env_low") || key.equals("env_warning"))) {
                if (forecast == null) forecast = PlanetWeather.forecast(level, pos.above());
                sample = switch (key) {
                    case "env_weather" -> forecast.intensity();
                    case "env_light" -> forecast.light();
                    case "env_low" -> forecast.minimumLight();
                    default -> forecast.seconds();
                };
            }
            return EnvironmentMetrics.value(key, sample);
        }
    }

    public static Source source(MinecraftServer server, TelemetryCenterMachine center,
                                TelemetryAssets.Registered ref) {
        if (!center.isFormed() || !center.powered()) return null;
        var level = server.getLevel(ref.dimension());
        if (level == null || !level.hasChunkAt(ref.pos())) return null;
        if (level != center.getLevel() && center.workflowTier() < GTValues.LuV) return null;
        if (!ref.type().equals(BuiltInRegistries.BLOCK.getKey(level.getBlockState(ref.pos()).getBlock()))) return null;
        if (!ref.equals(TelemetryAssets.get(server).registered(level, ref.pos()))) return null;
        var machine = MetaMachine.getMachine(level, ref.pos());
        if (machine == null) return null;
        if (machine instanceof MultiblockControllerMachine controller && !controller.isFormed()) return null;
        var owner = machine.getOwnerUUID();
        return owner == null || owner.equals(ref.owner()) ? new Source(level, ref.pos(), ref.owner()) : null;
    }

    public static void collect(Readings out, MinecraftServer server, TelemetryAssets ledger,
                               TelemetryCenterMachine center, UUID id, UUID viewer) {
        var refs = ledger.visible(id, viewer);
        // Give the local channels priority in the board's bounded catalog.
        for (var ref : refs) if (ref.id().equals(id)) add(out, server, center, ref);
        for (var ref : refs) if (!ref.id().equals(id)) add(out, server, center, ref);
    }

    private static void add(Readings out, MinecraftServer server, TelemetryCenterMachine center,
                            TelemetryAssets.Registered ref) {
        if (!out.wantsSource(ref.id())) return;
        var source = source(server, center, ref);
        if (source == null) return;
        String name = ref.dimension().location().getPath() + " " + ref.pos().toShortString();
        for (String key : EnvironmentMetrics.KEYS) {
            String channel = key + ":" + ref.id();
            if (!out.wants(channel)) continue;
            Long value = source.read(key);
            if (value != null) out.add(channel, name, value);
        }
    }

    static List<Component> summary(Source source) {
        var lines = new ArrayList<Component>();
        Long weather = source.read("env_weather");
        if (weather == null) return lines;
        Long warning = source.read("env_warning");
        Component forecast;
        if (warning == null) forecast = Component.translatable("immersiveastra.telemetry.env_clear");
        else if (warning == 0) forecast = Component.translatable("immersiveastra.telemetry.env_active");
        else forecast = Component.translatable("immersiveastra.telemetry.env_warning", warning);
        lines.add(Component.translatable("immersiveastra.telemetry.env_weather", weather, forecast));
        Long light = source.read("env_light");
        Long low = source.read("env_low");
        if (light != null && low != null)
            lines.add(Component.translatable("immersiveastra.telemetry.env_light", light, low));
        Long net = source.read("env_net");
        Long reserve = source.read("env_reserve");
        if (net != null) lines.add(Component.translatable("immersiveastra.telemetry.env_power", net,
                reserve == null ? "—" : reserve));
        Long deficit = source.read("env_deficit");
        if (deficit != null && deficit > 0)
            lines.add(Component.translatable("immersiveastra.telemetry.env_shortfall", deficit));
        Long reason = source.read("env_reason");
        if (reason != null && reason > 0)
            lines.add(Component.translatable("immersiveastra.telemetry.env_reason." + reason));
        return lines;
    }
}
