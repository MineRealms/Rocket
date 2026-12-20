package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.station.gt.StationModuleRecipes;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class StationIndustrialBay extends WorkableElectricMultiblockMachine {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(StationIndustrialBay.class, MANAGED_FIELD_HOLDER);
    @Persisted private UUID batchCustody;
    private boolean invalidatingStructure;

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }

    @Override public com.lowdragmc.lowdraglib.gui.widget.Widget createUIWidget() {
        return cn.minerealms.ImmersiveAstra.ui.ControlPanel.recipeDashboard(this);
    }

    private final StationModule module;
    private final StationModuleConnection connection = new StationModuleConnection();

    StationIndustrialBay(IMachineBlockEntity holder, StationModule module) {
        super(holder);
        this.module = module;
    }

    @Override public BlockPattern getPattern() {
        var station = getLevel() instanceof ServerLevel level ? StationModules.station(level, getPos()) : null;
        return station != null && station.layout() != StationLayout.PHASED
                ? StationModules.pattern(module, getDefinition(), station.layout()) : super.getPattern();
    }

    @Override protected RecipeLogic createRecipeLogic(Object... args) { return new BayRecipeLogic(this); }

    @Override public void onStructureInvalid() {
        invalidatingStructure = true;
        try {
            super.onStructureInvalid();
        } finally {
            invalidatingStructure = false;
        }
    }

    static Component statusText(String issue) {
        return Component.translatable("immersiveastra.station.module." + (issue == null ? "ready" : issue));
    }

    String connectionIssue(boolean fresh) { return connection.issue(this, module, fresh); }

    private String issue(GTRecipe recipe, boolean fresh) {
        String problem = connectionIssue(fresh);
        if (problem != null) return problem;
        if (!custodyReady()) return "custody";
        var level = (ServerLevel)getLevel();
        var station = StationModules.station(level, getPos());
        if (station.travel != StationData.Travel.IDLE) return "travel";
        if (!StationModules.upgraded(level, station, StationModule.EV_WORKSHOP, fresh)) return "ev";
        if (!StationModules.sealed(level, station, module)) return "door";
        if (module != StationModule.ASSEMBLY
                && !StationModules.processorConnected(level, station, StationModule.ASSEMBLY, fresh)) return "iv";
        if (module == StationModule.PRECISION
                && !StationModules.processorConnected(level, station, StationModule.MATERIALS, fresh)) return "luv";
        if (module == StationModule.MATERIALS && !service(level, station, StationModule.VACUUM, fresh)) return "vacuum";
        if (module == StationModule.PRECISION && !service(level, station, StationModule.CLEANROOM, fresh)) return "cleanroom";
        if ((module == StationModule.PRECISION || StationModuleRecipes.requiresGravity(recipe))
                && !service(level, station, StationModule.GRAVITY, fresh)) return "gravity";
        return StationUtilities.restriction(station, StationUtilities.power(module), StationUtilities.heat(module));
    }

    private boolean custodyReady() {
        var parts = getParts();
        if (parts.stream().noneMatch(StationCustodyHatch.class::isInstance)) return true;
        if (parts.stream().anyMatch(part -> part instanceof com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine
                || part instanceof com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine)) return false;
        var owned = parts.stream().filter(StationCustodyHatch.class::isInstance).map(StationCustodyHatch.class::cast).toList();
        var network = owned.get(0).network();
        return network != null && owned.stream().allMatch(hatch -> network.equals(hatch.network()) && hatch.getControllers().size() == 1);
    }

    private UUID custodyNetwork() {
        for (var part : getParts()) {
            if (part instanceof StationCustodyHatch hatch) return hatch.network();
        }
        return null;
    }

    private static boolean service(ServerLevel level, StationData.Station station, StationModule module, boolean fresh) {
        var found = StationModules.at(level, station, module, StationServiceModule.class);
        return found != null && found.available(fresh);
    }

    @Override public boolean beforeWorking(GTRecipe recipe) {
        if (module == StationModule.PRECISION && getLevel() instanceof ServerLevel level) {
            var station = StationModules.station(level, getPos());
            if (station != null && !StationRisk.precisionReady(station.risk)) return false;
        }
        if (issue(recipe, true) != null || !super.beforeWorking(recipe)) return false;
        UUID current = custodyNetwork();
        if (!Objects.equals(batchCustody, current)) {
            batchCustody = current;
            onChanged();
        }
        return true;
    }

    private boolean powerServices(GTRecipe recipe, boolean fresh) {
        var level = (ServerLevel)getLevel();
        var station = StationModules.station(level, getPos());
        if (module == StationModule.MATERIALS) return supply(level, station, StationModule.VACUUM, fresh);
        if (module == StationModule.PRECISION) {
            return supply(level, station, StationModule.CLEANROOM, fresh)
                    && supply(level, station, StationModule.GRAVITY, fresh);
        }
        return !StationModuleRecipes.requiresGravity(recipe) || supply(level, station, StationModule.GRAVITY, fresh);
    }

    private static boolean supply(ServerLevel level, StationData.Station station, StationModule module, boolean fresh) {
        var service = StationModules.at(level, station, module, StationServiceModule.class);
        return service != null && service.supply(fresh);
    }

    @Override public void addDisplayText(List<Component> text) {
        super.addDisplayText(text);
        if (getLevel() instanceof ServerLevel level) {
            text.add(statusText(issue(recipeLogic.getLastRecipe(), false)));
            var station = StationModules.station(level, getPos());
            if (module == StationModule.PRECISION && station != null && !StationRisk.precisionReady(station.risk))
                text.add(Component.translatable("immersiveastra.station.risk.precision_hold"));
            if (module == StationModule.ASSEMBLY && station != null
                    && !service(level, station, StationModule.GRAVITY, false)) {
                text.add(Component.translatable("immersiveastra.station.module.calibration_hint"));
            }
        }
    }

    private static final class BayRecipeLogic extends RecipeLogic {
        private final StationIndustrialBay bay;

        BayRecipeLogic(StationIndustrialBay bay) {
            super(bay);
            this.bay = bay;
        }

        @Override public void serverTick() {
            if (!isSuspend() && !isIdle() && getLastRecipe() != null) {
                boolean fresh = getProgress() >= getDuration() - 1;
                String issue = Objects.equals(bay.batchCustody, bay.custodyNetwork())
                        ? bay.issue(getLastRecipe(), fresh) : "custody";
                if (issue != null) {
                    setWaiting(statusText(issue));
                    return;
                }
                if (!bay.powerServices(getLastRecipe(), fresh)) {
                    setWaiting(statusText("power"));
                    return;
                }
                var level = (ServerLevel) bay.getLevel();
                var station = StationModules.station(level, bay.getPos());
                int before = getProgress();
                super.serverTick();
                if (getProgress() != before) {
                    StationUtilities.draw(station, StationUtilities.power(bay.module), StationUtilities.heat(bay.module));
                }
                return;
            }
            super.serverTick();
        }

        @Override public void resetRecipeLogic() {
            if (bay.invalidatingStructure && bay.batchCustody != null && !isIdle() && getLastRecipe() != null) {
                updateTickSubscription();
                return;
            }
            super.resetRecipeLogic();
        }

        @Override protected void regressRecipe() {
            // A held orbital batch retains its already-consumed inputs and progress.
        }
    }
}
