package cn.minerealms.astracivilization.bandfolk;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.entity.Entity;

/** Read-only crew information for integrations. Call on the server thread. */
public final class BandfolkApi {
    private BandfolkApi() {}

    public static Optional<UUID> crewOwner(Entity entity) {
        if (!(entity instanceof HandEntity) || !(entity.level() instanceof ServerLevel level)) return Optional.empty();
        return Optional.ofNullable(BandData.get(level).forHand(entity.getUUID())).map(band -> band.commander);
    }

    /** -1 for protected storage, 1 for known ordinary storage, 0 when the crew has no record. */
    public static int thiefStorageAccess(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return -1;
        var key = BandService.canonical(level, pos);
        boolean marked = false;
        for (var band : BandData.get(level).bands()) {
            if (key.equals(band.strongbox)) return -1;
            marked |= band.marks.containsKey(key);
        }
        if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
            if (ZombieChestOwnership.protectedLoot(chest)) return -1;
            marked |= chest.getPersistentData().getBoolean("bandfolk:owned_chest");
        } else if (level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel) {
            marked |= barrel.getPersistentData().getBoolean("bandfolk:owned_chest");
        }
        return marked ? 1 : 0;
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
