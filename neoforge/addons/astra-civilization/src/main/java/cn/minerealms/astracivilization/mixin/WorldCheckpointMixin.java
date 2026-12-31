package cn.minerealms.astracivilization.mixin;

import cn.minerealms.astracivilization.bandfolk.WorldCheckpoint;
import java.io.File;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.WorldData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Mixin(value=LevelStorageSource.LevelStorageAccess.class, remap=false)
abstract class WorldCheckpointMixin {
    @Unique private static final String bandfolk$SAVE =
            "saveDataTag(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/storage/WorldData;Lnet/minecraft/nbt/CompoundTag;)V";
    @Unique private final WorldCheckpoint bandfolk$checkpoint=new WorldCheckpoint();

    @Unique private File bandfolk$directory() {
        return ((LevelStorageSource.LevelStorageAccess)(Object)this).getLevelDirectory().path().toFile();
    }

    // A manual save, backup, rename, deletion or lock release must never overtake a pending write.
    @Inject(method={"checkLock","close"}, at=@At("HEAD"))
    private void bandfolk$barrier(CallbackInfo ci) {
        bandfolk$checkpoint.await();
    }

    @Inject(method=bandfolk$SAVE, at=@At("HEAD"))
    private void bandfolk$serialize(RegistryAccess registry, WorldData world, CompoundTag player, CallbackInfo ci) {
        bandfolk$checkpoint.await();
        WorldCheckpoint.metadata();
    }

    @Inject(method=bandfolk$SAVE, at=@At(value="INVOKE",
            target="Lnet/neoforged/neoforge/common/CommonHooks;writeAdditionalLevelSaveData(Lnet/minecraft/world/level/storage/WorldData;Lnet/minecraft/nbt/CompoundTag;)V"),
            cancellable=true, locals=LocalCapture.CAPTURE_FAILSOFT, require=0)
    private void bandfolk$prepared(RegistryAccess registry, WorldData world, CompoundTag player,
                                    CallbackInfo ci, CompoundTag data, CompoundTag snapshot) {
        if (bandfolk$checkpoint.prepared(bandfolk$directory(),world,snapshot)) ci.cancel();
    }

    // Only after vanilla and NeoForge have completed the snapshot.
    @Inject(method="saveLevelData", at=@At("HEAD"), cancellable=true)
    private void bandfolk$queue(CompoundTag snapshot, CallbackInfo ci) {
        if (bandfolk$checkpoint.enqueue(bandfolk$directory(),snapshot)) ci.cancel();
    }
}
