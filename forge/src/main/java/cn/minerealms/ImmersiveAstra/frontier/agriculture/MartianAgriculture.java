package cn.minerealms.ImmersiveAstra.frontier.agriculture;

import cn.minerealms.ImmersiveAstra.IA;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.IPlantable;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.*;

public final class MartianAgriculture {
    private static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(net.minecraft.core.registries.Registries.FEATURE, IA.MODID);
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, IA.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, IA.MODID);
    private static final DeferredRegister<BlockEntityType<?>> TILES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, IA.MODID);
    static final RegistryObject<Block> BED = BLOCKS.register("martian_hydroponic_bed", HydroponicBed::new);
    static final RegistryObject<BlockEntityType<HydroponicBedEntity>> BED_ENTITY = TILES.register("martian_hydroponic_bed",
            () -> BlockEntityType.Builder.of(HydroponicBedEntity::new, BED.get()).build(null));
    static final RegistryObject<Block> MARL = BLOCKS.register("martian_salt_marl", () ->
            new Substrate(BlockBehaviour.Properties.copy(Blocks.CLAY).sound(SoundType.ROOTED_DIRT)));
    static final RegistryObject<Block> LANTERN = BLOCKS.register("martian_lantern_crop", () -> new CavernCrop(true));
    static final RegistryObject<Block> ROOT = BLOCKS.register("martian_tuber_crop", () -> new CavernCrop(false));
    static final RegistryObject<Item> SEED = ITEMS.register("martian_lantern_seeds", () -> plant(LANTERN.get(), new Item.Properties()));
    static final RegistryObject<Item> TUBER = ITEMS.register("martian_salt_tuber", () -> plant(ROOT.get(), food(2, .3f)));
    static final RegistryObject<Item> FRUIT = ITEMS.register("martian_lantern_fruit", () -> new Item(food(3, .35f)));
    static final RegistryObject<Item> CHIPS = ITEMS.register("martian_tuber_slices", () -> new Item(food(1, .2f)));
    static final RegistryObject<Item> BAKED = ITEMS.register("martian_baked_tuber", () -> new Item(food(5, .6f)));
    static final RegistryObject<Item> STEW = ITEMS.register("martian_stew", () -> new BowlFoodItem(food(9, .75f).stacksTo(1)));
    static final RegistryObject<Item> POCKET = ITEMS.register("martian_pita", () -> new Item(food(8, .65f)));
    static final RegistryObject<Item> PRESERVE = ITEMS.register("dusk_fruit_leather", () -> new Item(food(5, .5f)));

    private static Item.Properties food(int nutrition, float saturation) {
        return new Item.Properties().food(new FoodProperties.Builder().nutrition(nutrition).saturationMod(saturation).build());
    }

    private static Item plant(Block crop, Item.Properties properties) {
        return new ItemNameBlockItem(crop, properties) {
            @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
                lines.add(Component.translatable("farm.immersiveastra.seed"));
            }
        };
    }

    public static void register(IEventBus bus) {
        FEATURES.register("martian_seep", MartianSeep::new);
        ITEMS.register("martian_hydroponic_bed", () -> new BlockItem(BED.get(), new Item.Properties()) {
            @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
                lines.add(Component.translatable("farm.immersiveastra.bed"));
            }
        });
        ITEMS.register("martian_salt_marl", () -> new BlockItem(MARL.get(), new Item.Properties()));
        BLOCKS.register(bus);
        ITEMS.register(bus);
        FEATURES.register(bus);
        TILES.register(bus);
    }

    public static boolean nativeCavePlant(LevelReader level, BlockPos pos) {
        return level instanceof Level world && MartianSeep.isMars(world)
                && level.getBlockState(pos).getBlock() instanceof CavernCrop
                && level.getBlockState(pos.below()).is(MARL.get()) && !level.canSeeSky(pos);
    }

    public static boolean isHydroponicBed(BlockState state) { return state.is(BED.get()); }

    public static boolean bedGrowthAllowed(LevelReader level, BlockPos pos) {
        var soil = level.getBlockState(pos.below());
        if (!isHydroponicBed(soil)) return true;
        if (!(level instanceof net.minecraft.server.level.ServerLevel)) return soil.getValue(HydroponicBed.MOISTURE) > 0;
        return level.getBlockEntity(pos.below()) instanceof HydroponicBedEntity bed && bed.canGrow();
    }

    public static int irrigateBed(Level level, BlockPos soil, int availableWater) {
        return level.getBlockEntity(soil) instanceof HydroponicBedEntity bed ? bed.fillWater(availableWater, false) : 0;
    }

    public static void cropGrown(Level level, BlockPos crop) {
        if (level.getBlockEntity(crop.below()) instanceof HydroponicBedEntity bed) bed.observeCrop();
    }

    static class Substrate extends Block {
        Substrate(Properties properties) { super(properties); }

        @Override public boolean canSustainPlant(BlockState state, BlockGetter level, BlockPos pos,
                                                 Direction side, IPlantable plant) {
            return side == Direction.UP && plant instanceof CavernCrop;
        }
    }

    private MartianAgriculture() {}
}
