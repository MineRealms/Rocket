package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class ArmoredVehicles {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(BuiltInRegistries.ITEM, Astra.MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, Astra.MOD_ID);

    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(BuiltInRegistries.RECIPE_SERIALIZER, Astra.MOD_ID);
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

    public static final DeferredHolder<EntityType<?>, EntityType<Aircraft>> FIGHTER = aircraft("space_fighter", 3.75f, 2.25f);
    public static final DeferredHolder<EntityType<?>, EntityType<Aircraft>> BOMBER = aircraft("space_bomber", 4.5f, 2.4f);
    static final DeferredHolder<EntityType<?>, EntityType<MountedGun>> AA_GUN = gun("anti_air_gun", 2.15f, 2f);
    static final DeferredHolder<EntityType<?>, EntityType<MountedGun>> FIELD_GUN = gun("ground_machine_gun", 1.8f, 1.8f);
    static final DeferredHolder<Item, Item> AA_KIT = ITEMS.register("anti_air_gun_kit", () -> new MountedGun.Kit(true));
    static final DeferredHolder<Item, Item> FIELD_KIT = ITEMS.register("ground_machine_gun_kit", () -> new MountedGun.Kit(false));
    static final DeferredHolder<Item, Item> AA_ROUND = ITEMS.register("anti_air_round", () -> new Item(new Item.Properties()));
    static final DeferredHolder<Item, Item> FIELD_ROUND = ITEMS.register("ground_machine_gun_round", () -> new Item(new Item.Properties()));

    private static DeferredHolder<EntityType<?>, EntityType<MountedGun>> gun(String name, float width, float height) {
        return ENTITIES.register(name, () -> EntityType.Builder.of(MountedGun::new, MobCategory.MISC)
                .sized(width, height)
                .clientTrackingRange(10).updateInterval(1).build(id(name).toString()));
    }

    static final DeferredHolder<EntityType<?>, EntityType<ImpactBomb>> BOMB = ENTITIES.register("impact_bomb",
            () -> EntityType.Builder.<ImpactBomb>of(ImpactBomb::new, MobCategory.MISC).sized(.98f, .98f).fireImmune()
                    .clientTrackingRange(12).updateInterval(2).build(id("impact_bomb").toString()));
    public static final DeferredHolder<EntityType<?>, EntityType<StarPilot>> PILOT = ENTITIES.register("star_pilot",
            () -> EntityType.Builder.of(StarPilot::new, MobCategory.MISC).sized(.6f, 1.84f)
                    .clientTrackingRange(12).build(id("star_pilot").toString()));
    static final DeferredHolder<Item, Item> FIGHTER_KIT = ITEMS.register("space_fighter_kit", () -> new AircraftKit(false));
    static final DeferredHolder<Item, Item> BOMBER_KIT = ITEMS.register("space_bomber_kit", () -> new AircraftKit(true));

    private static DeferredHolder<EntityType<?>, EntityType<Aircraft>> aircraft(String name, float width, float height) {
        return ENTITIES.register(name, () -> EntityType.Builder.of(Aircraft::new, MobCategory.MISC)
                .sized(width, height).clientTrackingRange(12).updateInterval(1).build(id(name).toString()));
    }

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path); }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        ENTITIES.register(bus);
        SERIALIZERS.register(bus);
        bus.addListener((net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent e) ->
                e.put(PILOT.get(), StarPilot.attributes().build()));
        ArmoredVehicleNetwork.register(bus);
    }

    private ArmoredVehicles() {}
}
