package cn.minerealms.ImmersiveAstra.belt.vessel;

import java.lang.ref.WeakReference;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import org.joml.Quaternionf;

/** An exterior only. The authoritative construction and the real machines stay in the shipyard. */
public abstract class VesselView extends Entity {
    static final EntityDataAccessor<CompoundTag> GRID=SynchedEntityData.defineId(VesselView.class,EntityDataSerializers.COMPOUND_TAG);
    static final EntityDataAccessor<Quaternionf> POSE=SynchedEntityData.defineId(VesselView.class,EntityDataSerializers.QUATERNION);
    private static final Map<Level,List<WeakReference<VesselView>>> ACTIVE=Collections.synchronizedMap(new WeakHashMap<>());
    private boolean indexed,receivedPose;
    private long revision;
    VesselGeometry geometry;
    private final Quaternionf attitude=new Quaternionf(),previous=new Quaternionf();
    private VesselFrame frame=new VesselFrame(attitude);
    private Vec3 destination;
    private int steps;

    protected VesselView(EntityType<?> type,Level level) {
        super(type,level);
        setInvulnerable(true);
        setNoGravity(true);
    }

    /** Origin and each integral local coordinate denote cell centers. Never retain the caller's map. */
    public final void project(Vec3 origin,Quaternionf orientation,Map<BlockPos,BlockState> cells,long revision) {
        if (level().isClientSide) throw new IllegalStateException("Server projection only");
        if (!Double.isFinite(origin.lengthSqr())||!Float.isFinite(orientation.lengthSquared())||orientation.lengthSquared()<1e-12)
            throw new IllegalArgumentException("Invalid vessel pose");
        boolean initial=geometry==null;
        if (initial||this.revision!=revision) {
            geometry=new VesselGeometry(cells);
            this.revision=revision;
            entityData.set(GRID,geometry.encode());
        }
        var q=new Quaternionf(orientation).normalize();
        if (attitude.dot(q)<0) q.set(-q.x,-q.y,-q.z,-q.w);
        if (!attitude.equals(q)) {
            setAttitude(q);
            entityData.set(POSE,q);
        }
        setPos(origin);
        if (initial) setOldPosAndRot();
        refresh();
        index();
    }

    private void setAttitude(Quaternionf q) {
        attitude.set(q);
        frame=new VesselFrame(attitude);
    }

    static void nearby(Level level,AABB area,Entity self,List<Entity> out){
        var list=ACTIVE.get(level);
        if(list==null)return;
        for(var ref:list){
            var v=ref.get();
            if(v!=null&&v!=self&&!v.isRemoved()&&v.getBoundingBox().intersects(area)&&!out.contains(v))out.add(v);
        }
    }

    private void index() {
        if (indexed||isRemoved()||level().dimension().equals(Vessels.WORLD)) return;
        var list=ACTIVE.computeIfAbsent(level(),k->new ArrayList<>());
        list.removeIf(ref->ref.get()==null);
        list.add(new WeakReference<>(this));
        indexed=true;
    }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (level()==null||!level().isClientSide) return;
        if (GRID.equals(key)) {
            geometry=VesselGeometry.decode(entityData.get(GRID));
            refresh();
            index();
        } else if (POSE.equals(key)&&!receivedPose) {
            setAttitude(entityData.get(POSE));
            previous.set(attitude);
            receivedPose=true;
            refresh();
        }
    }

    final void receive(double x,double y,double z,int count,boolean teleport) {
        destination=new Vec3(x,y,z);
        steps=Math.max(1,Math.min(3,count));
        if (teleport||distanceToSqr(destination)>144) {
            setPos(destination);
            setOldPosAndRot();
            steps=0;
            refresh();
        }
    }

    final Quaternionf orientation(float partial) {
        return new Quaternionf(previous).slerp(attitude,Math.min(1,Math.max(0,partial))).normalize();
    }

    @Override public void tick() {
        super.tick();
        setDeltaMovement(Vec3.ZERO);
        if (level().isClientSide) {
            previous.set(attitude);
            var target=entityData.get(POSE);
            if (!target.equals(attitude)) {
                var next=steps<=1 ? target : new Quaternionf(attitude).slerp(target,1f/steps).normalize();
                setAttitude(next);
            }
            receivedPose=true;
            if (steps>0) setPos(position().lerp(destination,1d/steps--));
        }
        refresh();
        index();
    }

    private void refresh() {
        if (geometry!=null) setBoundingBox(frame.worldBounds(geometry.bounds,position()));
    }

    public final boolean intersects(AABB worldBox) {
        return !level().dimension().equals(Vessels.WORLD)&&geometry!=null&&getBoundingBox().intersects(worldBox)&&frame.intersects(geometry,position(),worldBox);
    }

    /** Board only when the sight line reaches a solid surface. */
    private boolean reachable(Player player) {
        if (geometry==null||player.level()!=level()||!player.isAlive()||isRemoved()) return false;
        Vec3 start=player.getEyePosition();
        Vec3 end=player.pick(6,1,false).getLocation();
        var a=frame.local(start.subtract(position()));
        var b=frame.local(end.subtract(position()));
        for (var part:geometry.solid) if (part.contains(a)||part.clip(a,b).isPresent()) return true;
        return false;
    }

    @Override public InteractionResult interact(Player player,InteractionHand hand) {
        if (hand!=InteractionHand.MAIN_HAND||level().dimension().equals(Vessels.WORLD)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer p)
            return reachable(p)&&Vessels.enter(p,getUUID()) ? InteractionResult.CONSUME : InteractionResult.FAIL;
        return InteractionResult.SUCCESS;
    }

    @Override public boolean isPickable() {return !level().dimension().equals(Vessels.WORLD)&&geometry!=null&&!isRemoved();}
    @Override public boolean shouldBeSaved() {return false;}
    @Override protected void readAdditionalSaveData(CompoundTag data) {}
    @Override protected void addAdditionalSaveData(CompoundTag data) {}
    @Override public void remove(RemovalReason reason) {
        super.remove(reason);
        var list=ACTIVE.get(level());
        if (list!=null) list.removeIf(ref->ref.get()==null||ref.get()==this);
        indexed=false;
    }

    /** Continuous sweep after vanilla collision clipping, with bounded sliding at seams. */
    public static Vec3 clip(Entity e,Vec3 move,AABB box,Level level) {
        if (e==null||e.noPhysics||e instanceof VesselView||move.lengthSqr()<1e-16) return move;
        var list=ACTIVE.get(level);
        if (list==null||list.isEmpty()) return move;
        var total=Vec3.ZERO;
        var swept=box.expandTowards(move).inflate(1e-6);
        var nearby=list.size()>8 ? level.getEntitiesOfClass(VesselView.class,swept.inflate(16)) : null;
        int n=nearby==null?list.size():nearby.size();
        for (int iteration=0;iteration<3&&move.lengthSqr()>1e-16;iteration++) {
            var hit=new VesselFrame.Hit();
            for (int i=0;i<n;i++) {
                var v=nearby==null?list.get(i).get():nearby.get(i);
                if (v==null||v.isRemoved()||v.geometry==null||!v.getBoundingBox().intersects(swept)) continue;
                if (nearby==null&&level.getEntity(v.getId())!=v) continue;
                v.frame.sweep(v.geometry,v.position(),box,move,hit);
            }
            if (hit.normal==null) return total==Vec3.ZERO ? move : total.add(move);
            var step=move.scale(Math.max(0,hit.time-1e-7/Math.max(1,move.length())));
            total=total.add(step);
            box=box.move(step);
            move=VesselFrame.slide(move.scale(1-hit.time),hit.normal);
        }
        return total;
    }
}
