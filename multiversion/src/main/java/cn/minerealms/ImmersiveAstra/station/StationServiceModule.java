package cn.minerealms.ImmersiveAstra.station;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;

import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.List;

final class StationServiceModule extends MultiblockControllerMachine implements IDisplayUIMachine {
    private final StationModule module;

    private long paidUntil;

    StationServiceModule(IMachineBlockEntity holder, StationModule module) {
        super(holder);
        this.module = module;
    }

    @Override public void onStructureInvalid() {
        paidUntil = 0;
        super.onStructureInvalid();
    }

    String serviceIssue(boolean fresh) {
        if (!(getLevel() instanceof ServerLevel level)) return "offline";
        var s = StationWing.find(level,getPos());
        return s != null && StationWing.ready(level,s,module) ? null : "offline";
    }

    boolean available(boolean fresh) {
        return serviceIssue(fresh) == null && (module.serviceEUt == 0 || prepaid() || poweredHatch() != null);
    }

    private boolean prepaid() {
        return paidUntil > getLevel().getGameTime();
    }

    private EnergyHatchPartMachine poweredHatch() {
        for (var part : getParts()) {
            if (part instanceof EnergyHatchPartMachine hatch && hatch.isWorkingEnabled()
                    && hatch.energyContainer.getEnergyStored() >= module.serviceEUt * 20L) return hatch;
        }
        return null;
    }

    boolean supply(boolean fresh) {
        if (serviceIssue(fresh) != null) return false;
        if (prepaid()) return true;
        var hatch = poweredHatch();
        long cost = module.serviceEUt * 20L;
        if (hatch == null) return false;
        long removed = hatch.energyContainer.removeEnergy(cost);
        if (removed != cost) {
            if (removed > 0) hatch.energyContainer.addEnergy(removed);
            return false;
        }
        paidUntil = getLevel().getGameTime() + 20;
        return true;
    }

    @Override public void addDisplayText(List<Component> text) {
        if (!(getLevel() instanceof ServerLevel)) return;
        String issue = serviceIssue(false);
        if (issue == null && !available(false)) issue = "power";
        text.add(StationIndustrialBay.statusText(issue));
        if (module.serviceEUt > 0) text.add(Component.translatable("immersiveastra.station.module.draw", module.serviceEUt));
    }
}
