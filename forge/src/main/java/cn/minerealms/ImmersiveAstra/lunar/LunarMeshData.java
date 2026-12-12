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
    private record Manifest(List<Part> parts, Vec3 socket, List<LunarRcs.Jet> jets) {}
    private static final Manifest MODEL = load();
    public static final Vec3 SOCKET = MODEL.socket();
    private LunarMeshData() {}
    private static Manifest load(){
        String path="/assets/immersiveastra/spacecraft/lunar/manifest.json";
        try(var stream=LunarMeshData.class.getResourceAsStream(path);var reader=new InputStreamReader(Objects.requireNonNull(stream,path),StandardCharsets.UTF_8)){
            List<Part> parts=new ArrayList<>();
            var manifest = JsonParser.parseReader(reader).getAsJsonObject();
            for(JsonElement entry:manifest.getAsJsonArray("parts")){
                JsonObject p=entry.getAsJsonObject();JsonArray o=p.getAsJsonArray("origin_minecraft");
                parts.add(new Part(p.get("id").getAsString(),new Vec3(o.get(0).getAsDouble(),o.get(1).getAsDouble(),o.get(2).getAsDouble())));
            }
            var socket = vector(manifest.getAsJsonObject("hardpoints").getAsJsonObject("lunar").getAsJsonArray("dock")).add(0,-5,0);
            List<LunarRcs.Jet> jets = new ArrayList<>();
            for (var entry : manifest.getAsJsonArray("lunar_rcs")) {
                var jet = entry.getAsJsonObject();
                jets.add(new LunarRcs.Jet(vector(jet.getAsJsonArray("nozzle")), vector(jet.getAsJsonArray("thrust"))));
            }
            if (jets.size() != 24) throw new IllegalStateException("Lander requires 24 authored RCS ports");
            return new Manifest(List.copyOf(parts),socket,List.copyOf(jets));
        }catch(Exception error){throw new IllegalStateException("Invalid lunar mesh manifest",error);}
    }
    private static Vec3 vector(JsonArray point) {
        return new Vec3(point.get(0).getAsDouble(), point.get(1).getAsDouble(), point.get(2).getAsDouble());
    }
    static List<LunarRcs.Jet> jets() { return MODEL.jets(); }
    public static Vec3 partOrigin(Part part, boolean tunnelOpen) {
        return tunnelOpen && part.id().equals("lunar_dock_cover") ? part.origin().add(1.43, 0, 0) : part.origin();
    }
    public static List<Part> parts(){return MODEL.parts();}
    public static boolean enabled(Part p,boolean detached,boolean stage){
        if(stage)return p.id().equals("lunar_descent");
        return p.id().equals("lunar_ascent")||p.id().equals("lunar_hatch")||p.id().equals("lunar_docking")||p.id().equals("lunar_dock_cover")||!detached&&p.id().equals("lunar_descent");
    }
    public static Quaternionf rotation(Part p,boolean hatch){return p.id().equals("lunar_hatch")&&hatch?new Quaternionf().rotationY((float)Math.toRadians(105)):new Quaternionf();}
    public static void collision(Entity entity,boolean detached,boolean stage,boolean hatch){
        if(!LaunchMeshes.available())return;
        Set<String> active=new HashSet<>();
        for(Part p:parts())if(enabled(p,detached,stage)){
            var attitude = entity instanceof LunarCraftEntity lander ? lander.attitude() : new Quaternionf();
            var origin = partOrigin(p, entity instanceof LunarCraftEntity lander && lander.tunnelOpen());
            var offset = DockingPose.rotate(attitude, origin.add(0,-5,0));
            LaunchCollisions.update(entity,p.id(),entity.position().add(offset),attitude.mul(rotation(p,hatch)),new Vec3(1,1,1));active.add(p.id());
        }
        LaunchCollisions.retain(entity,active);
    }
}
