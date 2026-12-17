package cn.minerealms.ImmersiveAstra.belt.asteroid;

import cn.minerealms.ImmersiveAstra.belt.salvage.Salvage;
import cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform;
import cn.minerealms.ImmersiveAstra.expedition.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Harvest-free edits of intact natural chips. No entity discard, world block changes or chunk tickets. */
public final class DebrisWork {
    private DebrisWork() {}

    public record Chip(AsteroidShape body, AsteroidShape.Piece piece, BlockPos center) {
        public int radius() { return piece.radius(); }
        public Vec3 point() { return Vec3.atCenterOf(center); }
        public AABB bounds() { return new AABB(center).inflate(radius()); }
        public int volume() { return switch (radius()) { case 1 -> 5; case 2 -> 31; default -> 81; }; }

        boolean inside(int x,int y,int z) { return x*x + 2*y*y + z*z <= radius()*radius(); }

        private List<BlockPos> intact() {
            int r=radius();
            for (var other:body.fragments()) if (other!=piece) {
                int x=other.x()-piece.x(),y=other.y()-piece.y(),z=other.z()-piece.z(),sum=r+other.radius();
                if (x*x + 2*y*y + z*z <= sum*sum) return null;
            }
            var result=new ArrayList<BlockPos>(volume());
            for (int x=-r-1;x<=r+1;x++) for (int y=-r-1;y<=r+1;y++) for (int z=-r-1;z<=r+1;z++) {
                int material=body.material(piece.x()+x,piece.y()+y,piece.z()+z);
                if (inside(x,y,z)) {
                    if (material!=piece.material()) return null;
                    result.add(center.offset(x,y,z));
                } else if (material!=0 && inside(Math.max(0,Math.abs(x)-1),Math.max(0,Math.abs(y)-1),
                        Math.max(0,Math.abs(z)-1))) return null;
            }
            return result.size()==volume()?result:null;
        }

        private boolean untouched(ServerLevel level, Asteroids.World world) {
            var area=bounds().inflate(1);
            if (!level.getWorldBorder().isWithinBounds(area) || !level.hasChunksAt(center.offset(-radius()-1,-radius()-1,-radius()-1),
                    center.offset(radius()+1,radius()+1,radius()+1))) return false;
            if (!level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class,area,
                    e->!(e instanceof AsteroidEntity)&&!e.isRemoved()).isEmpty()) return false;
            for (var dig:world.progress.values()) if (level.getGameTime()-dig.tick()<=8 &&
                    area.contains(Vec3.atCenterOf(dig.pos()))) return false;
            int d=radius()+1;
            if (Asteroids.bodies(level,area,other->{
                if (other==body) return false;
                var origin=other.rock();
                for (var p:BlockPos.betweenClosed(center.offset(-d,-d,-d),center.offset(d,d,d))) if (other.material(p.getX()-origin.x(),
                        p.getY()-origin.y(),p.getZ()-origin.z())!=0) return true;
                return false;
            })) return false;
            for (var p:BlockPos.betweenClosed(center.offset(-d,-d,-d),center.offset(d,d,d))) {
                if (!level.isInWorldBounds(p) || !level.getBlockState(p).isAir() || !level.getFluidState(p).isEmpty()
                        || level.getBlockEntity(p)!=null || Salvage.claimed(level,p)) return false;
            }
            return true;
        }
    }

    public static List<Chip> nearby(ServerLevel level, Vec3 from, int range) {
        var out=new ArrayList<Chip>();
        if (!level.dimension().equals(Expeditions.BELT) || range<1 || range>32) return out;
        Asteroids.bodies(level,new AABB(from,from).inflate(range),body->{
            var rock=body.rock();
            if (rock.site()!=BeltField.NONE || rock.type()>BeltField.STONE) return false;
            for (var piece:body.fragments()) {
                if (piece.radius()>3 || piece.material()>2 || body.material(piece.x(),piece.y(),piece.z())==0) continue;
                var pos=new BlockPos(rock.x()+piece.x(),rock.y()+piece.y(),rock.z()+piece.z());
                if (pos.distToCenterSqr(from)<=range*range && level.hasChunkAt(pos)
                        && (long)pos.getX()*pos.getX()+(long)pos.getZ()*pos.getZ()>=360L*360)
                    out.add(new Chip(body,piece,pos));
            }
            return false;
        });
        out.sort(Comparator.comparingDouble(chip->chip.point().distanceToSqr(from)));
        return out;
    }

    public static boolean clear(ServerLevel level,ServerPlayer actor,Chip chip,BooleanSupplier authorized) {
        if (!level.getServer().isSameThread() || !level.dimension().equals(Expeditions.BELT)
                || !actor.isAlive() || actor.isSpectator() || !actor.mayBuild() || !authorized.getAsBoolean()) return false;
        var world=RockStore.get(level);
        var body=chip.body();
        var rock=body.rock();
        var piece=chip.piece();
        if (!chip.center().equals(new BlockPos(rock.x()+piece.x(),rock.y()+piece.y(),rock.z()+piece.z()))
                || (long)chip.center().getX()*chip.center().getX()+(long)chip.center().getZ()*chip.center().getZ()<360L*360
                || rock.site()!=BeltField.NONE || rock.type()>BeltField.STONE || chip.radius()<1 || chip.radius()>3
                || !body.fragments().contains(chip.piece()) || !BeltRegions.virtual(level,rock)
                || world.shape(rock)!=body || !chip.untouched(level,world)) return false;
        var cells=chip.intact();
        if (cells==null) return false;
        int version=body.edits.version;
        var state=ExpeditionPlatform.block(Asteroids.TYPES[chip.piece().material()-1]).defaultBlockState();
        for (var pos:cells) if (!level.mayInteract(actor,pos) || !SalvagePlatform.breakAllowed(level,actor,pos,state))
            return false;
        // Protection callbacks can change the world or revoke a ship authorization.
        if (!authorized.getAsBoolean() || world.shape(rock)!=body || version!=body.edits.version
                || !chip.untouched(level,world)) return false;
        var packet=body.edits.cutBatch(cells,rock);
        if (packet==null) return false;
        world.changedSections(body,packet);
        return true;
    }
}
