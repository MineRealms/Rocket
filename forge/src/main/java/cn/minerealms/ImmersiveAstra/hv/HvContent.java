package cn.minerealms.ImmersiveAstra.hv;

import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;


public final class HvContent {
    public static final String MODID = "immersiveastra";

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);

    public static final RegistryObject<Item> P01_ENGINE = normal("hv_p01_engine");
    public static final RegistryObject<Item> P01_TANK = normal("hv_p01_tank");
    public static final RegistryObject<Item> P01_AVIONICS = normal("hv_p01_avionics");
    public static final RegistryObject<Item> P01_RECOVERY = normal("hv_p01_recovery");
    public static final RegistryObject<Item> P01_KIT = single("hv_p01_kit");
    public static final RegistryObject<Item> L10_STAGE1 = normal("hv_l10_stage1");
    public static final RegistryObject<Item> L10_STAGE2 = normal("hv_l10_stage2");
    public static final RegistryObject<Item> L10_PAYLOAD = normal("hv_l10_payload");
    public static final RegistryObject<Item> L10_KIT = single("hv_l10_kit");
    public static final RegistryObject<Item> H40_STAGE1 = normal("h40_stage1");
    public static final RegistryObject<Item> H40_STAGE2 = normal("h40_stage2");
    public static final RegistryObject<Item> H40_CAPSULE = normal("h40_capsule");
    public static final RegistryObject<Item> H40_RECOVERED = normal("h40_recovered_capsule");
    public static final RegistryObject<Item> H40_KIT = single("h40_kit");
    public static final RegistryObject<Item> GROUND_ARTICLE = normal("hv_ground_article");
    public static final RegistryObject<Item> GROUND_CERTIFICATE = single("hv_ground_certificate");
    public static final RegistryObject<Item> FLIGHT_DATA = single("hv_flight_data");
    public static final RegistryObject<Item> GUIDANCE_DATA = single("hv_guidance_data");
    public static final RegistryObject<Item> ORBITAL_DATA = single("hv_orbital_data");
    public static final RegistryObject<Item> THERMAL_SAMPLE = normal("hv_thermal_sample");
    public static final RegistryObject<Item> SEAL = normal("hv_seal");
    public static final RegistryObject<Item> TANK_PANEL = normal("hv_tank_panel");
    public static final RegistryObject<Item> PV_CELL = normal("hv_pv_cell");

    static {
        FueledFlightKit.register();
    }

    private HvContent() {}

    private static RegistryObject<Item> normal(String id) {
        return ITEMS.register(id, () -> new cn.minerealms.ImmersiveAstra.equipment.EquipmentItem(new Item.Properties()));
    }

    private static RegistryObject<Item> single(String id) {
        return ITEMS.register(id, () -> new cn.minerealms.ImmersiveAstra.equipment.EquipmentItem(new Item.Properties().stacksTo(1)));
    }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
    }

}
