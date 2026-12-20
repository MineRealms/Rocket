package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.equipment.EquipmentItem;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import cn.minerealms.ImmersiveAstra.propulsion.PropellantPackaging;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.RegistryObject;

import java.util.EnumMap;
import java.util.Map;

/** A manufactured kit whose flight fuel, oxidizer and battery are already loaded. */
public final class FueledFlightKit extends EquipmentItem {
    private static final String FUEL = "AstraPropellant";
    private static final Map<FlightKitSpec, RegistryObject<Item>> KITS = new EnumMap<>(FlightKitSpec.class);

    public final HvVehicle vehicle;
    public final HvPropulsion propulsion;

    private FueledFlightKit(HvVehicle vehicle, HvPropulsion propulsion) {
        super(new Properties().stacksTo(1));
        this.vehicle = vehicle;
        this.propulsion = propulsion;
    }

    static void register() {
        for (var spec : FlightKitSpec.values()) {
            KITS.put(spec, HvContent.ITEMS.register(spec.id, () -> new FueledFlightKit(spec.vehicle, spec.propulsion)));
        }
    }

    public static Item dryKit(HvVehicle vehicle) {
        return switch (vehicle) {
            case P01 -> HvContent.P01_KIT.get();
            case L10 -> HvContent.L10_KIT.get();
            case C20 -> LunarContent.C20_KIT.get();
            case H40 -> HvContent.H40_KIT.get();
        };
    }

    public static ItemStack stack(HvVehicle vehicle, HvPropulsion propulsion, String fuelId) {
        ItemStack kit = new ItemStack(KITS.get(FlightKitSpec.of(vehicle, propulsion)).get());
        if (!propulsion.arcane() && PropellantPackaging.CHEMICAL_FUELS.contains(fuelId)) {
            kit.getOrCreateTag().putString(FUEL, fuelId);
        }
        return kit;
    }

    public String fuelId(ItemStack stack) {
        if (propulsion.arcane()) return propulsion.fuelId();
        String fuel = stack.hasTag() ? stack.getTag().getString(FUEL) : "";
        return PropellantPackaging.CHEMICAL_FUELS.contains(fuel) ? fuel : PropellantPackaging.DEFAULT_FUEL;
    }
}
