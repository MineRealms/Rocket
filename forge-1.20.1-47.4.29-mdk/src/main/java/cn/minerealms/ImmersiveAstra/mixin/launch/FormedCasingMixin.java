package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.launch.SiteMasks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=BlockBehaviour.BlockStateBase.class,remap=false)
public abstract class FormedCasingMixin {
    @Inject(method={"getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;","m_60812_"},at=@At("HEAD"),cancellable=true,remap=false)
    private void astra$cached(BlockGetter level,BlockPos pos,CallbackInfoReturnable<VoxelShape> result) {
        if(SiteMasks.hidden(level,pos,(BlockState)(Object)this)) result.setReturnValue(Shapes.empty());
    }
    @Inject(method={"getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;","m_60742_"},at=@At("HEAD"),cancellable=true,remap=false)
    private void astra$context(BlockGetter level,BlockPos pos,CollisionContext context,CallbackInfoReturnable<VoxelShape> result) {
        if(SiteMasks.hidden(level,pos,(BlockState)(Object)this)) result.setReturnValue(Shapes.empty());
    }
}
