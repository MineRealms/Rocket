package cn.minerealms.ImmersiveAstra.hv;

/** Payload and service-bus budgets in kilograms. */
public final class HvCargo {
    public static final double BUS_MASS = 1100;
    public static final double MAX_PAYLOAD = 4000;
    public static final double ITEM_MASS = 10;
    public static final double C20_LUGGAGE = 300;
    public static final double CREW_MASS = 120;
    public static final double L10_RELAY_MASS = 120;
    public static final int MAX_CONSTRUCTION_ITEMS = (int)((MAX_PAYLOAD - BUS_MASS) / ITEM_MASS);
    public static final int SUPPLY_FUEL = 1000;
    public static final int SUPPLY_LOX = 1800;

    private HvCargo() {}

    public static double payload(int items,int fuel,int oxidizer) {
        return BUS_MASS+items*ITEM_MASS+fuel*.8+oxidizer*1.14;
    }

    public static double busMass(HvVehicle vehicle) {
        return vehicle == HvVehicle.H40 ? 2600 : BUS_MASS;
    }

    public static double limit(HvVehicle vehicle) {
        return vehicle == HvVehicle.H40 ? 16_000 : MAX_PAYLOAD;
    }

    public static double freightMass(HvVehicle vehicle, int units, boolean fluid) {
        return busMass(vehicle) + units * (fluid ? 1 : ITEM_MASS);
    }

    public static int freightUnits(HvVehicle vehicle, boolean fluid) {
        return (int) ((limit(vehicle) - busMass(vehicle)) / (fluid ? 1 : ITEM_MASS));
    }
}
