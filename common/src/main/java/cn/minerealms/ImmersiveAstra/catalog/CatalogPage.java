package cn.minerealms.ImmersiveAstra.catalog;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Tab order and stable registry paths, common to all loaders. */
public enum CatalogPage {
    LAUNCH("launch", "hv_p01_kit"),
    STATION("station", "s0_casing"),
    VESSELS("vessels", "vessel_helm"),
    LOGISTICS("logistics", "telemetry_pad"),
    BELT("belt", "orbital_atlas"),
    GEOLOGY("geology", "geo_luna_01"),
    INDUSTRY("industry", "geo_mars_07"),
    SETTLEMENTS("settlements", "mars_city_sunstone"),
    EXPLORATION("exploration", "hv_eva_kit");

    // Both loaders place five category tabs above the inventory and five below it.
    static final int TABS_PER_PAGE = 10;

    public final String path;
    public final String icon;

    CatalogPage(String path, String icon) {
        this.path = path;
        this.icon = icon;
    }

    public String titleKey() {
        return "itemGroup.immersiveastra." + path;
    }

    /** Move only the IA tabs, preserving the loader's relative order for everyone else. */
    static <T> List<T> groupForScreen(List<T> tabs, Function<CatalogPage, T> resolve) {
        var group = new ArrayList<T>();
        int first = tabs.size();
        for (var page : values()) {
            T tab = resolve.apply(page);
            if (tab == null) continue;
            int index = tabs.indexOf(tab);
            if (index < 0) continue; // NeoForge omits empty tabs before paginating.
            first = Math.min(first, index);
            group.add(tab);
        }
        if (group.isEmpty()) return tabs;

        var result = new ArrayList<>(tabs);
        result.removeAll(group);
        // Use the nearest page boundary that leaves enough other tabs before it.
        int start = first - first % TABS_PER_PAGE;
        if (first - start > TABS_PER_PAGE / 2 && start + TABS_PER_PAGE <= result.size()) {
            start += TABS_PER_PAGE;
        }
        result.addAll(start, group);
        return result;
    }
}
