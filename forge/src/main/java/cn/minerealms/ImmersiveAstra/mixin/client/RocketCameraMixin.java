package cn.minerealms.ImmersiveAstra.mixin.client;

import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import cn.minerealms.ImmersiveAstra.client.rocket.RocketClient;
import cn.minerealms.ImmersiveAstra.client.rocket.LunarFlightClient;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity;
import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.client.Camera;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=Camera.class,remap=false)
public abstract class RocketCameraMixin {
    @Shadow(aliases={"f_90552_"},remap=false) private Vec3 position;
    @Shadow(aliases={"f_90553_"},remap=false) @Final private BlockPos.MutableBlockPos blockPosition;

    @Group(name="immersiveastra$cabinCamera",min=1,max=1)
    @Inject(method="setup",at=@At("TAIL"),remap=false,require=0)
    private void immersiveastra$developmentEye(BlockGetter level,Entity entity,boolean detached,boolean mirrored,float partialTick,CallbackInfo ci){immersiveastra$cabinEye(entity,detached,mirrored,partialTick);}

    @Group(name="immersiveastra$cabinCamera",min=1,max=1)
    @Inject(method="m_90575_",at=@At("TAIL"),remap=false,require=0)
    private void immersiveastra$productionEye(BlockGetter level,Entity entity,boolean detached,boolean mirrored,float partialTick,CallbackInfo ci){immersiveastra$cabinEye(entity,detached,mirrored,partialTick);}

    private void immersiveastra$cabinEye(Entity entity,boolean detached,boolean mirrored,float partialTick){
        Entity vessel=entity.getVehicle();
        if (detached && vessel instanceof cn.minerealms.ImmersiveAstra.freight.OrbitalFerry ferry && !ferry.freighter()) {
            position=cn.minerealms.ImmersiveAstra.shipyard.shared.FerryWindow.chase(entity,ferry,mirrored,partialTick);
            blockPosition.set(position.x,position.y,position.z);
            return;
        }
        if (vessel instanceof ElevatorCabinEntity cabin) {
            Vec3 origin = cabin.getPosition(partialTick);
            if (!detached) {
                position = origin.add(cabin.riderOffset(cabin.getViewYRot(partialTick))).add(0, entity.getEyeHeight(), 0);
            } else {
                Vec3 center = origin.add(0, cabin.heavy() ? 6 : 2.5, 0);
                Vec3 direction = entity.getViewVector(partialTick).scale(mirrored ? -1 : 1);
                Vec3 wanted = center.subtract(direction.scale(cabin.heavy() ? 28 : 9));
                HitResult obstruction = entity.level().clip(new ClipContext(center, wanted,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
                position = obstruction.getType() == HitResult.Type.MISS ? wanted : obstruction.getLocation().add(direction.scale(.3));
            }
            blockPosition.set(position.x, position.y, position.z);
            return;
        }
        if(LunarFlightClient.active(vessel)){
            Vec3 eye=vessel instanceof HvRocketEntity h?h.renderEye(partialTick, entity):((LunarCraftEntity)vessel).renderEye(partialTick);
            if(!detached)position=eye;
            else{
                Vec3 center=eye;
                if(vessel instanceof HvRocketEntity h&&(h.parts()&1)!=0)center=h.renderLocalToWorld(new Vec3(0,-18,0),partialTick);
                Vec3 direction=entity.getViewVector(partialTick).scale(mirrored?-1:1);
                Vec3 wanted=center.subtract(direction.scale(LunarFlightClient.distance(vessel)));
                HitResult obstruction=entity.level().clip(new ClipContext(center,wanted,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,entity));
                position=obstruction.getType()==HitResult.Type.MISS?wanted:obstruction.getLocation().add(direction.scale(.3));
            }
            blockPosition.set(position.x,position.y,position.z);return;
        }
        if(!(entity.getVehicle() instanceof RocketEntity rocket))return;
        if(!detached)position=rocket.renderEye(partialTick, entity);
        else{
            Vec3 center=rocket.renderLocalToWorld(new Vec3(0,RocketClient.cameraCenter(rocket),0),partialTick);
            Vec3 direction=entity.getViewVector(partialTick).scale(mirrored?-1:1);
            Vec3 wanted=center.subtract(direction.scale(RocketClient.cameraDistance(rocket)));
            HitResult obstruction=entity.level().clip(new ClipContext(center,wanted,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,entity));
            position=obstruction.getType()==HitResult.Type.MISS?wanted:obstruction.getLocation().add(direction.scale(.3));
        }
        blockPosition.set(position.x,position.y,position.z);
    }
}
