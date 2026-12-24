package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.Astra;


import net.minecraft.client.Minecraft;
import cn.minerealms.ImmersiveAstra.station.StationTrimPlan;
import cn.minerealms.ImmersiveAstra.station.StationTrimSnapshot;
import net.minecraft.core.BlockPos;
import cn.minerealms.ImmersiveAstra.core.celestial.PlanetEnvironment;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import cn.minerealms.ImmersiveAstra.core.station.StationRegions;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.joml.Vector3f;
import java.util.List;
import java.util.UUID;

/** Connection-local view supplied by the server; physical host coordinates never select a planet. */
@EventBusSubscriber(modid=Astra.MOD_ID,value=Dist.CLIENT)
public final class ClientStationScene {
    private record Frame(ResourceLocation dimension,UUID station,String body,boolean surface,Vec3 sun,
                         Vec3 earth,Vec3 moon,double sunRadius,Vec3 localBody,double localRadius,double groundLight) {}
    private static Frame previous,current;
    private static StationTrimSnapshot trimSnapshot;
    static BlockPos trimOrigin;
    static List<StationTrimPlan.Piece> trimPieces = List.of();
    private static ResourceLocation host;
    private static StationRegions.Area area;
    private static long ticks,received;
    private static final cn.minerealms.ImmersiveAstra.core.celestial.SunObservationBlend elevatorSun =
            new cn.minerealms.ImmersiveAstra.core.celestial.SunObservationBlend();
    private static boolean sunObserved;
    private static double sunReceived;
    private ClientStationScene(){}

    @SubscribeEvent(priority=net.neoforged.bus.api.EventPriority.HIGHEST)
    public static void seated(net.neoforged.neoforge.client.event.RenderPlayerEvent.Pre event) {
        if (event.getEntity().getVehicle() instanceof cn.minerealms.ImmersiveAstra.freight.OrbitalFerry ferry
                && !ferry.freighter()) event.setCanceled(true);
    }


    private static Vec3 vector(CompoundTag tag,String name){return new Vec3(tag.getDouble(name+"X"),tag.getDouble(name+"Y"),tag.getDouble(name+"Z"));}
    private static boolean finite(Vec3 v){return Double.isFinite(v.x)&&Double.isFinite(v.y)&&Double.isFinite(v.z);}
    public static void receive(CompoundTag packet){
        if (packet.contains("SolarBrightness",Tag.TAG_DOUBLE)) {
            PlanetEnvironment.acceptClient(packet.getString("Dimension"),packet.getDouble("SolarX"),
                    packet.getDouble("SolarY"),packet.getDouble("SolarZ"),packet.getDouble("SolarBrightness"),
                    new PlanetEnvironment.Disc(packet.getDouble("StarRadiusRad"),packet.getDouble("StarVisible"),
                            new org.hipparchus.geometry.euclidean.threed.Vector3D(packet.getDouble("ParentDirX"),
                                    packet.getDouble("ParentDirY"),packet.getDouble("ParentDirZ")),
                            packet.getDouble("ParentRadiusRad")));
        } else PlanetEnvironment.clearClient();

        CompoundTag tag=packet.getCompound("View");
        ResourceLocation dimension=ResourceLocation.tryParse(packet.getString("Dimension"));
        host=ResourceLocation.tryParse(packet.getString("Host"));
        UUID station=packet.hasUUID("Current")?packet.getUUID("Current"):null;
        area = station == null || !packet.contains("CurrentX",Tag.TAG_INT) || !packet.contains("CurrentZ",Tag.TAG_INT)
                ? null : new StationRegions.Area(packet.getInt("CurrentX"),packet.getInt("CurrentZ"));

        Vec3 sun=vector(tag,"Sun"),earth=vector(tag,"Earth"),moon=vector(tag,"Moon");
        double radius=tag.getDouble("SunRadius");
        if(dimension==null||!finite(sun)||!finite(earth)||!finite(moon)||sun.lengthSqr()<.99
                ||earth.lengthSqr()<1||moon.lengthSqr()<1||!Double.isFinite(radius)||radius<=0||radius>.1){
            acceptElevatorSun(null);
            clear();
            return;
        }
        Vec3 localBody = vector(tag, "LocalBody");
        double localRadius = tag.getDouble("LocalRadius");
        if (!finite(localBody) || localBody.lengthSqr() < 1 || !Double.isFinite(localRadius) || localRadius < 1) {
            localBody = new Vec3(0, -2, 0);
            localRadius = 0;
        }
        String body = tag.getString("Body");
        int separator = body.indexOf(':');
        double groundLight=tag.contains("GroundLight",Tag.TAG_DOUBLE)?tag.getDouble("GroundLight"):Math.max(0,sun.y)*tag.getDouble("Light");
        if(!Double.isFinite(groundLight)){clear();return;}
        Frame next=new Frame(dimension,station,body.substring(separator+1),tag.getBoolean("Surface"),
                sun.normalize(),earth,moon,radius,localBody,localRadius,Math.max(0,Math.min(1,groundLight)));
        if ("earth".equals(next.body)) acceptElevatorSun(next.sun);
        else elevatorSun.clear();
        previous=current!=null&&current.dimension.equals(next.dimension)&&(java.util.Objects.equals(current.station,next.station)
                || packet.getBoolean("InShuttle"))?current:next;
        updateTrim(packet, next);
        current=next;received=ticks;
    }
    private static void updateTrim(CompoundTag packet, Frame next) {
        if (next.station == null || !next.dimension.equals(host) || !packet.contains("TrimOrigin", Tag.TAG_LONG)) {
            clearTrim();
            return;
        }
        var snapshot = StationTrimSnapshot.read(packet);
        if (snapshot == null) {
            clearTrim();
            return;
        }
        var origin = BlockPos.of(packet.getLong("TrimOrigin"));
        if (current != null && next.station.equals(current.station) && next.dimension.equals(current.dimension)
                && origin.equals(trimOrigin) && snapshot.equals(trimSnapshot)) return;
        trimPieces = StationTrimPlan.build(snapshot);
        trimOrigin = origin;
        trimSnapshot = snapshot;
    }
    private static void clearTrim() {
        trimOrigin = null;
        trimSnapshot = null;
        trimPieces = List.of();
    }
    private static void clear(){clearTrim();current=previous=null; area=null;}
    public static void resourcesReloaded(){elevatorSun.clear();clear();}

    private static boolean ridingElevator() {
        var player = Minecraft.getInstance().player;
        return player != null && player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity;
    }
    private static double sunTime() { return ticks + Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false); }
    private static void acceptElevatorSun(Vec3 observation) {
        boolean riding = ridingElevator();
        double now = sunTime();
        if (now - sunReceived >= 80) elevatorSun.clear();
        if (!elevatorSun.active() && (!riding || observation == null)) return;
        if (!riding && observation == null) return;
        Vector3f fallback = AtmosphereRenderer.ascentSunDirection((float)(now-ticks),
                riding ? EarthOrbitVisuals.elevatorAscentCoordinate() :
                        cn.minerealms.ImmersiveAstra.client.flight.ClientFlightState.transitionAltitude());
        Vector3f displayed = !elevatorSun.active() && active() ? sun() : fallback;
        var initial = new org.hipparchus.geometry.euclidean.threed.Vector3D(displayed.x, displayed.y, displayed.z);
        var unobserved = new org.hipparchus.geometry.euclidean.threed.Vector3D(fallback.x, fallback.y, fallback.z);
        var target = observation == null ? unobserved :
                new org.hipparchus.geometry.euclidean.threed.Vector3D(observation.x, observation.y, observation.z);
        boolean observed = observation != null;
        // Preserve the displayed direction if a dimension packet arrives during this blend.
        elevatorSun.observe(initial, target, now, observed != sunObserved);
        sunObserved = observed;
        sunReceived = now;
    }
    public static Vector3f elevatorSun() {
        if (!elevatorSun.active() || !ridingElevator() || sunTime()-sunReceived >= 80) return null;
        var value = elevatorSun.sample(sunTime());
        return new Vector3f((float)value.getX(),(float)value.getY(),(float)value.getZ());
    }
    private static Vector3f observedElevatorSun() {
        if (!elevatorSun.active() || !active() || !"earth".equals(current.body)) return null;
        var value = elevatorSun.sample(sunTime());
        return new Vector3f((float)value.getX(),(float)value.getY(),(float)value.getZ());
    }
    public static boolean active(){
        var client=Minecraft.getInstance();
        return current!=null&&client.level!=null&&current.dimension.equals(client.level.dimension().location())
                && (area == null || !current.dimension.equals(host) || client.player != null
                    && area.contains(client.player.getX(),client.player.getZ())) && ticks-received<80;
    }
    public static boolean surface(){return active()&&current.surface;}
    public static String body(){return active()?current.body:"";}
    private static Vec3 interpolate(Vec3 from, Vec3 to, double fraction) {
        var value = cn.minerealms.ImmersiveAstra.core.celestial.SkyInterpolation.body(
                new org.hipparchus.geometry.euclidean.threed.Vector3D(from.x, from.y, from.z),
                new org.hipparchus.geometry.euclidean.threed.Vector3D(to.x, to.y, to.z), fraction);
        return new Vec3(value.getX(), value.getY(), value.getZ());
    }
    private static double blend(){return Math.min(1,Math.max(0,(ticks-received+Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false))/20d));}
    public static Vector3f sun(){
        Vector3f elevator = observedElevatorSun();
        if (elevator != null) return elevator;
        return active()?interpolate(previous.sun,current.sun,blend()).normalize().toVector3f():new Vector3f(0,1,0);
    }
    public static Vector3f earth(){return active()?interpolate(previous.earth,current.earth,blend()).toVector3f():new Vector3f(0,-1.063f,0);}
    public static Vector3f moon(){return active()?interpolate(previous.moon,current.moon,blend()).toVector3f():new Vector3f(0,1000,0);}
    public static double sunRadius(){return active()?current.sunRadius:.00465;}
    public static Vector3f localBody() {
        if (!active()) return new Vector3f(0, -2, 0);
        return (previous.body.equals(current.body)
                ? interpolate(previous.localBody,current.localBody,blend()) : current.localBody).toVector3f();
    }
    public static double localRadius() {
        return !active() || surface() || body().equals("earth") || body().equals("moon") || body().equals("luna")
                ? 0 : current.localRadius;
    }
    public static Vector3f localColor() {
        return switch (body()) {
            case "mars" -> new Vector3f(.53f,.21f,.095f);
            case "venus" -> new Vector3f(.68f,.48f,.23f);
            case "proxima_centauri_b" -> new Vector3f(.33f,.21f,.13f);
            default -> new Vector3f(.35f,.32f,.28f);
        };
    }
    public static Vector3f surfaceAir() {
        if (!surface() || ShaderpackBridge.vacuum(Minecraft.getInstance().level.dimension())) return new Vector3f();
        return switch (body()) {
            case "mars" -> new Vector3f(.18f,.067f,.033f);
            case "venus" -> new Vector3f(.48f,.29f,.09f);
            default -> new Vector3f(.10f,.12f,.19f);
        };
    }
    public static float groundLight(){
        return active()?(float)net.minecraft.util.Mth.lerp(blend(),previous.groundLight,current.groundLight):0;
    }
    @SubscribeEvent public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        if (!Minecraft.getInstance().isPaused()) {
            ticks++;
            if (trimOrigin != null && !active()) clearTrim();
        }
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){PlanetEnvironment.clearClient();elevatorSun.clear();clear();cn.minerealms.ImmersiveAstra.platform.neo.IntegrationService.clearClient();ticks=received=0;}
}
