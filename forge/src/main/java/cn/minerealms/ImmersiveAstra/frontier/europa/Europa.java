package cn.minerealms.ImmersiveAstra.frontier.europa;

import cn.minerealms.ImmersiveAstra.IA;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GlassBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class Europa {
    public static final int OCEAN_TOP = 49;
    public static final int SEAFLOOR_PLANTS_Y = -40;
    public static final int COLONY_FLOOR = -40;
    public static final ResourceKey<Level> DIMENSION = ResourceKey.create(Registries.DIMENSION, id("europa"));
    static final TagKey<Structure> COLONY = TagKey.create(Registries.STRUCTURE, id("europa_glass_colonies"));
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, IA.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, IA.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, IA.MODID);
    private static final DeferredRegister<net.minecraft.world.level.levelgen.feature.Feature<?>> FEATURES =
            DeferredRegister.create(Registries.FEATURE, IA.MODID);
    static final RegistryObject<EuropaSeafloor> SEAFLOOR = FEATURES.register("europa_seafloor", EuropaSeafloor::new);

    public static final RegistryObject<Block> GLASS = BLOCKS.register("europa_tempered_glass",
            () -> new GlassBlock(BlockBehaviour.Properties.copy(Blocks.GLASS).strength(3, 12)));
    static final RegistryObject<Item> GLASS_ITEM = item("europa_tempered_glass", () -> new BlockItem(GLASS.get(), new Item.Properties()));
    static final RegistryObject<Item> PEARL = item("europa_brine_pearl", () -> new Item(new Item.Properties()));
    static final RegistryObject<Item> GEL = item("europa_magic_gel", MagicGel::new);
    static final RegistryObject<Item> BARRIER = item("europa_gravity_barrier", GravityBarrier::new);

    static final RegistryObject<EntityType<EuropaResident>> RESIDENT = resident("europa_medusan", false);
    static final RegistryObject<EntityType<EuropaResident>> LEADER = resident("europa_medusan_leader", true);
    static final RegistryObject<EntityType<EuropaPredator>> KRILL = predator("europa_giant_krill", false);
    static final RegistryObject<EntityType<EuropaPredator>> JELLY = predator("europa_super_jellyfish", true);
    private static final List<RegistryObject<Item>> EGGS = List.of(
            egg("europa_medusan", RESIDENT, 0x438fac, 0xa9fcf9),
            egg("europa_medusan_leader", LEADER, 0x245477, 0xfbd88f),
            egg("europa_giant_krill", KRILL, 0xb54c56, 0x79b7cb),
            egg("europa_super_jellyfish", JELLY, 0x6d459a, 0xf19bf3));

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(IA.MODID, path);
    }

    private static RegistryObject<EntityType<EuropaResident>> resident(String name, boolean leader) {
        return ENTITIES.register(name, () -> EntityType.Builder.<EuropaResident>of(
                (type, level) -> new EuropaResident(type, level, leader), MobCategory.CREATURE)
                .sized(leader ? .82f : .64f, leader ? 2.24f : 1.92f).clientTrackingRange(9).build(id(name).toString()));
    }

    private static RegistryObject<EntityType<EuropaPredator>> predator(String name, boolean jelly) {
        return ENTITIES.register(name, () -> EntityType.Builder.<EuropaPredator>of(
                (type, level) -> new EuropaPredator(type, level, jelly), MobCategory.MONSTER)
                .sized(jelly ? 2 : 3, jelly ? 2 : 1).clientTrackingRange(10).build(id(name).toString()));
    }

    private static RegistryObject<Item> item(String name, Supplier<Item> factory) {
        return ITEMS.register(name, factory);
    }

    private static RegistryObject<Item> egg(String name, Supplier<? extends EntityType<? extends net.minecraft.world.entity.Mob>> type,
                                             int base, int spots) {
        return item(name + "_spawn_egg", () -> new ForgeSpawnEggItem(type, base, spots, new Item.Properties()));
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        FEATURES.register(bus);
        bus.addListener(Europa::attributes);
        bus.addListener(Europa::placements);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(RESIDENT.get(), EuropaResident.attributes(false).build());
        event.put(LEADER.get(), EuropaResident.attributes(true).build());
        event.put(KRILL.get(), EuropaPredator.attributes(false).build());
        event.put(JELLY.get(), EuropaPredator.attributes(true).build());
    }

    private static void placements(SpawnPlacementRegisterEvent event) {
        for (var type : List.of(KRILL, JELLY))
            event.register(type.get(), SpawnPlacements.Type.IN_WATER, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    EuropaPredator::maySpawn, SpawnPlacementRegisterEvent.Operation.REPLACE);
    }

    public static void displayItems(CreativeModeTab.Output output) {
        for (var item : List.of(GLASS_ITEM, PEARL, GEL, BARRIER)) output.accept(item.get());
        for (var item : EGGS) output.accept(item.get());
    }

    public static boolean inOcean(Level level, int y) {
        return y <= OCEAN_TOP && level.dimension().equals(DIMENSION);
    }

    public static boolean dryHabitat(ServerLevel level, BlockPos pos) {
        if (!inOcean(level, pos.getY()) || pos.getY() < COLONY_FLOOR - 2 || pos.getY() > COLONY_FLOOR + 8
                || !level.getBlockState(pos).isAir()) return false;
        return level.structureManager().getStructureWithPieceAt(pos, COLONY).isValid();
    }

    private Europa() {}
}
