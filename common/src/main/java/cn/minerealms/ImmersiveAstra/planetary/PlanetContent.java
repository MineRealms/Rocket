package cn.minerealms.ImmersiveAstra.planetary;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

public final class PlanetContent {
    private static final Map<String, Supplier<? extends Block>> PLANET_BLOCKS = new LinkedHashMap<>();
    private static final Map<String, Supplier<? extends Item>> PLANET_ITEMS = new LinkedHashMap<>();

    private PlanetContent() {}

    public static void register(BiFunction<String, Supplier<Block>, Supplier<? extends Block>> blocks,
                                BiFunction<String, Supplier<Item>, Supplier<? extends Item>> items,
                                Function<Block.Properties, Block> workstation,
                                Function<Block.Properties, Block> glass) {
        if (!PLANET_BLOCKS.isEmpty()) throw new IllegalStateException("Planet content already registered");
        for (var part : PlanetSeries.ALL) {
            String id = part.id();
            if (part.isBlock()) {
                var block = blocks.apply(id, () -> createBlock(part.surface(), workstation, glass));
                PLANET_BLOCKS.put(id, block);
                PLANET_ITEMS.put(id, items.apply(id, () -> new BlockItem(block.get(), new Item.Properties())));
            } else {
                PLANET_ITEMS.put(id, items.apply(id, () -> new Item(new Item.Properties())));
            }
        }
    }

    private static Block createBlock(PlanetSeries.Surface surface, Function<Block.Properties, Block> workstation,
                                     Function<Block.Properties, Block> glass) {
        var mined = Block.Properties.of().requiresCorrectToolForDrops();
        return switch (surface) {
            case METAL -> workstation.apply(mined.strength(3.5F, 8).sound(SoundType.METAL));
            case GLASS -> glass.apply(mined.noOcclusion().strength(0.8F, 1.5F).sound(SoundType.GLASS));
            case POROUS -> new Block(mined.noOcclusion().strength(1.5F, 3).sound(SoundType.METAL));
            case GRAVEL -> new Block(mined.strength(0.7F).sound(SoundType.GRAVEL));
            case ICE -> new Block(mined.strength(1.2F, 3).sound(SoundType.GLASS));
            case STONE -> new Block(mined.strength(2, 6).sound(SoundType.STONE));
        };
    }

    public static Block block(String id) {
        return PLANET_BLOCKS.get(id).get();
    }

    public static Item item(String id) {
        return PLANET_ITEMS.get(id).get();
    }

    public abstract static class Workstation extends HorizontalDirectionalBlock {
        protected Workstation(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            return rotate(state, mirror.getRotation(state.getValue(FACING)));
        }
    }
}
