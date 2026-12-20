package cn.minerealms.ImmersiveAstra.belt.salvage;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import net.minecraft.core.Direction;
import java.util.*;
import java.lang.ref.WeakReference;

/** Only a pose and a public palette go over the wire. The server owns every transition. */
public abstract class MovingBase extends Entity {
    static final EntityDataAccessor<CompoundTag> DATA=SynchedEntityData.defineId(MovingBase.class,EntityDataSerializers.COMPOUND_TAG);
    private static final Map<Level,List<WeakReference<MovingBase>>> ACTIVE=Collections.synchronizedMap(new WeakHashMap<>());
    private boolean indexed;
    private Vec3 next;
    private int steps;
    private CompoundTag last;
    Hull hull;
    private Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.state.BlockState> palette;
    /** Public geometry for cabin windows. Cargo, owner and encounter NBT stay on the server. */
    public Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.state.BlockState> publicCells(){
        if(hull==null)return Map.of();
        if(palette==null){
            var cells=new HashMap<net.minecraft.core.BlockPos,net.minecraft.world.level.block.state.BlockState>();
            for(var c:hull.cells)cells.put(c.pos(),c.state());
            palette=Map.copyOf(cells);
        }
        return palette;
    }
    SalvageBook.Row row;
    public MovingBase(EntityType<?> type,Level level){
        super(type,level);
        setInvulnerable(true);setNoGravity(true);
    }
    void attach(SalvageBook.Row r){
        row=r;hull=r.hull;palette=null;
        entityData.set(DATA,hull.encode());
        setPos(r.pos);
        refreshBox();
    }
    void receive(double x,double y,double z,int count){
        next=new Vec3(x,y,z);steps=Math.min(3,Math.max(1,count));
        if(distanceToSqr(next)>64){setPos(next);setOldPosAndRot();steps=0;}
    }
    boolean supports(Entity rider,Vec3 origin){
        var box=rider.getBoundingBox();
        return !rider.isPassenger()&&rider instanceof LivingEntity&&hull.intersects(origin,box.move(0,-.035,0))
                &&!hull.intersects(origin,box.deflate(.00001));
    }
    void refreshBox(){
        if(hull!=null)setBoundingBox(hull.bounds.move(position()));
    }
    @Override public void tick(){
        super.tick();
        setDeltaMovement(Vec3.ZERO);
        if(!indexed){
            ACTIVE.computeIfAbsent(level(),k->new ArrayList<>()).add(new WeakReference<>(this));
            indexed=true;
        }
        if(level().isClientSide){
            CompoundTag now=entityData.get(DATA);
            if(last!=now&&!now.isEmpty()){
                last=now;
                hull=Hull.decode(now);
            }
            if(steps>0){
                Vec3 from=position(),to=from.lerp(next,1d/steps--);
                // The local player's movement packets would otherwise undo server deck motion.
                // Other players are already interpolated by their own entity trackers.
                if(hull!=null&&to.distanceToSqr(from)<=1){
                    for(var player:level().players()){
                        if(!player.isLocalPlayer()||player.noPhysics||player.isPassenger()||player.isSpectator())continue;
                        var feet=player.getBoundingBox();
                        if(!supports(player,from))continue;
                        var d=to.subtract(from);
                        var swept=feet.expandTowards(d).deflate(1e-6);
                        if(!level().getBlockCollisions(player,swept).iterator().hasNext()){
                            player.setPos(player.position().add(d));
                            player.fallDistance=0;
                        }
                    }
                }
                setPos(to);
            }
        }else if(row==null||row.view!=this||!row.active()){
            discard();return;
        }else SalvageMotion.tick((ServerLevel)level(),row);
        refreshBox();
    }
    @Override public void remove(RemovalReason reason){
        super.remove(reason);
        var list=ACTIVE.get(level());
        if(list!=null)list.removeIf(ref->ref.get()==null||ref.get()==this);
        indexed=false;
        if(row!=null&&row.view==this)row.view=null;
    }
    @Override public net.minecraft.world.InteractionResult interact(net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand){
        if(player instanceof ServerPlayer p && hand==net.minecraft.world.InteractionHand.MAIN_HAND)Salvage.help(p);
        return net.minecraft.world.InteractionResult.sidedSuccess(level().isClientSide);
    }
    @Override public boolean isPickable(){return !isRemoved();}
    @Override public boolean shouldBeSaved(){return false;}
    @Override protected void readAdditionalSaveData(CompoundTag t){}
    @Override protected void addAdditionalSaveData(CompoundTag t){}
    // Run after vanilla clipping. Only shorten movement on each axis, including for clients.
    public static Vec3 clip(Entity e,Vec3 move,AABB box,Level level){
        if(e==null||e.noPhysics||e instanceof MovingBase||move.lengthSqr()<1e-16||ACTIVE.isEmpty())return move;
        var views=ACTIVE.get(level);
        if(views==null||views.isEmpty())return move;
        List<VoxelShape> shapes=null;
        AABB swept=box.expandTowards(move).inflate(1e-6);
        // Use the level's entity section index for large fleets. Small local lists cost no query.
        var nearby=views.size()>8?level.getEntitiesOfClass(MovingHull.class,swept.inflate(4)):null;
        int n=nearby==null?views.size():nearby.size();
        for(int i=0;i<n;i++){
            var v=nearby==null?views.get(i).get():nearby.get(i);
            if(v==null||v.isRemoved()||v.hull==null||!v.getBoundingBox().intersects(swept))continue;
            for(var local:v.hull.boxes){
                var part=local.move(v.position());
                if(part.intersects(swept)){
                    if(shapes==null)shapes=new ArrayList<>();
                    shapes.add(Shapes.create(part));
                }
            }
        }
        if(shapes==null)return move;
        double y=Shapes.collide(Direction.Axis.Y,box,shapes,move.y);
        box=box.move(0,y,0);
        boolean zFirst=Math.abs(move.x)<Math.abs(move.z);
        double z=zFirst?Shapes.collide(Direction.Axis.Z,box,shapes,move.z):0;
        double x=Shapes.collide(Direction.Axis.X,box.move(0,0,z),shapes,move.x);
        if(!zFirst)z=Shapes.collide(Direction.Axis.Z,box.move(x,0,0),shapes,move.z);
        return new Vec3(x,y,z);
    }
}
