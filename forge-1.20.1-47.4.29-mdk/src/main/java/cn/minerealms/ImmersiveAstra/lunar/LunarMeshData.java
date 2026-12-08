package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import cn.minerealms.ImmersiveAstra.launch.physics.LaunchCollisions;
import com.google.gson.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Authored local coordinates are shared by lander rendering and fitted collision. */
public final class LunarMeshData {
    public record Part(String id,Vec3 origin) {}
    private static final List<Part> PARTS=load();
    private LunarMeshData() {}
    private static List<Part> load(){
        String path="/assets/immersiveastra/spacecraft/lunar/manifest.json";
        try(var stream=LunarMeshData.class.getResourceAsStream(path);var reader=new InputStreamReader(Objects.requireNonNull(stream,path),StandardCharsets.UTF_8)){
            List<Part> parts=new ArrayList<>();
            for(JsonElement entry:JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("parts")){
                JsonObject p=entry.getAsJsonObject();JsonArray o=p.getAsJsonArray("origin_minecraft");
                parts.add(new Part(p.get("id").getAsString(),new Vec3(o.get(0).getAsDouble(),o.get(1).getAsDouble(),o.get(2).getAsDouble())));
            }
            return List.copyOf(parts);
        }catch(Exception error){throw new IllegalStateException("Invalid lunar mesh manifest",error);}
    }
    public static List<Part> parts(){return PARTS;}
    public static boolean enabled(Part p,boolean detached,boolean stage){
        if(stage)return p.id().equals("lunar_descent");
        return p.id().equals("lunar_ascent")||p.id().equals("lunar_hatch")||p.id().equals("lunar_docking")||!detached&&p.id().equals("lunar_descent");
    }
    public static Quaternionf rotation(Part p,boolean hatch){return p.id().equals("lunar_hatch")&&hatch?new Quaternionf().rotationY((float)Math.toRadians(105)):new Quaternionf();}
    public static void collision(Entity entity,boolean detached,boolean stage,boolean hatch){
        if(!LaunchMeshes.available())return;
        Set<String> active=new HashSet<>();
        for(Part p:PARTS)if(enabled(p,detached,stage)){
            LaunchCollisions.update(entity,p.id(),entity.position().add(p.origin()).add(0,-5,0),rotation(p,hatch),new Vec3(1,1,1));active.add(p.id());
        }
        LaunchCollisions.retain(entity,active);
    }
}
