package cn.minerealms.ImmersiveAstra.core.celestial;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import org.hipparchus.geometry.euclidean.threed.Rotation;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Public, side-independent environment API. Distances are SI and epochs are seconds TT from J2000. */
public final class PlanetEnvironment {
    private PlanetEnvironment() {}
    private static final double TAU = Math.PI * 2;
    private static final String RESOURCE = "/data/immersiveastra/celestial/environments.json";

    /** -1 denotes an unknown pressure or dipole field. A trace gas is not necessarily collectible. */
    public record Profile(String body, double spinHours, double yearDays, double fieldNanoTesla,
                          double pressurePa, Map<String,Double> gases, double transmission, int sky, int fog,
                          int sun, float ambient, float exposure, String anchor, double orbitKm,
                          double periodDays, double phaseDeg, double tiltDeg, boolean orbital, boolean estimated) {
        public Profile {
            gases = Collections.unmodifiableMap(new TreeMap<>(gases));
            if (body == null || body.isBlank() || !Double.isFinite(spinHours) || spinHours == 0
                    || !(yearDays>0) || !Double.isFinite(yearDays) || !(ambient>=0 && ambient<=.5)
                    || !(exposure>0 && exposure<=4) || !(transmission>=0 && transmission<=1)
                    || !Double.isFinite(pressurePa) || pressurePa<0 && pressurePa!=-1
                    || !Double.isFinite(fieldNanoTesla) || fieldNanoTesla<0 && fieldNanoTesla!=-1
                    || ((sky|fog|sun) & 0xff000000)!=0
                    || !Double.isFinite(orbitKm+periodDays+phaseDeg+tiltDeg)
                    || anchor!=null && !"Pluto".equals(anchor) && !(orbitKm>0 && periodDays>0)
                    || gases.values().stream().anyMatch(x -> !(x>0 && x<=1))
                    || gases.keySet().stream().anyMatch(k -> !k.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
                    || gases.values().stream().mapToDouble(Double::doubleValue).sum()>1.000001)
                throw new IllegalArgumentException("Invalid planetary environment "+body);
        }
        public double radiansPerSecond() { return TAU / (3600 * spinHours); }
        /** Mean solar day, not sidereal period. Infinity for a synchronously locked star-facing surface. */
        public double solarDayHours() {
            double rate=1/spinHours - 1/(24*yearDays);
            return Math.abs(rate)<1e-12 ? Double.POSITIVE_INFINITY : 1/Math.abs(rate);
        }
        public String system() {
            if ("barnard".equals(anchor)) return "barnard";
            return body.equals("proxima_centauri_b") ? "proxima_centauri" : "sun";
        }
    }

    public record Sample(Profile profile, CelestialObservation light, Vector3D positionFromStar,
                         Vector3D parentDirection, double parentAngularRadius) {
        public double surfaceWattsPerSquareMetre() { return watts(Vector3D.PLUS_J,1,1,1); }
        public double watts(Vector3D normal,double area,double efficiency,double visibility) {
            if (!(visibility>=0 && visibility<=1)) throw new IllegalArgumentException("Invalid local visibility");
            return SolarPower.watts(light,normal,area,efficiency,profile.transmission()*visibility);
        }
        /** Redstone has only 16 bins. Map physical irradiance logarithmically without the visual night floor. */
        public int detector(int skyLight,boolean inverted) {
            double direct=Math.min(1,Math.log1p(surfaceWattsPerSquareMetre())/Math.log1p(1000));
            int value=(int)Math.round(Math.max(0,Math.min(15,skyLight))*direct);
            return inverted?15-value:value;
        }
        public double skyBrightness() {
            double height = light.starDirection().getY();
            double twilight = Math.max(0, Math.min(1,(height+.13)/.29));
            double flux = light.irradiance()*profile.transmission()/1361;
            // Compress the visible range only. Never credit this floor to a photovoltaic array.
            double shoulder = .34+.66*(1-Math.exp(-profile.exposure()*Math.pow(flux,.29)*2));
            return twilight*twilight*(3-2*twilight)*shoulder*Math.sqrt(light.visibleFraction());
        }
        /** Vector in metres in the common inertial system. Different stars have unrelated origins. */
        public Vector3D relativeTo(Sample other) {
            if (!light.starId().equals(other.light.starId()) || light.seconds()!=other.light.seconds())
                throw new IllegalArgumentException("Incompatible reference frames or epochs");
            return positionFromStar.subtract(other.positionFromStar);
        }
    }

    private static final Map<String,Profile> PROFILES = load();
    private static Map<String,Profile> load() {
        try (var stream=Objects.requireNonNull(PlanetEnvironment.class.getResourceAsStream(RESOURCE));
             var reader=new InputStreamReader(stream,StandardCharsets.UTF_8)) {
            var root=JsonParser.parseReader(reader).getAsJsonObject();
            if (root.get("schema").getAsInt()!=1) throw new IOException("Environment schema");
            Map<String,Profile> result=new LinkedHashMap<>();
            var gson=new Gson();
            for (var e:root.getAsJsonObject("dimensions").entrySet()) {
                if (!e.getKey().matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new IOException(e.getKey());
                result.put(e.getKey(),gson.fromJson(e.getValue(),Profile.class));
            }
            return Collections.unmodifiableMap(result);
        } catch (IOException ex) { throw new UncheckedIOException(ex); }
    }
    public static Map<String,Profile> profiles() { return PROFILES; }
    public static Profile profile(String id) { return PROFILES.get(id); }

    private static Vector3D pole(double ra, double dec) {
        return new Vector3D(Math.toRadians(ra),Math.toRadians(dec));
    }
    private static Vector3D equatorial(Vector3D north,double angle) {
        var x=Vector3D.crossProduct(Vector3D.PLUS_K,north).normalize();
        return new Vector3D(Math.cos(angle),x,Math.sin(angle),Vector3D.crossProduct(north,x));
    }
    /** Reference meridian for a flat Minecraft level. Other observers can pass geographic radians. */
    public static Sample sample(CelestialEngine engine, String id, double tt) {
        return sample(engine,id,tt,0,0);
    }
    public static Sample sample(CelestialEngine engine, String id, double tt, double latitude, double longitude) {
        return sample(engine, id, tt, latitude, longitude, Double.NaN);
    }

    /** Use the gameplay calendar for local sunrise while retaining the ephemeris epoch for orbital geometry. */
    public static Sample sampleAtDayTime(CelestialEngine engine, String id, double tt, long dayTime) {
        Profile profile = profile(id);
        if (profile == null || profile.orbital() || !Double.isFinite(profile.solarDayHours())) return sample(engine, id, tt);
        double progress = Math.floorMod(dayTime, PlanetDayCycle.DAY_LENGTH) / (double) PlanetDayCycle.DAY_LENGTH;
        double hourAngle = (.25 - progress) * TAU * Math.signum(profile.spinHours());
        return sample(engine, id, tt, 0, 0, hourAngle);
    }

    private static Sample sample(CelestialEngine engine, String id, double tt, double latitude, double longitude,
                                 double hourAngle) {
        Profile p=profile(id);
        if (p==null || !Double.isFinite(latitude+longitude) || Math.abs(latitude)>Math.PI/2)
            throw new IllegalArgumentException("Invalid planetary observer "+id);
        engine.definitions().ephemeris().requireDate(tt);
        if (p.anchor()==null) {
            Vector3D pos=engine.position(id,tt);
            if (p.system().equals("sun")) pos=engine.solarCenter(engine.definitions().body(id).orekitName(),tt);
            if (Double.isFinite(hourAngle)) {
                var direction = engine.bodyFixedToInertial(id, tt).applyInverseTo(pos.negate());
                longitude = Math.atan2(direction.getY(), direction.getX()) - hourAngle;
            }
            var observer=engine.surfaceObserver(id,tt,latitude,longitude,1);
            var sky=engine.observe(tt,observer);
            if (p.body().equals("moon")) {
                var earth=engine.solarCenter("Earth",tt).subtract(pos).subtract(observer.position());
                return new Sample(p,sky,pos,observer.inertialToLocal().applyTo(earth.normalize()),
                        Math.asin(6371000/earth.getNorm()));
            }
            return new Sample(p,sky,pos,Vector3D.ZERO,0);
        }
        var aligned = align(engine, p, tt, latitude, longitude, hourAngle);
        var position = aligned.position();
        var delta = aligned.fromParent();
        var basis = aligned.basis();
        boolean barnard=p.anchor().equals("barnard");
        double distance=position.getNorm();
        var dir=basis.applyTo(position.negate().normalize()).normalize();
        double radius=Math.asin((barnard ? 136000000 : 695700000)/distance);
        double parentRadius=parentRadius(p);
        double disc=parentRadius>0 ? Math.asin(parentRadius/delta.getNorm()) : 0;
        Vector3D parent=disc>0 ? basis.applyTo(delta.negate().normalize()) : Vector3D.ZERO;
        double visibility=disc>0 ? CelestialEngine.visibleDiscFraction(radius,disc,Vector3D.angle(dir,parent)) : 1;
        // A surface has a horizon; an orbital platform can see below its local horizontal.
        if (!p.orbital()) {
            double x=Math.max(-1,Math.min(1,Math.asin(Math.max(-1,Math.min(1,dir.getY())))/radius));
            visibility*=.5+(Math.asin(x)+x*Math.sqrt(1-x*x))/Math.PI;
        }
        double watts=3.828e26*(barnard?.0035:1)/(4*Math.PI*distance*distance);
        var light=new CelestialObservation("immersiveastra:"+p.body(),p.system(),tt,dir,distance,radius,
                watts,Math.max(0,Math.min(1,visibility)),p.orbital() && disc>0?disc:Math.PI/2,true);
        return new Sample(p,light,position,parent,disc);
    }

    record Alignment(Vector3D position, Vector3D fromParent, Vector3D up, Rotation basis) {}

    static double parentRadius(Profile profile) {
        return switch (profile.anchor()) {
            case "Jupiter" -> 69_911_000;
            case "Saturn" -> 58_232_000;
            default -> 0;
        };
    }

    static Alignment align(CelestialEngine engine, Profile p, double tt, double latitude, double longitude) {
        return align(engine, p, tt, latitude, longitude, Double.NaN);
    }

    private static Alignment align(CelestialEngine engine, Profile p, double tt, double latitude, double longitude,
                                   double hourAngle) {
        boolean jupiter=p.anchor().equals("Jupiter"), saturn=p.anchor().equals("Saturn");
        boolean barnard=p.anchor().equals("barnard");
        Vector3D north=jupiter ? pole(268.1,64.5) : saturn ? pole(40.6,83.5)
                : p.anchor().equals("Pluto") ? pole(312.993,6.163) : pole(270,66.5607-p.tiltDeg());
        Vector3D center=barnard ? Vector3D.ZERO : engine.solarCenter(p.anchor(),tt);
        double phase=Math.toRadians(p.phaseDeg());
        double orbit=phase+(p.periodDays()==0?0:TAU*tt/(p.periodDays()*86400));
        Vector3D delta=equatorial(north,orbit).scalarMultiply(p.orbitKm()*1000);
        Vector3D position=center.add(delta);
        double angle=longitude+phase+p.radiansPerSecond()*tt;
        if (jupiter || saturn) angle=longitude+orbit+(p.orbital()?0:Math.PI);
        if (Double.isFinite(hourAngle)) {
            var x = equatorial(north, 0);
            var y = Vector3D.crossProduct(north, x);
            angle = Math.atan2(-position.dotProduct(y), -position.dotProduct(x)) - hourAngle;
        }
        var horizontal=equatorial(north,angle);
        var east=Vector3D.crossProduct(north,horizontal).normalize();
        var up=new Vector3D(Math.cos(latitude),horizontal,Math.sin(latitude),north);
        var basis=ObserverFrame.basis(east,up,Vector3D.crossProduct(east,up));
        return new Alignment(position,delta,up,basis);
    }

    public record Disc(double sunRadius, double visibility, Vector3D parentDirection, double parentRadius) {}
    private record ClientLight(String id,Vector3D direction,double brightness,Disc disc) {}
    public static Disc clientDisc(String id) {
        var state=client;
        return state!=null && state.id().equals(id)?state.disc():null;
    }
    private static volatile ClientLight client;
    public static void clearClient() { client=null; }
    public static void acceptClient(String id,double x,double y,double z,double brightness) {
        acceptClient(id,x,y,z,brightness,null);
    }
    public static void acceptClient(String id,double x,double y,double z,double brightness,Disc disc) {
        if (disc!=null && (!(disc.sunRadius()>0 && disc.sunRadius()<1.57)
                || !(disc.visibility()>=0 && disc.visibility()<=1)
                || !(disc.parentRadius()>=0 && disc.parentRadius()<1.57)
                || disc.parentDirection()==null || disc.parentDirection().isNaN() || disc.parentDirection().isInfinite()
                || disc.parentRadius()>0 && Math.abs(disc.parentDirection().getNorm()-1)>1e-4)) disc=null;
        double norm=x*x+y*y+z*z;
        if (profile(id)==null || !(norm>.99 && norm<1.01) || !(brightness>=0 && brightness<=1)) {
            clearClient(); return;
        }
        client=new ClientLight(id,new Vector3D(x,y,z).normalize(),brightness,disc);
    }
    public static Vector3D clientSun(String id) {
        var state=client;
        return state!=null && state.id().equals(id)?state.direction():null;
    }
    public static double daylight(String id,long gameTime) {
        var state=client;
        return state!=null && state.id().equals(id)?state.brightness():.5;
    }
}
