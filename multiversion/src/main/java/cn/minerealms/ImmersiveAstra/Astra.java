package cn.minerealms.ImmersiveAstra;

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
    private static final DeferredItem<Item> NAVIGATOR = ITEMS.register("alfheim_navigator", () ->
            new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)) {
                @Override
                public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
                    if (player instanceof ServerPlayer owner) AlfheimTravel.travel(owner);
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
        AstraGTAddon.REGISTRATE.registerEventListeners(bus);
        cn.minerealms.ImmersiveAstra.rocket.RocketSounds.SOUNDS.register(bus);
        cn.minerealms.ImmersiveAstra.station.StationScience.init(bus);
        cn.minerealms.ImmersiveAstra.station.StationParts.init(bus);
        TYPES.register(bus);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        Propulsion.init(bus);
        SpaceRuntime.init(bus);
        cn.minerealms.ImmersiveAstra.network.TerrainNetwork.register(bus);
        cn.minerealms.ImmersiveAstra.network.IntegrationNetwork.register(bus);
        net.neoforged.fml.ModList.get().getModContainerById(MOD_ID).orElseThrow().registerConfig(
                net.neoforged.fml.config.ModConfig.Type.SERVER,
                cn.minerealms.ImmersiveAstra.platform.neo.IntegrationConfig.SPEC, "immersiveastra-integration.toml");
        cn.minerealms.ImmersiveAstra.hv.MissionControl.init(bus);
        cn.minerealms.ImmersiveAstra.crew.CrewSystems.init(bus);
        cn.minerealms.ImmersiveAstra.ground.GroundSystems.init(bus);
        bus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
                cn.minerealms.ImmersiveAstra.environment.HabitatBlocks.creative().forEach(event::accept);
                cn.minerealms.ImmersiveAstra.environment.settlement.HabitatCivic.display(event);
                cn.minerealms.ImmersiveAstra.environment.terrain.TerrainEngineering.display(event::accept);
            }
            if (event.getTabKey() == CreativeModeTabs.INGREDIENTS)
                cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes.components().forEach(it -> event.accept(it.get()));
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES)
                cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment.creativeItems().forEach(event::accept);
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES && AlfheimTravel.enabled())
                event.accept(NAVIGATOR.get());
        });
    }
}
