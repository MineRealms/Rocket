package cn.minerealms.ImmersiveAstra.belt.life;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

abstract class BeltActorRig extends PathfinderMob {
    private static final EntityDataAccessor<Byte> POSTURE =
            SynchedEntityData.defineId(BeltActorRig.class, EntityDataSerializers.BYTE);

    BeltActorRig(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(POSTURE, (byte) 0);
    }

    protected abstract void releaseCrate();

    @Override protected void dropCustomDeathLoot(net.minecraft.server.level.ServerLevel level, net.minecraft.world.damagesource.DamageSource source, boolean recentHit) {
        super.dropCustomDeathLoot(level,source,recentHit);
        releaseCrate();
    }

    final void posture(int pose) { entityData.set(POSTURE, (byte) pose); }
    final int posture() { return entityData.get(POSTURE); }
}
