package cn.minerealms.ImmersiveAstra.lunar;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;

public final class LunarContent {
    public static final String MODID = "immersiveastra";

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);

    public static final RegistryObject<Item> C20_STAGE1 = normal("c20_stage1");
    public static final RegistryObject<Item> C20_STAGE2 = normal("c20_stage2");
    public static final RegistryObject<Item> C20_CAPSULE = normal("c20_capsule");
    public static final RegistryObject<Item> C20_SERVICE = normal("c20_service");
    public static final RegistryObject<Item> C20_ESCAPE = normal("c20_escape");
    public static final RegistryObject<Item> C20_KIT = single("c20_kit");
    public static final RegistryObject<Item> TRANSFER_STAGE = normal("lunar_transfer_stage");
    public static final RegistryObject<Item> LANDER = normal("lunar_lander");
    public static final RegistryObject<Item> DOCKING_COLLAR = normal("docking_collar");
    public static final RegistryObject<Item> STATION_CORE = normal("s0_station_core_item");
    public static final RegistryObject<Item> STATION_KIT = single("s0_station_kit");
    public static final RegistryObject<Item> LIFE_SUPPORT = normal("hv_life_support");
    public static final RegistryObject<Item> THERMAL_SHIELD = normal("hv_thermal_shield");
    public static final RegistryObject<Item> EVA_KIT = ITEMS.register("hv_eva_kit", cn.minerealms.ImmersiveAstra.equipment.EvaSuitItem::new);
    public static final RegistryObject<Item> HEAT_EVA_SUIT = ITEMS.register("heat_eva_suit", cn.minerealms.ImmersiveAstra.equipment.EvaSuitItem::new);
    public static final RegistryObject<Item> COLD_EVA_SUIT = ITEMS.register("cold_eva_suit", cn.minerealms.ImmersiveAstra.equipment.EvaSuitItem::new);
    public static final RegistryObject<Item> SUPPLY_CARTRIDGE = normal("eva_life_support_cartridge");
    public static final RegistryObject<Item> LUNAR_SAMPLE = normal("lunar_sample");
    public static final RegistryObject<Item> LUNAR_DATA = single("lunar_data");
    public static final RegistryObject<Item> CREW_CERTIFICATE = single("hv_crew_certificate");
    public static final RegistryObject<Item> VACUUM_CERTIFICATE = single("hv_vacuum_certificate");
    public static final RegistryObject<Item> STATION_FRAME = normal("s0_station_frame");

    private LunarContent() {}

    private static RegistryObject<Item> normal(String id) {
        return ITEMS.register(id, () -> new cn.minerealms.ImmersiveAstra.equipment.EquipmentItem(new Item.Properties()));
    }

    private static RegistryObject<Item> single(String id) {
        return ITEMS.register(id, () -> new cn.minerealms.ImmersiveAstra.equipment.EquipmentItem(new Item.Properties().stacksTo(1)));
    }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        EvaThermalRefitRecipe.register(bus);
    }

    public static List<ItemStack> displayItems() {
        return List.of(
                C20_STAGE1.get().getDefaultInstance(),
                C20_STAGE2.get().getDefaultInstance(),
                C20_CAPSULE.get().getDefaultInstance(),
                C20_SERVICE.get().getDefaultInstance(),
                C20_ESCAPE.get().getDefaultInstance(),
                C20_KIT.get().getDefaultInstance(),
                TRANSFER_STAGE.get().getDefaultInstance(),
                LANDER.get().getDefaultInstance(),
                DOCKING_COLLAR.get().getDefaultInstance(),
                STATION_CORE.get().getDefaultInstance(),
                STATION_KIT.get().getDefaultInstance(),
                LIFE_SUPPORT.get().getDefaultInstance(),
                THERMAL_SHIELD.get().getDefaultInstance(),
                EVA_KIT.get().getDefaultInstance(),
                HEAT_EVA_SUIT.get().getDefaultInstance(),
                COLD_EVA_SUIT.get().getDefaultInstance(),
                SUPPLY_CARTRIDGE.get().getDefaultInstance(),
                LUNAR_SAMPLE.get().getDefaultInstance(),
                LUNAR_DATA.get().getDefaultInstance(),
                CREW_CERTIFICATE.get().getDefaultInstance(),
                VACUUM_CERTIFICATE.get().getDefaultInstance(),
                STATION_FRAME.get().getDefaultInstance()
        );
    }
}
