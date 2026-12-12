package cn.minerealms.ImmersiveAstra.space.mixin;

import cn.minerealms.ImmersiveAstra.environment.Habitats;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelReader;
import net.neoforged.neoforge.common.FarmlandWaterManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Answers Forge's farmland hydration query for the entire irrigated volume. */
@Mixin(value = FarmlandWaterManager.class, remap = false)
public abstract class HabitatIrrigationMixin {
    @Inject(method = "hasBlockWaterTicket", at = @At("HEAD"), cancellable = true)
    private static void astra$irrigated(LevelReader world, BlockPos soil, CallbackInfoReturnable<Boolean> result) {
        if (!(world instanceof ServerLevel level)) return;
        var climate = Habitats.local(level, soil.above());
        if (climate != null && climate.active() && climate.growing()) result.setReturnValue(true);
    }
}
