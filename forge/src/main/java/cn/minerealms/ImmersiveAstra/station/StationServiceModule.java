package cn.minerealms.ImmersiveAstra.station;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.List;

final class StationServiceModule extends MultiblockControllerMachine implements IDisplayUIMachine {
    private final StationModule module;
    private final StationModuleConnection connection = new StationModuleConnection();
    private long paidUntil;

    StationServiceModule(IMachineBlockEntity holder, StationModule module) {
        super(holder);
        this.module = module;
    }

    @Override public BlockPattern getPattern() {
        var station = getLevel() instanceof ServerLevel level ? StationModules.station(level, getPos()) : null;
        return station != null && station.layout() != StationLayout.PHASED
                ? StationModules.pattern(module, getDefinition(), station.layout()) : super.getPattern();
    }

    @Override public void onStructureInvalid() {
        paidUntil = 0;
        super.onStructureInvalid();
    }

    String serviceIssue(boolean fresh) {
        String issue = connection.issue(this, module, fresh);
        if (issue != null) return issue;
        var level = (ServerLevel)getLevel();
        var station = StationModules.station(level, getPos());
        if (station.travel != StationData.Travel.IDLE && !module.workshop()) return "travel";
        if (!module.workshop() && !StationModules.upgraded(level, station, StationModule.EV_WORKSHOP, fresh)) return "ev";
        if (module == StationModule.CLEANROOM
                && !StationModules.processorConnected(level, station, StationModule.MATERIALS, fresh)) return "luv";
        if (!StationModules.sealed(level, station, module)) return "door";
        return null;
    }

    boolean connected(boolean fresh) { return connection.issue(this, module, fresh) == null; }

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

    @Override public com.lowdragmc.lowdraglib.gui.modular.ModularUI createUI(net.minecraft.world.entity.player.Player player) {
        return cn.minerealms.ImmersiveAstra.ui.ControlPanel.open(300, 160, this, player, getDefinition().getBlock().getDescriptionId())
                .widget(cn.minerealms.ImmersiveAstra.ui.ControlPanel.details(7, 31, 286, 122,
                        getLevel().isClientSide ? null : this::addDisplayText));
    }

    @Override public void addDisplayText(List<Component> text) {
        if (!(getLevel() instanceof ServerLevel)) return;
        String issue = serviceIssue(false);
        if (issue == null && !available(false)) issue = "power";
        text.add(StationIndustrialBay.statusText(issue));
        if (module.serviceEUt > 0) text.add(Component.translatable("immersiveastra.station.module.draw", module.serviceEUt));
    }
}
