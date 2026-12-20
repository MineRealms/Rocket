package audit;

import cn.minerealms.ImmersiveAstra.catalog.CatalogPage;
import cn.minerealms.ImmersiveAstra.catalog.ItemCatalog;
import cn.minerealms.ImmersiveAstra.station.StationBayId;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.levelgen.GenerationStep;

/** Runs only in the full IA fixture packs. Optional integrations affect visibility. */
public final class CatalogAudit {
    private static final String PREFIX = ItemCatalog.MOD_ID + ":";

    public static void run(MinecraftServer server, boolean neo, Predicate<String> loaded) {
        if (server.getTickCount() != 24) return;
        try {
            audit(server, neo, loaded);
            System.out.println("CATALOG_AUDIT COMPLETE");
        } catch (Throwable error) {
            System.err.println("CATALOG_AUDIT FAIL " + error);
            error.printStackTrace();
        } finally {
            server.halt(false);
        }
    }

    private static void audit(MinecraftServer server, boolean neo, Predicate<String> loaded) throws IOException {
        var items = BuiltInRegistries.ITEM;
        var tabs = BuiltInRegistries.CREATIVE_MODE_TAB;
        var params = new CreativeModeTab.ItemDisplayParameters(server.getWorldData().enabledFeatures(), false, server.registryAccess());
        var registered = new HashSet<String>();
        var machines = new HashSet<String>();
        var displayed = new TreeMap<String, List<String>>();
        var search = new TreeMap<String, List<String>>();
        var icons = new HashMap<String, String>();
        var problems = new ArrayList<String>();
        if (loaded.test("gcyr")) checkLunarFeatures(server, problems);
        try (var out = Files.newBufferedWriter(Path.of("catalog.tsv"))) {
            for (var item : items) {
                var key = items.getKey(item);
                if (!key.getNamespace().equals(ItemCatalog.MOD_ID)) continue;
                registered.add(key.getPath());
                if (item.getClass().getSimpleName().equals("MetaMachineItem")) machines.add(key.getPath());
                String block = item instanceof BlockItem bi ? bi.getBlock().getClass().getName() : "-";
                out.write("I\t" + key + "\t" + block + "\t" + item.getClass().getName() + "\t" + item.getDescriptionId() + "\n");
            }
            for (var tab : tabs) {
                if (tab.getType() != CreativeModeTab.Type.CATEGORY) continue;
                String name = tabs.getKey(tab).toString();
                tab.buildContents(params);
                if (name.startsWith(PREFIX)) {
                    icons.put(name, items.getKey(tab.getIconItem().getItem()).toString());
                    out.write("T\t" + name + "\t" + tab.getDisplayItems().size() + "\n");
                }
                for (boolean find : List.of(false, true)) {
                    for (var stack : find ? tab.getSearchTabDisplayItems() : tab.getDisplayItems()) {
                        var key = items.getKey(stack.getItem());
                        if (!key.getNamespace().equals(ItemCatalog.MOD_ID)) {
                            if (name.startsWith(PREFIX)) problems.add("Unexpected " + key + " in " + name);
                            continue;
                        }
                        (find ? search : displayed).computeIfAbsent(key.getPath(), ignored -> new ArrayList<>()).add(name);
                        out.write((find ? "S" : "D") + "\t" + key + "\t" + name + "\n");
                    }
                }
            }
        }
        if (loaded.test("mrarmory")) {
            var tab = tabs.getOptional(net.minecraft.resources.ResourceLocation.parse("mrarmory:equipment")).orElseThrow();
            tab.buildContents(params);
            var armory = new TreeSet<String>();
            for (var stack : tab.getDisplayItems()) armory.add(items.getKey(stack.getItem()).getPath());
            boolean space = loaded.test("gcyr");
            var armRecipes = server.getRecipeManager().getRecipeIds()
                    .filter(key -> key.getNamespace().equals("mrarmory")).map(key -> key.getPath()).sorted().toList();
            Files.write(Path.of("armory-recipes.txt"), armRecipes);
            Files.write(Path.of("armory-items.txt"), armory);
            if (armory.size() != (space ? 34 : 31)) problems.add("Armory tab " + armory);
            for (String id : List.of("sunrise","tranquility","judgement"))
                if (space != armory.contains(id)) problems.add("Orbital gate " + id);
            if (armRecipes.stream().anyMatch(path -> path.endsWith("/uv_heliostat")))
                problems.add("Retired array recipe still enabled");
            for (var id : armory) if (!id.equals("uv_heliostat") && armRecipes.stream().noneMatch(path -> path.endsWith("/" + id)))
                problems.add("Missing armory recipe " + id);
            if (loaded.test("pollution") && items.containsKey(net.minecraft.resources.ResourceLocation.parse("pollution:astral_lens_basic"))
                    && !armRecipes.contains("assembler/astral_phase")) problems.add("Pollution armory recipe");
            System.out.println("ARMORY_AUDIT " + armory.size() + " items, " + armRecipes.size() + " recipes, space=" + space);
        }
        for (var page : CatalogPage.values()) {
            if (!(PREFIX + page.icon).equals(icons.get(PREFIX + page.path))) problems.add("Icon " + page.path);
        }
        if (icons.size() != CatalogPage.values().length) problems.add("Pages " + icons.keySet());
        var recipes = server.getRecipeManager().getRecipeIds()
                .filter(key -> key.getNamespace().equals(ItemCatalog.MOD_ID))
                .map(key -> key.getPath()).sorted().toList();
        Files.write(Path.of("catalog-recipes.txt"), recipes);
        var requiredRecipes = new ArrayList<>(List.of("assembler/hv/mission_control"));
        if (!neo) {
            requiredRecipes.addAll(List.of("assembler/hv/hv_telemetry_station", "assembler/station_engineering/hull_pack", "assembler/lunar/lunar_analysis_cell",
                    "assembler/station/station_core", "assembler/station/kit_from_station_core",
                    "assembly_line/station_precision_feed", "assembly_line/station_laminated_matrix"));
            for (var vehicle : List.of("p01", "l10", "c20", "h40"))
                requiredRecipes.add("hv/fuel/" + vehicle + "/light_fuel");
            requiredRecipes.add("lunar_fuel/light_fuel");
        }
        requiredRecipes.addAll(List.of("assembly_line/warp/substrate","assembly_line/warp/shield","assembly_line/warp/controller"));
        for (String key : List.of("core","coil","cooler","pillar","node","cartridge"))
            requiredRecipes.add("elevator_orbital_assembler/warp/" + key);
        for (String mod : List.of("thaumcraft","astralsorcery","botania","pollution","gtca","gtnn"))
            if (loaded.test(mod)) requiredRecipes.add("elevator_orbital_assembler/warp/field_seal_" + mod);
        if (loaded.test("mrarmory")) requiredRecipes.add("elevator_orbital_assembler/warp/legacy_core");
        for (var id : requiredRecipes) {
            if (recipes.stream().noneMatch(path -> path.equals(id) || path.endsWith("/" + id))) problems.add("Missing recipe " + id);
        }
        var split = new HashMap<String, String>();
        for (var bay : StationBayId.values()) split.put(bay.id, bay.controllerId(true));
        for (String size : List.of("proto", "light", "medium", "heavy"))
            split.put(size + "_launch_pad", "gt_" + size + "_launch_pad");
        split.forEach((base, controller) -> {
            if (!machines.contains(neo ? controller : base) || neo == machines.contains(base))
                problems.add("GT role " + base);
        });
        var forgeOnly = Set.of(
                "interstellar_raider_spawn_egg", "elite_interstellar_raider_spawn_egg", "interstellar_omen_potion", "assassin_potion",
                "space_fighter_kit", "space_bomber_kit", "anti_air_gun_kit", "ground_machine_gun_kit",
                "anti_air_round", "ground_machine_gun_round",
                "exchange_white_bricks", "exchange_key", "interstellar_trader_spawn_egg",
                "exchange_guard_spawn_egg", "ceres_black_marketeer_spawn_egg",
                "sulfur_cress", "prism_grain", "europan_iceleaf",
                "europa_tempered_glass", "europa_brine_pearl", "europa_magic_gel",
                "europa_gravity_barrier", "proxima_survey_tracker", "proxima_mind_controller",
                "proxima_mycelial_scepter", "europa_medusan_spawn_egg", "europa_medusan_leader_spawn_egg",
                "europa_giant_krill_spawn_egg", "europa_super_jellyfish_spawn_egg", "proxima_ant_grower_spawn_egg",
                "proxima_ant_scout_spawn_egg", "proxima_ant_watch_spawn_egg", "proxima_ant_queen_spawn_egg",
                "proxima_fungal_guard_spawn_egg", "proxima_fungal_king_spawn_egg");
        for (var entry : ItemCatalog.entries()) {
            boolean expected = neo ? !forgeOnly.contains(entry.id()) : !split.containsValue(entry.id());
            if (registered.contains(entry.id()) != expected) problems.add("Registration " + entry.id());
        }
        for (var id : registered) {
            var entry = ItemCatalog.find(id);
            if (entry == null && !ItemCatalog.LEGACY.contains(id)) problems.add("Unclassified " + id);
            var expected = entry != null && entry.requires().met(loaded) ? List.of(PREFIX + entry.page().path) : List.of();
            if (!expected.equals(displayed.getOrDefault(id, List.of()))) problems.add("Display " + id + " " + displayed.get(id));
            if (!expected.equals(search.getOrDefault(id, List.of()))) problems.add("Search " + id + " " + search.get(id));
        }
        System.out.println("CATALOG_AUDIT registered=" + registered.size() + " visible=" + displayed.size() + " tabs=" + icons.size());
        if (!problems.isEmpty()) throw new IllegalStateException(problems.toString());
    }

    private static void checkLunarFeatures(MinecraftServer server, List<String> problems) {
        var registry = server.registryAccess().registryOrThrow(Registries.BIOME);
        for (String biomeId : List.of("lunar_mare", "lunar_plains")) {
            var biome = registry.get(ResourceLocation.parse("gcyr:" + biomeId));
            if (biome == null) {
                problems.add("Missing GCYR biome " + biomeId);
                continue;
            }
            var features = biome.getGenerationSettings().features();
            int raw = GenerationStep.Decoration.RAW_GENERATION.ordinal();
            if (features.size() <= raw || features.get(raw).stream().noneMatch(feature ->
                    feature.is(ResourceLocation.parse("immersiveastra:lunar_craters")))) {
                problems.add("Missing chunk-local " + biomeId + " crater generation");
            }
            if (features.stream().flatMap(set -> set.stream()).anyMatch(feature ->
                    feature.is(ResourceLocation.parse("gcyr:lunar_plains_crater"))
                            || feature.is(ResourceLocation.parse("gcyr:lunar_mare_crater")))) {
                problems.add("GCYR crater geode still installed in " + biomeId);
            }
            if (biomeId.equals("lunar_plains") && features.stream().flatMap(set -> set.stream()).noneMatch(feature ->
                    feature.is(ResourceLocation.parse("gcyr:moon_rock")))) {
                problems.add("Missing lunar plains rock decoration");
            }
        }
    }
}
