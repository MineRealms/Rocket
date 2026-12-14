package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.Astra;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ArmoredVehicles {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Astra.MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Astra.MOD_ID);

    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, Astra.MOD_ID);
    static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<?>> SPRING_UPGRADE =
            SERIALIZERS.register("spring_tank_upgrade", SpringTankRecipe.Serializer::new);

    public static final DeferredHolder<Item, Item> TRACK = ITEMS.register("armored_vehicle_track", () -> new Item(new Item.Properties()));
    public static final DeferredHolder<Item, Item> HULL = ITEMS.register("armored_vehicle_hull", () -> new Item(new Item.Properties()));
    public static final DeferredHolder<Item, Item> KIT = ITEMS.register("armored_vehicle_kit", () -> new VehicleKitItem(false));
    public static final DeferredHolder<EntityType<?>, EntityType<ArmoredVehicle>> VEHICLE = ENTITIES.register("armored_vehicle",
            () -> EntityType.Builder.of(ArmoredVehicle::new, MobCategory.MISC).sized(2.0f, 2.0f)
                    .clientTrackingRange(10).updateInterval(1).build(id("armored_vehicle").toString()));

    public static final DeferredHolder<Item, Item> SPRING_KIT =
            ITEMS.register("spring_tank_kit", () -> new VehicleKitItem(true));
    public static final DeferredHolder<EntityType<?>, EntityType<ArmoredVehicle>> SPRING_TANK =
            ENTITIES.register("spring_tank", () -> EntityType.Builder.of(ArmoredVehicle::new, MobCategory.MISC)
                    .sized(2.0f, 2.0f).clientTrackingRange(10).updateInterval(1).build(id("spring_tank").toString()));

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path); }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        ENTITIES.register(bus);
        SERIALIZERS.register(bus);
        ArmoredVehicleNetwork.register(bus);
    }

    public static void displayItems(CreativeModeTab.Output out) {
        for (var part : List.of(TRACK, HULL, KIT, SPRING_KIT)) out.accept(part.get());
    }

    private ArmoredVehicles() {}
}
