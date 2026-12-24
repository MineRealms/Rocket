package cn.minerealms.ImmersiveAstra.station.interior;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.network.syncher.SynchedEntityData;

final class HabitatSeat extends HabitatSeatBase {
    HabitatSeat(EntityType<? extends HabitatSeat> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
}
