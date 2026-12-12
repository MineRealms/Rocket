package cn.minerealms.ImmersiveAstra.space.mixin;

import cn.minerealms.ImmersiveAstra.space.SpaceEnvironment;
import cn.minerealms.ImmersiveAstra.space.SpaceFields;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AbstractFurnaceBlockEntity.class, remap = false)
abstract class SpaceFurnaceMixin {
    @Inject(method = "serverTick", at = @At("HEAD"), cancellable = true)
    private static void astra$pauseInSpace(Level level, BlockPos pos, BlockState state, AbstractFurnaceBlockEntity furnace,
                                          CallbackInfo info) {
        if (!SpaceEnvironment.inSpace(level)) return;
        var data = furnace.getPersistentData();
        String paused = "AstraPausedBySpaceCold";
        if (!SpaceFields.heated(level, pos)) {
            if (state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT)) {
                data.putBoolean(paused, true);
                level.setBlock(pos, state.setValue(BlockStateProperties.LIT, false), Block.UPDATE_ALL);
                furnace.setChanged();
            }
            info.cancel();
        } else if (data.getBoolean(paused)) {
            data.remove(paused);
            if (state.hasProperty(BlockStateProperties.LIT) && furnace.saveWithoutMetadata(level.registryAccess()).getShort("BurnTime") > 0) {
                level.setBlock(pos, state.setValue(BlockStateProperties.LIT, true), Block.UPDATE_ALL);
            }
            furnace.setChanged();
        }
    }
}
