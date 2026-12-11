package cn.minerealms.astracivilization.bandfolk;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Read-only crew information for integrations. Call on the server thread. */
public final class BandfolkApi {
    private BandfolkApi() {}

    public static Optional<UUID> crewOwner(Entity entity) {
        if (!(entity instanceof HandEntity) || !(entity.level() instanceof ServerLevel level)) return Optional.empty();
        return Optional.ofNullable(BandData.get(level).forHand(entity.getUUID())).map(band -> band.commander);
    }

    /** Includes FTB teammates when present. Crew management uses the local roster. */
    public static boolean isCrewAlly(ServerLevel level, UUID commander, UUID player) {
        var band = BandData.get(level).owned(commander);
        return band != null && isAlly(level, band, player);
    }

    static boolean isAlly(ServerLevel level, BandData.Band band, UUID player) {
        return band.playerMembers.contains(player) || FtbTeamsCompat.sameParty(level.getServer(), band.commander, player);
    }
}
