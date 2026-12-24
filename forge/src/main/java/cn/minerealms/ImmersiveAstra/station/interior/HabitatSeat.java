package cn.minerealms.ImmersiveAstra.station.interior;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraftforge.network.NetworkHooks;

final class HabitatSeat extends HabitatSeatBase {
    HabitatSeat(EntityType<? extends HabitatSeat> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData() {}

    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
