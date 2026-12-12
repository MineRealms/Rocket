package cn.minerealms.ImmersiveAstra.lunar;

import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;
import java.util.*;
import java.util.function.Function;

/** Target chunks are prepared by the caller; transfer preserves UUID and separately handles players. */
public final class SpaceTransit {
    private static final ThreadLocal<Boolean> INTERNAL=ThreadLocal.withInitial(()->false);
    private SpaceTransit(){}
    public static boolean internal(){return INTERNAL.get();}
    public static void authorized(Runnable action){boolean old=INTERNAL.get();INTERNAL.set(true);try{action.run();}finally{INTERNAL.set(old);}}
    public static Entity move(Entity ship,ServerLevel target,Vec3 position){
        List<Entity> riders=List.copyOf(ship.getPassengers());Vec3 velocity=ship.getDeltaMovement();
        com.mojang.logging.LogUtils.getLogger().info("ASTRA_TRANSIT_BEGIN entity={} source={} target={} age={} position={} passengers={}",ship.getUUID(),ship.level().dimension().location(),target.dimension().location(),ship.tickCount,position,riders.size());
        authorized(ship::ejectPassengers);
        Entity moved=ship.changeDimension(target,new ITeleporter(){
            @Override public PortalInfo getPortalInfo(Entity entity,ServerLevel level,Function<ServerLevel,PortalInfo> fallback){return new PortalInfo(position,velocity,ship.getYRot(),ship.getXRot());}
            @Override public boolean isVanilla(){return false;}
            @Override public boolean playTeleportSound(ServerPlayer p,ServerLevel a,ServerLevel b){return false;}
        });
        if(moved==null){for(Entity rider:riders)rider.startRiding(ship,true);com.mojang.logging.LogUtils.getLogger().warn("ASTRA_TRANSIT_REJECTED entity={} target={}",ship.getUUID(),target.dimension().location());return null;}
        moved.setPos(position);moved.setOldPosAndRot();
        for(Entity rider:riders){
            if(rider instanceof ServerPlayer player){player.teleportTo(target,position.x,position.y,position.z,player.getYRot(),player.getXRot());player.startRiding(moved,true);}
            else {Entity next=rider.changeDimension(target,new ITeleporter(){@Override public PortalInfo getPortalInfo(Entity e,ServerLevel l,Function<ServerLevel,PortalInfo> fallback){return new PortalInfo(position,velocity,e.getYRot(),e.getXRot());}@Override public boolean isVanilla(){return false;}});if(next!=null)next.startRiding(moved,true);}
        }
        com.mojang.logging.LogUtils.getLogger().info("ASTRA_TRANSIT_END entity={} target={} sourceRemoved={} destinationRemoved={} registered={}",moved.getUUID(),target.dimension().location(),ship.isRemoved(),moved.isRemoved(),target.getEntity(moved.getUUID())==moved);
        return moved;
    }
}
