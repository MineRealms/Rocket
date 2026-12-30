package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.asteroid.*;
import cn.minerealms.ImmersiveAstra.belt.salvage.MovingBase;
import cn.minerealms.ImmersiveAstra.civilization.ThreatPolicy;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import java.util.*;
import java.util.function.*;

import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.*;

/** Versioned optional bridge. The addon owns the block, scheduling, controls, rendering and PvE effect. */
public final class VesselWork {
    private VesselWork() {}
    private static final int ROUTE=1, AREA=2, GUARD=4;
    private static final int OFF=0, IDLE=1, BUSY=2, POWER=3, PAUSED=4, CLEARED=5, DEFENDED=6, BLOCKED=8;
    static final long RESERVE=500_000L;
    private static final int RANGE=32;

    static boolean isModule(net.minecraft.world.level.block.state.BlockState state) {
        var id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id.getNamespace().equals("mrarmory") && (id.getPath().equals("laser_cannon")
                || id.getPath().equals("luv_laser_cannon"));
    }

    public static boolean manageV1(ServerPlayer player,BlockPos mount) {
        if (!player.level().dimension().equals(Vessels.WORLD) || !player.server.isSameThread()
                || Vessels.log(player.server).offline || !player.level().hasChunkAt(mount)) return false;
        var s=Vessels.aboard(player);
        return s!=null && s.paired() && s.owner.equals(player.getUUID()) && s.phase==Phase.LIVE
                && s.connected && !s.checkSource && s.contains(mount) && s.systems.helmNear(s,player)
                && s.systems.modules.contains(mount.subtract(s.plot)) && isModule(player.level().getBlockState(mount));
    }

    private static boolean valid(ServerLevel inside,ServerLevel outside,Ship ship,ServerPlayer owner,BlockPos mount) {
        if (owner==null || !owner.isAlive() || owner.isSpectator() || !owner.mayBuild()
                || !ship.owner.equals(owner.getUUID()) || !ship.paired() || ship.phase!=Phase.LIVE
                || !ship.connected || ship.weather.disabled() || ship.checkSource || ship.view==null
                || ship.view.isRemoved() || ship.view.level()!=outside || ship.view.geometry==null
                || !outside.dimension().equals(Expeditions.BELT)
                || VesselNavigation.status(ship).stage()!=VesselNavigation.Stage.FREE
                || !ship.contains(mount) || !inside.hasChunkAt(mount)) return false;
        var state=inside.getBlockState(mount);
        if (!isModule(state)
                || !state.is(ship.cells.getOrDefault(mount.subtract(ship.plot),
                        net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()).getBlock())) return false;
        return (owner.level()==inside && ship.contains(owner.blockPosition()) && inside.mayInteract(owner,mount))
                || (owner.level()==outside && owner.distanceToSqr(ship.origin)<=24*24);
    }

    /** Only the live interior may settle a GT batch. The moving hull is a read-only projection. */
    public static boolean supplyPlant(ServerLevel inner, BlockPos mount, net.minecraft.core.Direction facing,
                                      UUID owner, int drive, boolean commit) {
        if (!inner.dimension().equals(Vessels.WORLD) || !inner.getServer().isSameThread()) return false;
        var book = Vessels.log(inner.getServer());
        var ship = book.at(mount);
        if (book.offline || ship == null || !ship.owner.equals(owner) || !ship.contains(mount)
                || !ship.paired() || ship.phase != Phase.LIVE || ship.checkSource || !ship.connected
                || ship.weather.disabled() || ship.view == null || ship.view.isRemoved()
                || !inner.hasChunkAt(mount)) return false;
        var local = mount.subtract(ship.plot);
        if (drive > 0) {
            if (ship.tier < drive || facing != net.minecraft.core.Direction.NORTH
                    || !ship.systems.drives.contains(local)) return false;
            for (int i=1; i<=3; ++i) {
                var nozzle = mount.above().north(i);
                if (ship.cells.containsKey(nozzle.subtract(ship.plot)) || !inner.hasChunkAt(nozzle)
                        || !inner.isEmptyBlock(nozzle)) return false;
            }
            return true;
        }
        if (ship.systems.modules.isEmpty() || ship.capacity()-ship.energy < 262144
                || !VesselEquipment.id(ship.cells.get(local)).equals("defense_power_plant")) return false;
        if (commit) {
            ship.energy += 262144;
            ship.dirty = true;
        }
        return true;
    }

    /** Returns the localized status index and the current EU reading. */
    public static int[] serviceV1(ServerLevel inner,BlockPos mount,UUID ownerId,int modes,
            BiPredicate<ServerPlayer,Mob> effect,BiConsumer<ServerLevel,Vec3[]> display) {
        if (!inner.dimension().equals(Vessels.WORLD) || !inner.getServer().isSameThread()) return new int[]{PAUSED,0};
        var book=Vessels.log(inner.getServer());
        var ship=book.at(mount);
        if (book.offline || ship==null || !ship.owner.equals(ownerId) || !ship.contains(mount)
                || !inner.hasChunkAt(mount)) return new int[]{PAUSED,0};
        var module=inner.getBlockEntity(mount);
        if (module==null || !isModule(module.getBlockState())) return new int[]{PAUSED,0};
        int[] result=operate(inner,mount,ownerId,modes,effect,display,book,ship);
        VesselLasers.record(inner,ship,module,modes,result[0]);
        return result;
    }

    private static int[] operate(ServerLevel inner,BlockPos mount,UUID ownerId,int modes,
            BiPredicate<ServerPlayer,Mob> effect,BiConsumer<ServerLevel,Vec3[]> display,VesselLedger book,Ship ship) {
        if (modes==0) return result(ship,OFF);
        var outside=Vessels.exterior(inner.getServer(),ship);
        var user=inner.getPlayerByUUID(ownerId);
        if (user==null && outside!=null) user=outside.getPlayerByUUID(ownerId);
        if (!(user instanceof ServerPlayer owner)) return result(ship,PAUSED);
        if (outside==null || !valid(inner,outside,ship,owner,mount)) return result(ship,PAUSED);
        long tick=outside.getGameTime();
        if (tick<ship.nextModuleWork) return result(ship,BUSY);
        long reserve=RESERVE+VesselNavigation.reserve(ship);
        if (ship.energy<=reserve) return result(ship,POWER);
        var frame=new VesselFrame(ship.body.attitude);
        var from=ship.origin.add(frame.world(Vec3.atLowerCornerOf(mount.subtract(ship.plot))));
        if (!outside.hasChunkAt(BlockPos.containing(from))) return result(ship,PAUSED);
        var module=inner.getBlockEntity(mount);
        BooleanSupplier authorized=()->module!=null && !module.isRemoved() && inner.getBlockEntity(mount)==module
                && valid(inner,outside,ship,owner,mount) && !book.offline && ship.nextModuleWork<=tick;
        int status=IDLE;
        boolean moving=ship.body.velocity.lengthSqr()>.000001;
        if ((modes & AREA)!=0 || ((modes & ROUTE)!=0 && moving)) {
            var chips=DebrisWork.nearby(outside,from,RANGE);
            int checked=0;
            for (var chip:chips) {
                if ((modes & AREA)==0 && !inPath(ship,frame,chip.bounds())) continue;
                if (++checked>12) break;
                long cost=512L*chip.volume();
                if (ship.energy-reserve<cost) { status=POWER; continue; }
                if (!visible(outside,ship,frame,from,chip.point(),chip,null)
                        || !DebrisWork.clear(outside,owner,chip,()->authorized.getAsBoolean()
                            && ship.energy-reserve>=cost && VesselNavigation.reserve(ship)+RESERVE==reserve)) {
                    status=BLOCKED;
                    continue;
                }
                return finish(inner,outside,ship,frame,from,chip.point(),cost,CLEARED,display);
            }
        }
        if ((modes & GUARD)!=0) {
            if (ship.energy-reserve<4096) return result(ship,POWER);
            var area=new AABB(from,from).inflate(RANGE);
            for (var mob:outside.getEntitiesOfClass(Mob.class,area)) {
                if (mob.distanceToSqr(from)>RANGE*RANGE || !mob.isAlive()) continue;
                var victim=ThreatPolicy.threatenedPlayer(owner,mob);
                if (victim==null || !ship.member(victim.getUUID())
                        || victim.distanceToSqr(ship.origin)>32*32 || !outside.mayInteract(owner,mob.blockPosition())) continue;
                var to=mob.getEyePosition();
                if (!visible(outside,ship,frame,from,to,null,mob) || !authorized.getAsBoolean()) continue;
                if (effect.test(owner,mob)) return finish(inner,outside,ship,frame,from,to,4096,DEFENDED,display);
            }
        }
        return result(ship,status);
    }

    // Opt-in, one outward-facing head per service interval. Redstone never starts an unattended ship.
    static boolean drill(ServerLevel inner, ServerLevel outside, Ship ship) {
        return inner.getPlayerByUUID(ship.owner) instanceof ServerPlayer owner
                && drill(inner,outside,ship,owner,false);
    }

    static boolean drill(ServerLevel inner, ServerLevel outside, Ship ship, ServerPlayer owner, boolean automatic) {
        var heads=ship.systems.drills;
        long tick=outside.getGameTime();
        if (heads.isEmpty() || !outside.dimension().equals(Expeditions.BELT)) return false;
        var local=heads.get(Math.floorMod(tick/20,heads.size()));
        var mount=ship.plot.offset(local);
        if (!inner.hasChunkAt(mount) || !(inner.getBlockEntity(mount) instanceof BarrelBlockEntity barrel)
                || !barrel.getBlockState().is(Blocks.BARREL)) return false;
        var facing=barrel.getBlockState().getValue(BarrelBlock.FACING);
        var back=mount.relative(facing.getOpposite());
        var frame=new VesselFrame(ship.body.attitude);
        var start=ship.origin.add(frame.world(Vec3.atLowerCornerOf(local)));
        var end=start.add(frame.world(Vec3.atLowerCornerOf(facing.getNormal())).scale(12));
        final long cost=8192;
        BooleanSupplier ready=()->!Vessels.log(inner.getServer()).offline && ship.phase==Phase.LIVE
                && ship.paired() && ship.connected && ship.brake && ship.body.velocity.lengthSqr()<1e-6
                && !ship.weather.disabled() && !ship.checkSource && ship.view!=null && !ship.view.isRemoved()
                && ship.view.level()==outside && ship.view.geometry!=null && ship.nextModuleWork<=tick
                && VesselNavigation.status(ship).stage()==VesselNavigation.Stage.FREE
                && ship.energy-VesselNavigation.reserve(ship)>=RESERVE+cost
                && owner.isAlive() && !owner.isSpectator() && owner.mayBuild()
                && (automatic ? owner.level()==outside && ship.shiftUntil>tick && VesselShift.authorized(inner,outside,ship)
                        : owner.level()==inner && ship.owner.equals(owner.getUUID()) && ship.contains(owner.blockPosition()))
                && ship.contains(mount) && ship.contains(back) && inner.hasChunkAt(back)
                && inner.getBlockEntity(mount)==barrel && !barrel.isRemoved()
                && barrel.getBlockState().getValue(BarrelBlock.FACING)==facing
                && VesselEquipment.id(inner.getBlockState(back)).startsWith("vessel_cargo_module_mk")
                && inner.hasNeighborSignal(mount) && inner.mayInteract(owner,mount);
        if (!ready.getAsBoolean() || !outside.hasChunksAt(BlockPos.containing(start),BlockPos.containing(end))) return false;
        var hit=Asteroids.raycast(outside,start,end);
        if (hit==null) return false;
        var to=Vec3.atCenterOf(hit);
        if (!clearLine(outside,ship,frame,start,to,null,null,hit)
                || !Asteroids.drill(outside,owner,hit,barrel,()->ready.getAsBoolean()
                        && clearLine(outside,ship,frame,start,to,null,null,hit))) return false;
        ship.energy-=cost;
        ship.nextModuleWork=tick+20;
        ship.dirty=true;
        return true;
    }

    private static int[] result(Ship ship,int status) { return new int[]{status,(int)ship.energy}; }

    private static int[] finish(ServerLevel inner,ServerLevel outside,Ship ship,VesselFrame frame,Vec3 from,Vec3 to,
            long cost,int status,BiConsumer<ServerLevel,Vec3[]> display) {
        ship.energy-=cost;
        ship.dirty=true;
        ship.nextModuleWork=outside.getGameTime()+20;
        display.accept(outside,new Vec3[]{from,to});
        Vec3 center=Vec3.atCenterOf(ship.plot);
        display.accept(inner,new Vec3[]{center.add(frame.local(from.subtract(ship.origin))),
                center.add(frame.local(to.subtract(ship.origin)))});
        return result(ship,status);
    }

    // Preview translated ship volume, including side drift. Normal flight collision remains authoritative.
    static boolean inPath(Ship ship,VesselFrame frame,AABB chip) {
        if (ship.body.velocity.lengthSqr()<.000001) return false;
        var direction=ship.body.velocity.normalize();
        if (!ship.view.getBoundingBox().expandTowards(direction.scale(RANGE)).intersects(chip)) return false;
        for (int step=1;step<=RANGE;step++) if (frame.intersects(ship.view.geometry,
                ship.origin.add(direction.scale(step)),chip)) return true;
        return false;
    }

    private static boolean visible(ServerLevel outside,Ship ship,VesselFrame frame,Vec3 from,Vec3 to,
            DebrisWork.Chip chip,Mob subject) {
        return clearLine(outside,ship,frame,from,to,chip,subject,null);
    }

    private static boolean clearLine(ServerLevel outside,Ship ship,VesselFrame frame,Vec3 from,Vec3 to,
            DebrisWork.Chip chip,Mob subject,BlockPos target) {
        if (!outside.hasChunksAt(BlockPos.containing(from),BlockPos.containing(to))) return false;
        var a=frame.local(from.subtract(ship.origin));
        var b=frame.local(to.subtract(ship.origin));
        for (var part:ship.view.geometry.solid)
            if (!part.contains(a) && part.clip(a,b).isPresent()) return false;
        if (outside.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,ship.view))
                .getType()!=HitResult.Type.MISS) return false;
        var hit=Asteroids.raycast(outside,from,to);
        if (chip==null ? !Objects.equals(target,hit) : hit==null || !chip.bounds().contains(Vec3.atCenterOf(hit))) return false;
        var area=new AABB(from,to).inflate(.1);
        var others=new ArrayList<>(outside.getEntities(ship.view,area,e->e!=subject &&
                (e instanceof MovingBase || e instanceof VesselView || e instanceof LivingEntity)));
        VesselView.nearby(outside,area,ship.view,others);
        for (var e:others) if (e.getBoundingBox().contains(from) || e.getBoundingBox().clip(from,to).isPresent()) return false;
        return true;
    }
}
