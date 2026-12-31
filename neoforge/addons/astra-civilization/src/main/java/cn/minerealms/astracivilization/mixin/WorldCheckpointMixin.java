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
    @Unique private final WorldCheckpoint bandfolk$checkpoint=new WorldCheckpoint();

    // A manual save, backup, rename, deletion or lock release must never overtake a pending write.
    @Inject(method={"checkLock","m_78313_","close"}, at=@At("HEAD"))
    private void bandfolk$barrier(CallbackInfo ci) {
        bandfolk$checkpoint.await();
    }

    @Inject(method={"saveDataTag(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/storage/WorldData;Lnet/minecraft/nbt/CompoundTag;)V",
            "m_78290_"}, at=@At("HEAD"))
    private void bandfolk$serialize(RegistryAccess registry, WorldData world, CompoundTag player, CallbackInfo ci) {
        bandfolk$checkpoint.await();
        WorldCheckpoint.metadata();
    }

    @Inject(method={"saveDataTag(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/storage/WorldData;Lnet/minecraft/nbt/CompoundTag;)V",
            "m_78290_"}, at=@At(value="INVOKE", target="Lnet/neoforged/neoforge/common/CommonHooks;writeAdditionalLevelSaveData(Lnet/minecraft/world/level/storage/WorldData;Lnet/minecraft/nbt/CompoundTag;)V"),
            cancellable=true, locals=LocalCapture.CAPTURE_FAILSOFT, require=0)
    private void bandfolk$prepared(RegistryAccess registry, WorldData world, CompoundTag player,
                                    CallbackInfo ci, File directory, CompoundTag data, CompoundTag snapshot) {
        if (bandfolk$checkpoint.prepared(directory,world,snapshot)) ci.cancel();
    }

    // Only after vanilla and NeoForge have completed the snapshot. Modded layouts without
    // these exact locals simply keep their normal synchronous save.
    @Inject(method={"saveDataTag(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/storage/WorldData;Lnet/minecraft/nbt/CompoundTag;)V",
            "m_78290_"}, at=@At(value="INVOKE", target="Ljava/io/File;createTempFile(Ljava/lang/String;Ljava/lang/String;Ljava/io/File;)Ljava/io/File;"),
            cancellable=true, locals=LocalCapture.CAPTURE_FAILSOFT, require=0)
    private void bandfolk$queue(RegistryAccess registry, WorldData world, CompoundTag player,
                                 CallbackInfo ci, File directory, CompoundTag data, CompoundTag snapshot) {
        if (bandfolk$checkpoint.enqueue(directory,snapshot)) ci.cancel();
    }
}
