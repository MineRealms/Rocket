package cn.minerealms.ImmersiveAstra.belt.asteroid;

import cn.minerealms.ImmersiveAstra.expedition.BeltField;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;

/** A disposable projection. The spatial index owns the body and the world save owns its edits.
 * No centre-based vanilla tracking: a 190m body can cover observers in disjoint chunk sets. */
public abstract class AsteroidEntity extends Entity {
    private AsteroidShape shape;
    protected AsteroidEntity(EntityType<?> type,Level level){
        super(type,level);noPhysics=true;noCulling=true;setNoGravity(true);
    }
    public AsteroidShape shape(){return shape;}
    public BeltField.Rock rock(){return shape==null?null:shape.rock();}
    public int extent(){return shape==null?0:shape.extent();}
    public int revision(){return shape==null?0:shape.edits.version;}
    public int material(int x,int y,int z){return shape==null?0:shape.material(x,y,z);}
    void bind(AsteroidShape shape,double x,double y,double z){
        this.shape=shape;setPos(x,y,z);setOldPosAndRot();
    }
    @Override public boolean broadcastToPlayer(ServerPlayer p){return false;}
    @Override public boolean isPickable(){return false;}
    @Override public boolean isSpectator(){return true;}
    @Override public boolean isAttackable(){return false;}
    @Override public boolean shouldBeSaved(){return false;}
    @Override public boolean shouldRenderAtSqrDistance(double distance){return true;}
    @Override public void tick(){setDeltaMovement(0,0,0);}
    @Override protected void readAdditionalSaveData(CompoundTag tag){}
    @Override protected void addAdditionalSaveData(CompoundTag tag){}
}
