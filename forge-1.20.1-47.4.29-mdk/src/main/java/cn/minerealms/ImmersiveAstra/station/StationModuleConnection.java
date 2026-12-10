package cn.minerealms.ImmersiveAstra.station;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import net.minecraft.server.level.ServerLevel;

/** Only the deck continuity check needs a periodic block scan. Core and orientation are checked live. */
final class StationModuleConnection {
    private long checkedAt = Long.MIN_VALUE;
    private boolean deckConnected;

    String issue(MultiblockControllerMachine machine, StationModule module, boolean fresh) {
        if (!(machine.getLevel() instanceof ServerLevel level)) return "core";
        var station = StationModules.station(level, machine.getPos());
        if (!StationModules.coreReady(level, station)) return "core";
        if (!module.supported(station.layout()) || !station.hasDeck(module.requiredDeck())) return "deck";
        if (!machine.getPos().equals(module.position(station.anchor(), station.layout()))
                || machine.getFrontFacing() != module.facing(station.layout())) return "port";
        if (!machine.isFormed()) return "structure";
        if (fresh || checkedAt == Long.MIN_VALUE || level.getGameTime() < checkedAt || level.getGameTime() - checkedAt >= 10) {
            deckConnected = StationModules.hasLinks(level, station, module);
            checkedAt = level.getGameTime();
        }
        return deckConnected ? null : "link";
    }
}
