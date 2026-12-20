package cn.minerealms.ImmersiveAstra.catalog;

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

    public final String path;
    public final String icon;

    CatalogPage(String path, String icon) {
        this.path = path;
        this.icon = icon;
    }

    public String titleKey() {
        return "itemGroup.immersiveastra." + path;
    }
}
