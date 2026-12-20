package cn.minerealms.ImmersiveAstra.expedition;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment;
import cn.minerealms.ImmersiveAstra.station.*;
import cn.minerealms.ImmersiveAstra.environment.weather.WeatherGeology;
import cn.minerealms.ImmersiveAstra.environment.weather.PlanetWeather;
import net.minecraftforge.event.level.BlockEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

public final class ExpeditionPlatform {
    private static final DeferredRegister<net.minecraft.world.inventory.MenuType<?>> MENUS =
            DeferredRegister.create(net.minecraftforge.registries.ForgeRegistries.MENU_TYPES, "immersiveastra");
    public static final net.minecraftforge.registries.RegistryObject<net.minecraft.world.inventory.MenuType<ExpeditionMenu>> MENU =
            MENUS.register("expedition_chart", () -> net.minecraftforge.common.extensions.IForgeMenuType.create(ExpeditionMenu::read));
    private static final Map<String,Supplier<? extends Block>> blocks = new LinkedHashMap<>();
    private static final Map<String,Supplier<? extends Item>> items = new LinkedHashMap<>();

    public static void register(IEventBus bus) {
        MENUS.register(bus);
        cn.minerealms.ImmersiveAstra.belt.asteroid.AsteroidPlatform.register(bus);
        DeferredRegister<Feature<?>> features = DeferredRegister.create(Registries.FEATURE, "immersiveastra");
        features.register("asteroid_belt", BeltFeature::new);
        features.register("outer_orbit", OuterOrbitFeature::new);
        features.register("weather_outcrop", WeatherGeology::new);
        features.register(bus);
        WeatherGeology.register(IA.BLOCKS::register, IA.ITEMS::register);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.level.LevelEvent.Load event)->{
            if(event.getLevel() instanceof net.minecraft.server.level.ServerLevel level&&level.dimension().equals(Expeditions.BELT))
                BeltRegions.prepare(level);
        });
        for(String id : new String[]{"carbon_crust", "silicate_crust", "meteoric_iron", "frost_breccia", "void_breccia", "carbon_seam", "olivine_seam", "nickel_seam", "ice_seam", "resonant_seam", "salvage_bulkhead", "salvage_deck", "salvage_rib", "relay_strip", "relay_console", "survey_cache", "corsair_skiff", "transfer_pod"}) {
            boolean metal = id.startsWith("salvage_") || id.startsWith("relay_") || id.equals("survey_cache");
            var ref = IA.BLOCKS.register(id, () -> new Block(Block.Properties.of()
                    .strength(metal ? 3 : 2, 6).sound(metal ? SoundType.METAL : SoundType.STONE)
                    .lightLevel(s -> id.equals("relay_strip") ? 14 : id.equals("resonant_seam") ? 6 : 0)));
            blocks.put(id, ref);
            items.put(id, IA.ITEMS.register(id, () -> new BlockItem(ref.get(),new Item.Properties())));
        }
        for(String id : new String[]{"orbital_atlas", "belt_pack", "argon_drive", "xenon_drive", "helium_drive", "argon_cell", "xenon_cell", "helium_cell", "krypton_drive", "krypton_cell", "survey_record", "phase_sample"}) {
            items.put(id, IA.ITEMS.register(id, () -> id.equals("orbital_atlas") || id.equals("belt_pack")
                    ? new Expeditions.Instrument(id.equals("orbital_atlas"))
                    : new Item(new Item.Properties().stacksTo(id.endsWith("_drive") ? 1 : 16))));
        }
        var events = MinecraftForge.EVENT_BUS;
        events.addListener((net.minecraftforge.event.server.ServerStoppedEvent e) -> Expeditions.stopped(e.getServer()));
        events.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST, (BlockEvent.BreakEvent e) -> {
            if (e.getPlayer() instanceof ServerPlayer p && e.getLevel() instanceof net.minecraft.server.level.ServerLevel level)
                PlanetWeather.mined(p, level, e.getPos(), e.getState());
        });
        events.addListener((RegisterCommandsEvent e) -> Expeditions.commands(e.getDispatcher()));
        events.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST, (PlayerInteractEvent.RightClickBlock e) -> {
            if (e.getUseBlock()==net.minecraftforge.eventbus.api.Event.Result.DENY) return;
            if (e.getEntity() instanceof ServerPlayer player &&
                    Expeditions.use(player,e.getPos(),e.getHand())) {
                e.setCanceled(true);
                e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            }
        });
        events.addListener((TickEvent.ServerTickEvent e) -> {
            if(e.phase==TickEvent.Phase.END) Expeditions.tick(e.getServer());
        });
    }
    public static Block block(String id) { return blocks.get(id).get(); }
    static void openChart(ServerPlayer player) {
        net.minecraftforge.network.NetworkHooks.openScreen(player, new net.minecraft.world.SimpleMenuProvider(
                (id, inventory, viewer) -> new ExpeditionMenu(id, inventory), Expeditions.msg("title")),
                buffer -> ExpeditionMenu.write(buffer, player));
    }
    public static Item item(String id) { return items.get(id).get(); }
    static ItemStack label(ItemStack stack,Component name) {
        stack.setHoverName(name);
        return stack;
    }
    static boolean suited(ServerPlayer p) {
        return p.isCreative() || cn.minerealms.ImmersiveAstra.lunar.LunarEVA.protectedEntity(p);
    }
    static boolean supplied(ServerPlayer player) {
        var eye = net.minecraft.core.BlockPos.containing(player.getEyePosition());
        return HabitatEquipment.oxygenProtected(player)
                || Habitats.sample(player.serverLevel(), eye).breathable()
                || StationService.habitable(player)
                || (player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity rocket
                    && rocket.habitableCabin())
                || (player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity lander
                    && lander.habitableCabin())
                || (player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity crewed
                    && crewed.habitableCabin());
    }
    static boolean loaded(String mod) { return net.minecraftforge.fml.ModList.get().isLoaded(mod); }

    public static Expeditions.Home station(ServerPlayer p) {
        var site = StationService.current(p);
        if (site == null || !site.canDock(p.getUUID()) || !site.orbiting("earth")
                || !site.anchor().closerThan(p.blockPosition(), 24)
                    && !cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels.shuttleNear(p.serverLevel(),site.id,p.blockPosition())
                || site.isElevator() || !site.canVisit()) return null;
        return new Expeditions.Home(site.id, site.anchor());
    }

    static boolean authorizedPilot(ServerPlayer player, java.util.UUID id, net.minecraft.core.BlockPos anchor) {
        var site=StationData.get(player.server).station(id);
        return site!=null && site.anchor().equals(anchor) && site.orbiting("earth") && !site.isElevator()
                && site.canVisit() && site.canDock(player.getUUID()) && site.travel==StationData.Travel.IDLE;
    }
    static void transitionSite(ServerPlayer player) {
        StationService.allowSiteTransition(player);
    }

    static boolean canReturn(ServerPlayer p, java.util.UUID id, net.minecraft.core.BlockPos anchor) {
        var site = StationData.get(p.server).station(id);
        return site != null && site.anchor().equals(anchor) && site.orbiting("earth")
                && site.accessible(p.getUUID()) && site.canVisit();
    }
}
