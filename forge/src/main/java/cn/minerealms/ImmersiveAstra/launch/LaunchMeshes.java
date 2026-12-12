package cn.minerealms.ImmersiveAstra.launch;

import cn.minerealms.ImmersiveAstra.launch.physics.SweptBox;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Geometry origins are shipped on both sides; only the server Assimp snapshot supplies solids. */
public final class LaunchMeshes {
    public record Meta(String part, double[] center, double[] min, double[] max, boolean collision) {
        public Vec3 origin() { return new Vec3(center[0],center[1],center[2]); }
    }
    public record LocalBox(SweptBox.V center,SweptBox.V half) {}
    private static final Map<String,Meta> META=load();
    private static final Map<Level,Map<String,List<LocalBox>>> CACHE=Collections.synchronizedMap(new WeakHashMap<>());
    private LaunchMeshes() {}
    public static Collection<Meta> all() { return META.values(); }
    public static Meta meta(String part) { return META.get(part); }
    public static boolean available() { return ModList.get().isLoaded("assimploader"); }
    public static boolean ready(Level level) {
        if (!available()) return false;
        for (Meta m:META.values()) if(m.collision&&boxes(level,m.part).isEmpty()) return false;
        return !META.isEmpty();
    }
    public static List<LocalBox> boxes(Level level,String part) {
        if (!available()) return List.of();
        synchronized (CACHE) {
            Map<String,List<LocalBox>> cache=CACHE.computeIfAbsent(level,k->new HashMap<>());
            List<LocalBox> existing=cache.get(part);
            if(existing!=null) return existing;
            List<LocalBox> result=AssimpAccess.read(level,part);
            // The client may not have received its authoritative snapshot yet.
            if(!result.isEmpty()) cache.put(part,result);
            return result;
        }
    }
    private static Map<String,Meta> load() {
        try(var stream=LaunchMeshes.class.getResourceAsStream("/data/immersiveastra/assimp_collision_models/launch/manifest.json")) {
            if(stream==null) return Map.of();
            List<Meta> list=new Gson().fromJson(new InputStreamReader(stream,StandardCharsets.UTF_8),new TypeToken<List<Meta>>(){}.getType());
            Map<String,Meta> result=new LinkedHashMap<>();
            for(Meta m:list) result.put(m.part,m);
            return Collections.unmodifiableMap(result);
        } catch(Exception error) {
            LogUtils.getLogger().error("Invalid launch mesh manifest",error);
            return Map.of();
        }
    }
    private static final class AssimpAccess {
        static List<LocalBox> read(Level level,String part) {
            boolean hv=part.startsWith("p01_")||part.startsWith("lp0_")||part.startsWith("l10_")||part.startsWith("lp1_")||part.startsWith("c20_")||part.startsWith("lp2_")||part.startsWith("lunar_")||part.startsWith("s0_")||part.startsWith("h40_")||part.startsWith("lp3_");
            var fitted=cn.minerealms.assimploader.collision.MeshCollisionRegistry.worldBoxes(level,
                    ResourceLocation.fromNamespaceAndPath("immersiveastra",(hv?"hv_":"launch_")+part));
            if(fitted==null) return List.of();
            return fitted.boxes().stream().map(b->new LocalBox(
                    new SweptBox.V((b.minX()+b.maxX())*.5,(b.minY()+b.maxY())*.5,(b.minZ()+b.maxZ())*.5),
                    new SweptBox.V((b.maxX()-b.minX())*.5,(b.maxY()-b.minY())*.5,(b.maxZ()-b.minZ())*.5))).toList();
        }
    }
}
