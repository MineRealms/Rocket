package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.core.station.StationRegions;
import cn.minerealms.ImmersiveAstra.station.StationNetwork;
import net.minecraft.client.Minecraft;
import cn.minerealms.ImmersiveAstra.core.celestial.PlanetEnvironment;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;
import java.util.UUID;

/** Connection-local view supplied by the server; physical host coordinates never select a planet. */
@Mod.EventBusSubscriber(modid=IA.MODID,value=Dist.CLIENT)
public final class ClientStationScene {
    private record Frame(ResourceLocation dimension,UUID station,String body,boolean surface,Vec3 sun,
                         Vec3 earth,Vec3 moon,double sunRadius,Vec3 localBody,double localRadius,double groundLight) {}
    private static Frame previous,current;
    static net.minecraft.core.BlockPos arrayOrigin;
    static int arrayStart;
    static boolean arrayDrives;
    private static ResourceLocation host;
    private static int stationSlot=-1;
    private static long ticks,received;
    private ClientStationScene(){}

    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void seated(net.minecraftforge.client.event.RenderPlayerEvent.Pre event) {
        if (event.getEntity().getVehicle() instanceof cn.minerealms.ImmersiveAstra.freight.OrbitalFerry ferry
                && !ferry.freighter()) event.setCanceled(true);
    }

    public static void init(){StationNetwork.receiver(ClientStationScene::receive);}
    private static Vec3 vector(CompoundTag tag,String name){return new Vec3(tag.getDouble(name+"X"),tag.getDouble(name+"Y"),tag.getDouble(name+"Z"));}
    private static boolean finite(Vec3 v){return Double.isFinite(v.x)&&Double.isFinite(v.y)&&Double.isFinite(v.z);}
    private static void receive(CompoundTag packet){
        if (packet.contains("SolarBrightness",Tag.TAG_DOUBLE)) {
            PlanetEnvironment.acceptClient(packet.getString("Dimension"),packet.getDouble("SolarX"),
                    packet.getDouble("SolarY"),packet.getDouble("SolarZ"),packet.getDouble("SolarBrightness"),
                    new PlanetEnvironment.Disc(packet.getDouble("StarRadiusRad"),packet.getDouble("StarVisible"),
                            new org.hipparchus.geometry.euclidean.threed.Vector3D(packet.getDouble("ParentDirX"),
                                    packet.getDouble("ParentDirY"),packet.getDouble("ParentDirZ")),
                            packet.getDouble("ParentRadiusRad")));
        } else PlanetEnvironment.clearClient();
        cn.minerealms.ImmersiveAstra.space.SpaceFields.readStation(Minecraft.getInstance().level,packet);
        cn.minerealms.ImmersiveAstra.client.rocket.ElevatorClientMeshes.receive(packet);
        CompoundTag tag=packet.getCompound("View");
        ResourceLocation dimension=ResourceLocation.tryParse(packet.getString("Dimension"));
        host=ResourceLocation.tryParse(packet.getString("Host"));
        UUID station=packet.hasUUID("Current")?packet.getUUID("Current"):null;
        stationSlot=stationSlot(packet,station);
        arrayOrigin=station!=null && packet.contains("ArrayOrigin",Tag.TAG_LONG)
                ? net.minecraft.core.BlockPos.of(packet.getLong("ArrayOrigin")) : null;
        arrayStart=packet.getInt("ArrayStart");
        arrayDrives=packet.getBoolean("ArrayDrives");
        Vec3 sun=vector(tag,"Sun"),earth=vector(tag,"Earth"),moon=vector(tag,"Moon");
        double radius=tag.getDouble("SunRadius");
        if(dimension==null||!finite(sun)||!finite(earth)||!finite(moon)||sun.lengthSqr()<.99
                ||earth.lengthSqr()<1||moon.lengthSqr()<1||!Double.isFinite(radius)||radius<=0||radius>.1){clear();return;}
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
        previous=current!=null&&current.dimension.equals(next.dimension)&&(java.util.Objects.equals(current.station,next.station)
                || packet.getBoolean("InShuttle"))?current:next;
        current=next;received=ticks;
    }
    private static int stationSlot(CompoundTag packet,UUID station){
        if(station==null)return -1;
        if(packet.contains("CurrentSlot",Tag.TAG_INT))return packet.getInt("CurrentSlot");
        for(Tag tag:packet.getList("Stations",Tag.TAG_COMPOUND)){
            CompoundTag summary=(CompoundTag)tag;
            if(summary.hasUUID("Id")&&station.equals(summary.getUUID("Id")))return summary.getInt("Slot");
        }
        return -1;
    }
    private static void clear(){arrayOrigin=null;current=previous=null;}
    public static void resourcesReloaded(){clear();}
    private static boolean inCurrentRegion(){
        var player=Minecraft.getInstance().player;
        return player!=null&&stationSlot>=0&&StationRegions.slotAt(player.getX(),player.getZ())==stationSlot;
    }
    public static boolean canRender(Entity entity){
        var client=Minecraft.getInstance();
        if (entity==client.player||client.level==null||!client.level.dimension().location().equals(host)) return true;
        if (stationSlot < 0) return inPublicOrbit() && StationRegions.legacySlotAt(entity.getX(),entity.getZ()) < 0;
        return inCurrentRegion() && StationRegions.slotAt(entity.getX(),entity.getZ()) == stationSlot;
    }
    private static boolean inPublicOrbit() {
        var player = Minecraft.getInstance().player;
        return player != null && StationRegions.legacySlotAt(player.getX(),player.getZ()) < 0;
    }

    public static boolean active(){
        var level=Minecraft.getInstance().level;
        return current!=null&&level!=null&&current.dimension.equals(level.dimension().location())
                &&(!current.dimension.equals(host)||(stationSlot < 0 ? inPublicOrbit() : inCurrentRegion()))&&ticks-received<80;
    }
    public static boolean surface(){return active()&&current.surface;}
    public static String body(){return active()?current.body:"";}
    private static double blend(){return Math.min(1,Math.max(0,(ticks-received+Minecraft.getInstance().getFrameTime())/20d));}
    private static final Vec3 ASCENT_SUN=new Vec3(-.22,.88,.42).normalize();
    private static final Vec3 ASCENT_EARTH=new Vec3(0,-1.06144,0);
    private static long arrival=-1;
    static void arrivingFromEarth(){arrival=ticks;}
    private static double arrivalBlend(){
        if(arrival<0 || current.surface || !"earth".equals(current.body))return 1;
        double t=Math.min(1,(ticks-arrival+Minecraft.getInstance().getFrameTime())/150d);
        return t*t*(3-2*t);
    }
    public static Vector3f sun(){
        if(!active())return ASCENT_SUN.toVector3f();
        return ASCENT_SUN.lerp(previous.sun.lerp(current.sun,blend()).normalize(),arrivalBlend()).normalize().toVector3f();
    }
    public static Vector3f earth(){
        if(!active())return ASCENT_EARTH.toVector3f();
        return ASCENT_EARTH.lerp(previous.earth.lerp(current.earth,blend()),arrivalBlend()).toVector3f();
    }
    public static Vector3f moon(){return active()?previous.moon.lerp(current.moon,blend()).toVector3f():new Vector3f(0,1000,0);}
    public static double sunRadius(){return active()?current.sunRadius:.00465;}
    public static Vector3f localBody() {
        if (!active()) return new Vector3f(0, -2, 0);
        return (previous.body.equals(current.body)
                ? previous.localBody.lerp(current.localBody, blend()) : current.localBody).toVector3f();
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
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){if(event.phase==TickEvent.Phase.END&&!Minecraft.getInstance().isPaused())ticks++;}
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){PlanetEnvironment.clearClient();clear();host=null;stationSlot=-1;ticks=received=0;arrival=-1;}
}
