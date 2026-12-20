package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A pressure panel can form a vertical door or a horizontal shaft hatch. */
public final class StationBulkhead extends Block {
    static final net.minecraft.world.level.block.state.properties.IntegerProperty FRAME =
            net.minecraft.world.level.block.state.properties.IntegerProperty.create("frame", 0, 16);
    private static final VoxelShape[][] FRAMES = new VoxelShape[3][8];

    static {
        for (var axis : Direction.Axis.values()) {
            int piece = 0;
            for (int u = -1; u <= 1; u++) for (int v = -1; v <= 1; v++) {
                if (u == 0 && v == 0) continue;
                int u0 = u > 0 ? 4 : 0, u1 = u < 0 ? 12 : 16;
                int v0 = v > 0 ? 4 : 0, v1 = v < 0 ? 12 : 16;
                FRAMES[axis.ordinal()][piece++] = u == 0 || v == 0 ? frameBox(axis, u0, v0, u1, v1)
                        : Shapes.or(frameBox(axis, u0, 0, u1, 16), frameBox(axis, 0, v0, 16, v1));
            }
        }
    }

    private static VoxelShape frameBox(Direction.Axis axis, int u0, int v0, int u1, int v1) {
        return switch (axis) {
            case X -> box(0, v0, u0, 16, v1, u1);
            case Y -> box(u0, 0, v0, u1, 16, v1);
            case Z -> box(u0, v0, 0, u1, v1, 16);
        };
    }

    StationBulkhead() {
        super(Properties.of().strength(5, 3600000).noOcclusion().sound(SoundType.METAL)
                .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).lightLevel(s -> 9));
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.AXIS, Direction.Axis.Z)
                .setValue(BlockStateProperties.OPEN, false).setValue(FRAME, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.AXIS, BlockStateProperties.OPEN, FRAME);
    }

    static BlockState panel(Direction.Axis axis) {
        return StationSystems.LOCK.get().defaultBlockState().setValue(BlockStateProperties.AXIS, axis);
    }

    public static boolean seals(BlockState state, Direction.Axis axis) {
        if (!state.is(StationSystems.LOCK.get())) return false;
        var normal = state.getValue(BlockStateProperties.AXIS);
        int frame = state.getValue(FRAME);
        if (frame == 0) return normal == axis && !state.getValue(BlockStateProperties.OPEN);
        // The volume walk represents the clearance by the center cell. The topology
        // separately checks each frame, including diagonals and its synchronized state.
        return true;
    }

    public static boolean corridor(BlockGetter level, BlockPos center, Direction.Axis axis) {
        var middle = level.getBlockState(center);
        if (middle.is(StationSystems.LOCK.get()) && !middle.getValue(BlockStateProperties.OPEN)) return false;
        var side = axis == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
        var state = level.getBlockState(center.relative(side));
        return state.is(StationSystems.LOCK.get()) && state.getValue(BlockStateProperties.AXIS) == axis
                && (state.getValue(FRAME) == 7 || state.getValue(FRAME) == 15
                && state.getValue(BlockStateProperties.OPEN));
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return panel(context.getClickedFace().getAxis());
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int piece = state.getValue(FRAME);
        if (piece > 0) {
            if (piece > 8 && !state.getValue(BlockStateProperties.OPEN)) return Shapes.block();
            return FRAMES[state.getValue(BlockStateProperties.AXIS).ordinal()][(piece - 1) % 8];
        }
        return Shapes.block();
    }

    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FRAME) == 0 && state.getValue(BlockStateProperties.OPEN)
                ? Shapes.empty() : getShape(state, level, pos, context);
    }
}
