package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.belt.salvage.MovingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.List;

@Mixin(value=Entity.class,priority=850,remap=false)
public abstract class SalvageCollisionMixin {
    // Fold the static lattice into vanilla's axis sweep. A second independent sweep
    // can change the landing height after vanilla already cleared a horizontal wall.
    @ModifyVariable(method={"collideBoundingBox","m_198894_"},at=@At("HEAD"),argsOnly=true,ordinal=0,remap=false)
    private static List<VoxelShape> ia$rockShapes(List<VoxelShape> current,Entity e,Vec3 motion,AABB box,Level level,List<VoxelShape> input){
        return cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids.collisions(current,e,motion,box,level);
    }
    @Inject(method={"collideBoundingBox","m_198894_"},at=@At("RETURN"),cancellable=true,remap=false)
    private static void ia$movingHull(Entity e,Vec3 requested,AABB box,Level level,List<VoxelShape> shapes,CallbackInfoReturnable<Vec3> result){
        var move=result.getReturnValue();
        var clipped=MovingBase.clip(e,move,box,level);
        clipped=cn.minerealms.ImmersiveAstra.belt.vessel.VesselView.clip(e,clipped,box,level);
        if(clipped!=move)result.setReturnValue(clipped);
    }
}
