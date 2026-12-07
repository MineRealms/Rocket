package cn.minerealms.ImmersiveAstra.launch.physics;

import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import cn.minerealms.ImmersiveAstra.rocket.*;
import com.google.gson.*;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.io.InputStreamReader;
import java.util.*;

/** Component ownership and hinge transforms match the renderer, including detached/rebased debris. */
public final class RocketSolids {
    private record Hinge(Vec3 pivot,Vec3 axis,double degrees) {}
    private static final Map<String,Hinge> HINGES=hinges();
    private RocketSolids() {}
    public static void update(RocketEntity rocket) {
        if(!LaunchMeshes.available()||rocket.isRemoved())return;
        Set<String> parts=new HashSet<>();
        Quaternionf craft=rocket.attitude();
        for(var meta:LaunchMeshes.all()) {
            if(!meta.part().startsWith("rocket_")||!meta.collision())continue;
            String name=meta.part().substring(7);
            if((rocket.parts()&RocketParts.bit(name))==0)continue;
            Vec3 center=meta.origin();Quaternionf q=new Quaternionf(craft);
            Hinge hinge=HINGES.get(name);
            if(hinge!=null) {
                float opening=name.equals("hatch")?(rocket.isCabinFree()&&(rocket.phase()==MissionPhase.PAD||rocket.phase()==MissionPhase.LANDED)?1:0):rocket.adapterOpening(0);
                Quaternionf local=new Quaternionf().rotationAxis((float)Math.toRadians(hinge.degrees*opening),
                        (float)hinge.axis.x,(float)hinge.axis.y,(float)hinge.axis.z);
                Vec3 delta=center.subtract(hinge.pivot);
                Vector3f transformed=local.transform(new Vector3f((float)delta.x,(float)delta.y,(float)delta.z));
                center=hinge.pivot.add(transformed.x,transformed.y,transformed.z);q.mul(local);
            }
            Vec3 offset=center.subtract(rocket.renderOffset());
            Vector3f rotated=craft.transform(new Vector3f((float)offset.x,(float)offset.y,(float)offset.z));
            parts.add(meta.part());
            LaunchCollisions.update(rocket,meta.part(),rocket.position().add(rotated.x,rotated.y,rotated.z),q,new Vec3(1,1,1));
        }
        LaunchCollisions.retain(rocket,parts);
    }
    private static Map<String,Hinge> hinges() {
        Map<String,Hinge> result=new HashMap<>();
        try(var input=RocketSolids.class.getResourceAsStream("/assets/immersiveastra/spacecraft/saturn_square.json")) {
            JsonObject animations=JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(input),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("animations");
            for(var entry:animations.entrySet()) {
                JsonObject animation=entry.getValue().getAsJsonObject();
                if(animation.has("pivot")&&animation.has("axis"))result.put(entry.getKey(),new Hinge(vec(animation.getAsJsonArray("pivot")),vec(animation.getAsJsonArray("axis")),animation.get("open_degrees").getAsDouble()));
            }
        } catch(Exception error) { com.mojang.logging.LogUtils.getLogger().error("Cannot read rocket collision hinges",error); }
        return Map.copyOf(result);
    }
    private static Vec3 vec(JsonArray a) { return new Vec3(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble()); }
}
