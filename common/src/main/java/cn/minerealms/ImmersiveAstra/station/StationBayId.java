package cn.minerealms.ImmersiveAstra.station;

/** Registry names shared by station recipes, kits and controllers. */
public enum StationBayId {
    HV_WORKSHOP("hv_workshop"),
    EV_WORKSHOP("ev_workshop"),
    ASSEMBLY("iv_orbital_assembly"),
    GRAVITY("iv_gravity_chamber"),
    VACUUM("luv_vacuum_chamber"),
    MATERIALS("luv_orbital_materials"),
    CLEANROOM("zpm_cleanroom"),
    PRECISION("zpm_precision_assembly"),
    SMELTERY("iv_orbital_smeltery"),
    GRAVITY_CONTROL("luv_gravity_control");

    public final String id;

    StationBayId(String id) {
        this.id = "station_" + id;
    }

    public String controllerId(boolean separateKitItem) {
        // NeoForge already uses the base ID for the deployable kit item.
        return separateKitItem ? id + "_controller" : id;
    }
}
