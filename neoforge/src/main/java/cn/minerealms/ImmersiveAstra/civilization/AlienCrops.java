package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.storage.NpcFarm;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemNameBlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registry IDs and existing assets match the Forge settlement crops. */
public final class AlienCrops {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, Astra.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Astra.MOD_ID);
    private static final DeferredHolder<Block, Block> PLANTER = BLOCKS.register("settlement_planter",
            () -> new Block(BlockBehaviour.Properties.ofFullCopy(Blocks.DIRT)));
    private record Plant(DeferredHolder<Block, Block> crop, DeferredHolder<Item, Item> seed) {}
    private static final Plant SULFUR_CRESS = crop("sulfur_cress", "Sulfur Cress");
    private static final Plant PRISM_GRAIN = crop("prism_grain", "Prism Grain");
    private static final Plant ICELEAF = crop("europan_iceleaf", "Europan Iceleaf");

    private AlienCrops() {}

    private static Plant crop(String id, String display) {
        var itemId = ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, id);
        DeferredHolder<Block, Block> block = BLOCKS.register(id + "_crop",
                () -> new PlanterCrop(() -> BuiltInRegistries.ITEM.get(itemId)));
        DeferredHolder<Item, Item> item = ITEMS.register(id, () -> new ItemNameBlockItem(block.get(), new Item.Properties()) {
            @Override public Component getName(ItemStack stack) {
                return Component.translatableWithFallback(getDescriptionId(), display);
            }
        });
        return new Plant(block, item);
    }

    public static void register(IEventBus bus) { BLOCKS.register(bus); ITEMS.register(bus); }

    static NpcFarm.Profile profile(ResidentBehavior.Community community, boolean raised) {
        return switch (community) {
            case LUNAR -> nativeBeds("cultivated_regolith", "dustroot_crop", "silvermoss_crop");
            case MARTIAN -> new NpcFarm.Profile(List.of(block("martian_lantern_crop"), block("martian_tuber_crop")),
                    block("martian_salt_marl").defaultBlockState(),
                    soil -> soil.is(block("martian_salt_marl")) || soil.is(block("martian_hydroponic_bed")));
            case PROXIMA, PROXIMA_FUNGI -> new NpcFarm.Profile(List.of(block("proxima_dusk_briar"), block("proxima_frost_colony")),
                    Blocks.ROOTED_DIRT.defaultBlockState(), soil -> soil.is(Blocks.ROOTED_DIRT));
            case VENUS, VENUS_CHOIR -> planters(SULFUR_CRESS, raised);
            case MERCURY -> planters(PRISM_GRAIN, raised);
            case EUROPA -> planters(ICELEAF, raised);
        };
    }

    private static NpcFarm.Profile nativeBeds(String soil, String first, String second) {
        var substrate = block(soil);
        return new NpcFarm.Profile(List.of(block(first), block(second)), substrate.defaultBlockState(), state -> state.is(substrate));
    }
    private static NpcFarm.Profile planters(Plant plant, boolean raised) {
        var soil = PLANTER.get();
        return new NpcFarm.Profile(List.of(plant.crop().get()), soil.defaultBlockState(), state -> state.is(soil), raised);
    }
    private static Block block(String path) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path));
    }

    private static final class PlanterCrop extends CropBlock {
        private final Supplier<ItemLike> seed;
        PlanterCrop(Supplier<ItemLike> seed) { super(BlockBehaviour.Properties.ofFullCopy(Blocks.WHEAT)); this.seed = seed; }
        @Override protected ItemLike getBaseSeedId() { return seed.get(); }
        @Override protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
            return state.is(PLANTER.get()) || super.mayPlaceOn(state, level, pos);
        }
    }
}
