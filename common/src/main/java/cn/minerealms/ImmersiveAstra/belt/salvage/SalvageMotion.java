package cn.minerealms.ImmersiveAstra.belt.salvage;

import cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.*;
import java.util.*;
import static cn.minerealms.ImmersiveAstra.belt.salvage.SalvageBook.*;

final class SalvageMotion {
    private SalvageMotion(){}
    static boolean loaded(ServerLevel level,AABB box){
        if(box.minY<level.getMinBuildHeight()||box.maxY>level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(BlockPos.containing(box.minX,box.minY,box.minZ))
                || !level.getWorldBorder().isWithinBounds(BlockPos.containing(box.maxX-1e-6,box.minY,box.maxZ-1e-6)))return false;
        for(int x=(int)Math.floor(box.minX)>>4;x<=((int)Math.floor(box.maxX-1e-6)>>4);x++)
            for(int z=(int)Math.floor(box.minZ)>>4;z<=((int)Math.floor(box.maxZ-1e-6)>>4);z++)
                if(!level.getChunkSource().hasChunk(x,z))return false;
        return true;
    }
    // Include the adjacent layer: fences and custom voxel shapes can project outside their cell.
    static boolean clearSections(ServerLevel level,AABB area){
        var margin=area.inflate(1);
        int from=Math.max(0,level.getSectionIndex((int)Math.floor(margin.minY)));
        int to=level.getSectionIndex((int)Math.floor(margin.maxY));
        for(int x=(int)Math.floor(margin.minX)>>4;x<=((int)Math.floor(margin.maxX)>>4);x++)
            for(int z=(int)Math.floor(margin.minZ)>>4;z<=((int)Math.floor(margin.maxZ)>>4);z++){
                var chunk=level.getChunkSource().getChunkNow(x,z);
                if(chunk==null)return false;
                var sections=chunk.getSections();
                for(int i=from;i<=to&&i<sections.length;i++)if(!sections[i].hasOnlyAir())return false;
            }
        return true;
    }
    static boolean blocks(ServerLevel level, AABB area){
        return !loaded(level,area)||level.containsAnyLiquid(area)||level.getBlockCollisions(null,area).iterator().hasNext();
    }
    static boolean solid(Entity e){
        return !e.isRemoved()&&!e.isSpectator()&&(e instanceof LivingEntity||e.isPickable()||e.canBeCollidedWith()||e.isVehicle());
    }
    static boolean asteroidOverlap(ServerLevel level,Hull hull,Vec3 pos){
        if(!Asteroids.intersects(level,hull.bounds.move(pos)))return false;
        for(var box:hull.boxes)
            if(Asteroids.intersects(level,box.move(pos).deflate(1e-6)))return true;
        return false;
    }
    static boolean fits(ServerLevel level,Hull hull,Vec3 pos,MovingBase ignore){
        var area=hull.bounds.move(pos);
        if(!loaded(level,area)||ExternalHulls.blocked(level,area)||asteroidOverlap(level,hull,pos))return false;
        if(!clearSections(level,area))for(var box:hull.boxes)if(blocks(level,box.move(pos).deflate(1e-6)))return false;
        for(var e:level.getEntities(ignore,area,SalvageMotion::solid)){
            if(hull.intersects(pos,e.getBoundingBox()))return false;
        }
        return true;
    }
    static void tick(ServerLevel level,Row r){
        var book=of(level);
        if(!book.writable())return;
        var view=r.view;
        var owner=r.owner==null?null:level.getPlayerByUUID(r.owner);
        if(r.towing){
            if(!(owner instanceof ServerPlayer pilot)||!pilot.isAlive()||pilot.isSpectator()
                    ||pilot.distanceToSqr(view)>96*96||!Salvage.canWork(pilot,r.anchor())){
                r.towing=false;r.target=null;book.commit(r);return;
            }
            // Clamp the guide point to avoid accelerating a load through its operator.
            var look=pilot.getLookAngle();
            r.target=pilot.getEyePosition().add(look.scale(7)).add(0,-1.5,0);
        }
        if (r.spinning && !r.towing && r.target == null && view.tickCount % 60 == 0) {
            var next = owner instanceof ServerPlayer pilot && Salvage.sameOwner(pilot,r) ? safeTumble(level,r) : null;
            if (next == null) r.spinning = false;
            else {
                r.hull = next;
                view.attach(r);
            }
            r.dirty = true;
        }
        if(r.target==null)return;
        var d=r.target.subtract(r.pos);
        if(d.lengthSqr()<.0004){
            if(!r.towing){r.target=null;book.commit(r);}
            return;
        }
        double speed=r.towing?(r.hull.cells.size()>64?.30:.52):.18;
        Vec3 delta=d.scale(Math.min(1,speed/d.length()));
        if(r.towing&&owner instanceof ServerPlayer pilot&&!Salvage.canWork(pilot,BlockPos.containing(r.pos.add(delta))))return;
        if(!move(level,r,delta)){
            if(r.towing&&owner instanceof ServerPlayer pilot&&view.tickCount%40==0)Salvage.tell(pilot,"blocked");
            if(!r.towing){r.target=null;book.commit(r);}
        }
    }
    static Hull safeTumble(ServerLevel level, Row row) {
        if (!row.active() || !row.readyNatural() || row.view == null) return null;
        var bounds = row.hull.bounds;
        double y = row.naturalRadius + .5;
        double sweep = Math.hypot(Math.max(Math.abs(bounds.minY - y), Math.abs(bounds.maxY - y)),
                Math.max(Math.abs(bounds.minZ), Math.abs(bounds.maxZ)));
        // A full circular envelope is conservative for the quarter-turn. A rider,
        // an adjacent ship or an obstruction at any in-between angle stalls it.
        var area = new AABB(bounds.minX, y-sweep, -sweep, bounds.maxX, y+sweep, sweep)
                .move(row.pos).inflate(1e-5);
        if (blocks(level,area) || ExternalHulls.blocked(level,area) || Asteroids.intersects(level,area)
                || !level.getEntities(row.view,area,SalvageMotion::solid).isEmpty()) return null;
        return row.hull.tumble(row.naturalRadius);
    }

    // No entity is shoved aside. Carry feet on supported faces only when their entire path is clear.
    static boolean move(ServerLevel level,Row r,Vec3 delta){
        if(!Double.isFinite(delta.lengthSqr())||delta.lengthSqr()>1)return false;
        var area=r.hull.bounds.move(r.pos).expandTowards(delta).inflate(1e-5);
        if(!loaded(level,area)||ExternalHulls.blocked(level,area))return false;
        var nearby=level.getEntities(r.view,area.inflate(0,2,0),SalvageMotion::solid);
        boolean clear=clearSections(level,area);
        boolean rockAhead=Asteroids.intersects(level,area);
        if(clear&&!rockAhead&&nearby.isEmpty()){
            translate(r,delta);
            return true;
        }
        var supported=new ArrayList<Entity>();
        for(var e:nearby){
            if(r.view.supports(e,r.pos))supported.add(e);
        }
        for(var local:r.hull.boxes){
            var sweep=local.move(r.pos).expandTowards(delta).deflate(1e-6);
            if(rockAhead&&Asteroids.intersects(level,sweep)||!clear&&blocks(level,sweep))return false;
            for(var other:nearby)if(!supported.contains(other)&&other.getBoundingBox().intersects(sweep))return false;
        }
        for(var rider:supported){
            var swept=rider.getBoundingBox().expandTowards(delta).deflate(1e-6);
            if(ExternalHulls.blocked(level,swept)||Asteroids.intersects(level,swept)||blocks(level,swept)
                    ||!level.getEntities(rider,swept,e->e!=r.view&&!supported.contains(e)&&solid(e)).isEmpty())return false;
        }
        translate(r,delta);
        for(var rider:supported){
            rider.setPos(rider.position().add(delta));
            rider.fallDistance=0;
        }
        return true;
    }
    private static void translate(Row r,Vec3 delta){
        r.pos=r.pos.add(delta);
        r.view.setPos(r.pos);
        r.view.refreshBox();
        r.dirty=true;
    }
}
