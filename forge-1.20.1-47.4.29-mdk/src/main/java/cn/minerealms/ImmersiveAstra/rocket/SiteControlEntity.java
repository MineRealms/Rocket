package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.launch.GroundOperations;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;
import java.util.UUID;

/** Small pickable call station. Visible geometry belongs to the launch-site mesh. */
public final class SiteControlEntity extends Entity {
    private static final EntityDataAccessor<CompoundTag> DATA=SynchedEntityData.defineId(SiteControlEntity.class,EntityDataSerializers.COMPOUND_TAG);
    public SiteControlEntity(EntityType<? extends SiteControlEntity> type,Level level) { super(type,level); }
    @Override protected void defineSynchedData() { entityData.define(DATA,new CompoundTag()); }
    public void configure(BlockPos controller,UUID site,boolean upper) {
        configure(controller,site,upper?1:0);
    }
    public void configure(BlockPos controller,UUID site,int station) {
        CompoundTag t=new CompoundTag();t.putLong("Controller",controller.asLong());t.putUUID("Site",site);t.putInt("Station",station);entityData.set(DATA,t);
    }
    public UUID siteId() { var t=entityData.get(DATA);return t.hasUUID("Site")?t.getUUID("Site"):getUUID(); }
    public int station() { var t=entityData.get(DATA);return t.contains("Station")?t.getInt("Station"):t.getBoolean("Upper")?1:0; }
    public boolean upper() { return station()==1; }
    @Override public boolean isPickable() { return true; }
    @Override public boolean isNoGravity() { return true; }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
    @Override public void tick() {
        super.tick();
        if(!level().isClientSide&&tickCount>40) {
            var site=GroundOperations.get(level(),BlockPos.of(entityData.get(DATA).getLong("Controller")));
            if(site==null||!site.commissioned()||!site.siteId().equals(siteId()))discard();
            else if(station()==2&&site.pad()!=null)setPos(site.pad().local(new net.minecraft.world.phys.Vec3(23.05,site.pad().elevatorY()+.7,1.5)));
        }
    }
    @Override public InteractionResult interact(Player player,InteractionHand hand) {
        if(hand!=InteractionHand.MAIN_HAND||player.distanceToSqr(this)>64)return InteractionResult.PASS;
        if(!level().isClientSide) {
            var site=GroundOperations.get(level(),BlockPos.of(entityData.get(DATA).getLong("Controller")));
            if(site!=null&&site.commissioned()&&site.siteId().equals(siteId())) {
                var pad=site.pad();
                boolean up=pad!=null&&(station()==2?pad.elevatorY()<(LaunchPadEntity.UPPER+LaunchPadEntity.LOWER)/2:upper());
                site.action(player.isShiftKeyDown()&&station()!=2?7:up?5:6);
                player.displayClientMessage(Component.translatable(player.isShiftKeyDown()&&station()!=2?"immersiveastra.ground.bridge":up?"immersiveastra.ground.lift_up":"immersiveastra.ground.lift_down"),true);
            }
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }
    @Override protected void addAdditionalSaveData(CompoundTag t) { t.put("Control",entityData.get(DATA).copy()); }
    @Override protected void readAdditionalSaveData(CompoundTag t) { entityData.set(DATA,t.getCompound("Control").copy()); }
}
