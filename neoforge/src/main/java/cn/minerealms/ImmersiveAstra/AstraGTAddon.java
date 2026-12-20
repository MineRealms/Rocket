package cn.minerealms.ImmersiveAstra;

import com.gregtechceu.gtceu.api.addon.GTAddon;
import com.gregtechceu.gtceu.api.addon.IGTAddon;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import net.minecraft.data.recipes.RecipeOutput;

@GTAddon(Astra.MOD_ID)
public final class AstraGTAddon implements IGTAddon {
    public static final GTRegistrate REGISTRATE = GTRegistrate.create(Astra.MOD_ID);

    @Override
    public GTRegistrate getRegistrate() {
        return REGISTRATE;
    }

    @Override
    public void gtInitComplete() {}

    @Override
    public void addRecipes(RecipeOutput output) {
        if (cn.minerealms.ImmersiveAstra.compat.tacz.TaczIntegration.enabled())
            cn.minerealms.ImmersiveAstra.compat.tacz.TaczAmmoRecipes.register(output);
        cn.minerealms.ImmersiveAstra.civilization.gt.ExpeditionRecipes.register(output);
        cn.minerealms.ImmersiveAstra.frontier.agriculture.FarmRecipes.register(output);
        cn.minerealms.ImmersiveAstra.space.FieldRecipes.register(output);
        cn.minerealms.ImmersiveAstra.orbitalmagic.OrbitalMagic.recipes(output);
        cn.minerealms.ImmersiveAstra.launch.LaunchSystems.addRecipes(output);
        cn.minerealms.ImmersiveAstra.freight.FreightBlocks.recipes(output);
        cn.minerealms.ImmersiveAstra.freight.ReturnDock.recipes(output);
        cn.minerealms.ImmersiveAstra.workflow.WorkflowFacilities.recipes(output);
        cn.minerealms.ImmersiveAstra.station.StationCustodyParts.recipes(output);
        cn.minerealms.ImmersiveAstra.telemetry.TelemetrySystems.addRecipes(output);
        cn.minerealms.ImmersiveAstra.lunar.LunarSystems.addRecipes(output);
        cn.minerealms.ImmersiveAstra.elevator.ElevatorSystems.addRecipes(output);
        cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes.register(output);
        cn.minerealms.ImmersiveAstra.environment.terrain.TerrainEngineering.recipes(output);
        cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment.recipes(output);
        cn.minerealms.ImmersiveAstra.environment.settlement.HabitatCivic.recipes(output);
        cn.minerealms.ImmersiveAstra.environment.HabitatGtRecipes.register(output);
        cn.minerealms.ImmersiveAstra.propulsion.Propulsion.addRecipes(output);
        cn.minerealms.ImmersiveAstra.station.StationSystems.addRecipes(output);
        cn.minerealms.ImmersiveAstra.crew.CrewSystems.addRecipes(output);
        cn.minerealms.ImmersiveAstra.ground.GroundSystems.addRecipes(output);
        cn.minerealms.ImmersiveAstra.docking.gt.DockMachines.addRecipes(output);
    }
}
