package cn.minerealms.ImmersiveAstra.docking;

import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Supplier;

/** Ordinary block and item registration shared by the Forge and NeoForge dock content. */
public final class DockContent {
    private static final Map<String, Supplier<? extends Block>> BLOCKS = new LinkedHashMap<>();
    private static final Map<String, Supplier<? extends Item>> ITEMS = new LinkedHashMap<>();
    private static boolean registered;

    private static class FacingBlock extends Block {
        private final boolean pointAtClickedFace;

        FacingBlock(Properties properties, boolean pointAtClickedFace) {
            super(properties);
            this.pointAtClickedFace = pointAtClickedFace;
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(BlockStateProperties.FACING);
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            Direction facing = pointAtClickedFace ? context.getClickedFace() : context.getHorizontalDirection().getOpposite();
            return defaultBlockState().setValue(BlockStateProperties.FACING, facing);
        }

        @Override public BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(BlockStateProperties.FACING, rotation.rotate(state.getValue(BlockStateProperties.FACING)));
        }

        @Override public BlockState mirror(BlockState state, Mirror mirror) {
            return rotate(state, mirror.getRotation(state.getValue(BlockStateProperties.FACING)));
        }
    }

    // Coordinates match the north-facing JSON, including the raised display and its foot.
    private static final class Fitting extends FacingBlock {
        private static final VoxelShape[] HELM = shapes(true), NOZZLE = shapes(false);
        private final boolean helm;
        Fitting(boolean helm, boolean onFace) {
            super(structuralProperties().noOcclusion(), onFace);
            this.helm = helm;
        }
        private static VoxelShape[] shapes(boolean helm) {
            var result = new VoxelShape[6];
            for (var d : Direction.values()) {
                int inset = helm ? 3 : 0;
                var base = oriented(d, inset, inset, 4, 16-inset, 16-inset, 16);
                var shape = Shapes.or(base, oriented(d, 5, 5, 1, 11, 11, 4));
                if (helm) shape = Shapes.or(shape, oriented(d, 5, 0, 7, 11, 3, 13));
                result[d.ordinal()] = shape;
            }
            return result;
        }
        private static VoxelShape oriented(Direction d,int x,int y,int z,int a,int b,int c) {
            return switch (d) {
                case NORTH -> box(x,y,z,a,b,c);
                case SOUTH -> box(16-a,y,16-c,16-x,b,16-z);
                case WEST -> box(z,y,16-a,c,b,16-x);
                case EAST -> box(16-c,y,x,16-z,b,a);
                case UP -> box(x,16-c,y,a,16-z,b);
                case DOWN -> box(x,z,16-b,a,c,16-y);
            };
        }
        @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return (helm ? HELM : NOZZLE)[state.getValue(BlockStateProperties.FACING).ordinal()];
        }
    }

    private static final class FrameBlock extends Block {
        FrameBlock(Properties properties) {
            super(properties.lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 14 : 0));
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(BlockStateProperties.LIT);
        }
    }

    /** Register once from each loader's SalvagePlatform.register(bus). */
    public static void register(BiFunction<String, Supplier<Block>, Supplier<? extends Block>> blocks,
                                BiFunction<String, Supplier<Item>, Supplier<? extends Item>> items) {
        if (registered) throw new IllegalStateException("Dock content registered more than once");
        registered = true;

        for (int tier = 1; tier <= 5; tier++) {
            final int mk = tier;
            block(blocks, items, "vessel_frame_mk" + mk, () -> new FrameBlock(structuralProperties()));
            block(blocks, items, "vessel_shell_mk" + mk, () -> new Block(structuralProperties()));
            block(blocks, items, "vessel_engine_mk" + mk, () -> new FacingBlock(structuralProperties(), false));
            block(blocks, items, "vessel_cargo_module_mk" + mk, () -> new FacingBlock(structuralProperties(), false));
            item(items, "vessel_small_engine_mk" + mk, () -> new Item(new Item.Properties().stacksTo(1)));
        }
        item(items, "vessel_spent_pair", () -> new Item(new Item.Properties().stacksTo(1)));

        block(blocks, items, "vessel_arm_base", () -> new Block(structuralProperties()));
        block(blocks, items, "vessel_mate", () -> new FacingBlock(structuralProperties(), false));
        block(blocks, items, "vessel_drive", () -> new Fitting(false, false));
        block(blocks, items, "vessel_rcs", () -> new Fitting(false, true));
        block(blocks, items, "vessel_electric_rcs", () -> new Fitting(false, true));
        block(blocks, items, "vessel_plasma_rcs", () -> new Fitting(false, true));
        block(blocks, items, "vessel_helm", () -> new Fitting(true, false));
        block(blocks, items, "vessel_base", () -> new Block(structuralProperties()));
    }

    private static Block.Properties structuralProperties() {
        return Block.Properties.of().mapColor(MapColor.METAL).strength(5, 3600000)
                .requiresCorrectToolForDrops().sound(SoundType.METAL).pushReaction(PushReaction.BLOCK);
    }

    private static void block(BiFunction<String, Supplier<Block>, Supplier<? extends Block>> blocks,
                              BiFunction<String, Supplier<Item>, Supplier<? extends Item>> items,
                              String id, Supplier<? extends Block> factory) {
        Supplier<Block> registeredBlock = () -> factory.get();
        var blockRef = blocks.apply(id, registeredBlock);
        BLOCKS.put(id, blockRef);
        ITEMS.put(id, items.apply(id, () -> new BlockItem(blockRef.get(), new Item.Properties())));
    }

    private static void item(BiFunction<String, Supplier<Item>, Supplier<? extends Item>> items,
                             String id, Supplier<? extends Item> factory) {
        ITEMS.put(id, items.apply(id, factory::get));
    }

    public static Block block(String id) {
        var supplier = BLOCKS.get(id);
        if (supplier == null) throw new IllegalArgumentException("Unknown dock block: " + id);
        return supplier.get();
    }

    public static Supplier<? extends Block> blockSupplier(String id) {
        var supplier = BLOCKS.get(id);
        if (supplier == null) throw new IllegalArgumentException("Unknown dock block: " + id);
        return supplier;
    }

    public static Item item(String id) {
        var supplier = ITEMS.get(id);
        if (supplier == null) throw new IllegalArgumentException("Unknown dock item: " + id);
        return supplier.get();
    }

    public static void display(CreativeModeTab.Output output) {
        ITEMS.values().forEach(item -> output.accept(item.get()));
    }

    public static void displayBlocks(CreativeModeTab.Output output) {
        BLOCKS.keySet().forEach(id -> output.accept(ITEMS.get(id).get()));
    }

    public static void displayComponents(CreativeModeTab.Output output) {
        for (int tier = 1; tier <= 5; tier++) output.accept(item("vessel_small_engine_mk" + tier));
        output.accept(item("vessel_spent_pair"));
    }

    private DockContent() {}
}
