package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.core.celestial.EarthViewScale;
import cn.minerealms.ImmersiveAstra.core.celestial.PlanetEnvironment;
import cn.minerealms.ImmersiveAstra.core.celestial.SkySceneTimeline;
import cn.minerealms.ImmersiveAstra.core.celestial.SkySceneTimeline.Light;
import cn.minerealms.ImmersiveAstra.core.celestial.SkySceneTimeline.Scope;
import cn.minerealms.ImmersiveAstra.core.celestial.SkySceneTimeline.View;
import cn.minerealms.ImmersiveAstra.station.StationTrimPlan;
import cn.minerealms.ImmersiveAstra.station.StationTrimSnapshot;
import java.lang.ref.WeakReference;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.joml.Vector3f;

/** Shared optical state. Only an explicitly validated flight may transfer a view to another level. */
final class StationSky {
    private static final SkySceneTimeline sky = new SkySceneTimeline();
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);
    private static long ticks;
    private static StationTrimSnapshot trim;
    private static double sampledAt = Double.NaN;
    private static View cached;

    private StationSky() {}

    private static double now() { return (double)ticks + ClientStationScene.partialTick(); }

    private static Vector3D vector(CompoundTag tag, String key) {
        return new Vector3D(tag.getDouble(key+"X"), tag.getDouble(key+"Y"), tag.getDouble(key+"Z"));
    }

    private static Vector3D vector(Vector3f value) { return new Vector3D(value.x, value.y, value.z); }
    private static Vector3f render(Vector3D v) { return new Vector3f((float)v.getX(), (float)v.getY(), (float)v.getZ()); }
    private static boolean unit(Vector3D v) { return Math.abs(v.getNormSq()-1) < .01; }
    private static boolean body(Vector3D v) { return v.getNormSq() >= 1 && v.getNormSq() <= 1e30; }

    private static View readView(CompoundTag tag, Scope scope) {
        Vector3D sun = vector(tag,"Sun"), earth = vector(tag,"Earth"), moon = vector(tag,"Moon");
        double radius = tag.getDouble("SunRadius");
        double ground = tag.contains("GroundLight", Tag.TAG_DOUBLE) ? tag.getDouble("GroundLight")
                : Math.max(0, sun.getY()) * tag.getDouble("Light");
        if (scope.body().isBlank() || !unit(sun) || !body(earth) || !body(moon)
                || !(radius > 0 && radius <= .1) || !Double.isFinite(ground)) return null;
        Vector3D local = vector(tag,"LocalBody");
        double size = tag.getDouble("LocalRadius");
        if (scope.surface() || "earth".equals(scope.body()) || "moon".equals(scope.body()) || "luna".equals(scope.body())) {
            local = earth;
            size = 0;
        } else if (!body(local) || !(size >= 1 && size <= 1e12)) return null;
        return new View(sun.normalize(), earth, moon, radius, local, size, color(scope.body()),
                Math.max(0, Math.min(1, ground)));
    }

    private static Light readLight(CompoundTag packet) {
        if (!packet.contains("SolarBrightness", Tag.TAG_DOUBLE)) return null;
        Vector3D sun = vector(packet, "Solar"), parent = vector(packet, "ParentDir");
        double brightness = packet.getDouble("SolarBrightness"), radius = packet.getDouble("StarRadiusRad");
        double visibility = packet.getDouble("StarVisible"), size = packet.getDouble("ParentRadiusRad");
        if (!unit(sun) || !(brightness >= 0 && brightness <= 1) || !(radius > 0 && radius < 1.57)
                || !(visibility >= 0 && visibility <= 1) || !(size >= 0 && size < 1.57)
                || size > 0 && !unit(parent)) return null;
        return new Light(sun.normalize(), brightness, radius, visibility, size == 0 ? Vector3D.ZERO : parent.normalize(), size);
    }

    static void receive(CompoundTag packet) {
        var level = Minecraft.getInstance().level;
        var dimension = ResourceLocation.tryParse(packet.getString("Dimension"));
        var host = ResourceLocation.tryParse(packet.getString("Host"));
        if (level == null || !level.dimension().location().equals(dimension) || host == null) return;
        var tag = packet.getCompound("View");
        var station = packet.hasUUID("Current") ? packet.getUUID("Current") : null;
        String body = tag.getString("Body");
        Scope next = new Scope(dimension.toString(), station, body.substring(body.indexOf(':')+1),
                tag.getBoolean("Surface"), packet.getBoolean("InShuttle"), packet.getBoolean("InElevator"));
        View view = readView(tag, next);
        Light light = readLight(packet);
        if ((view == null && packet.contains("View")) || (light == null && packet.contains("SolarBrightness"))
                || !sky.acceptSequence(packet.getLong("SkySequence"))) return;

        // A station observation can arrive between vanilla's level replacement
        // and the first position packet. Adopt the validated target only once.
        if (world.get() != level) {
            if (sky.awaiting()) finish();
            else reset();
        }
        world = new WeakReference<>(level);
        double time = now();
        // A missing ephemeris is not an instruction to draw a different planet for one packet.
        // Let the last verified view expire on schedule, without extending its lease.
        if (view == null && active() && !next.elevator() && !sky.scope().elevator()
                && !level.dimension().equals(Level.OVERWORLD) && java.util.Objects.equals(station, sky.scope().station())) return;
        View displayed = null;
        if (view != null && next.earthOrbit() && !next.shuttle() && !sky.observed()
                && (sky.returning(time) || next.elevator() || station == null && EarthOrbitVisuals.orbit(level.dimension()))) {
            displayed = sample();
        } else if (view == null && sky.observed() && sky.scope().earthOrbit() && inRegion()
                && (next.elevator() || level.dimension().equals(Level.OVERWORLD))) {
            displayed = sample();
        }
        // Update side channels only after validating the packet, before exposing the new view.
        ClientStationScene.install(packet, host, station);
        updateTrim(packet, station != null && dimension.equals(host) && view != null);
        sky.observe(next, view, light, time, displayed);
        sampledAt = Double.NaN;
        publishLight(time);
    }

    private static void updateTrim(CompoundTag packet, boolean station) {
        var next = station && packet.contains("TrimOrigin", Tag.TAG_LONG) ? StationTrimSnapshot.read(packet) : null;
        if (next == null) { clearTrim(); return; }
        var origin = BlockPos.of(packet.getLong("TrimOrigin"));
        if (origin.equals(ClientStationScene.trimOrigin) && next.equals(trim)) return;
        ClientStationScene.trimPieces = StationTrimPlan.build(next);
        ClientStationScene.trimOrigin = origin;
        trim = next;
    }

    private static void clearTrim() {
        trim = null;
        ClientStationScene.trimOrigin = null;
        ClientStationScene.trimPieces = List.of();
    }

    private static void publishLight(double time) {
        Light value = inRegion() ? sky.light(time) : null;
        if (value == null) {
            PlanetEnvironment.clearClient();
            return;
        }
        var sun = value.sun();
        PlanetEnvironment.acceptClient(sky.scope().dimension(), sun.getX(), sun.getY(), sun.getZ(), value.brightness(),
                new PlanetEnvironment.Disc(value.radius(), value.visibility(), value.parent(), value.parentRadius()));
    }

    private static boolean inRegion() {
        var level = Minecraft.getInstance().level;
        return level != null && world.get() == level && ClientStationScene.inRegion(level.dimension().location());
    }

    static boolean active() { return sky.observed() && inRegion() && sky.fresh(ticks); }
    static boolean surface() { return active() && sky.scope().surface(); }
    static String body() { return active() ? sky.scope().body() : ""; }

    private static View ascent() {
        double altitude = ShaderpackBridge.altitude();
        Vector3D sun = vector(AtmosphereRenderer.ascentSunDirection(ClientStationScene.partialTick(), altitude)).normalize();
        double distance = EarthViewScale.earthDistanceRadii(1000d * EarthOrbitVisuals.altitudeKm(altitude));
        return View.ascent(sun, new Vector3D(0, -distance, 0));
    }

    /** Cache the full set of shader inputs at one fractional tick. Never cache a world or camera. */
    private static View sample() {
        double time = now();
        boolean observed = active();
        if (observed && time == sampledAt) return cached;
        if (!observed) {
            View fallback = ascent();
            return sky.returning(time) && inRegion() ? sky.sample(time, fallback) : fallback;
        }
        cached = sky.sample(time, null);
        sampledAt = time;
        return cached;
    }

    static Vector3f transitionalSun() { return sky.returning(now()) && inRegion() ? sun() : null; }
    static Vector3f transitionalEarth(Vector3f fallback) {
        return sky.returning(now()) && inRegion() && !EarthOrbitVisuals.ridingElevator() ? earth() : fallback;
    }

    static Vector3f sun() { return render(sample().sun()); }
    static Vector3f earth() { return render(sample().earth()); }
    static Vector3f moon() { return render(sample().moon()); }
    static double sunRadius() { return active() || sky.returning(now()) ? sample().sunRadius() : .00465; }
    static Vector3f localBody() { return active() ? render(sample().localBody()) : new Vector3f(0,-2,0); }
    static double localRadius() { return active() ? sample().localRadius() : 0; }
    static float groundLight() {
        if (active() || sky.returning(now()) && inRegion()) return (float)sample().groundLight();
        var level = Minecraft.getInstance().level;
        return level != null && EarthOrbitVisuals.supported(level.dimension()) ? .88f : 0;
    }

    static Vector3f localColor() {
        return active() ? render(sample().localColor()) : new Vector3f(.35f,.32f,.28f);
    }

    private static Vector3D color(String body) {
        return switch (body) {
            case "mars" -> new Vector3D(.53,.21,.095);
            case "venus" -> new Vector3D(.68,.48,.23);
            case "proxima_centauri_b" -> new Vector3D(.33,.21,.13);
            default -> new Vector3D(.35,.32,.28);
        };
    }

    static Vector3f surfaceAir() {
        if (!surface() || ShaderpackBridge.vacuum(Minecraft.getInstance().level.dimension())) return new Vector3f();
        return switch (body()) {
            case "mars" -> new Vector3f(.18f,.067f,.033f);
            case "venus" -> new Vector3f(.48f,.29f,.09f);
            default -> new Vector3f(.10f,.12f,.19f);
        };
    }

    static void begin(ResourceKey<Level> target) {
        View pending = active() && !sky.scope().earthOrbit() ? null : sample();
        if (pending != null && EarthOrbitVisuals.ridingElevator()) {
            pending = new View(pending.sun(), ascent().earth(), pending.moon(), pending.sunRadius(),
                    pending.localBody(), pending.localRadius(), pending.localColor(), pending.groundLight());
        }
        sky.begin(target.location().toString(), pending);
    }

    static void finish() {
        var level = Minecraft.getInstance().level;
        if (!sky.arrive(level == null ? null : level.dimension().location().toString(), now())) return;
        clearWorld();
        world = new WeakReference<>(level);
    }

    static void abort() { sky.abort(); }

    static void resourcesReloaded() {
        // Resource packs do not change the observer or invalidate the server's latest observation.
        if (!sky.awaiting() && world.get() != Minecraft.getInstance().level) reset();
        sampledAt = Double.NaN;
    }

    static void reset() {
        sky.clear();
        clearWorld();
    }

    private static void clearWorld() {
        world.clear();
        cached = null;
        sampledAt = Double.NaN;
        PlanetEnvironment.clearClient();
        clearTrim();
        ClientStationScene.clearRegion();
    }

    static void tick() {
        if (Minecraft.getInstance().isPaused()) return;
        ticks++;
        if (sky.awaiting()) return;
        if (world.get() != Minecraft.getInstance().level) {
            if (world.get() != null || sky.scope() != null || sky.returning(ticks)) reset();
            return;
        }
        if (sky.scope() == null) return;
        if (!sky.fresh(ticks)) {
            // Rejoin the moving ascent clock without keeping station geometry active.
            clearTrim();
            sky.expire(now(), inRegion());
            sampledAt = Double.NaN;
        }
        publishLight(now());
    }

    static void logout() {
        reset();
        sky.disconnect();
        ticks = 0;
    }
}
