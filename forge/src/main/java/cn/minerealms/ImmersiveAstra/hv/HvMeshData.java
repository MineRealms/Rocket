package cn.minerealms.ImmersiveAstra.hv;

import com.google.gson.*;
import cn.minerealms.ImmersiveAstra.launch.physics.LaunchCollisions;
import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Shared part origins ensure geometry, moving collision and separation use the same frame. */
public final class HvMeshData {
    public record Part(String id,Vec3 origin,int bit,boolean collision){}
    private static final Map<HvVehicle,List<Part>> PARTS=new EnumMap<>(HvVehicle.class);
    private static final Map<HvVehicle,JsonObject> HARDPOINTS=new EnumMap<>(HvVehicle.class);
    static {
        for(HvVehicle vehicle:HvVehicle.values()){
            String resource="/assets/immersiveastra/spacecraft/"+vehicle.assetDirectory+"/manifest.json";
            try(var stream=HvMeshData.class.getResourceAsStream(resource);var reader=new InputStreamReader(Objects.requireNonNull(stream,resource),StandardCharsets.UTF_8)){
                JsonObject root=JsonParser.parseReader(reader).getAsJsonObject();List<Part> list=new ArrayList<>();int bit=1;
                for(JsonElement e:root.getAsJsonArray("parts")){
                    JsonObject p=e.getAsJsonObject();var o=p.getAsJsonArray("origin_minecraft");String id=p.get("id").getAsString();boolean rocket=isRocketPart(vehicle,id);
                    list.add(new Part(id,new Vec3(o.get(0).getAsDouble(),o.get(1).getAsDouble(),o.get(2).getAsDouble()),rocket?bit:0,!id.contains("parachute")||id.endsWith("_cover")));if(rocket)bit<<=1;
                }
                PARTS.put(vehicle,List.copyOf(list));
                HARDPOINTS.put(vehicle,root.getAsJsonObject("hardpoints"));
            }catch(Exception error){throw new IllegalStateException("Invalid authored HV manifest: "+resource,error);}
        }
    }
    private HvMeshData(){}
    public static List<Part> parts(HvVehicle vehicle){return PARTS.get(vehicle);}
    public static Vec3 hardpoint(HvVehicle vehicle,String group,String name){
        var point=HARDPOINTS.get(vehicle).getAsJsonObject(group).getAsJsonArray(name);
        return new Vec3(point.get(0).getAsDouble(),point.get(1).getAsDouble(),point.get(2).getAsDouble());
    }
    public static boolean isRocketPart(HvVehicle vehicle, String id) {
        return id.startsWith(vehicle.partPrefix())
                && !isNoseCover(id);
    }

    public static boolean isNoseCover(String id) { return id.equals("c20_return_cover"); }

    public static boolean visible(HvRocketEntity entity, String id, int bit) {
        if (isNoseCover(id)) return (entity.parts() & 32) != 0;
        return bit != 0 && (entity.parts() & bit) != 0;
    }

    public static Vec3 partOrigin(HvRocketEntity entity, String id, Vec3 origin) {
        if (id.equals("c20_return_cover") && (entity.lunarTunnelOpen() || entity.axialBerth() && entity.pressureHatchOpen())) return origin.add(1.43, 0, 0);
        if (id.equals("c20_hatch") && !entity.axialBerth() && entity.pressureHatchOpen()) return origin.add(0, 1.95, 0);
        return origin;
    }

    public static boolean padReady(Entity entity,HvVehicle vehicle){return LaunchMeshes.available()&&parts(vehicle).stream().filter(p->p.bit()==0&&!isNoseCover(p.id())&&p.collision()).allMatch(p->!LaunchMeshes.boxes(entity.level(),p.id()).isEmpty());}
    public static void rocket(HvRocketEntity entity){
        if(!LaunchMeshes.available())return;
        Quaternionf rotation=entity.visualRotation();Set<String> active=new HashSet<>();
        for(Part p:parts(entity.vehicle()))if(p.collision()&&visible(entity,p.id(),p.bit())){
            var origin=partOrigin(entity,p.id(),p.origin());
            org.joml.Vector3f local=new org.joml.Vector3f((float)origin.x,(float)(origin.y-entity.vehicle().payloadOrigin),(float)origin.z);rotation.transform(local);
            LaunchCollisions.update(entity,p.id(),entity.position().add(local.x,local.y,local.z),rotation,new Vec3(1,1,1));active.add(p.id());
        }
        LaunchCollisions.retain(entity,active);
    }
    public static void pad(HvPadEntity entity){
        if(!LaunchMeshes.available())return;Set<String> active=new HashSet<>();
        if(entity.state().getBoolean("Active")){
            Quaternionf rotation=entity.orientation();
            var cuts = entity.hatchClearance();
            for(Part p:parts(entity.vehicle()))if(p.bit()==0&&!isNoseCover(p.id())&&p.collision()){
                Vec3 origin=p.origin().add(entity.partOffset(p.id(),1));
                org.joml.Vector3f local=new org.joml.Vector3f((float)origin.x,(float)origin.y,(float)origin.z);rotation.transform(local);
                LaunchCollisions.update(entity,p.id(),entity.position().add(local.x,local.y,local.z),rotation,new Vec3(1,1,1),cuts);active.add(p.id());
            }
        }
        LaunchCollisions.retain(entity,active);
    }
}
