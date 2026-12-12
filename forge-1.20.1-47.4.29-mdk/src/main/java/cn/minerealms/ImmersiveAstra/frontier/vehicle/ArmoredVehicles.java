package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ArmoredVehicles {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ExampleMod.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ExampleMod.MODID);

    public static final RegistryObject<Item> TRACK = ITEMS.register("armored_vehicle_track", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> HULL = ITEMS.register("armored_vehicle_hull", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> KIT = ITEMS.register("armored_vehicle_kit", VehicleKitItem::new);
    public static final RegistryObject<EntityType<ArmoredVehicle>> VEHICLE = ENTITIES.register("armored_vehicle",
            () -> EntityType.Builder.of(ArmoredVehicle::new, MobCategory.MISC).sized(2.0f, 2.0f)
                    .clientTrackingRange(10).updateInterval(1).build(id("armored_vehicle").toString()));

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, path); }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        ENTITIES.register(bus);
    }

    public static void displayItems(CreativeModeTab.Output out) {
        for (var part : List.of(TRACK, HULL, KIT)) out.accept(part.get());
    }

    private ArmoredVehicles() {}
}
