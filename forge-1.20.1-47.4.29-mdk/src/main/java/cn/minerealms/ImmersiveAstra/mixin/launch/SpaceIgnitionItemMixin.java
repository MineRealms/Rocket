package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.space.SpaceEnvironment;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = {FlintAndSteelItem.class, FireChargeItem.class}, remap = false)
abstract class SpaceIgnitionItemMixin {
    @Inject(method = {"useOn", "m_6225_"}, at = @At("HEAD"), cancellable = true)
    private void astra$requireHeat(UseOnContext context, CallbackInfoReturnable<InteractionResult> info) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var state = level.getBlockState(pos);
        if (SpaceEnvironment.openFlame(state) && !state.getValue(BlockStateProperties.LIT)
                && SpaceEnvironment.unheated(level, pos)) info.setReturnValue(InteractionResult.FAIL);
    }
}
