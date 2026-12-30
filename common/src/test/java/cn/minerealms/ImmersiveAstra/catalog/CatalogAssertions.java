package cn.minerealms.ImmersiveAstra.catalog;

import cn.minerealms.ImmersiveAstra.planetary.PlanetSeries;
import cn.minerealms.ImmersiveAstra.station.StationBayId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Fast checks with no game or mod bootstrap. CatalogAudit exercises actual registries. */
public final class CatalogAssertions {
    public static void main(String[] args) {
        var pages = new HashSet<String>();
        for (var page : CatalogPage.values()) {
            require(pages.add(page.path), page.path);
            require(ItemCatalog.find(page.icon).page() == page, page.icon);
        }
        require(pages.size() == 9, "page count");
        verifyScreenOrder();
        require(ItemCatalog.find("field_screen").page() == CatalogPage.INDUSTRY, "weather shielding");
        for (String vent : List.of("sulfur_fumarole","brine_fumarole","ice_geyser","methane_geyser"))
            require(ItemCatalog.find(vent).page() == CatalogPage.GEOLOGY, "vent " + vent);
        // Union of the two visible registry exports. Do not count the split controller IDs twice.
        require(ItemCatalog.entries().size() == 821, "review ID changes against both registries: " + ItemCatalog.entries().size());
        for (String id : List.of("environmental_service", "dust_filter", "coolant_pack", "maintenance_kit",
                "service_drone", "storm_collector", "storm_dust",
                "cyclone_separator", "wet_scrubber", "filter_press", "heat_exchanger", "backfill_pump",
                "alkaline_charge", "captured_silt", "saline_sludge", "filter_cake",
                "exhaust_scrubbing_tower", "water_reclamation_works", "deep_backfill_station", "atmospheric_regulator"))
            require(ItemCatalog.find(id).page() == CatalogPage.INDUSTRY, id);
        for (var item : ItemCatalog.entries()) {
            if (item.id().startsWith("hab_")) require(item.page() == CatalogPage.STATION, item.id());
        }
        for (String id : List.of("ground_machine_gun_round", "anti_air_round", "space_bomber_kit", "space_fighter_kit"))
            require(ItemCatalog.find(id) != null, "missing vehicle equipment " + id);
        for (String id : ItemCatalog.LEGACY) require(ItemCatalog.find(id) == null, id);
        for (var entry : ItemCatalog.entries()) {
            require(entry.id().matches("[a-z0-9_]+"), entry.id());
            require(entry.requires().met(m -> false) == (entry.requires() == ItemCatalog.Requires.BASE), entry.id());
            require(entry.requires().met(m -> true), entry.id());
        }
        require(ItemCatalog.find("station_respawn_anchor").page() == CatalogPage.STATION, "station anchor");
        require(ItemCatalog.find("sleeping_bag").page() == CatalogPage.SETTLEMENTS, "sleeping bag");
        require(ItemCatalog.find("europan_iceleaf").page() == CatalogPage.EXPLORATION, "iceleaf");
        require(ItemCatalog.find("exchange_white_bricks").page() == CatalogPage.SETTLEMENTS, "exchange masonry");
        for (var id : List.of("exchange_key", "interstellar_trader_spawn_egg", "exchange_guard_spawn_egg",
                "ceres_black_marketeer_spawn_egg")) {
            require(ItemCatalog.find(id).page() == CatalogPage.EXPLORATION, id);
        }
        var magic = Set.of("gtceu", "thaumcraft", "astralsorcery", "botania", "pollution");
        for (var mod : magic) {
            require(!ItemCatalog.find("alfheim_skiff").requires().met(m -> magic.contains(m) && !mod.equals(m)), mod);
        }
        require(ItemCatalog.find("alfheim_skiff").requires().met(magic::contains), "Alfheim");
        require(ItemCatalog.find("freight_me_bridge").requires().met(Set.of("gtceu", "ae2")::contains), "ME");
        require(!ItemCatalog.find("freight_me_bridge").requires().met("gtceu"::equals), "without AE2");
        for (var bay : StationBayId.values()) pair(bay.id, bay.controllerId(true), CatalogPage.STATION);
        for (String size : List.of("proto", "light", "medium", "heavy"))
            pair(size + "_launch_pad", "gt_" + size + "_launch_pad", CatalogPage.LAUNCH);
        for (var spec : cn.minerealms.ImmersiveAstra.hv.FlightKitSpec.values()) {
            require(ItemCatalog.find(spec.id).page() == CatalogPage.LAUNCH, spec.id);
            require(cn.minerealms.ImmersiveAstra.hv.FlightKitSpec.of(spec.vehicle, spec.propulsion) == spec, spec.id);
        }
        var parts = new HashSet<String>();
        for (var part : PlanetSeries.ALL) {
            require(parts.add(part.id()), part.id());
            require(ItemCatalog.find(part.id()).page() == (part.isTerrain() ? CatalogPage.GEOLOGY : CatalogPage.INDUSTRY), part.id());
        }
        require(parts.size() == 160, "planet series");
        System.out.println("IA catalog verified: " + pages.size() + " pages, " + ItemCatalog.entries().size() + " entries");
    }

    private static void verifyScreenOrder() {
        var pages = Arrays.stream(CatalogPage.values()).map(page -> page.path).toList();
        require(pages.size() <= CatalogPage.TABS_PER_PAGE, "catalog exceeds a creative inventory page");
        for (int before = 10; before < 30; before++) {
            var other = new ArrayList<String>();
            for (int i = 0; i < before; i++) other.add("other:" + i);
            var mixed = new ArrayList<>(other);
            for (int i = pages.size() - 1; i >= 0; i--) {
                mixed.add(pages.get(i));
                if (i % 2 == 0) {
                    String id = "other:" + pages.get(i);
                    other.add(id);
                    mixed.add(id);
                }
            }
            var sorted = CatalogPage.groupForScreen(List.copyOf(mixed), page -> page.path);
            int start = sorted.indexOf(pages.get(0));
            require(start >= 10 && start % 10 == 0, "unaligned IA tabs " + start);
            require(sorted.subList(start, start + pages.size()).equals(pages), "IA tab order");
            require(sorted.stream().filter(id -> !pages.contains(id)).toList().equals(other), "other tabs");
            require(sorted.size() == mixed.size(), "tab count");
        }
        var partial = List.of("station", "launch");
        require(CatalogPage.groupForScreen(partial, page -> page.path).equals(List.of("launch", "station")),
                "filtered tabs must stay hidden");
    }

    private static void pair(String kit, String controller, CatalogPage page) {
        require(!kit.equals(controller) && ItemCatalog.find(kit).page() == page
                && ItemCatalog.find(controller).page() == page, controller);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
