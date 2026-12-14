package cn.minerealms.ImmersiveAstra;

import cn.minerealms.ImmersiveAstra.hv.AlfheimSkiff;
import cn.minerealms.ImmersiveAstra.hv.AlfheimTravel;
import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.*;

@Mod(Astra.MOD_ID)
public final class Astra {
    public static final String MOD_ID = "immersiveastra";
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    public static final DeferredHolder<EntityType<?>, EntityType<FlightRocket>> ROCKET =
            TYPES.register("hv_rocket", () -> EntityType.Builder.of(FlightRocket::new, MobCategory.MISC)
                    .sized(2, 5).clientTrackingRange(12).updateInterval(1).build("immersiveastra:hv_rocket"));
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    public static final DeferredHolder<EntityType<?>, EntityType<AlfheimSkiff>> ALFHEIM_SKIFF =
            TYPES.register("alfheim_skiff", () -> EntityType.Builder.of(AlfheimSkiff::new, MobCategory.MISC)
                    .sized(AlfheimSkiff.WIDTH, AlfheimSkiff.HEIGHT).clientTrackingRange(8).updateInterval(3).build("immersiveastra:alfheim_skiff"));
    public static final DeferredItem<Item> ALFHEIM_SKIFF_ITEM = ITEMS.register("alfheim_skiff", AlfheimSkiff.Kit::new);
    public static final DeferredItem<Item> ALFHEIM_CHARGE =
            ITEMS.register("alfheim_charge", () -> new Item(new Item.Properties().rarity(Rarity.RARE)));
    private static final DeferredItem<Item> NAVIGATOR = ITEMS.register("alfheim_navigator", () ->
            new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)) {
                @Override
                public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
                    if (player instanceof ServerPlayer owner)
                        return AlfheimTravel.request(owner, false) ? InteractionResultHolder.consume(player.getItemInHand(hand))
                                : InteractionResultHolder.fail(player.getItemInHand(hand));
                    return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
                }
            });

    public Astra(IEventBus bus) {
        cn.minerealms.ImmersiveAstra.environment.HabitatBlocks.register(bus);
        cn.minerealms.ImmersiveAstra.environment.settlement.HabitatCivic.register(bus);
        cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment.register(bus);
        cn.minerealms.ImmersiveAstra.environment.terrain.TerrainEngineering.register(bus);
        cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes.init(bus);
        cn.minerealms.ImmersiveAstra.elevator.ElevatorSystems.init(bus);
        cn.minerealms.ImmersiveAstra.lunar.LunarSystems.init(bus);
        cn.minerealms.ImmersiveAstra.telemetry.TelemetrySystems.init(bus);
        cn.minerealms.ImmersiveAstra.launch.LaunchSystems.init(bus);
        cn.minerealms.ImmersiveAstra.station.StationSystems.init(bus);
        cn.minerealms.ImmersiveAstra.station.DirectoryBridge.register(bus);
        cn.minerealms.ImmersiveAstra.civilization.Civilization.register(bus);
        cn.minerealms.ImmersiveAstra.fauna.PlanetFauna.register(bus);
        cn.minerealms.ImmersiveAstra.venus.VenusContent.register(bus);
        cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage.register(bus);
        cn.minerealms.ImmersiveAstra.frontier.agriculture.MartianAgriculture.register(bus);
        cn.minerealms.ImmersiveAstra.frontier.mars.MarsFrontier.register(bus);
        cn.minerealms.ImmersiveAstra.frontier.biology.BioResources.register(bus);
        cn.minerealms.ImmersiveAstra.frontier.gear.FrontierGear.register(bus);
        cn.minerealms.ImmersiveAstra.frontier.banking.Banking.register(bus);
        cn.minerealms.ImmersiveAstra.frontier.vehicle.ArmoredVehicles.register(bus);
        cn.minerealms.ImmersiveAstra.frontier.mercury.MercuryFrontier.register(bus);
        cn.minerealms.ImmersiveAstra.frontier.proxima.ProximaFrontier.register(bus);
        cn.minerealms.ImmersiveAstra.frontier.luna.LunarResonance.register(bus);
        cn.minerealms.ImmersiveAstra.frontier.orbit.OrbitalSalvage.register(bus);
        cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform.register(bus);
        cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform.register(bus);
        cn.minerealms.ImmersiveAstra.belt.life.BeltLife.register(bus);
        cn.minerealms.ImmersiveAstra.belt.ruins.RuinPlatform.register();
        cn.minerealms.ImmersiveAstra.planetary.PlanetContent.register(bus);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) -> {
                    if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer player &&
                            cn.minerealms.ImmersiveAstra.planetary.shared.FieldStation.use(player,e.getPos(),e.getHand())) {
                        e.setCanceled(true);
                        e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
                    }
                });
        cn.minerealms.ImmersiveAstra.storage.NpcStorageLids.register(net.neoforged.neoforge.common.NeoForge.EVENT_BUS);
        bus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() != CreativeModeTabs.FUNCTIONAL_BLOCKS) return;
            cn.minerealms.ImmersiveAstra.civilization.Civilization.displayItems(event);
            cn.minerealms.ImmersiveAstra.venus.VenusContent.displayItems(event);
            cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage.displayItems(event);
            cn.minerealms.ImmersiveAstra.frontier.agriculture.MartianAgriculture.displayItems(event);
            cn.minerealms.ImmersiveAstra.frontier.mars.MarsFrontier.displayItems(event);
            cn.minerealms.ImmersiveAstra.frontier.biology.BioResources.displayItems(event);
            cn.minerealms.ImmersiveAstra.frontier.gear.FrontierGear.displayItems(event);
            cn.minerealms.ImmersiveAstra.frontier.banking.Banking.displayItems(event);
            cn.minerealms.ImmersiveAstra.frontier.vehicle.ArmoredVehicles.displayItems(event);
            cn.minerealms.ImmersiveAstra.frontier.mercury.MercuryFrontier.displayItems(event);
            cn.minerealms.ImmersiveAstra.frontier.proxima.ProximaFrontier.displayItems(event);
            cn.minerealms.ImmersiveAstra.frontier.luna.LunarResonance.displayItems(event);
            cn.minerealms.ImmersiveAstra.frontier.orbit.OrbitalSalvage.displayItems(event);
            cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform.display(event);
            cn.minerealms.ImmersiveAstra.belt.ruins.RuinPlatform.display(event);
            cn.minerealms.ImmersiveAstra.planetary.PlanetContent.display(event);
        });
        cn.minerealms.ImmersiveAstra.freight.FreightBlocks.register(bus);
        cn.minerealms.ImmersiveAstra.freight.ReturnDock.init(bus);
        cn.minerealms.ImmersiveAstra.workflow.WorkflowFacilities.init(bus);
        cn.minerealms.ImmersiveAstra.station.StationLunarPort.register(bus);
        AstraGTAddon.REGISTRATE.registerEventListeners(bus);
        cn.minerealms.ImmersiveAstra.rocket.RocketSounds.SOUNDS.register(bus);
        cn.minerealms.ImmersiveAstra.station.StationScience.init(bus);
        cn.minerealms.ImmersiveAstra.station.StationParts.init(bus);
        TYPES.register(bus);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        cn.minerealms.ImmersiveAstra.mining.PlanetMiningFluids.init(bus);
        Propulsion.init(bus);
        cn.minerealms.ImmersiveAstra.propulsion.OrbitalDriveParts.init(bus);
        SpaceRuntime.init(bus);
        cn.minerealms.ImmersiveAstra.network.TerrainNetwork.register(bus);
        cn.minerealms.ImmersiveAstra.network.IntegrationNetwork.register(bus);
        cn.minerealms.ImmersiveAstra.space.MicrogravityNetwork.register(bus);
        net.neoforged.fml.ModList.get().getModContainerById(MOD_ID).orElseThrow().registerConfig(
                net.neoforged.fml.config.ModConfig.Type.SERVER,
                cn.minerealms.ImmersiveAstra.platform.neo.IntegrationConfig.SPEC, "immersiveastra-integration.toml");
        cn.minerealms.ImmersiveAstra.hv.MissionControl.init(bus);
        cn.minerealms.ImmersiveAstra.crew.CrewSystems.init(bus);
        cn.minerealms.ImmersiveAstra.ground.GroundSystems.init(bus);
        bus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
                cn.minerealms.ImmersiveAstra.freight.FreightBlocks.displayItems().forEach(event::accept);
                cn.minerealms.ImmersiveAstra.environment.HabitatBlocks.creative().forEach(event::accept);
                cn.minerealms.ImmersiveAstra.environment.settlement.HabitatCivic.display(event);
                cn.minerealms.ImmersiveAstra.environment.terrain.TerrainEngineering.display(event::accept);
            }
            if (event.getTabKey() == CreativeModeTabs.INGREDIENTS)
                cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes.components().forEach(it -> event.accept(it.get()));
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES)
                cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment.creativeItems().forEach(event::accept);
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES && AlfheimTravel.enabled()) {
                event.accept(NAVIGATOR.get());
                event.accept(ALFHEIM_SKIFF_ITEM.get());
                event.accept(ALFHEIM_CHARGE.get());
            }
        });
    }
}
