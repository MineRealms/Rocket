package cn.minerealms.ImmersiveAstra.core.celestial;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Immutable SI definitions; provider dimension IDs enter only through explicit aliases. */
public final class CelestialDefinitions {
    public static final String RESOURCE = "data/immersiveastra/celestial/bodies.json";
    public enum Atmosphere { AIRLESS, TERRESTRIAL, THIN_CO2, DENSE_CO2, ASSUMED_TERRESTRIAL }

    public record Star(String id, double radius, double luminosity, boolean estimated, String source) {
        public Star {
            identifier(id); positive(radius, "star radius"); positive(luminosity, "luminosity");
            Objects.requireNonNull(source);
        }
    }

    public record AssumedOrbit(double semiMajorAxis, double period, double eccentricity, double inclination,
                               double node, double argument, double meanAnomaly, double rotationPeriod) {
        public AssumedOrbit {
            positive(semiMajorAxis, "semi major axis"); positive(period, "period");
            if (!Double.isFinite(eccentricity) || eccentricity < 0 || eccentricity >= 1
                    || !Double.isFinite(inclination) || inclination < 0 || inclination > Math.PI
                    || !Double.isFinite(node) || !Double.isFinite(argument) || !Double.isFinite(meanAnomaly)
                    || !Double.isFinite(rotationPeriod) || rotationPeriod == 0)
                throw new IllegalArgumentException("Invalid assumed orbital elements");
        }
        public double centralMu() { return 4 * Math.PI * Math.PI * Math.pow(semiMajorAxis, 3) / (period * period); }
    }

    public record Body(String id, String orekitName, String star, String parent, double radius,
                       double assumedMu, Atmosphere atmosphere, boolean estimated, String source,
                       AssumedOrbit assumedOrbit, List<String> aliases) {
        public Body {
            identifier(id); identifier(star); identifier(parent); positive(radius, "body radius");
            Objects.requireNonNull(orekitName); Objects.requireNonNull(atmosphere); Objects.requireNonNull(source);
            aliases = List.copyOf(aliases);
            aliases.forEach(CelestialDefinitions::identifier);
            if (orekitName.isEmpty()) {
                positive(assumedMu, "assumed GM");
                if (!estimated || assumedOrbit == null) throw new IllegalArgumentException("Unmarked assumed body");
            } else if (assumedOrbit != null) throw new IllegalArgumentException("Two ephemeris models for " + id);
        }
    }

    public record Ephemeris(String model, String resource, String sha256, double from, double until, String source) {
        public Ephemeris {
            if (!"JPL-DE430".equals(model) || resource == null || !resource.startsWith("data/immersiveastra/celestial/")
                    || resource.contains("..") || sha256 == null || !sha256.matches("[0-9a-f]{64}")
                    || !Double.isFinite(from) || !Double.isFinite(until) || from >= until || source == null)
                throw new IllegalArgumentException("Invalid ephemeris descriptor");
        }
        public void requireDate(double seconds) {
            if (!Double.isFinite(seconds) || seconds < from || seconds >= until)
                throw new IllegalArgumentException("Date outside " + model + " validity: " + seconds + " s from J2000 TT");
        }
    }

    private final Ephemeris ephemeris;
    private final Map<String, Star> stars;
    private final Map<String, Body> bodies;
    private final Map<String, Body> aliases;
    private final String hash;

    private CelestialDefinitions(JsonObject root, String hash) {
        if (root.get("schema").getAsInt() != 1) throw new IllegalArgumentException("Unsupported celestial schema");
        JsonObject e = root.getAsJsonObject("ephemeris");
        ephemeris = new Ephemeris(string(e, "model"), string(e, "resource"), string(e, "sha256"),
                date(string(e, "valid_from_tt")), date(string(e, "valid_until_tt")), string(e, "source"));
        var starMap = new LinkedHashMap<String, Star>();
        for (var element : root.getAsJsonArray("stars")) {
            JsonObject s = element.getAsJsonObject();
            Star star = new Star(string(s, "id"), number(s, "radius_m"), number(s, "luminosity_w"),
                    s.get("estimated").getAsBoolean(), string(s, "source"));
            if (starMap.putIfAbsent(star.id(), star) != null) throw new IllegalArgumentException("Duplicate star");
        }
        var bodyMap = new LinkedHashMap<String, Body>();
        var aliasMap = new LinkedHashMap<String, Body>();
        for (var element : root.getAsJsonArray("bodies")) {
            JsonObject b = element.getAsJsonObject();
            AssumedOrbit orbit = null;
            if (b.has("assumed_orbit")) {
                JsonObject o = b.getAsJsonObject("assumed_orbit");
                orbit = new AssumedOrbit(number(o, "semi_major_axis_m"), number(o, "period_s"), number(o, "eccentricity"),
                        radians(o, "inclination_deg"), radians(o, "node_deg"), radians(o, "argument_of_periapsis_deg"),
                        radians(o, "mean_anomaly_j2000_deg"), number(o, "rotation_period_s"));
            }
            var names = new java.util.ArrayList<String>();
            for (var name : b.getAsJsonArray("aliases")) names.add(name.getAsString());
            Body body = new Body(string(b, "id"), string(b, "orekit_name"), string(b, "star"), string(b, "parent"),
                    number(b, "radius_m"), b.has("mu_m3_s2") ? number(b, "mu_m3_s2") : 0,
                    Atmosphere.valueOf(string(b, "atmosphere")), b.get("estimated").getAsBoolean(),
                    string(b, "source"), orbit, names);
            if (!starMap.containsKey(body.star()) || bodyMap.putIfAbsent(body.id(), body) != null)
                throw new IllegalArgumentException("Unknown star or duplicate body " + body.id());
            for (String name : java.util.stream.Stream.concat(java.util.stream.Stream.of(body.id()), names.stream()).toList())
                if (aliasMap.putIfAbsent(name, body) != null) throw new IllegalArgumentException("Duplicate alias " + name);
        }
        if (bodyMap.isEmpty() || bodyMap.size() > 64 || starMap.isEmpty() || starMap.size() > 8)
            throw new IllegalArgumentException("Celestial catalog size out of range");
        for (Body body : bodyMap.values()) {
            if (!starMap.containsKey(body.parent()) && !bodyMap.containsKey(body.parent()))
                throw new IllegalArgumentException("Unknown parent for " + body.id());
            var visited = new java.util.HashSet<String>();
            Body next = body;
            while (next != null) {
                if (!visited.add(next.id())) throw new IllegalArgumentException("Cyclic body ancestry");
                next = bodyMap.get(next.parent());
            }
        }
        stars = java.util.Collections.unmodifiableMap(starMap);
        bodies = java.util.Collections.unmodifiableMap(bodyMap);
        aliases = Map.copyOf(aliasMap);
        this.hash = hash;
    }

    public static CelestialDefinitions bundled() throws IOException {
        try (InputStream input = CelestialDefinitions.class.getClassLoader().getResourceAsStream(RESOURCE)) {
            if (input == null) throw new IOException("Missing " + RESOURCE);
            return load(input);
        }
    }

    public static CelestialDefinitions load(InputStream input) throws IOException {
        byte[] bytes = input.readNBytes(131073);
        if (bytes.length > 131072) throw new IOException("Celestial catalog exceeds 128 KiB");
        return new CelestialDefinitions(JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject(),
                sha256(bytes));
    }

    public Body body(String id) {
        Body body = aliases.get(id);
        if (body == null) throw new IllegalArgumentException("No celestial model for " + id);
        return body;
    }
    public Star star(String id) { return Objects.requireNonNull(stars.get(id), "Unknown star " + id); }
    public List<Body> bodies() { return List.copyOf(bodies.values()); }
    public Ephemeris ephemeris() { return ephemeris; }
    public String hash() { return hash; }

    static String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    static void positive(double value, String name) {
        if (!Double.isFinite(value) || value <= 0) throw new IllegalArgumentException("Invalid " + name);
    }
    private static void identifier(String value) {
        if (value == null || !value.matches("[a-z0-9_.:/-]{1,128}")) throw new IllegalArgumentException("Invalid celestial id");
    }
    private static String string(JsonObject o, String key) { return o.get(key).getAsString(); }
    private static double number(JsonObject o, String key) { return o.get(key).getAsDouble(); }
    private static double radians(JsonObject o, String key) { return Math.toRadians(number(o, key)); }
    private static double date(String tt) {
        return new AbsoluteDate(tt, TimeScalesFactory.getTT()).durationFrom(AbsoluteDate.J2000_EPOCH);
    }
}
