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

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;

// The value here should match an entry in the META-INF/mods.toml file
@Mod(IA.MODID)
public class IA
{
    // Define mod id in a common place for everything to reference
    public static final String MODID = "immersiveastra";
    // Directly reference a slf4j logger
    private static final Logger LOGGER = LogUtils.getLogger();
    // Create a Deferred Register to hold Blocks which will all be registered under the "immersiveastra" namespace
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MODID);
    // Create a Deferred Register to hold Items which will all be registered under the "immersiveastra" namespace
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    // Create a Deferred Register to hold CreativeModeTabs which will all be registered under the "immersiveastra" namespace
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    // Creates a new Block with the id "immersiveastra:example_block", combining the namespace and path
    public static final RegistryObject<Block> EXAMPLE_BLOCK = BLOCKS.register("example_block", () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.STONE)));
    // Creates a new BlockItem with the id "immersiveastra:example_block", combining the namespace and path
    public static final RegistryObject<Item> EXAMPLE_BLOCK_ITEM = ITEMS.register("example_block", () -> new BlockItem(EXAMPLE_BLOCK.get(), new Item.Properties()));
    public static final RegistryObject<Item> LAUNCH_VEHICLE_KIT = ITEMS.register("launch_vehicle_kit",()->new Item(new Item.Properties().stacksTo(1)));

    // Creates a new food item with the id "immersiveastra:example_id", nutrition 1 and saturation 2
    public static final RegistryObject<Item> EXAMPLE_ITEM = ITEMS.register("example_item", () -> new Item(new Item.Properties().food(new FoodProperties.Builder()
            .alwaysEat().nutrition(1).saturationMod(2f).build())));

    // Creates a creative tab with the id "immersiveastra:example_tab" for the example item, that is placed after the combat tab
    public static final RegistryObject<CreativeModeTab> EXAMPLE_TAB = CREATIVE_MODE_TABS.register("example_tab", () -> CreativeModeTab.builder()
            .withTabsBefore(CreativeModeTabs.COMBAT)
            .icon(() -> EXAMPLE_ITEM.get().getDefaultInstance())
            .displayItems((parameters, output) -> {
                output.accept(EXAMPLE_ITEM.get()); // Add the example item to the tab. For your own tabs, this method is preferred over the event
                output.accept(LAUNCH_VEHICLE_KIT.get());
                cn.minerealms.ImmersiveAstra.environment.HabitatBlocks.creative().forEach(output::accept);
                cn.minerealms.ImmersiveAstra.environment.terrain.TerrainEngineering.display(output::accept);
                cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment.creativeItems().forEach(output::accept);
                cn.minerealms.ImmersiveAstra.environment.settlement.HabitatCivic.display(output);
                cn.minerealms.ImmersiveAstra.hv.HvContent.displayItems().forEach(output::accept);
                cn.minerealms.ImmersiveAstra.hv.ArcaneContent.displayItems().forEach(output::accept);
                if (net.minecraftforge.fml.ModList.get().isLoaded("gtceu"))
                    cn.minerealms.ImmersiveAstra.freight.FreightBlocks.displayItems().forEach(output::accept);
                cn.minerealms.ImmersiveAstra.orbitalmagic.OrbitalMagic.displayItems(output);
                output.accept(cn.minerealms.ImmersiveAstra.hv.HvBlocks.PHOTOVOLTAIC_PANEL_ITEM.get());
                cn.minerealms.ImmersiveAstra.lunar.LunarContent.displayItems().forEach(output::accept);
                cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage.displayItems(output);
                SpaceDevices.displayItems(output);
                MartianAgriculture.displayItems(output);
                cn.minerealms.ImmersiveAstra.civilization.AlienCrops.displayItems(output);
                MarsFrontier.displayItems(output);
                cn.minerealms.ImmersiveAstra.frontier.biology.BioResources.displayItems(output);
                cn.minerealms.ImmersiveAstra.frontier.gear.FrontierGear.displayItems(output);
                cn.minerealms.ImmersiveAstra.frontier.banking.Banking.displayItems(output);
                cn.minerealms.ImmersiveAstra.frontier.vehicle.ArmoredVehicles.displayItems(output);
                MercuryFrontier.displayItems(output);
                ProximaFrontier.displayItems(output);
                cn.minerealms.ImmersiveAstra.frontier.europa.Europa.displayItems(output);
                LunarResonance.displayItems(output);
                OrbitalSalvage.displayItems(output);
            cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform.display(output);
            cn.minerealms.ImmersiveAstra.belt.ruins.RuinPlatform.display(output);
            cn.minerealms.ImmersiveAstra.planetary.PlanetContent.display(output);
                cn.minerealms.ImmersiveAstra.civilization.Civilization.displayItems(output);
                cn.minerealms.ImmersiveAstra.venus.VenusContent.displayItems(output);
                output.accept(cn.minerealms.ImmersiveAstra.station.StationBlocks.CASING_ITEM.get());
                output.accept(cn.minerealms.ImmersiveAstra.station.StationBlocks.RIB_ITEM.get());
                output.accept(cn.minerealms.ImmersiveAstra.station.StationBlocks.THERMAL_ITEM.get());
                output.accept(cn.minerealms.ImmersiveAstra.station.StationBlocks.SHIELD_ITEM.get());
                output.accept(cn.minerealms.ImmersiveAstra.station.StationBlocks.BLANKET.get());
                output.accept(cn.minerealms.ImmersiveAstra.station.StationBlocks.STRING.get());
                output.accept(cn.minerealms.ImmersiveAstra.station.StationBlocks.WINDOW_ITEM.get());
                cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.display(output);
                cn.minerealms.ImmersiveAstra.board.Boards.display(output);
                output.accept(cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.FRAME_ITEM.get());
                output.accept(cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.CONTROLLER_ITEM.get());
                if (net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) {
                    cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes.components()
                            .forEach(component -> output.accept(component.get()));
                    cn.minerealms.ImmersiveAstra.station.StationEquipment.hardware()
                            .forEach(component -> output.accept(component.get()));
                    cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenter.displayItems().forEach(output::accept);
                    cn.minerealms.ImmersiveAstra.telemetry.TelemetryWall.displayItems().forEach(output::accept);
                    cn.minerealms.ImmersiveAstra.workflow.WorkflowFacilities.displayItems().forEach(output::accept);
                    output.accept(cn.minerealms.ImmersiveAstra.freight.ReturnDock.definition().getBlock());
                    output.accept(cn.minerealms.ImmersiveAstra.freight.ReturnDock.RECOVERED_CAPSULE.get());
                    if (net.minecraftforge.fml.ModList.get().isLoaded("astralsorcery")) {
                        output.accept(cn.minerealms.ImmersiveAstra.station.StationEquipment.OBSERVATORY_ITEM.get());
                        output.accept(cn.minerealms.ImmersiveAstra.station.StationEquipment.STAR_CELL.get());
                    }
                    if (net.minecraftforge.fml.ModList.get().isLoaded("thaumcraft")) {
                        output.accept(cn.minerealms.ImmersiveAstra.station.StationEquipment.ESSENTIA_LAB_ITEM.get());
                        output.accept(cn.minerealms.ImmersiveAstra.station.StationEquipment.ESSENTIA_FLASK.get());
                    }
                }
            }).build());

    public IA(FMLJavaModLoadingContext context)
    {
        IEventBus modEventBus = context.getModEventBus();
        modEventBus.addListener(cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior::exposeResidentsToThieves);
        cn.minerealms.ImmersiveAstra.civilization.Civilization.register(modEventBus);
        cn.minerealms.ImmersiveAstra.fauna.PlanetFauna.register(modEventBus);
        cn.minerealms.ImmersiveAstra.venus.VenusContent.register(modEventBus);
        cn.minerealms.ImmersiveAstra.hv.HvContent.register(modEventBus);
        cn.minerealms.ImmersiveAstra.hv.ArcaneContent.register(modEventBus);
        cn.minerealms.ImmersiveAstra.orbitalmagic.OrbitalMagic.register(modEventBus);
        cn.minerealms.ImmersiveAstra.hv.HvBlocks.init();
        cn.minerealms.ImmersiveAstra.hv.HvEntities.init();
        cn.minerealms.ImmersiveAstra.hv.HvFlightLeases.init();
        cn.minerealms.ImmersiveAstra.lunar.LunarContent.register(modEventBus);
        cn.minerealms.ImmersiveAstra.gcyr.worldgen.LunarCraterFeature.register(modEventBus);
        cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage.register(modEventBus);
        SpaceDevices.register(modEventBus);
        MartianAgriculture.register(modEventBus);
        cn.minerealms.ImmersiveAstra.civilization.AlienCrops.register(modEventBus);
        MarsFrontier.register(modEventBus);
        cn.minerealms.ImmersiveAstra.frontier.biology.BioResources.register(modEventBus);
        cn.minerealms.ImmersiveAstra.frontier.gear.FrontierGear.register(modEventBus);
        cn.minerealms.ImmersiveAstra.frontier.banking.Banking.register(modEventBus);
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
        cn.minerealms.ImmersiveAstra.planetary.PlanetContent.register(modEventBus);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(
                (net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) -> {
                    if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer player &&
                            cn.minerealms.ImmersiveAstra.planetary.shared.FieldStation.use(player,e.getPos(),e.getHand())) {
                        e.setCanceled(true);
                        e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
                    }
                });
        cn.minerealms.ImmersiveAstra.lunar.EvaRefillRecipe.register(modEventBus);
        cn.minerealms.ImmersiveAstra.lunar.LunarEntities.init();
        cn.minerealms.ImmersiveAstra.station.StationBlocks.init();
        cn.minerealms.ImmersiveAstra.station.StationEquipment.init();
        cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.register(modEventBus);
        cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.register(modEventBus);
        cn.minerealms.ImmersiveAstra.board.Boards.register(modEventBus);
        cn.minerealms.ImmersiveAstra.station.StationLunarPort.register(modEventBus);
        cn.minerealms.ImmersiveAstra.freight.FreightBlocks.register(modEventBus);
        cn.minerealms.ImmersiveAstra.environment.HabitatBlocks.register(modEventBus);
        cn.minerealms.ImmersiveAstra.environment.terrain.TerrainEngineering.register(modEventBus);
        cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment.register(modEventBus);
        cn.minerealms.ImmersiveAstra.environment.settlement.HabitatCivic.register(modEventBus);
        if (net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) {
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
            cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyards.init(modEventBus);
            cn.minerealms.ImmersiveAstra.propulsion.OrbitalDriveParts.init(modEventBus);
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

        // Register the commonSetup method for modloading
        modEventBus.addListener(this::commonSetup);

        // Register the Deferred Register to the mod event bus so blocks get registered
        BLOCKS.register(modEventBus);
        // Register the Deferred Register to the mod event bus so items get registered
        ITEMS.register(modEventBus);
        // Register the Deferred Register to the mod event bus so tabs get registered
        CREATIVE_MODE_TABS.register(modEventBus);

        // Register ourselves for server and other game events we are interested in
        NpcStorageLids.register(MinecraftForge.EVENT_BUS);
        MinecraftForge.EVENT_BUS.register(this);

        // Register the item to a creative tab
        modEventBus.addListener(this::addCreative);

        // Register our mod's ForgeConfigSpec so that Forge can create and load the config file for us
        context.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        context.registerConfig(ModConfig.Type.CLIENT, cn.minerealms.ImmersiveAstra.mining.MiningAppearance.SPEC,
                "immersiveastra-mining-client.toml");
        context.registerConfig(ModConfig.Type.SERVER, cn.minerealms.ImmersiveAstra.platform.forge.IntegrationConfig.SPEC);
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient())
            context.registerConfig(ModConfig.Type.CLIENT, cn.minerealms.ImmersiveAstra.client.rocket.TelemetryVisualConfig.SPEC);
    }

    private void commonSetup(final FMLCommonSetupEvent event)
    {
        // Some common setup code
        LOGGER.info("HELLO FROM COMMON SETUP");

        if (Config.logDirtBlock)
            LOGGER.info("DIRT BLOCK >> {}", ForgeRegistries.BLOCKS.getKey(Blocks.DIRT));

        LOGGER.info(Config.magicNumberIntroduction + Config.magicNumber);

        Config.items.forEach((item) -> LOGGER.info("ITEM >> {}", item.toString()));
    }

    // Add the example block item to the building blocks tab
    private void addCreative(BuildCreativeModeTabContentsEvent event)
    {
        if (event.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS)
            event.accept(EXAMPLE_BLOCK_ITEM);
    }

    // You can use SubscribeEvent and let the Event Bus discover methods to call
    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event)
    {
        // Do something when the server starts
        LOGGER.info("HELLO from server starting");
    }

    // You can use EventBusSubscriber to automatically register all static methods in the class annotated with @SubscribeEvent
    @Mod.EventBusSubscriber(modid = MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class ClientModEvents
    {
        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event)
        {
            cn.minerealms.ImmersiveAstra.client.render.ClientStationScene.init();
            if (net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) {
                cn.minerealms.ImmersiveAstra.client.rocket.MiningRigRenderer.init();
                cn.minerealms.ImmersiveAstra.client.rocket.ShipyardRenderer.init();
            }
            // Some client setup code
            LOGGER.info("HELLO FROM CLIENT SETUP");
            LOGGER.info("MINECRAFT NAME >> {}", Minecraft.getInstance().getUser().getName());
        }
    }
}
