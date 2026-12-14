package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class RocketRegistry {
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, IA.MODID);
    public static final RegistryObject<EntityType<cn.minerealms.ImmersiveAstra.freight.OrbitalFerry>> ORBITAL_FERRY =
            ENTITIES.register("orbital_ferry", () -> EntityType.Builder.<cn.minerealms.ImmersiveAstra.freight.OrbitalFerry>of(
                    cn.minerealms.ImmersiveAstra.freight.OrbitalFerry::new, MobCategory.MISC).sized(3.8f, 2f)
                    .clientTrackingRange(12).updateInterval(1).noSummon().noSave().fireImmune().build("immersiveastra:orbital_ferry"));
    public static final RegistryObject<EntityType<RocketEntity>> ROCKET = ENTITIES.register("crewed_rocket", () -> EntityType.Builder.<RocketEntity>of(RocketEntity::new, MobCategory.MISC).sized(8, 6).clientTrackingRange(32).updateInterval(1).fireImmune().build("crewed_rocket"));
    public static final RegistryObject<EntityType<LaunchPadEntity>> PAD = ENTITIES.register("launch_pad", () -> EntityType.Builder.<LaunchPadEntity>of(LaunchPadEntity::new, MobCategory.MISC).sized(64, 8).clientTrackingRange(32).updateInterval(1).fireImmune().build("launch_pad"));
    public static final RegistryObject<EntityType<SiteControlEntity>> CONTROL = ENTITIES.register("site_control", () -> EntityType.Builder.<SiteControlEntity>of(SiteControlEntity::new,MobCategory.MISC).sized(.8f,1.2f).clientTrackingRange(32).updateInterval(1).fireImmune().build("site_control"));
    public static final RegistryObject<EntityType<RocketHatchEntity>> HATCH = ENTITIES.register("rocket_hatch", () -> EntityType.Builder.<RocketHatchEntity>of(RocketHatchEntity::new,MobCategory.MISC).sized(.9f,2.1f).clientTrackingRange(32).updateInterval(1).noSave().fireImmune().build("rocket_hatch"));
    public static final RegistryObject<EntityType<cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity>> ELEVATOR_CABIN =
            ENTITIES.register("elevator_cabin", () -> EntityType.Builder.<cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity>of(
                    cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity::new, MobCategory.MISC)
                    .sized(2f, 4f).clientTrackingRange(32).updateInterval(1).fireImmune().build("elevator_cabin"));
    private RocketRegistry() {}
    public static void register(IEventBus bus) { ENTITIES.register(bus); }
}
