package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.workflow.SignalPipeJacket;
import com.gregtechceu.gtceu.api.capability.ICoverable;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "com.gregtechceu.gtceu.api.block.PipeBlock", remap = false)
abstract class SignalPipeJacketMixin {
    @Redirect(method = {"getShape", "getCollisionShape", "m_5940_", "m_5939_"},
            at = @At(value = "INVOKE",
                    target = "Lcom/gregtechceu/gtceu/api/capability/ICoverable;addCoverCollisionBoundingBox()[Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape[] astra$pipeCoverShapes(ICoverable holder) {
        return SignalPipeJacket.coverShapes(holder);
    }
}
