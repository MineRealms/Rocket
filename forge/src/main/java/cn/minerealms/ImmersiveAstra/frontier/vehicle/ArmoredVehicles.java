package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ArmoredVehicles {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, IA.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, IA.MODID);

    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, IA.MODID);
    static final RegistryObject<RecipeSerializer<?>> SPRING_UPGRADE =
            SERIALIZERS.register("spring_tank_upgrade", SpringTankRecipe.Serializer::new);

    public static final RegistryObject<Item> TRACK = ITEMS.register("armored_vehicle_track", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> HULL = ITEMS.register("armored_vehicle_hull", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> KIT = ITEMS.register("armored_vehicle_kit", () -> new VehicleKitItem(false));
    public static final RegistryObject<EntityType<ArmoredVehicle>> VEHICLE = ENTITIES.register("armored_vehicle",
            () -> EntityType.Builder.of(ArmoredVehicle::new, MobCategory.MISC).sized(2.0f, 2.0f)
                    .clientTrackingRange(10).updateInterval(1).build(id("armored_vehicle").toString()));

    public static final RegistryObject<Item> SPRING_KIT =
            ITEMS.register("spring_tank_kit", () -> new VehicleKitItem(true));
    public static final RegistryObject<EntityType<ArmoredVehicle>> SPRING_TANK =
            ENTITIES.register("spring_tank", () -> EntityType.Builder.of(ArmoredVehicle::new, MobCategory.MISC)
                    .sized(2.0f, 2.0f).clientTrackingRange(10).updateInterval(1).build(id("spring_tank").toString()));

    public static final RegistryObject<EntityType<Aircraft>> FIGHTER = aircraft("space_fighter", 3.75f, 2.25f);
    public static final RegistryObject<EntityType<Aircraft>> BOMBER = aircraft("space_bomber", 4.5f, 2.4f);
    static final RegistryObject<EntityType<MountedGun>> AA_GUN = gun("anti_air_gun", 2.15f, 2f);
    static final RegistryObject<EntityType<MountedGun>> FIELD_GUN = gun("ground_machine_gun", 1.8f, 1.8f);
    static final RegistryObject<Item> AA_KIT = ITEMS.register("anti_air_gun_kit", () -> new MountedGun.Kit(true));
    static final RegistryObject<Item> FIELD_KIT = ITEMS.register("ground_machine_gun_kit", () -> new MountedGun.Kit(false));
    static final RegistryObject<Item> AA_ROUND = ITEMS.register("anti_air_round", () -> new Item(new Item.Properties()));
    static final RegistryObject<Item> FIELD_ROUND = ITEMS.register("ground_machine_gun_round", () -> new Item(new Item.Properties()));

    private static RegistryObject<EntityType<MountedGun>> gun(String name, float width, float height) {
        return ENTITIES.register(name, () -> EntityType.Builder.of(MountedGun::new, MobCategory.MISC)
                .sized(width, height)
                .clientTrackingRange(10).updateInterval(1).build(id(name).toString()));
    }

    static final RegistryObject<EntityType<ImpactBomb>> BOMB = ENTITIES.register("impact_bomb",
            () -> EntityType.Builder.<ImpactBomb>of(ImpactBomb::new, MobCategory.MISC).sized(.98f, .98f).fireImmune()
                    .clientTrackingRange(12).updateInterval(2).build(id("impact_bomb").toString()));
    public static final RegistryObject<EntityType<StarPilot>> PILOT = ENTITIES.register("star_pilot",
            () -> EntityType.Builder.of(StarPilot::new, MobCategory.MISC).sized(.6f, 1.84f)
                    .clientTrackingRange(12).build(id("star_pilot").toString()));
    static final RegistryObject<Item> FIGHTER_KIT = ITEMS.register("space_fighter_kit", () -> new AircraftKit(false));
    static final RegistryObject<Item> BOMBER_KIT = ITEMS.register("space_bomber_kit", () -> new AircraftKit(true));

    private static RegistryObject<EntityType<Aircraft>> aircraft(String name, float width, float height) {
        return ENTITIES.register(name, () -> EntityType.Builder.of(Aircraft::new, MobCategory.MISC)
                .sized(width, height).clientTrackingRange(12).updateInterval(1).build(id(name).toString()));
    }

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(IA.MODID, path); }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        ENTITIES.register(bus);
        SERIALIZERS.register(bus);
        bus.addListener((net.minecraftforge.event.entity.EntityAttributeCreationEvent e) ->
                e.put(PILOT.get(), StarPilot.attributes().build()));
        ArmoredVehicleNetwork.register();
    }

    private ArmoredVehicles() {}
}
