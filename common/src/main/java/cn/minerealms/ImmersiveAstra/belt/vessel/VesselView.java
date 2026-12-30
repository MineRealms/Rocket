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
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import org.joml.Quaternionf;

/** An exterior only. The authoritative construction and the real machines stay in the shipyard. */
public abstract class VesselView extends Entity {
    static final EntityDataAccessor<Integer> EQUIPMENT=SynchedEntityData.defineId(VesselView.class,EntityDataSerializers.INT);
    void mechanism(int tier,float coupling,boolean active,boolean gear){
        int flags=(tier&7)|((Math.max(0,Math.min(100,Math.round(coupling*100))))<<3)|(active?1024:0)|(gear?2048:0);
        if(entityData.get(EQUIPMENT)!=flags)entityData.set(EQUIPMENT,flags);
    }
    private float previousCoupling,stroke;
    float coupling(float partial){return previousCoupling+partial*(stroke-previousCoupling);}
    static final EntityDataAccessor<CompoundTag> WORKING=SynchedEntityData.defineId(VesselView.class,EntityDataSerializers.COMPOUND_TAG);
    static final EntityDataAccessor<CompoundTag> VISTA=SynchedEntityData.defineId(VesselView.class,EntityDataSerializers.COMPOUND_TAG);
    private CompoundTag before,now;
    public boolean isVista(){return (mechanism()&4096)!=0;}
    public float vista(String key,float partial){
        var value=now==null?entityData.get(VISTA):now;
        return before==null?value.getFloat(key):net.minecraft.util.Mth.lerp(partial,before.getFloat(key),value.getFloat(key));
    }
    double beltCoordinate(String key,float partial){
        var value=now==null?entityData.get(VISTA):now;
        if(!value.contains(key))return Double.NaN;
        return before==null||!before.contains(key)?value.getDouble(key):
                net.minecraft.util.Mth.lerp((double)partial,before.getDouble(key),value.getDouble(key));
    }
    public Quaternionf sceneRotation(float partial){return orientation(partial);}
    private long[] lastWork=new long[0];
    void working(List<BlockPos> positions){
        var next=positions.stream().limit(64).mapToLong(BlockPos::asLong).toArray();
        if(Arrays.equals(next,lastWork))return;
        lastWork=next;
        var data=entityData.get(WORKING).copy();data.putLongArray("cells",next);entityData.set(WORKING,data);
    }
    long[] activeCells(){return entityData.get(WORKING).getLongArray("cells");}

    // Only open/closed bits and local coordinates cross the boundary. Never forward an
    // update tag: some containers include private inventories even in their client data.
    void sampleLids(net.minecraft.server.level.ServerLevel inner,BlockPos plot) {
        if(geometry.lids.isEmpty()&&!entityData.get(WORKING).contains("open"))return;
        var open=new ArrayList<Long>();
        for(var local:geometry.lids){
            var at=plot.offset(local);
            if(!inner.hasChunkAt(at))continue;
            var be=inner.getBlockEntity(at);
            if(openCargo.containsKey(at)||be instanceof ChestBlockEntity&&ChestBlockEntity.getOpenCount(inner,at)>0
                    ||be instanceof ShulkerBoxBlockEntity box&&switch(box.getAnimationStatus()){
                        case OPENED,OPENING->true;
                        default->false;
                    })open.add(local.asLong());
        }
        var data=entityData.get(WORKING);
        if(open.isEmpty()&&!data.contains("open"))return;
        var next=data.copy();
        if(open.isEmpty())next.remove("open");
        else next.putLongArray("open",open);
        entityData.set(WORKING,next);
    }

    void mirrorEquipment(VesselView source) {
        if(mechanism()!=source.mechanism())entityData.set(EQUIPMENT,source.mechanism());
        var info=source.entityData.get(WORKING);
        if(!info.equals(entityData.get(WORKING)))entityData.set(WORKING,info.copy());
    }

    private record Lid(float before,float now){}
    private final Map<BlockPos,Lid> hinges=new HashMap<>();
    private void animateLids(){
        if(geometry==null||geometry.lids.isEmpty()){hinges.clear();return;}
        var active=entityData.get(WORKING).getLongArray("open");
        if(active.length==0&&hinges.isEmpty())return;
        var open=new HashSet<BlockPos>();
        for(long key:active){
            var pos=BlockPos.of(key);
            if(geometry.lids.contains(pos))open.add(pos);
        }
        for(var pos:open)hinges.putIfAbsent(pos,new Lid(0,0));
        hinges.replaceAll((pos,lid)->new Lid(lid.now,open.contains(pos)?Math.min(1,lid.now+.1f):Math.max(0,lid.now-.1f)));
        hinges.values().removeIf(lid->lid.before==0&&lid.now==0);
    }
    float lid(BlockPos pos,float partial){
        var lid=hinges.get(pos);
        return lid==null?0:net.minecraft.util.Mth.lerp(partial,lid.before,lid.now);
    }
    // Meteor projections use the same network palette as ships but have their own
    // continuous collision test. They cannot be boarded or pin the ship in place.
    void meteor(){entityData.set(EQUIPMENT,8192);noPhysics=true;}
    boolean isMeteor(){return (mechanism()&8192)!=0;}
    boolean isGear(){return (mechanism()&2048)!=0;}
    @Override public boolean isSpectator(){return isGear()||isMeteor()||super.isSpectator();}
    int mechanism(){return entityData.get(EQUIPMENT);}
    // Vanilla tracking sends a complete set on first sight, then only changed palettes.
    static final List<EntityDataAccessor<CompoundTag>> GRIDS=grids();
    private static List<EntityDataAccessor<CompoundTag>> grids(){
        var result=new ArrayList<EntityDataAccessor<CompoundTag>>();
        for(int i=0;i<VesselGeometry.REGIONS;i++)result.add(SynchedEntityData.defineId(VesselView.class,EntityDataSerializers.COMPOUND_TAG));
        return List.copyOf(result);
    }
    private List<Map<BlockPos,BlockState>> regions;
    private boolean dirtyGeometry;
    private void syncRegions(){
        var next=geometry.split();
        for(int i=0;i<next.size();i++){
            var part=next.get(i);
            if(regions==null?part.isEmpty()&&i!=0:part.equals(regions.get(i)))continue;
            entityData.set(GRIDS.get(i),VesselGeometry.encode(part));
        }
        regions=next;
    }
    private void receiveGeometry(){
        if(!dirtyGeometry)return;
        var all=new HashMap<BlockPos,BlockState>();
        for(int i=0;i<GRIDS.size();i++){
            var data=entityData.get(GRIDS.get(i));
            if(data.isEmpty())continue;
            var part=VesselGeometry.decodeCells(data);
            for(var pos:part.keySet())if(VesselGeometry.region(pos)!=i)throw new IllegalArgumentException("Invalid vessel region");
            all.putAll(part);
        }
        geometry=new VesselGeometry(all);
        dirtyGeometry=false;
        refresh();index();
    }
    static final EntityDataAccessor<Quaternionf> POSE=SynchedEntityData.defineId(VesselView.class,EntityDataSerializers.QUATERNION);
    private static final Map<Level,List<WeakReference<VesselView>>> ACTIVE=Collections.synchronizedMap(new WeakHashMap<>());
    private boolean indexed,receivedPose;
    private long revision;
    VesselGeometry geometry;
    final Map<BlockPos,CabinCargo> openCargo=new HashMap<>();
    Vec3 localPoint(Vec3 point){return frame.local(point.subtract(position()));}
    Vec3 localVector(Vec3 vector){return frame.local(vector);}
    Vec3 worldVector(Vec3 vector){return frame.world(vector);}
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
            syncRegions();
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
            if(v!=null&&v!=self&&!v.isMeteor()&&!v.isRemoved()&&v.getBoundingBox().intersects(area)&&!out.contains(v))out.add(v);
        }
    }

    private void index() {
        if (indexed||isGear()||isMeteor()||isRemoved()||level().dimension().equals(Vessels.WORLD)) return;
        var list=ACTIVE.computeIfAbsent(level(),k->new ArrayList<>());
        list.removeIf(ref->ref.get()==null);
        list.add(new WeakReference<>(this));
        indexed=true;
    }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (level()==null||!level().isClientSide) return;
        if (GRIDS.contains(key)) {
            dirtyGeometry=true;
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
            if(isVista()){
                noCulling=true;before=now;now=entityData.get(VISTA);
            }
            receiveGeometry();
            animateLids();
            previousCoupling=stroke;
            stroke=((mechanism()>>3)&127)/100f;
            if(tickCount<2)previousCoupling=stroke;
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
        if(isGear()){setBoundingBox(new AABB(position(),position()).inflate(10));return;}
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
        if (player instanceof ServerPlayer p) {
            if(p.isShiftKeyDown()){
                var ship=Vessels.log(p.server).ships.get(getUUID());
                if(ship!=null&&ship.view==this&&CabinCargo.open(p,ship,null))return InteractionResult.CONSUME;
                Vessels.tell(p,"denied");
                return InteractionResult.FAIL;
            }
            return reachable(p)&&Vessels.enter(p,getUUID()) ? InteractionResult.CONSUME : InteractionResult.FAIL;
        }
        return InteractionResult.SUCCESS;
    }

    @Override public boolean isPickable() {return !isGear()&&!isMeteor()&&!level().dimension().equals(Vessels.WORLD)&&geometry!=null&&!isRemoved();}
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
        var nearby=list.size()>8 ? level.getEntitiesOfClass(VesselView.class,swept.inflate(40)) : null;
        int n=nearby==null?list.size():nearby.size();
        for (int iteration=0;iteration<3&&move.lengthSqr()>1e-16;iteration++) {
            var hit=new VesselFrame.Hit();
            for (int i=0;i<n;i++) {
                var v=nearby==null?list.get(i).get():nearby.get(i);
                if (v==null||v.isRemoved()||v.isMeteor()||v.geometry==null||!v.getBoundingBox().intersects(swept)) continue;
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
