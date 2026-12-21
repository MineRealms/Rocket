package cn.minerealms.ImmersiveAstra.shipyard;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;

/** Test setup only. Use the production vessel registry, drive and fuel bank. */
public final class TrialShip {
    public static void install(ServerLevel space, UUID id, BlockPos yard, UUID home, UUID owner) {
        OrbitalVessels.depart(space,id,yard,home,owner,"earth",OrbitalShipyardTier.Hull.FREIGHTER);
        OrbitalVessels.enterService(space,id);
        OrbitalVessels.fit(space,id,5);
        if (!OrbitalVessels.supply(space,id,5)) throw new IllegalStateException("warp battery");
    }
}
