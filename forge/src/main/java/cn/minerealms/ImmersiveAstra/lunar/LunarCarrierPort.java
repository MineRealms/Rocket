package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.hv.HvMeshData;
import cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose;
import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.station.StationData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** The C-20 captures another vehicle directly at its nose collar. */
public final class LunarCarrierPort {
    private static final Vec3 OUTWARD = HvMeshData.hardpoint(HvVehicle.C20, "c20", "dock_direction");
    private LunarCarrierPort() {}

    public static Vec3 matingSurface() { return HvMeshData.hardpoint(HvVehicle.C20, "c20", "dock"); }

    public static DockingPose pose(HvRocketEntity craft) {
        var offset = matingSurface().subtract(0, HvVehicle.C20.payloadOrigin, 0);
        var attitude=craft.visualRotation();
        return new DockingPose(craft.localToWorld(offset), DockingPose.rotate(attitude, OUTWARD),
                DockingPose.rotate(attitude, new Vec3(0,0,1)));
    }

    public static boolean available(HvRocketEntity carrier, StationData.Station room, UUID pilot) {
        return carrier.vehicle() == HvVehicle.C20 && carrier.missionPurpose() == HvMissionPurpose.CREW
                && carrier.docked() && !carrier.axialBerth() && !carrier.isRemoved() && pilot.equals(carrier.owner())
                && room.id.equals(carrier.stationId()) && room.docked.contains(carrier.getUUID());
    }

    public static HvRocketEntity find(ServerLevel level, StationData.Station room, UUID pilot) {
        return room.docked.stream().sorted().map(level::getEntity)
                .filter(HvRocketEntity.class::isInstance).map(HvRocketEntity.class::cast)
                .filter(carrier -> available(carrier, room, pilot)).findFirst().orElse(null);
    }
}
