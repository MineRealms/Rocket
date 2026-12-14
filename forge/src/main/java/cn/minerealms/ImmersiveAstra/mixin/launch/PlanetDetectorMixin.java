package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.platform.forge.CelestialService;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.DaylightDetectorBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Use the local stellar day only for solar signals. Beds, farms and scheduled ticks keep the world clock. */
@Mixin(DaylightDetectorBlock.class)
abstract class PlanetDetectorMixin {
    @Inject(method = {"updateSignalStrength", "m_52410_"}, remap = false, at=@At("HEAD"), cancellable=true)
    private static void astra$solarSignal(BlockState state, Level level, BlockPos pos, CallbackInfo ci) {
        if (level.isClientSide() || Level.OVERWORLD.equals(level.dimension())) return;
        var sample=CelestialService.environment(level.dimension().location());
        if (sample==null) return;
        int signal=sample.detector(level.getBrightness(LightLayer.SKY,pos),state.getValue(DaylightDetectorBlock.INVERTED));
        if (state.getValue(DaylightDetectorBlock.POWER)!=signal)
            level.setBlock(pos,state.setValue(DaylightDetectorBlock.POWER,signal),3);
        ci.cancel();
    }
}
