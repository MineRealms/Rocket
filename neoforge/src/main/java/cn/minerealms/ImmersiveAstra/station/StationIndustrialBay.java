package cn.minerealms.ImmersiveAstra.station;


import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import static cn.minerealms.ImmersiveAstra.station.StationModule.*;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.List;

public final class StationIndustrialBay extends WorkableElectricMultiblockMachine {
    private final StationModule module;


    StationIndustrialBay(IMachineBlockEntity holder, StationModule module) {
        super(holder);
        this.module = module;
    }

    @Override protected RecipeLogic createRecipeLogic(Object... args) { return new BayRecipeLogic(this); }

    static Component statusText(String issue) {
        return Component.translatable("immersiveastra.station.module." + (issue == null ? "ready" : issue));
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

    private boolean connected(GTRecipe recipe, boolean supply) {
        if (!(getLevel() instanceof ServerLevel level) || !custodyReady()) return false;
        var s = StationWing.find(level,getPos());
        if (s == null || !StationWing.ready(level,s,module) || s.heat > 2380) return false;
        if (module == MATERIALS) return service(level,s,VACUUM,supply);
        if (module == PRECISION) return service(level,s,CLEANROOM,supply) && service(level,s,GRAVITY,supply);
        if (module == ASSEMBLY && recipe != null && recipe.data != null && recipe.data.getBoolean("gravity"))
            return service(level,s,GRAVITY,supply);
        return true;
    }

    private static boolean service(ServerLevel level, StationService s, StationModule m, boolean supply) {
        return StationMachines.at(level,s,m) instanceof StationServiceModule found
                && (supply ? found.supply(false) : found.available(false));
    }

    @Override public boolean beforeWorking(GTRecipe recipe) {
        if (module == PRECISION && getLevel() instanceof ServerLevel level) {
            var station = StationWing.find(level, getPos());
            if (station != null && !StationRisk.precisionReady(station.risk)) return false;
        }
        return connected(recipe,false) && super.beforeWorking(recipe);
    }

    @Override public void addDisplayText(List<Component> text) {
        super.addDisplayText(text);
        if (getLevel() instanceof ServerLevel level) {
            text.add(statusText(connected(recipeLogic.getLastRecipe(),false) ? null : "offline"));
            if (module == PRECISION) {
                var station = StationWing.find(level, getPos());
                if (station != null && !StationRisk.precisionReady(station.risk))
                    text.add(Component.translatable("immersiveastra.station.risk.precision_hold"));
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
                if (!bay.connected(getLastRecipe(),true)) {
                    setWaiting(statusText("offline"));
                    return;
                }
                int progress = getProgress();
                super.serverTick();
                if (getProgress() != progress && bay.getLevel() instanceof ServerLevel level) {
                    var s = StationWing.find(level,bay.getPos());
                    if (s != null) {
                        s.heat += bay.module.tier - 2;
                        s.index.setDirty();
                    }
                }
                return;
            }
            super.serverTick();
        }
        @Override protected void regressRecipe() {}
    }
}
