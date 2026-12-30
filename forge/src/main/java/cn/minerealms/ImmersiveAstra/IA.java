package cn.minerealms.ImmersiveAstra;

import cn.minerealms.ImmersiveAstra.storage.NpcStorageLids;
import cn.minerealms.ImmersiveAstra.network.FlightNetwork;
import cn.minerealms.ImmersiveAstra.network.TerrainNetwork;
import cn.minerealms.ImmersiveAstra.network.RocketNetwork;
import cn.minerealms.ImmersiveAstra.rocket.RocketRegistry;
import cn.minerealms.ImmersiveAstra.frontier.agriculture.MartianAgriculture;
import cn.minerealms.ImmersiveAstra.frontier.mars.MarsFrontier;
import cn.minerealms.ImmersiveAstra.frontier.mercury.MercuryFrontier;
import cn.minerealms.ImmersiveAstra.frontier.luna.LunarResonance;
import cn.minerealms.ImmersiveAstra.frontier.orbit.OrbitalSalvage;
import cn.minerealms.ImmersiveAstra.frontier.proxima.ProximaFrontier;
import cn.minerealms.ImmersiveAstra.space.SpaceDevices;

import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(IA.MODID)
public final class IA {
    public static final String MODID = "immersiveastra";
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MODID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    public static final RegistryObject<Item> LAUNCH_VEHICLE_KIT = ITEMS.register("launch_vehicle_kit",
            () -> new Item(new Item.Properties().stacksTo(1)));

    static {
        // Preserve saved 1.20.1 mappings without presenting template content to new players.
        var oldBlock = BLOCKS.register("example_block", () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.STONE)));
        ITEMS.register("example_block", () -> new BlockItem(oldBlock.get(), new Item.Properties()));
        ITEMS.register("example_item", () -> new Item(new Item.Properties().food(new FoodProperties.Builder()
                .alwaysEat().nutrition(1).saturationMod(2f).build())));
    }

    public IA(FMLJavaModLoadingContext context)
    {
        IEventBus modEventBus = context.getModEventBus();
        cn.minerealms.ImmersiveAstra.compat.tacz.TaczPlatform.register(modEventBus, context);
        modEventBus.addListener(cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior::exposeResidentsToThieves);
        cn.minerealms.ImmersiveAstra.civilization.Civilization.register(modEventBus);
        cn.minerealms.ImmersiveAstra.storage.ResidentPose.register(MODID,
                cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior::expressionOwner);
        cn.minerealms.ImmersiveAstra.fauna.PlanetFauna.register(modEventBus);
        cn.minerealms.ImmersiveAstra.venus.VenusContent.register(modEventBus);
        cn.minerealms.ImmersiveAstra.hv.HvContent.register(modEventBus);
        cn.minerealms.ImmersiveAstra.hv.ArcaneContent.register(modEventBus);
        cn.minerealms.ImmersiveAstra.orbitalmagic.OrbitalMagic.register(modEventBus);
        cn.minerealms.ImmersiveAstra.hv.HvBlocks.init();
        cn.minerealms.ImmersiveAstra.hv.HvEntities.init();
        cn.minerealms.ImmersiveAstra.hv.HvFlightLeases.init();
        cn.minerealms.ImmersiveAstra.lunar.LunarContent.register(modEventBus);
        cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage.register(modEventBus);
        SpaceDevices.register(modEventBus);
        MartianAgriculture.register(modEventBus);
        cn.minerealms.ImmersiveAstra.civilization.AlienCrops.register(modEventBus);
        MarsFrontier.register(modEventBus);
        cn.minerealms.ImmersiveAstra.frontier.biology.BioResources.register(modEventBus);
        cn.minerealms.ImmersiveAstra.frontier.gear.FrontierGear.register(modEventBus);
        cn.minerealms.ImmersiveAstra.frontier.banking.Banking.register(modEventBus);
        cn.minerealms.ImmersiveAstra.frontier.exchange.Exchange.register(modEventBus);
        cn.minerealms.ImmersiveAstra.frontier.raid.Raiders.register(modEventBus);
        cn.minerealms.ImmersiveAstra.frontier.vehicle.ArmoredVehicles.register(modEventBus);
        MercuryFrontier.register(modEventBus);
        ProximaFrontier.register(modEventBus);
        cn.minerealms.ImmersiveAstra.frontier.europa.Europa.register(modEventBus);
        LunarResonance.register(modEventBus);
        OrbitalSalvage.register(modEventBus);
        cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform.register(modEventBus);
        cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform.register(modEventBus);
        cn.minerealms.ImmersiveAstra.belt.life.BeltLife.register(modEventBus);
        cn.minerealms.ImmersiveAstra.belt.ruins.RuinPlatform.register();
        cn.minerealms.ImmersiveAstra.platform.forge.PlanetRegistration.register(modEventBus);
        cn.minerealms.ImmersiveAstra.lunar.EvaRefillRecipe.register(modEventBus);
        cn.minerealms.ImmersiveAstra.lunar.LunarEntities.init();
        cn.minerealms.ImmersiveAstra.station.StationBlocks.init();
        cn.minerealms.ImmersiveAstra.station.StationEquipment.init();
        cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.register(modEventBus);
        cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.register(modEventBus);
        cn.minerealms.ImmersiveAstra.station.interior.StationInteriors.register(modEventBus);
        cn.minerealms.ImmersiveAstra.station.interior.HabitatFurnitureRegistration.register(modEventBus);
        cn.minerealms.ImmersiveAstra.board.Boards.register(modEventBus);
        cn.minerealms.ImmersiveAstra.station.StationLunarPort.register(modEventBus);
        cn.minerealms.ImmersiveAstra.environment.HabitatBlocks.register(modEventBus);
        cn.minerealms.ImmersiveAstra.environment.terrain.TerrainEngineering.register(modEventBus);
        cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment.register(modEventBus);
        cn.minerealms.ImmersiveAstra.environment.industry.ServiceBlocks.register(modEventBus);
        cn.minerealms.ImmersiveAstra.environment.settlement.HabitatCivic.register(modEventBus);
        if (net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) {
            cn.minerealms.ImmersiveAstra.freight.FreightBlocks.register(modEventBus);
            // Forge reflects over all method signatures on subscribers, including private GT parameters.
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(cn.minerealms.ImmersiveAstra.freight.FreightData.class);
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(cn.minerealms.ImmersiveAstra.lunar.LunarVerification.class);
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(cn.minerealms.ImmersiveAstra.lunar.LunarClientFixture.class);
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(cn.minerealms.ImmersiveAstra.station.StationService.class);
            cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenter.initBlocks();
            cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration.init(modEventBus);
            cn.minerealms.ImmersiveAstra.compat.industry.GtcaCasingMaterials.init(modEventBus);
            cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes.init(modEventBus);
            cn.minerealms.ImmersiveAstra.hv.gt.HvMachines.init(modEventBus);
            cn.minerealms.ImmersiveAstra.freight.ReturnDock.init(modEventBus);
            cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenter.init(modEventBus);
            cn.minerealms.ImmersiveAstra.telemetry.TelemetryWall.register(modEventBus);
            cn.minerealms.ImmersiveAstra.workflow.WorkflowFacilities.init(modEventBus);
            cn.minerealms.ImmersiveAstra.workflow.WorkflowNetwork.register();
            cn.minerealms.ImmersiveAstra.station.StationMachines.init(modEventBus);
            cn.minerealms.ImmersiveAstra.elevator.ElevatorTerminals.init(modEventBus);
            cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorModules.init(modEventBus);
            cn.minerealms.ImmersiveAstra.mining.SpaceMining.init(modEventBus);
            cn.minerealms.ImmersiveAstra.environment.industry.TreatmentMachines.init(modEventBus);
            cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyards.init(modEventBus);
            cn.minerealms.ImmersiveAstra.docking.gt.DockMachines.init(modEventBus);
            cn.minerealms.ImmersiveAstra.propulsion.OrbitalDriveParts.init();
            cn.minerealms.ImmersiveAstra.elevator.ElevatorTrips.init();
            cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorConstruction.init();
            MinecraftForge.EVENT_BUS.register(cn.minerealms.ImmersiveAstra.hv.HvVerification.class);
            MinecraftForge.EVENT_BUS.register(cn.minerealms.ImmersiveAstra.compat.industry.IndustryVerification.class);
            cn.minerealms.ImmersiveAstra.hv.HvEntities.flightSteps=cn.minerealms.ImmersiveAstra.lunar.LunarVerification::flightSteps;
        }
        RocketRegistry.register(modEventBus);
        cn.minerealms.ImmersiveAstra.rocket.RocketSounds.SOUNDS.register(modEventBus);
        FlightNetwork.register();
        cn.minerealms.ImmersiveAstra.network.IntegrationNetwork.register();
        cn.minerealms.ImmersiveAstra.space.MicrogravityNetwork.register();
        TerrainNetwork.register();
        RocketNetwork.register();
        cn.minerealms.ImmersiveAstra.telemetry.TelemetryScreenNetwork.register();
        cn.minerealms.ImmersiveAstra.station.StationNetwork.register();
        cn.minerealms.ImmersiveAstra.station.DirectoryBridge.register();

        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        cn.minerealms.ImmersiveAstra.platform.forge.CreativeTabs.register(modEventBus);
        NpcStorageLids.register(MinecraftForge.EVENT_BUS);

        context.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        context.registerConfig(ModConfig.Type.CLIENT, cn.minerealms.ImmersiveAstra.mining.MiningAppearance.SPEC,
                "immersiveastra-mining-client.toml");
        context.registerConfig(ModConfig.Type.SERVER, cn.minerealms.ImmersiveAstra.platform.forge.IntegrationConfig.SPEC);
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient())
            context.registerConfig(ModConfig.Type.CLIENT, cn.minerealms.ImmersiveAstra.client.rocket.TelemetryVisualConfig.SPEC);
    }

    @Mod.EventBusSubscriber(modid = MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class ClientModEvents
    {
        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event)
        {
            cn.minerealms.ImmersiveAstra.client.render.ClientStationScene.init();
            if (net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) {
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(cn.minerealms.ImmersiveAstra.client.rocket.TelemetryCenterPresentation.class);
                cn.minerealms.ImmersiveAstra.client.rocket.MiningRigRenderer.init();
                cn.minerealms.ImmersiveAstra.client.rocket.ShipyardRenderer.init();
            }
        }
    }
}
