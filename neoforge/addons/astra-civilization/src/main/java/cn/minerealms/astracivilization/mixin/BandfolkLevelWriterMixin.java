package cn.minerealms.astracivilization.mixin;

import cn.minerealms.astracivilization.bandfolk.WorldCheckpoint;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelStorageSource.LevelStorageAccess.class)
abstract class BandfolkLevelWriterMixin {
    @Unique private final WorldCheckpoint bandfolk$writer=new WorldCheckpoint();

    @Inject(method={"checkLock","close"},at=@At("HEAD"))
    private void bandfolk$drain(CallbackInfo ci) {
        bandfolk$writer.await();
    }

    @Inject(method="saveLevelData",at=@At("HEAD"),cancellable=true)
    private void bandfolk$snapshot(CompoundTag tag,CallbackInfo ci) {
        var access=(LevelStorageSource.LevelStorageAccess)(Object)this;
        if (bandfolk$writer.submit(access.getLevelDirectory(),tag)) ci.cancel();
    }
}
