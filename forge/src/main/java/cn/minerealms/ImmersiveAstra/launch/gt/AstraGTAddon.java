package cn.minerealms.ImmersiveAstra.launch.gt;

import cn.minerealms.ImmersiveAstra.IA;
import com.gregtechceu.gtceu.api.addon.GTAddon;
import com.gregtechceu.gtceu.api.addon.IGTAddon;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;

@GTAddon
public final class AstraGTAddon implements IGTAddon {
    @Override public GTRegistrate getRegistrate() { return LaunchComplexRegistration.REGISTRATE; }
    @Override public void initializeAddon() {}
    @Override public void registerCovers() {
        cn.minerealms.ImmersiveAstra.workflow.WorkflowFacilities.registerCovers();
    }
    @Override public String addonModId() { return IA.MODID; }
    @Override public void addRecipes(java.util.function.Consumer<net.minecraft.data.recipes.FinishedRecipe> provider) {
        if (cn.minerealms.ImmersiveAstra.compat.tacz.TaczIntegration.enabled())
            cn.minerealms.ImmersiveAstra.compat.tacz.TaczAmmoRecipes.register(provider);
        cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes.register(provider);
        cn.minerealms.ImmersiveAstra.hv.gt.HvRecipes.register(provider);
        cn.minerealms.ImmersiveAstra.hv.gt.HvRecipes.heavyRecipes(provider);
        cn.minerealms.ImmersiveAstra.hv.gt.ArcaneRecipes.register(provider);
        cn.minerealms.ImmersiveAstra.propulsion.OrbitalDriveRecipes.register(provider);
        cn.minerealms.ImmersiveAstra.orbitalmagic.OrbitalMagic.recipes(provider);
        cn.minerealms.ImmersiveAstra.hv.gt.HvRecipes.registerControllers(provider,
            cn.minerealms.ImmersiveAstra.hv.gt.HvMachines.LP0,cn.minerealms.ImmersiveAstra.hv.gt.HvMachines.LP1,
            cn.minerealms.ImmersiveAstra.hv.gt.HvMachines.TEST_STAND,cn.minerealms.ImmersiveAstra.hv.gt.HvMachines.TELEMETRY,
            cn.minerealms.ImmersiveAstra.hv.gt.HvMachines.PHOTOVOLTAIC);
        cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenter.recipes(provider);
        cn.minerealms.ImmersiveAstra.workflow.WorkflowFacilities.recipes(provider);
        cn.minerealms.ImmersiveAstra.freight.FreightBlocks.recipes(provider);
        cn.minerealms.ImmersiveAstra.freight.ReturnDock.recipes(provider);
        cn.minerealms.ImmersiveAstra.environment.HabitatGtRecipes.register(provider);
        cn.minerealms.ImmersiveAstra.environment.industry.ServiceRecipes.register(provider);
        cn.minerealms.ImmersiveAstra.environment.terrain.TerrainEngineering.recipes(provider);
        cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment.recipes(provider);
        cn.minerealms.ImmersiveAstra.environment.settlement.HabitatCivic.recipes(provider);
        cn.minerealms.ImmersiveAstra.lunar.gt.LunarRecipes.register(provider);
        cn.minerealms.ImmersiveAstra.civilization.gt.ExpeditionRecipes.register(provider);
        cn.minerealms.ImmersiveAstra.compat.industry.LunarIndustrialRecipes.register(provider);
        cn.minerealms.ImmersiveAstra.lunar.gt.LunarRecipes.registerControllers(provider,
            cn.minerealms.ImmersiveAstra.hv.gt.HvMachines.LP2);
        cn.minerealms.ImmersiveAstra.station.gt.StationRecipes.register(provider);
        cn.minerealms.ImmersiveAstra.station.gt.StationModuleRecipes.register(provider);
        cn.minerealms.ImmersiveAstra.space.FieldRecipes.register(provider);
        cn.minerealms.ImmersiveAstra.frontier.agriculture.FarmRecipes.register(provider);
        cn.minerealms.ImmersiveAstra.station.StationCustodyParts.recipes(provider);
        cn.minerealms.ImmersiveAstra.station.gt.StationRecipes.registerControllers(provider,
            cn.minerealms.ImmersiveAstra.station.StationMachines.CORE);
        cn.minerealms.ImmersiveAstra.elevator.ElevatorTerminals.addRecipes(provider);
        cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorModules.addRecipes(provider);
        cn.minerealms.ImmersiveAstra.mining.SpaceMining.addRecipes(provider);
        cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyards.addRecipes(provider);
        cn.minerealms.ImmersiveAstra.docking.gt.DockMachines.addRecipes(provider);
    }
}
