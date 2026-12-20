package cn.minerealms.ImmersiveAstra.hv;

/** A packaged vehicle is identified by both the vehicle and its propulsion profile. */
public enum FlightKitSpec {
    P01("hv_p01_fueled", HvVehicle.P01, HvPropulsion.CHEMICAL),
    H40("h40_fueled", HvVehicle.H40, HvPropulsion.CHEMICAL),
    C20("c20_fueled", HvVehicle.C20, HvPropulsion.CHEMICAL),
    L10("hv_l10_fueled", HvVehicle.L10, HvPropulsion.CHEMICAL),
    THAUMIC_EV("hv_l10_thaumic_ev_fueled", HvVehicle.L10, HvPropulsion.THAUMIC_EV_V1),
    STARLIGHT_EV("hv_l10_starlight_ev_fueled", HvVehicle.L10, HvPropulsion.STARLIGHT_EV_V1),
    THAUMIC_IV("hv_l10_thaumic_iv_fueled", HvVehicle.L10, HvPropulsion.THAUMIC_IV_V1),
    STARLIGHT_IV("hv_l10_starlight_iv_fueled", HvVehicle.L10, HvPropulsion.STARLIGHT_IV_V1);

    public final String id;
    public final HvVehicle vehicle;
    public final HvPropulsion propulsion;

    FlightKitSpec(String id, HvVehicle vehicle, HvPropulsion propulsion) {
        this.id = id;
        this.vehicle = vehicle;
        this.propulsion = propulsion;
    }

    public static FlightKitSpec of(HvVehicle vehicle, HvPropulsion propulsion) {
        for (var spec : values()) {
            if (spec.vehicle == vehicle && spec.propulsion == propulsion) return spec;
        }
        throw new IllegalArgumentException("Unsupported flight kit " + vehicle + "/" + propulsion);
    }
}
