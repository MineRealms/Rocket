package cn.minerealms.ImmersiveAstra.frontier.europa;

import cn.minerealms.ImmersiveAstra.Astra;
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
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class Europa {
    public static final int OCEAN_TOP = 49;
    public static final int SEAFLOOR_PLANTS_Y = -40;
    public static final int COLONY_FLOOR = -40;
    public static final ResourceKey<Level> DIMENSION = ResourceKey.create(Registries.DIMENSION, id("europa"));
    static final TagKey<Structure> COLONY = TagKey.create(Registries.STRUCTURE, id("europa_glass_colonies"));
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, Astra.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Astra.MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Astra.MOD_ID);
    private static final DeferredRegister<net.minecraft.world.level.levelgen.feature.Feature<?>> FEATURES =
            DeferredRegister.create(Registries.FEATURE, Astra.MOD_ID);
    static final DeferredHolder<net.minecraft.world.level.levelgen.feature.Feature<?>, EuropaSeafloor> SEAFLOOR = FEATURES.register("europa_seafloor", EuropaSeafloor::new);

    public static final DeferredHolder<Block, Block> GLASS = BLOCKS.register("europa_tempered_glass",
            () -> new TransparentBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.GLASS).strength(3, 12)));
    static final DeferredHolder<Item, Item> GLASS_ITEM = item("europa_tempered_glass", () -> new BlockItem(GLASS.get(), new Item.Properties()));
    static final DeferredHolder<Item, Item> PEARL = item("europa_brine_pearl", () -> new Item(new Item.Properties()));
    static final DeferredHolder<Item, Item> GEL = item("europa_magic_gel", MagicGel::new);
    static final DeferredHolder<Item, Item> BARRIER = item("europa_gravity_barrier", GravityBarrier::new);

    static final DeferredHolder<EntityType<?>, EntityType<EuropaResident>> RESIDENT = resident("europa_medusan", false);
    static final DeferredHolder<EntityType<?>, EntityType<EuropaResident>> LEADER = resident("europa_medusan_leader", true);
    static final DeferredHolder<EntityType<?>, EntityType<EuropaPredator>> KRILL = predator("europa_giant_krill", false);
    static final DeferredHolder<EntityType<?>, EntityType<EuropaPredator>> JELLY = predator("europa_super_jellyfish", true);
    private static final List<DeferredHolder<Item, Item>> EGGS = List.of(
            egg("europa_medusan", RESIDENT, 0x438fac, 0xa9fcf9),
            egg("europa_medusan_leader", LEADER, 0x245477, 0xfbd88f),
            egg("europa_giant_krill", KRILL, 0xb54c56, 0x79b7cb),
            egg("europa_super_jellyfish", JELLY, 0x6d459a, 0xf19bf3));

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path);
    }

    private static DeferredHolder<EntityType<?>, EntityType<EuropaResident>> resident(String name, boolean leader) {
        return ENTITIES.register(name, () -> EntityType.Builder.<EuropaResident>of(
                (type, level) -> new EuropaResident(type, level, leader), MobCategory.CREATURE)
                .sized(leader ? .82f : .64f, leader ? 2.24f : 1.92f).clientTrackingRange(9).build(id(name).toString()));
    }

    private static DeferredHolder<EntityType<?>, EntityType<EuropaPredator>> predator(String name, boolean jelly) {
        return ENTITIES.register(name, () -> EntityType.Builder.<EuropaPredator>of(
                (type, level) -> new EuropaPredator(type, level, jelly), MobCategory.MONSTER)
                .sized(jelly ? 2 : 3, jelly ? 2 : 1).clientTrackingRange(10).build(id(name).toString()));
    }

    private static DeferredHolder<Item, Item> item(String name, Supplier<Item> factory) {
        return ITEMS.register(name, factory);
    }

    private static DeferredHolder<Item, Item> egg(String name, Supplier<? extends EntityType<? extends net.minecraft.world.entity.Mob>> type,
                                             int base, int spots) {
        return item(name + "_spawn_egg", () -> new DeferredSpawnEggItem(type, base, spots, new Item.Properties()));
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

    private static void placements(RegisterSpawnPlacementsEvent event) {
        for (var type : List.of(KRILL, JELLY))
            event.register(type.get(), SpawnPlacementTypes.IN_WATER, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    EuropaPredator::maySpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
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
