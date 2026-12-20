package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids;
import cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.Ship;

/** One unguided fragment per attended vessel. No terrain writes, tickets or loot. */
final class BeltMeteor {
    final VesselView view;
    final Map<BlockPos,BlockState> cells;
    final Direction source;
    final boolean scrape;
    private final Vec3 step;
    private int age;

    private BeltMeteor(ServerLevel level,Vec3 origin,Direction source,boolean scrape){
        this.source=source;
        this.scrape=scrape;
        var axis=Vec3.atLowerCornerOf(source.getNormal());
        step=axis.scale(-1.1);
        cells=Map.of(BlockPos.ZERO,ExpeditionPlatform.block(scrape?"carbon_crust":"meteoric_iron").defaultBlockState());
        view=VesselViews.create(level);
        view.meteor();
        view.project(origin.add(axis.scale(56)),rotation(),cells,1);
    }

    Quaternionf rotation(){return new Quaternionf().rotateXYZ(age*.042f,age*.061f,age*.025f);}

    static void launch(ServerLevel level,Ship s,Direction dir,boolean scrape){
        if(s.meteor!=null||s.view==null||s.view.geometry==null)return;
        var m=new BeltMeteor(level,s.origin,dir,scrape);
        if(level.hasChunkAt(m.view.blockPosition())&&level.addFreshEntity(m.view))s.meteor=m;
    }
    static void clear(Ship s){
        if(s.meteor!=null){s.meteor.view.discard();s.meteor=null;}
    }

    // Return a contact position only on an actual sweep through the oriented hull.
    Vec3 advance(ServerLevel level,Ship s){
        if(++age>70||view.isRemoved()||view.level()!=level||s.view==null||s.view.geometry==null){
            clear(s);return null;
        }
        Vec3 from=view.position(),to=from.add(step);
        AABB box=new AABB(from,from).inflate(.5);
        AABB path=box.expandTowards(step).deflate(1e-6);
        if(!level.hasChunksAt(BlockPos.containing(path.minX,path.minY,path.minZ),
                BlockPos.containing(path.maxX,path.maxY,path.maxZ))||Asteroids.intersects(level,path)
                ||level.getBlockCollisions(view,path).iterator().hasNext()){
            clear(s);return null;
        }
        var hit=new VesselFrame.Hit();
        new VesselFrame(s.body.attitude).sweep(s.view.geometry,s.origin,box,step,hit);
        if(hit.normal!=null){
            clear(s);
            return from.add(step.scale(hit.time));
        }
        view.project(to,rotation(),cells,1);
        return null;
    }
}
