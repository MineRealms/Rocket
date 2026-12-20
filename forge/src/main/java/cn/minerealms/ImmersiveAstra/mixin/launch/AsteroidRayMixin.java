package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value=ClipContext.class,remap=false)
public abstract class AsteroidRayMixin {
    @Unique private boolean ia$rockProjectile;

    @Inject(method="<init>(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/level/ClipContext$Block;Lnet/minecraft/world/level/ClipContext$Fluid;Lnet/minecraft/world/entity/Entity;)V",at=@At("RETURN"),remap=false)
    private void ia$mark(Vec3 start,Vec3 end,ClipContext.Block block,ClipContext.Fluid fluid,Entity e,CallbackInfo ci){
        ia$rockProjectile=e instanceof Projectile&&e.level().dimension().equals(Expeditions.BELT);
    }

    @Inject(method={"getBlockShape","m_45694_"},at=@At("HEAD"),cancellable=true,remap=false)
    private void ia$projectile(BlockState state,BlockGetter world,BlockPos pos,CallbackInfoReturnable<VoxelShape> result){
        if(ia$rockProjectile&&world instanceof Level level&&Asteroids.material(level,pos)!=0)
            result.setReturnValue(Shapes.block());
    }
}
