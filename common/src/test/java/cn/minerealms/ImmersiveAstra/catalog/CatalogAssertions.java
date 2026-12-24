package cn.minerealms.ImmersiveAstra.catalog;

import cn.minerealms.ImmersiveAstra.planetary.PlanetSeries;
import cn.minerealms.ImmersiveAstra.station.StationBayId;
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
        require(ItemCatalog.find("field_screen").page() == CatalogPage.INDUSTRY, "weather shielding");
        for (String vent : List.of("sulfur_fumarole","brine_fumarole","ice_geyser","methane_geyser"))
            require(ItemCatalog.find(vent).page() == CatalogPage.GEOLOGY, "vent " + vent);
        // Union of the two visible registry exports. Do not count the split controller IDs twice.
        require(ItemCatalog.entries().size() == 780, "review ID changes against both registries: " + ItemCatalog.entries().size());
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

    private static void pair(String kit, String controller, CatalogPage page) {
        require(!kit.equals(controller) && ItemCatalog.find(kit).page() == page
                && ItemCatalog.find(controller).page() == page, controller);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
