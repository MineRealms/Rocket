package cn.minerealms.ImmersiveAstra.space.mixin;

import cn.minerealms.ImmersiveAstra.space.SpaceEnvironment;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BucketItem.class, remap = false)
abstract class SpaceBucketMixin {
    @Inject(method = "canBlockContainFluid", at = @At("HEAD"), cancellable = true)
    private void astra$aimAtAdjacentBlock(Player player, Level level, BlockPos pos, BlockState state, CallbackInfoReturnable<Boolean> info) {
        if (astra$coldWaterlog(level, pos, state)) info.setReturnValue(false);
    }

    @Inject(method = "emptyContents(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/BlockHitResult;Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At("HEAD"), cancellable = true)
    private void astra$preserveBucket(Player player, Level level, BlockPos pos, BlockHitResult hit, ItemStack bucket,
                                      CallbackInfoReturnable<Boolean> info) {
        if (astra$coldWaterlog(level, pos, level.getBlockState(pos))) info.setReturnValue(false);
    }

    private boolean astra$coldWaterlog(Level level, BlockPos pos, BlockState state) {
        return state.hasProperty(BlockStateProperties.WATERLOGGED)
                && ((BucketItem) (Object) this).content.is(FluidTags.WATER)
                && SpaceEnvironment.unheated(level, pos);
    }
}
