package cn.minerealms.ImmersiveAstra.expedition;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment;
import cn.minerealms.ImmersiveAstra.station.*;
import cn.minerealms.ImmersiveAstra.environment.weather.WeatherGeology;
import cn.minerealms.ImmersiveAstra.environment.weather.PlanetWeather;
import net.neoforged.neoforge.event.level.BlockEvent;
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
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class ExpeditionPlatform {
    private static final DeferredRegister<net.minecraft.world.inventory.MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, "immersiveastra");
    public static final net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.world.inventory.MenuType<?>, net.minecraft.world.inventory.MenuType<ExpeditionMenu>> MENU =
            MENUS.register("expedition_chart", () -> net.neoforged.neoforge.common.extensions.IMenuTypeExtension.create(ExpeditionMenu::read));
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
        WeatherGeology.register(Astra.BLOCKS::register, Astra.ITEMS::register);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Load event)->{
            if(event.getLevel() instanceof net.minecraft.server.level.ServerLevel level&&level.dimension().equals(Expeditions.BELT))
                BeltRegions.prepare(level);
        });
        for(String id : new String[]{"carbon_crust", "silicate_crust", "meteoric_iron", "frost_breccia", "void_breccia", "carbon_seam", "olivine_seam", "nickel_seam", "ice_seam", "resonant_seam", "salvage_bulkhead", "salvage_deck", "salvage_rib", "relay_strip", "relay_console", "survey_cache", "corsair_skiff", "transfer_pod"}) {
            boolean metal = id.startsWith("salvage_") || id.startsWith("relay_") || id.equals("survey_cache");
            var ref = Astra.BLOCKS.register(id, () -> new Block(Block.Properties.of()
                    .strength(metal ? 3 : 2, 6).sound(metal ? SoundType.METAL : SoundType.STONE)
                    .lightLevel(s -> id.equals("relay_strip") ? 14 : id.equals("resonant_seam") ? 6 : 0)));
            blocks.put(id, ref);
            items.put(id, Astra.ITEMS.register(id, () -> new BlockItem(ref.get(),new Item.Properties())));
        }
        for(String id : new String[]{"orbital_atlas", "belt_pack", "argon_drive", "xenon_drive", "helium_drive", "argon_cell", "xenon_cell", "helium_cell", "krypton_drive", "krypton_cell", "survey_record", "phase_sample"}) {
            items.put(id, Astra.ITEMS.register(id, () -> id.equals("orbital_atlas") || id.equals("belt_pack")
                    ? new Expeditions.Instrument(id.equals("orbital_atlas"))
                    : new Item(new Item.Properties().stacksTo(id.endsWith("_drive") ? 1 : 16))));
        }
        var events = NeoForge.EVENT_BUS;
        events.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> Expeditions.stopped(e.getServer()));
        events.addListener(net.neoforged.bus.api.EventPriority.LOWEST, (BlockEvent.BreakEvent e) -> {
            if (e.getPlayer() instanceof ServerPlayer p && e.getLevel() instanceof net.minecraft.server.level.ServerLevel level)
                PlanetWeather.mined(p, level, e.getPos(), e.getState());
        });
        events.addListener((RegisterCommandsEvent e) -> Expeditions.commands(e.getDispatcher()));
        events.addListener(net.neoforged.bus.api.EventPriority.LOWEST, (PlayerInteractEvent.RightClickBlock e) -> {
            if (e.getUseBlock()==net.neoforged.neoforge.common.util.TriState.FALSE) return;
            if (e.getEntity() instanceof ServerPlayer player &&
                    Expeditions.use(player,e.getPos(),e.getHand())) {
                e.setCanceled(true);
                e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            }
        });
        events.addListener((ServerTickEvent.Post e) -> {
            Expeditions.tick(e.getServer());
        });
    }
    public static Block block(String id) { return blocks.get(id).get(); }
    static void openChart(ServerPlayer player) {
        player.openMenu(new net.minecraft.world.SimpleMenuProvider(
                (id, inventory, viewer) -> new ExpeditionMenu(id, inventory), Expeditions.msg("title")),
                buffer -> ExpeditionMenu.write(buffer, player));
    }
    public static Item item(String id) { return items.get(id).get(); }
    static ItemStack label(ItemStack stack,Component name) {
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, name);
        return stack;
    }
    static boolean suited(ServerPlayer p) {
        return p.isCreative() || cn.minerealms.ImmersiveAstra.lunar.LunarEVA.equipped(p);
    }
    static boolean supplied(ServerPlayer player) {
        var eye = net.minecraft.core.BlockPos.containing(player.getEyePosition());
        return HabitatEquipment.oxygenProtected(player)
                || Habitats.sample(player.serverLevel(), eye).breathable()
                || cn.minerealms.ImmersiveAstra.crew.CrewSystems.supplied(player)
                || (player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity lander
                    && lander.habitableCabin());
    }
    static boolean loaded(String mod) { return net.neoforged.fml.ModList.get().isLoaded(mod); }

    public static Expeditions.Home station(ServerPlayer p) {
        var site = StationSystems.claimAt(p.serverLevel(),p.blockPosition());
        if (site == null || !site.dock(p.getUUID()) || !site.orbiting("earth")
                || !site.anchor().closerThan(p.blockPosition(), 24)
                    && !cn.minerealms.ImmersiveAstra.shipyard.OrbitalVessels.shuttleNear(p.serverLevel(),site.id,p.blockPosition())
                || !site.ready()) return null;
        return new Expeditions.Home(site.id, site.anchor());
    }

    static boolean authorizedPilot(ServerPlayer player, java.util.UUID id, net.minecraft.core.BlockPos anchor) {
        var site=StationSystems.byId(player.server,id);
        return site!=null && site.anchor().equals(anchor) && site.orbiting("earth")
                && site.ready() && site.dock(player.getUUID());
    }
    static void transitionSite(ServerPlayer player) {
        StationSystems.allowSiteTransition(player);
    }

    static boolean canReturn(ServerPlayer p, java.util.UUID id, net.minecraft.core.BlockPos anchor) {
        var site = StationSystems.byId(p.server,id);
        return site != null && site.anchor().equals(anchor) && site.orbiting("earth")
                && site.visit(p.getUUID()) && site.ready();
    }
}
