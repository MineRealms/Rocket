package cn.minerealms.ImmersiveAstra.platform.neo;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.core.celestial.CelestialEngine;
import cn.minerealms.ImmersiveAstra.core.celestial.PlanetEnvironment;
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
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Server-only lifecycle and shared 1 Hz diagnostic samples. It does not override active missions or shaders. */
@EventBusSubscriber(modid = Astra.MOD_ID)
public final class CelestialService {
    private static CelestialEngine engine;
    private static UniverseClockSavedData saved;
    private static boolean active;
    private static volatile Map<ResourceLocation, CelestialObservation> referenceObservations = Map.of();
    private static volatile Map<ResourceLocation,PlanetEnvironment.Sample> environments=Map.of();
    /** Immutable one-second samples for machines, sensors and server-side addons. */
    public static PlanetEnvironment.Sample environment(ResourceLocation dimension) {
        return environments.get(dimension);
    }
    /** Vacuum orbits have no vanilla sky-light channel. Check the loaded column instead. */
    public static boolean exposed(net.minecraft.world.level.Level level,net.minecraft.core.BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        if (level.dimensionType().hasSkyLight()) return level.canSeeSky(pos);
        var profile=PlanetEnvironment.profile(level.dimension().location().toString());
        return profile!=null && profile.orbital() && level.getHeight(
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,pos.getX(),pos.getZ())<=pos.getY();
    }
    public static boolean writeLighting(ResourceLocation dimension,net.minecraft.nbt.CompoundTag packet) {
        var snapshot=environment(dimension);
        if (snapshot==null) return false;
        var sun=snapshot.light().starDirection();
        packet.putDouble("SolarX",sun.getX());
        packet.putDouble("SolarY",sun.getY());
        packet.putDouble("SolarZ",sun.getZ());
        packet.putDouble("SolarBrightness",snapshot.skyBrightness());
        packet.putDouble("StarRadiusRad",snapshot.light().starAngularRadius());
        packet.putDouble("StarVisible",snapshot.light().visibleFraction());
        packet.putDouble("ParentRadiusRad",snapshot.parentAngularRadius());
        packet.putDouble("ParentDirX",snapshot.parentDirection().getX());
        packet.putDouble("ParentDirY",snapshot.parentDirection().getY());
        packet.putDouble("ParentDirZ",snapshot.parentDirection().getZ());
        return true;
    }
    private static volatile String diagnostic = "not started";

    private CelestialService() {}
    public static Map<ResourceLocation, CelestialObservation> referenceObservations() { return referenceObservations; }
    public static String diagnostic() { return diagnostic; }
    public static CelestialView passengerView(String near, String far, double progress) {
        if (!active || engine == null || saved == null) return null;
        try {
            return cn.minerealms.ImmersiveAstra.core.celestial.StationEphemeris.passenger(
                    engine, near, far, saved.clock().seconds(), progress);
        } catch (IllegalArgumentException unsupported) {
            return orbitalView(near, near, 0);
        }
    }

    public static CelestialView orbitalView(String body, String destination, double fraction) {
        if (!active || engine == null || saved == null) return null;
        try {
            return cn.minerealms.ImmersiveAstra.core.celestial.StationEphemeris.view(
                    engine, body, destination, saved.clock().seconds(), fraction);
        } catch (IllegalArgumentException unsupported) { return null; }
    }
    /** Game ticks for a freighter leg at the current ephemeris date, or zero if unsupported. */
    public static long freightTransferTicks(String origin, String destination) {
        if (!active || engine == null || saved == null || origin.equals(destination)) return 0;
        try {
            double at = saved.clock().seconds();
            var from = environments.values().stream().filter(sample -> origin.equals(sample.light().bodyId()))
                    .findFirst().orElse(null);
            var to = environments.values().stream().filter(sample -> destination.equals(sample.light().bodyId()))
                    .findFirst().orElse(null);
            if (from != null && to != null && !from.light().starId().equals(to.light().starId())) return 24_000;
            double metres = from != null && to != null ? from.positionFromStar().distance(to.positionFromStar())
                    : engine.position(origin, at).distance(engine.position(destination, at));
            // Compress astronomical distances into playable leg lengths.
            return !Double.isFinite(metres) || metres <= 0 ? 0
                    : Math.min(24_000, 1200 + Math.round(2800 * Math.sqrt(metres / 149_597_870_700d)));
        } catch (IllegalArgumentException unsupported) {
            return 0;
        }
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
        var frame=environment(dimension);
        if(frame!=null)return frame.watts(org.hipparchus.geometry.euclidean.threed.Vector3D.PLUS_J,area,efficiency,1);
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
            sample(event.getServer());
            active = true;
            diagnostic = "ready; model=JPL-DE430; hash=" + engine.definitions().hash();
            LogUtils.getLogger().info("Immersive Astra celestial {}", diagnostic);
        } catch (Exception error) {
            engine = null; saved = null; active = false; environments=Map.of(); referenceObservations = Map.of();
            diagnostic = "blocked: " + error.getClass().getSimpleName() + ": " + error.getMessage();
            LogUtils.getLogger().error("Immersive Astra celestial {}", diagnostic, error);
        }
    }

    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        if (!active || engine == null || saved == null) return;
        try {
            double next = saved.clock().seconds() + (saved.clock().snapshot().paused() ? 0 : .05);
            engine.definitions().ephemeris().requireDate(next);
            saved.advanceTick();
            if (event.getServer().getTickCount() % 20 == 0) sample(event.getServer());
        } catch (RuntimeException error) {
            saved.pause(true); active = false; environments=Map.of(); referenceObservations = Map.of();
            diagnostic = "paused: " + error.getMessage();
            LogUtils.getLogger().error("Immersive Astra celestial {}", diagnostic);
        }
    }

    private static void sample(MinecraftServer server) {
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
        var frames=new LinkedHashMap<ResourceLocation,PlanetEnvironment.Sample>();
        for (String id : PlanetEnvironment.profiles().keySet()) {
            var dimension=ResourceLocation.parse(id);
            var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
            var frame = level != null && PlanetTimeData.duration(level) > 0
                    ? PlanetEnvironment.sampleAtDayTime(engine, id, seconds, level.getDayTime())
                    : PlanetEnvironment.sample(engine, id, seconds);
            frames.put(dimension,frame);
            observations.put(dimension,frame.light());
        }
        environments=Map.copyOf(frames);
        referenceObservations = Map.copyOf(observations);
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        engine = null; saved = null; active = false; environments=Map.of(); referenceObservations = Map.of(); diagnostic = "stopped";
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
        } catch (Exception error) { source.sendFailure(Component.translatable("ia.outreach.systems.observe", String.valueOf(error.getMessage()))); return 0; }
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        IaCommands.mount(event.getDispatcher(), IaCommands.admin()
                .then(Commands.literal("celestial").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("environment").executes(c -> {
                            var id=c.getSource().getLevel().dimension().location();
                            var frame=environment(id);
                            if (frame==null) {
                                c.getSource().sendSuccess(() -> Component.translatable("ia.outreach.systems.no_profile", id.toString()), false);
                                return 1;
                            }
                            var p=frame.profile();
                            return output(c.getSource(),String.format(Locale.ROOT,
                                    "%s TT=%f star=%s distance=%.0f m flux=%.3f W/m² horizontal=%.3f W/m² visible=%.3f daylight=%.3f spin=%.3f h solarDay=%.3f h B=%.3f nT P=%.6g Pa estimated=%b gases=%s",
                                    id,frame.light().seconds(),frame.light().starId(),frame.light().starDistance(),frame.light().irradiance(),
                                    frame.surfaceWattsPerSquareMetre(),frame.light().visibleFraction(),frame.skyBrightness(),p.spinHours(),
                                    p.solarDayHours(),p.fieldNanoTesla(),p.pressurePa(),p.estimated(),p.gases()));
                        }))
                        .then(Commands.literal("status").executes(c -> {
                            String clock = saved == null ? "" : "; clock=" + saved.clock().snapshot().id()
                                    + "; ttSeconds=" + saved.clock().seconds() + "; paused=" + saved.clock().snapshot().paused();
                            return output(c.getSource(), "ASTRA_CELESTIAL_STATUS " + diagnostic + clock
                                    + "; dimensions=" + referenceObservations.size());
                        }))
                        .then(Commands.literal("observe").then(Commands.argument("body", ResourceLocationArgument.id())
                                .suggests((ctx,builder) -> engine == null ? builder.buildFuture()
                                        : net.minecraft.commands.SharedSuggestionProvider.suggest(engine.definitions().bodies()
                                                .stream().map(body -> body.id()),builder))
                                .executes(c -> observe(c.getSource(), ResourceLocationArgument.getId(c, "body").toString(), null, null))))
                        .then(Commands.literal("surface").then(Commands.argument("body", ResourceLocationArgument.id())
                                .suggests((ctx,builder) -> engine == null ? builder.buildFuture()
                                        : net.minecraft.commands.SharedSuggestionProvider.suggest(engine.definitions().bodies()
                                                .stream().map(body -> body.id()),builder))
                                .then(Commands.argument("latitude", DoubleArgumentType.doubleArg(-90, 90))
                                        .then(Commands.argument("longitude", DoubleArgumentType.doubleArg(-180, 180))
                                                .executes(c -> observe(c.getSource(), ResourceLocationArgument.getId(c, "body").toString(),
                                                        DoubleArgumentType.getDouble(c, "latitude"), DoubleArgumentType.getDouble(c, "longitude")))))))
                        .then(Commands.literal("time").then(Commands.argument("seconds", DoubleArgumentType.doubleArg())
                                .executes(c -> {
                                    try {
                                        requireReady(); double seconds = DoubleArgumentType.getDouble(c, "seconds");
                                        engine.definitions().ephemeris().requireDate(seconds); saved.setSeconds(seconds); sample(c.getSource().getServer());
                                        active = true;
                                        diagnostic = "ready; model=JPL-DE430; hash=" + engine.definitions().hash();
                                        return output(c.getSource(), "ASTRA_CELESTIAL_TIME " + seconds);
                                    } catch (Exception e) { c.getSource().sendFailure(Component.translatable("ia.outreach.systems.time", String.valueOf(e.getMessage()))); return 0; }
                                })))
                        .then(Commands.literal("pause").then(Commands.argument("paused", BoolArgumentType.bool())
                                .executes(c -> {
                                    if (saved == null) return 0;
                                    saved.pause(BoolArgumentType.getBool(c, "paused"));
                                    return output(c.getSource(), "ASTRA_CELESTIAL_PAUSED " + saved.clock().snapshot().paused());
                                }))))
                .then(Commands.literal("progression").then(Commands.argument("tier", StringArgumentType.word())
                        .suggests((ctx,builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                java.util.Arrays.stream(Tier.values()).map(Enum::name),builder))
                        .executes(c -> {
                            try {
                                Tier tier = Tier.valueOf(StringArgumentType.getString(c, "tier"));
                                var catalog = ProgressionCatalog.STANDARD;
                                String families = catalog.families().stream().filter(v -> catalog.isVoltageEligible(v.id(), tier))
                                        .map(v -> v.id().symbol()).collect(java.util.stream.Collectors.joining(","));
                                return output(c.getSource(), "ASTRA_PROGRESSION tier=" + tier + " aerospace=" + tier.allowsAerospace()
                                        + " basicMaterials=" + tier.isBasicMaterialsTier() + " families=" + families
                                        + "; catalog query only; research and recipes not yet registered");
                            } catch (IllegalArgumentException e) { c.getSource().sendFailure(Component.translatable("ia.outreach.systems.unknown_tier")); return 0; }
                        }))));
    }
}
