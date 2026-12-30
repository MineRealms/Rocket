package cn.minerealms.ImmersiveAstra.belt.asteroid;

import cn.minerealms.ImmersiveAstra.belt.salvage.ExternalHulls;
import cn.minerealms.ImmersiveAstra.belt.salvage.Salvage;
import cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform;
import cn.minerealms.ImmersiveAstra.expedition.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** Harvest-free edits of intact natural chips and replay of their durable towing reservations. */
public final class DebrisWork {
    private DebrisWork() {}

    public record Detachment(BlockPos body, BlockPos anchor, List<BlockPos> offsets, BlockState state) {
        public Detachment {
            body = body.immutable();
            anchor = anchor.immutable();
            offsets = offsets.stream().map(BlockPos::immutable).toList();
        }
    }

    public static List<BlockPos> originalOffsets(int radius) {
        if (radius < 1 || radius > 4) throw new IllegalArgumentException("Invalid natural fragment radius");
        var cells = new ArrayList<BlockPos>();
        for (int x = -radius; x <= radius; x++) for (int y = -radius; y <= radius; y++)
            for (int z = -radius; z <= radius; z++)
                if (inside(x, y, z, radius)) cells.add(new BlockPos(x, y + radius, z));
        return List.copyOf(cells);
    }

    private static boolean inside(int x, int y, int z, int radius) {
        return x*x + 2*y*y + z*z <= radius*radius;
    }

    public record Chip(AsteroidShape body, AsteroidShape.Piece piece, BlockPos center) {
        public int radius() { return piece.radius(); }
        public Vec3 point() { return Vec3.atCenterOf(center); }
        public AABB bounds() { return new AABB(center).inflate(radius()); }
        public int volume() { return switch (radius()) { case 1 -> 5; case 2 -> 31; case 3 -> 81; case 4 -> 189; default -> throw new IllegalArgumentException(); }; }

        boolean inside(int x,int y,int z) { return DebrisWork.inside(x, y, z, radius()); }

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
        return nearby(level,from,range,3);
    }

    public static List<Chip> towable(ServerLevel level, Vec3 from, int range) {
        return nearby(level,from,range,4);
    }

    private static List<Chip> nearby(ServerLevel level, Vec3 from, int range, int maxRadius) {
        var out=new ArrayList<Chip>();
        if (!level.dimension().equals(Expeditions.BELT) || range<1 || range>32) return out;
        Asteroids.bodies(level,new AABB(from,from).inflate(range),body->{
            var rock=body.rock();
            if (rock.site()!=BeltField.NONE || rock.type()>BeltField.STONE) return false;
            for (var piece:body.fragments()) {
                if (piece.radius()>maxRadius || piece.material()>2 || body.material(piece.x(),piece.y(),piece.z())==0) continue;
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

    public static boolean detach(ServerPlayer actor, BlockPos hit, BooleanSupplier authorized,
                                 Predicate<Detachment> reserve) {
        var level = actor.serverLevel();
        for (var chip : towable(level, Vec3.atCenterOf(hit), 4)) {
            var delta = hit.subtract(chip.center());
            if (detachable(chip.body().rock(), chip.piece())
                    && chip.inside(delta.getX(), delta.getY(), delta.getZ()))
                return cut(level, actor, chip, authorized, reserve);
        }
        return false;
    }

    private static boolean detachable(BeltField.Rock rock, AsteroidShape.Piece piece) {
        return rock.r() < BeltField.LARGE && rock.site() == BeltField.NONE
                && piece.radius() >= 1 && piece.radius() <= 4 && piece.material() >= 1 && piece.material() <= 2;
    }

    public static boolean clear(ServerLevel level,ServerPlayer actor,Chip chip,BooleanSupplier authorized) {
        return cut(level, actor, chip, authorized, null);
    }

    private static boolean cut(ServerLevel level, ServerPlayer actor, Chip chip, BooleanSupplier authorized,
                               Predicate<Detachment> reserve) {
        if (!level.getServer().isSameThread() || !level.dimension().equals(Expeditions.BELT)
                || !actor.isAlive() || actor.isSpectator() || !actor.mayBuild() || !authorized.getAsBoolean()) return false;
        var world=RockStore.get(level);
        var body=chip.body();
        var rock=body.rock();
        var piece=chip.piece();
        if (!chip.center().equals(new BlockPos(rock.x()+piece.x(),rock.y()+piece.y(),rock.z()+piece.z()))
                || (long)chip.center().getX()*chip.center().getX()+(long)chip.center().getZ()*chip.center().getZ()<360L*360
                || rock.site()!=BeltField.NONE || rock.type()>BeltField.STONE || chip.radius()<1 || chip.radius()>(reserve==null ? 3 : 4)
                || !body.fragments().contains(chip.piece()) || !BeltRegions.virtual(level,rock)
                || world.shape(rock)!=body || !chip.untouched(level,world)) return false;
        var cells=chip.intact();
        if (cells==null) return false;
        int version=body.edits.version;
        if (reserve != null) {
            if (ExternalHulls.blocked(level, chip.bounds().inflate(1))) return false;
            var original = new AsteroidShape(body.rock(), new AsteroidShape.Edits());
            var exact = original.fragments().stream().filter(piece::equals).findFirst().orElse(null);
            // Replay must be provable using the generator even if adjacent edits did not reach disk.
            if (exact == null || !cells.equals(new Chip(original, exact, chip.center()).intact())) return false;
        }
        var state=ExpeditionPlatform.block(Asteroids.TYPES[chip.piece().material()-1]).defaultBlockState();
        for (var pos:cells) if (!level.mayInteract(actor,pos) || !SalvagePlatform.breakAllowed(level,actor,pos,state))
            return false;
        // Protection callbacks can change the world or revoke a ship authorization.
        if (!authorized.getAsBoolean() || world.shape(rock)!=body || version!=body.edits.version
                || !chip.untouched(level,world)) return false;
        if (reserve != null) {
            var anchor = chip.center().below(chip.radius());
            if (ExternalHulls.blocked(level, chip.bounds().inflate(1))
                    || !reserve.test(new Detachment(new BlockPos(rock.x(), rock.y(), rock.z()), anchor,
                    cells.stream().map(pos -> pos.subtract(anchor)).toList(), state))) return false;
        }
        var packet=body.edits.cutBatch(cells,rock);
        if (packet==null) return false;
        world.changedSections(body,packet);
        return true;
    }

    // Each accepted intent is authoritative. Reapply only its exact original voxels when
    // the persisted asteroid edits predate the salvage journal (for example after a crash).
    static void replay(ServerLevel level, Asteroids.World world) {
        Salvage.replayNatural(level, cut -> {
            var origin = cut.body();
            for (var rock : BeltRegions.chunk(level, origin.getX(), origin.getZ())) {
                if (rock.x() != origin.getX() || rock.y() != origin.getY() || rock.z() != origin.getZ()
                        || !BeltRegions.virtual(level, rock)) continue;
                var live = world.shape(rock);
                var original = new AsteroidShape(live.rock(), new AsteroidShape.Edits());
                for (var piece : original.fragments()) {
                    if (!detachable(rock, piece)) continue;
                    var center = origin.offset(piece.x(), piece.y(), piece.z());
                    if (!center.below(piece.radius()).equals(cut.anchor())
                            || !cut.state().equals(ExpeditionPlatform.block(Asteroids.TYPES[piece.material()-1]).defaultBlockState()))
                        continue;
                    var cells = new Chip(original, piece, center).intact();
                    if (cells == null || !cells.equals(cut.offsets().stream().map(cut.anchor()::offset).toList())) continue;
                    var missing = cells.stream().filter(p -> live.material(p.getX()-origin.getX(),
                            p.getY()-origin.getY(), p.getZ()-origin.getZ()) != 0).toList();
                    if (missing.isEmpty()) return true;
                    var packet = live.edits.cutBatch(missing, live.rock());
                    if (packet == null) return false;
                    world.changedSections(live, packet);
                    return true;
                }
            }
            return false;
        });
    }
}
