package cn.minerealms.ImmersiveAstra.platform.forge;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.core.celestial.CelestialEngine;
import cn.minerealms.ImmersiveAstra.core.celestial.CelestialObservation;
import cn.minerealms.ImmersiveAstra.core.celestial.CelestialView;
import cn.minerealms.ImmersiveAstra.core.progression.ProgressionCatalog;
import cn.minerealms.ImmersiveAstra.core.progression.Tier;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Server-only lifecycle and shared 1 Hz diagnostic samples. It does not override active missions or shaders. */
@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class CelestialService {
    private static CelestialEngine engine;
    private static UniverseClockSavedData saved;
    private static boolean active;
    private static volatile Map<ResourceLocation, CelestialObservation> referenceObservations = Map.of();
    private static volatile String diagnostic = "not started";

    private CelestialService() {}
    public static Map<ResourceLocation, CelestialObservation> referenceObservations() { return referenceObservations; }
    public static String diagnostic() { return diagnostic; }
    public static CelestialView orbitalView(String body, String destination, double fraction) {
        if (!active || engine == null || saved == null) return null;
        try {
            double seconds = saved.clock().seconds();
            String from = "immersiveastra:" + body, to = "immersiveastra:" + destination;
            var observer = body.equals(destination) ? engine.referenceOrbit(from, seconds,
                    body.equals("earth") ? 400_000 : 100_000, Math.toRadians(51.6))
                    : engine.transferObserver(from, to, seconds, Math.max(0, Math.min(1, fraction)));
            return engine.view(seconds, observer);
        } catch (IllegalArgumentException unsupported) { return null; }
    }
    public static CelestialView surfaceView(String body, double altitude) {
        if (!active || engine == null || saved == null) return null;
        try {
            double seconds = saved.clock().seconds();
            return engine.view(seconds, engine.surfaceObserver(body, seconds, 0, 0, Math.max(1, altitude)));
        } catch (IllegalArgumentException unsupported) { return null; }
    }

    public static CelestialView dimensionOrbitView(String body, double altitude) {
        if (!active || engine == null || saved == null) return null;
        try {
            double seconds = saved.clock().seconds();
            return engine.view(seconds, engine.referenceOrbit(body, seconds, Math.max(1, altitude), Math.toRadians(51.6)));
        } catch (IllegalArgumentException unsupported) { return null; }
    }
    public static double photovoltaicPower(CelestialView view, double area, double efficiency) {
        return view == null ? 0 : cn.minerealms.ImmersiveAstra.core.celestial.SolarPower.watts(view.light(),
                new org.hipparchus.geometry.euclidean.threed.Vector3D(0,1,0), area, efficiency, 1);
    }
    public static double photovoltaicPower(ResourceLocation dimension,double area,double efficiency) {
        if(!active||engine==null||saved==null)return 0;
        var binding=IntegrationService.serverCatalog().bindings().stream().filter(b->b.dimension().location().equals(dimension)).findFirst().orElse(null);
        if(binding==null)return 0;
        try {
            double seconds=saved.clock().seconds();
            var observer=binding.surface()?engine.surfaceObserver(binding.body().id().toString(),seconds,0,0,1)
                    :engine.referenceOrbit(binding.body().id().toString(),seconds,400_000,Math.toRadians(51.6));
            var observation=engine.observe(seconds,observer);
            return cn.minerealms.ImmersiveAstra.core.celestial.SolarPower.watts(observation,new org.hipparchus.geometry.euclidean.threed.Vector3D(0,1,0),area,efficiency,1);
        }catch(IllegalArgumentException unsupported){return 0;}
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void started(ServerStartedEvent event) {
        try {
            engine = CelestialEngine.bundled();
            saved = UniverseClockSavedData.get(event.getServer());
            engine.definitions().ephemeris().requireDate(saved.clock().seconds());
            saved.bind(engine.definitions().hash());
            sample();
            active = true;
            diagnostic = "ready; model=JPL-DE430; hash=" + engine.definitions().hash();
            LogUtils.getLogger().info("Immersive Astra celestial {}", diagnostic);
        } catch (Exception error) {
            engine = null; saved = null; active = false; referenceObservations = Map.of();
            diagnostic = "blocked: " + error.getClass().getSimpleName() + ": " + error.getMessage();
            LogUtils.getLogger().error("Immersive Astra celestial {}", diagnostic, error);
        }
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !active || engine == null || saved == null) return;
        try {
            double next = saved.clock().seconds() + (saved.clock().snapshot().paused() ? 0 : .05);
            engine.definitions().ephemeris().requireDate(next);
            saved.advanceTick();
            if (event.getServer().getTickCount() % 20 == 0) sample();
        } catch (RuntimeException error) {
            saved.pause(true); active = false; referenceObservations = Map.of();
            diagnostic = "paused: " + error.getMessage();
            LogUtils.getLogger().error("Immersive Astra celestial {}", diagnostic);
        }
    }

    private static void sample() {
        var observations = new LinkedHashMap<ResourceLocation, CelestialObservation>();
        double seconds = saved.clock().seconds();
        for (var binding : IntegrationService.serverCatalog().bindings()) {
            try {
                var body = engine.definitions().body(binding.body().id().toString());
                var observer = binding.surface()
                        ? engine.surfaceObserver(body.id(), seconds, 0, 0, 1)
                        : engine.referenceOrbit(body.id(), seconds, 400_000, Math.toRadians(51.6));
                observations.putIfAbsent(binding.dimension().location(), engine.observe(seconds, observer));
            } catch (IllegalArgumentException unsupported) {
                // An unmodeled provider body remains on its existing rendering/environment path.
            }
        }
        referenceObservations = Map.copyOf(observations);
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        engine = null; saved = null; active = false; referenceObservations = Map.of(); diagnostic = "stopped";
    }

    private static int output(CommandSourceStack source, String message) {
        source.sendSuccess(() -> Component.literal(message), false); return 1;
    }
    private static void requireReady() {
        if (engine == null || saved == null) throw new IllegalStateException(diagnostic);
    }
    private static int observe(CommandSourceStack source, String id, Double latitude, Double longitude) {
        try {
            requireReady();
            double seconds = saved.clock().seconds();
            var observer = latitude == null ? engine.referenceOrbit(id, seconds, 400_000, Math.toRadians(51.6))
                    : engine.surfaceObserver(id, seconds, Math.toRadians(latitude), Math.toRadians(longitude), 1);
            var sky = engine.observe(seconds, observer);
            return output(source, String.format(Locale.ROOT,
                    "ASTRA_CELESTIAL body=%s ttSeconds=%.3f star=%s direction=%.9f,%.9f,%.9f distanceM=%.3f angularRadiusRad=%.9f irradianceWm2=%.6f visible=%.9f estimated=%s",
                    sky.bodyId(), sky.seconds(), sky.starId(), sky.starDirection().getX(), sky.starDirection().getY(),
                    sky.starDirection().getZ(), sky.starDistance(), sky.starAngularRadius(), sky.irradiance(),
                    sky.visibleFraction(), sky.estimated()));
        } catch (Exception error) { source.sendFailure(Component.literal(error.getMessage())); return 0; }
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("astra").requires(source -> source.hasPermission(2))
                .then(Commands.literal("celestial")
                        .then(Commands.literal("status").executes(c -> {
                            String clock = saved == null ? "" : "; clock=" + saved.clock().snapshot().id()
                                    + "; ttSeconds=" + saved.clock().seconds() + "; paused=" + saved.clock().snapshot().paused();
                            return output(c.getSource(), "ASTRA_CELESTIAL_STATUS " + diagnostic + clock
                                    + "; dimensions=" + referenceObservations.size());
                        }))
                        .then(Commands.literal("observe").then(Commands.argument("body", ResourceLocationArgument.id())
                                .executes(c -> observe(c.getSource(), ResourceLocationArgument.getId(c, "body").toString(), null, null))))
                        .then(Commands.literal("surface").then(Commands.argument("body", ResourceLocationArgument.id())
                                .then(Commands.argument("latitude", DoubleArgumentType.doubleArg(-90, 90))
                                        .then(Commands.argument("longitude", DoubleArgumentType.doubleArg(-180, 180))
                                                .executes(c -> observe(c.getSource(), ResourceLocationArgument.getId(c, "body").toString(),
                                                        DoubleArgumentType.getDouble(c, "latitude"), DoubleArgumentType.getDouble(c, "longitude")))))))
                        .then(Commands.literal("time").then(Commands.argument("seconds", DoubleArgumentType.doubleArg())
                                .executes(c -> {
                                    try {
                                        requireReady(); double seconds = DoubleArgumentType.getDouble(c, "seconds");
                                        engine.definitions().ephemeris().requireDate(seconds); saved.setSeconds(seconds); sample();
                                        active = true;
                                        diagnostic = "ready; model=JPL-DE430; hash=" + engine.definitions().hash();
                                        return output(c.getSource(), "ASTRA_CELESTIAL_TIME " + seconds);
                                    } catch (Exception e) { c.getSource().sendFailure(Component.literal(e.getMessage())); return 0; }
                                })))
                        .then(Commands.literal("pause").then(Commands.argument("paused", BoolArgumentType.bool())
                                .executes(c -> {
                                    if (saved == null) return 0;
                                    saved.pause(BoolArgumentType.getBool(c, "paused"));
                                    return output(c.getSource(), "ASTRA_CELESTIAL_PAUSED " + saved.clock().snapshot().paused());
                                }))))
                .then(Commands.literal("progression").then(Commands.argument("tier", StringArgumentType.word())
                        .executes(c -> {
                            try {
                                Tier tier = Tier.valueOf(StringArgumentType.getString(c, "tier"));
                                var catalog = ProgressionCatalog.STANDARD;
                                String families = catalog.families().stream().filter(v -> catalog.isVoltageEligible(v.id(), tier))
                                        .map(v -> v.id().symbol()).collect(java.util.stream.Collectors.joining(","));
                                return output(c.getSource(), "ASTRA_PROGRESSION tier=" + tier + " aerospace=" + tier.allowsAerospace()
                                        + " basicMaterials=" + tier.isBasicMaterialsTier() + " families=" + families
                                        + "; catalog query only; research and recipes not yet registered");
                            } catch (IllegalArgumentException e) { c.getSource().sendFailure(Component.literal("Unknown voltage tier")); return 0; }
                        }))));
    }
}
