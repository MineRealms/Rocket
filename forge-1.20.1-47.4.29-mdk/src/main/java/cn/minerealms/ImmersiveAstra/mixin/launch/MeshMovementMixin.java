package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.launch.physics.LaunchCollisions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.world.entity.MoverType;
import java.util.List;

@Mixin(value=Entity.class,remap=false)
public abstract class MeshMovementMixin {
    @Inject(method={"move","m_6478_"},at=@At("RETURN"),remap=false)
    private void astra$actualSupport(MoverType type,Vec3 motion,CallbackInfo callback) {
        LaunchCollisions.trackSupport((Entity)(Object)this);
    }
    @Unique private static final ThreadLocal<Boolean> astra$rechecking=ThreadLocal.withInitial(()->false);
    @Inject(method={"collideBoundingBox","m_198894_"},at=@At("RETURN"),cancellable=true,remap=false)
    private static void astra$mesh(Entity entity,Vec3 requested,AABB bounds,Level level,List<VoxelShape> shapes,CallbackInfoReturnable<Vec3> result) {
        if(astra$rechecking.get()) return;
        Vec3 clipped=LaunchCollisions.constrain(entity,result.getReturnValue(),bounds,level);
        if(clipped.distanceToSqr(result.getReturnValue())<1e-18) return;
        // Sliding along a rotated mesh can introduce a new component; check vanilla blocks again.
        astra$rechecking.set(true);
        try {
            Vec3 blocks=Entity.collideBoundingBox(entity,clipped,bounds,level,shapes);
            Vec3 both=LaunchCollisions.constrain(entity,blocks,bounds,level);
            if(both.distanceToSqr(blocks)>1e-12) {
                Vec3 finalBlocks=Entity.collideBoundingBox(entity,both,bounds,level,shapes);
                if(LaunchCollisions.constrain(entity,finalBlocks,bounds,level).distanceToSqr(finalBlocks)>1e-10)
                    finalBlocks=Vec3.ZERO;
                result.setReturnValue(finalBlocks);
            } else result.setReturnValue(blocks);
        } finally { astra$rechecking.remove(); }
    }
}
