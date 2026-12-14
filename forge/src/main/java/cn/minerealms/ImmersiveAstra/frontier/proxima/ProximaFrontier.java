package cn.minerealms.ImmersiveAstra.frontier.proxima;

import cn.minerealms.ImmersiveAstra.IA;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.*;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.InteractionResult;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.*;

public final class ProximaFrontier {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, IA.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, IA.MODID);
    private static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, IA.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, IA.MODID);
    private static final List<RegistryObject<? extends Item>> DISPLAY = new ArrayList<>();
    static final ResourceLocation PLANET = ResourceLocation.fromNamespaceAndPath("gcyr", "proxima_centauri_b");

    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath(IA.MODID, "proxima_" + name); }

    static final TagKey<Block> SOIL = TagKey.create(Registries.BLOCK, id("soil"));
    static final RegistryObject<Block> TRUNK = block("veilwood", () -> new RotatedPillarBlock(wood()));
    static final RegistryObject<Block> BOARD = block("veilwood_planks", () -> new Block(wood()));
    static final RegistryObject<Block> RIB = block("reed_lattice", () -> new Block(wood()));
    static final RegistryObject<Block> LAMP = block("pollen_lantern", () -> new Block(wood().lightLevel(s -> 13)));
    static final RegistryObject<Block> TILE = block("gloam_tile", () -> new Block(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_PURPLE).strength(2.0f, 5).requiresCorrectToolForDrops()));
    static final RegistryObject<Block> FROND = block("veil_fronds", () -> new Block(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_MAGENTA).strength(.25f).noOcclusion().sound(SoundType.AZALEA_LEAVES)));
    static final RegistryObject<Forage> SHRUB = BLOCKS.register("proxima_dusk_briar", () -> new Forage(false));
    static final RegistryObject<Forage> FUNGUS = BLOCKS.register("proxima_frost_colony", () -> new Forage(true));

    public static final RegistryObject<Item> BERRY = item("dusk_berry", () -> new ItemNameBlockItem(SHRUB.get(),
            new Item.Properties().food(food(3, .35f))));
    public static final RegistryObject<Item> CAP = item("frost_cap", () -> new ItemNameBlockItem(FUNGUS.get(),
            new Item.Properties().food(food(2, .4f))));
    static final RegistryObject<Item> TOKEN = item("seed_knot", () -> new Item(new Item.Properties()) {
        @Override public InteractionResult useOn(UseOnContext context) {
            var player = context.getPlayer();
            var pos = context.getClickedPos();
            var level = context.getLevel();
            if (player == null || !player.mayBuild() || !level.getBlockState(pos).is(FROND.get()))
                return InteractionResult.PASS;
            if (level instanceof ServerLevel server) {
                if (!VeilGrove.cultivate(server, pos, player)) return InteractionResult.FAIL;
                if (!player.getAbilities().instabuild) context.getItemInHand().shrink(1);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    });
    static final RegistryObject<Item> CAKE = item("night_loaf", () -> new Item(new Item.Properties().food(
            new FoodProperties.Builder().nutrition(7).saturationMod(.65f)
                    .effect(() -> new net.minecraft.world.effect.MobEffectInstance(
                            net.minecraft.world.effect.MobEffects.NIGHT_VISION, 1200), 1).build())));

    static final RegistryObject<EntityType<CanopyKeeper>> GROWER = keeper("grove_tender");
    static final RegistryObject<EntityType<CanopyKeeper>> GUIDE = keeper("night_guide");
    public static final RegistryObject<EntityType<VeilFauna>> DEER = fauna("veil_deer", .75f, 1.15f);
    static final RegistryObject<EntityType<VeilFauna>> LIZARD = fauna("suncrest", .75f, .5f);
    static final RegistryObject<EntityType<ProximaColonist>> ANT_GROWER = colonist("ant_grower", ProximaColonist.Kind.GROWER);
    static final RegistryObject<EntityType<ProximaColonist>> ANT_SCOUT = colonist("ant_scout", ProximaColonist.Kind.SCOUT);
    static final RegistryObject<EntityType<ProximaColonist>> ANT_WATCH = colonist("ant_watch", ProximaColonist.Kind.WATCH);
    static final RegistryObject<EntityType<ProximaColonist>> ANT_QUEEN = colonist("ant_queen", ProximaColonist.Kind.QUEEN);
    static final RegistryObject<EntityType<ProximaColonist>> FUNGAL_GUARD = colonist("fungal_guard", ProximaColonist.Kind.FUNGUS);
    static final RegistryObject<EntityType<ProximaColonist>> FUNGAL_KING = colonist("fungal_king", ProximaColonist.Kind.KING);
    static final RegistryObject<EntityType<MushroomFollower>> MUSHROOM_FOLLOWER = ENTITIES.register("proxima_mushroom_follower",
            () -> EntityType.Builder.of(MushroomFollower::new, MobCategory.CREATURE).sized(.55f, 1.28f)
                    .clientTrackingRange(8).build(id("mushroom_follower").toString()));
    static final RegistryObject<Item> SURVEYOR = item("survey_tracker", SurveyTracker::new);
    static final RegistryObject<Item> CONTROLLER = item("mind_controller", MindController::new);
    static final RegistryObject<Item> SCEPTER = item("mycelial_scepter", MycelialScepter::new);
    static {
        FEATURES.register("proxima_veil_grove", VeilGrove::new);
        egg("ant_grower", ANT_GROWER, 0x5e291d, 0xe0a352);
        egg("ant_scout", ANT_SCOUT, 0x602b14, 0xeac984);
        egg("ant_watch", ANT_WATCH, 0x441e18, 0xff7252);
        egg("ant_queen", ANT_QUEEN, 0x321c25, 0xffc258);
        egg("fungal_guard", FUNGAL_GUARD, 0x462640, 0xe898d8);
        egg("fungal_king", FUNGAL_KING, 0x6a2b57, 0xedbc71);
    }

    private static RegistryObject<EntityType<ProximaColonist>> colonist(String name, ProximaColonist.Kind kind) {
        return ENTITIES.register(id(name).getPath(), () -> EntityType.Builder.<ProximaColonist>of(
                (type, level) -> kind.fungal ? new ProximaColonist.Foe(type, level, kind)
                        : new ProximaColonist(type, level, kind),
                kind.fungal ? MobCategory.MONSTER : MobCategory.CREATURE)
                .sized(kind.royal ? .87f : .6f, kind.royal ? 1.99f : 1.78f).clientTrackingRange(9)
                .build(id(name).toString()));
    }

    private static void egg(String name, RegistryObject<EntityType<ProximaColonist>> type, int base, int spots) {
        item(name + "_spawn_egg", () -> new net.minecraftforge.common.ForgeSpawnEggItem(type, base, spots, new Item.Properties()));
    }

    private static RegistryObject<EntityType<CanopyKeeper>> keeper(String name) {
        return ENTITIES.register("proxima_" + name, () -> EntityType.Builder.of(CanopyKeeper::new, MobCategory.CREATURE)
                .sized(.65f, 1.96f).clientTrackingRange(8).build(id(name).toString()));
    }

    private static RegistryObject<EntityType<VeilFauna>> fauna(String name, float w, float h) {
        return ENTITIES.register("proxima_" + name, () -> EntityType.Builder.of(VeilFauna::new, MobCategory.CREATURE)
                .sized(w, h).clientTrackingRange(6).build(id(name).toString()));
    }

    private static FoodProperties food(int hunger, float saturation) {
        return new FoodProperties.Builder().nutrition(hunger).saturationMod(saturation).build();
    }

    private static BlockBehaviour.Properties wood() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_PURPLE).strength(2f, 3f).sound(SoundType.WOOD);
    }

    private static RegistryObject<Block> block(String name, Supplier<Block> factory) {
        var block = BLOCKS.register("proxima_" + name, factory);
        item(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    private static RegistryObject<Item> item(String name, Supplier<Item> factory) {
        var obj = ITEMS.register("proxima_" + name, factory);
        DISPLAY.add(obj);
        return obj;
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        FEATURES.register(bus);
        ENTITIES.register(bus);
        bus.addListener(ProximaFrontier::attributes);
        bus.addListener(ProximaFrontier::placements);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(GROWER.get(), CanopyKeeper.attributes().build());
        event.put(GUIDE.get(), CanopyKeeper.attributes().build());
        event.put(DEER.get(), VeilFauna.attributes(false).build());
        event.put(LIZARD.get(), VeilFauna.attributes(true).build());
        event.put(ANT_GROWER.get(), ProximaColonist.attributes(ProximaColonist.Kind.GROWER).build());
        event.put(ANT_SCOUT.get(), ProximaColonist.attributes(ProximaColonist.Kind.SCOUT).build());
        event.put(ANT_WATCH.get(), ProximaColonist.attributes(ProximaColonist.Kind.WATCH).build());
        event.put(ANT_QUEEN.get(), ProximaColonist.attributes(ProximaColonist.Kind.QUEEN).build());
        event.put(FUNGAL_GUARD.get(), ProximaColonist.attributes(ProximaColonist.Kind.FUNGUS).build());
        event.put(FUNGAL_KING.get(), ProximaColonist.attributes(ProximaColonist.Kind.KING).build());
        event.put(MUSHROOM_FOLLOWER.get(), MushroomFollower.attributes().build());
    }

    private static void placements(SpawnPlacementRegisterEvent event) {
        for (var type : List.of(DEER, LIZARD)) {
            event.register(type.get(), SpawnPlacements.Type.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    VeilFauna::maySpawn, SpawnPlacementRegisterEvent.Operation.REPLACE);
        }
        for (var type : List.of(ANT_SCOUT, FUNGAL_GUARD)) {
            event.register(type.get(), SpawnPlacements.Type.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    ProximaColonist::caveSpawn, SpawnPlacementRegisterEvent.Operation.REPLACE);
        }
    }

    public static void displayItems(CreativeModeTab.Output out) {
        for (var item : DISPLAY) out.accept(item.get());
    }

    private ProximaFrontier() {}
}
