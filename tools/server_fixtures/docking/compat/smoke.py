#!/usr/bin/env python3
"""Run the actual IA guard against synthetic query providers. No Minecraft or mod code is loaded."""
import os
import subprocess
import sys
import tempfile
from pathlib import Path

sys.dont_write_bytecode = True
from check import HERE, get_tool

PACKAGE = "cn.minerealms.ImmersiveAstra.belt.salvage"
GUARD = HERE.parents[3] / "common/src/main/java" / PACKAGE.replace(".", "/") / "ExternalHulls.java"

# Tiny test doubles only. Position, dimension, lifecycle and warning flags are controlled in Run.
BASE = {
    PACKAGE+".SalvagePlatform": """
        public class SalvagePlatform {
            static boolean loaded(String id) { return Arrays.asList(System.getProperty("mods","").split(",")).contains(id); }
        }""",
    "com.mojang.logging.LogUtils": """
        public class LogUtils {
            public static int warnings;
            public static LogUtils getLogger(){return new LogUtils();}
            public void warn(String s,Throwable t){warnings++;}
        }""",
    "net.minecraft.world.level.LevelAccessor": "public interface LevelAccessor {}",
    "net.minecraft.world.level.Level": """
        public class Level implements LevelAccessor {
            public List<Entity> added=new ArrayList<>();
            public Map<Integer,WeakReference<Entity>> fleet=new HashMap<>();
            public List<Entity> getEntities(Entity skip,AABB b,java.util.function.Predicate<Entity> p) {
                return added.stream().filter(e->e.box.intersects(b)&&p.test(e)).toList();
            }
        }""",
    "net.minecraft.server.level.ServerLevel": """
        public class ServerLevel extends Level {public String dimension(){return "test";}}""",
    "net.minecraft.world.phys.AABB": """
        public class AABB {
            public double minX,minY,minZ,maxX,maxY,maxZ;
            public AABB(double a,double b,double c,double d) {
                minX=a;minZ=b;maxX=c;maxZ=d;minY=120;maxY=124;
            }
            public AABB deflate(double e){return new AABB(minX+e,minZ+e,maxX-e,maxZ-e);}
            public boolean intersects(AABB o){return minX<o.maxX&&maxX>o.minX&&minZ<o.maxZ&&maxZ>o.minZ;}
        }""",
    "net.minecraft.world.entity.Entity": """
        public class Entity {
            public Level l;
            public boolean gone;
            public AABB box;
            public AABB getBoundingBox(){return box;}
            public Level level(){return l;}
            public boolean isRemoved(){return gone;}
        }""",
    "mock.NoBackend": """
        public class NoBackend {
            public static void main(String[] a){
                boolean wanted=a[0].equals("unavailable");
                for(int i=0;i<3;i++)
                    if(ExternalHulls.blocked(null,null)!=wanted)throw new AssertionError(a[0]);
                if(LogUtils.warnings!=(wanted?1:0))throw new AssertionError("warning count");
                System.out.println("BRIDGE PASS "+a[0]);
            }
        }""",
}

PROVIDERS = {
    "org.valkyrienskies.mod.common.VSGameUtilsKt": """
        public class VSGameUtilsKt {
            public static boolean isChunkInShipyard(Level l,int x,int z){return x==-2&&z==-1;}
            public static Iterable<?> getShipsIntersecting(Level l,AABB b){
                return b.intersects(new AABB(101,130,112,140)) ? List.of(1) : List.of();
            }
        }""",
    "dev.ryanhcode.sable.companion.math.Pose3dc": "public interface Pose3dc {}",
    "dev.ryanhcode.sable.companion.math.Pose3d": "public class Pose3d implements Pose3dc {}",
    "dev.ryanhcode.sable.companion.math.BoundingBox3ic": "public interface BoundingBox3ic { AABB toAABB(); }",
    "dev.ryanhcode.sable.companion.math.BoundingBox3dc": "public interface BoundingBox3dc {boolean intersects(AABB a);}",
    "dev.ryanhcode.sable.sublevel.plot.LevelPlot": """
        import dev.ryanhcode.sable.companion.math.*;
        public class LevelPlot {
            public BoundingBox3ic getBoundingBox(){return ()->new AABB(360,361,362,363);}
        }""",
    "dev.ryanhcode.sable.sublevel.SubLevel": """
        import dev.ryanhcode.sable.companion.math.*;
        import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
        public class SubLevel {
            public LevelPlot getPlot(){return new LevelPlot();}
            public Pose3d logicalPose(){return new Pose3d();}
        }""",
    "dev.ryanhcode.sable.companion.math.BoundingBox3d": """
        public class BoundingBox3d implements BoundingBox3dc {
            public AABB box;
            public BoundingBox3d(AABB a){box=a;}
            public boolean intersects(AABB a){return box.intersects(a);}
            public BoundingBox3d transform(Pose3dc t){box=new AABB(box.minX-100,box.minZ-100,box.maxX-100,box.maxZ-100);return this;}
        }""",
    "dev.ryanhcode.sable.api.sublevel.SubLevelContainer": """
        import dev.ryanhcode.sable.companion.math.*;
        public class SubLevelContainer {
            public static boolean ready=true;
            public static SubLevelContainer getContainer(Level l){return ready?new SubLevelContainer():null;}
            public List<?> getAllSubLevels(){return List.of(new dev.ryanhcode.sable.sublevel.SubLevel());}
            public boolean inBounds(int x,int z){return x==3&&z==2;}
            public Iterable<?> queryIntersecting(BoundingBox3dc q){
                return ((BoundingBox3d)q).box.intersects(new AABB(130,150,160,170))?List.of(1):List.of();
            }
        }""",
    "net.createmod.catnip.data.WorldAttached": """
        public class WorldAttached {
            public Object get(LevelAccessor l){return ((Level)l).fleet;}
        }""",
    "com.simibubi.create.content.contraptions.ContraptionHandler": """
        import net.createmod.catnip.data.WorldAttached;
        public class ContraptionHandler {
            public static final WorldAttached loadedContraptions=new WorldAttached();
        }""",
    "com.simibubi.create.content.contraptions.AbstractContraptionEntity":
        "public class AbstractContraptionEntity extends Entity {}",
    "mock.Run": """
        import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
        import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
        public class Run {
            static final ServerLevel world=new ServerLevel();
            static int checks;
            static void check(boolean expected,AABB b,String reason){
                if(ExternalHulls.blocked(world,b)!=expected)throw new AssertionError(reason);
                checks++;
            }
            public static void main(String[] a){
                check(false,new AABB(-16,-16,0,0),"negative adjacent chunk");
                check(true,new AABB(-16.01,-16,0,0),"negative floor");
                check(true,new AABB(-50,-18,5,1),"shipyard in middle of sweep");
                check(false,new AABB(36,18,48,32),"half-open edge");
                check(true,new AABB(34,20,75,66),"Sable plot crossed");
                check(true,new AABB(100,129,102,131),"VS global projection");
                check(true,new AABB(140,148,145,151),"Sable global projection");
                check(true,new AABB(260,261,261,262),"new body before first world bounds update");
                check(false,new AABB(258,261,260,262),"clearance at face contact");
                var box=new AABB(0,0,2,2);
                var train=new AbstractContraptionEntity();
                train.box=new AABB(-194,-11,1,1);
                train.l=new ServerLevel();
                world.fleet.put(1,new WeakReference<>(train));
                check(false,box,"different level");
                train.l=world;
                check(true,box,"remote large contraption");
                train.gone=true;
                check(false,box,"retired contraption");
                train.gone=false;
                world.fleet.get(1).clear();
                check(false,box,"expired weak reference");
                world.added.add(train);
                check(true,box,"one tick before registration");
                world.added.clear();
                SubLevelContainer.ready=false;
                check(true,box,"container missing");
                check(true,box,"container still missing");
                SubLevelContainer.ready=true;
                check(false,box,"container recovered");
                if(LogUtils.warnings!=1)throw new AssertionError("expected one warning");
                System.out.println("BRIDGE PASS "+checks+" simulated edge cases");
            }
        }""",
}


def compile_doubles(scratch, sources, name, cp=None):
    out = scratch / name
    out.mkdir()
    paths = []
    for cls, code in sources.items():
        package, _, simple = cls.rpartition(".")
        path = out / (simple + ".java")
        path.write_text(f"""package {package};
            import java.util.*;
            import java.lang.ref.WeakReference;
            import net.minecraft.world.entity.Entity;
            import net.minecraft.server.level.ServerLevel;
            import net.minecraft.world.level.*;
            import net.minecraft.world.phys.AABB;
            import com.mojang.logging.LogUtils;
            import {PACKAGE}.ExternalHulls;
            {code}""",encoding="utf-8")
        paths.append(path)
    args = ["-cp", cp] if cp else [GUARD]
    subprocess.run([get_tool("javac"), "-J-Xmx128m", "-proc:none", "-encoding", "UTF-8", "--release", "17",
                    "-d", out, *paths, *args], check=True)
    return out


if __name__ == "__main__":
    with tempfile.TemporaryDirectory() as scratch:
        root = Path(scratch)
        base = compile_doubles(root, BASE, "base")
        java = [get_tool("java"), "-Xmx64m"]
        subprocess.run([*java, "-cp", base, "mock.NoBackend", "absent"], check=True)
        subprocess.run([*java, "-Dmods=create", "-cp", base, "mock.NoBackend", "unavailable"], check=True)
        providers = compile_doubles(root, PROVIDERS, "providers", base)
        subprocess.run([*java, "-Dmods=create,sable,valkyrienskies", "-cp",
                        os.pathsep.join(map(str,[base,providers])), "mock.Run"], check=True)
