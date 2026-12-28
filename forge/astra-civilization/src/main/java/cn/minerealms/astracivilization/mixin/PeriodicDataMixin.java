package cn.minerealms.astracivilization.mixin;

import cn.minerealms.astracivilization.bandfolk.CheckpointFiles;
import java.io.File;
import net.minecraft.world.level.saveddata.SavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=SavedData.class,remap=false)
abstract class PeriodicDataMixin {
    @Inject(method={"save(Ljava/io/File;)V","m_77757_(Ljava/io/File;)V"},at=@At("HEAD"),cancellable=true)
    private void bandfolk$stage(File target, CallbackInfo ci) {
        if (CheckpointFiles.submit((SavedData)(Object)this,target)) ci.cancel();
    }
}
