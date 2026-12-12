package cn.minerealms.ImmersiveAstra.station.lighting;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class FixtureBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    static final BooleanProperty ROTATED = BooleanProperty.create("rotated");
    static final IntegerProperty PART = IntegerProperty.create("part", 0, 3);
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, 4);
    private static final int[] LIGHT = {0, 5, 9, 12, 15};

    enum Shape {
        PANEL(14, 14, 3),
        INDUSTRIAL(10, 10, 6),
        STRIP(16, 8, 4),
        DECK(16, 16, 16);

        final int length;
        final int width;
        final int depth;

        Shape(int length, int width, int depth) {
            this.length = length;
            this.width = width;
            this.depth = depth;
        }
    }

    final Shape shape;
    final int length;
    private final VoxelShape[][] bounds = new VoxelShape[6][2];

    FixtureBlock(Shape shape, int length) {
        super(BlockBehaviour.Properties.of().strength(2, 5).sound(SoundType.METAL).noOcclusion()
                .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)
                .lightLevel(state -> LIGHT[state.getValue(LEVEL)]));
        this.shape = shape;
        this.length = length;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP).setValue(ROTATED, false)
                .setValue(PART, 0).setValue(LEVEL, 0));
        for (Direction face : Direction.values()) {
            bounds[face.ordinal()][0] = bounds(face, false);
            bounds[face.ordinal()][1] = bounds(face, true);
        }
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ROTATED, PART, LEVEL);
    }

    public BlockState facing(Direction face) {
        return defaultBlockState().setValue(FACING, face);
    }

    public static Direction axis(BlockState state) {
        return axis(state.getValue(FACING), state.getValue(ROTATED));
    }

    private static Direction axis(Direction face, boolean rotated) {
        if (face.getAxis().isVertical()) return rotated ? Direction.SOUTH : Direction.EAST;
        if (rotated) return Direction.UP;
        return face.getAxis() == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
    }

    public static BlockPos root(BlockPos pos, BlockState state) {
        return pos.relative(axis(state).getOpposite(), state.getValue(PART));
    }

    boolean matches(BlockState expected, BlockState actual, int part) {
        return actual.is(this) && actual.getValue(PART) == part && actual.getValue(FACING) == expected.getValue(FACING)
                && actual.getValue(ROTATED) == expected.getValue(ROTATED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        if (shape == Shape.DECK) return facing(Direction.UP);
        boolean rotated = shape == Shape.STRIP && (face.getAxis().isVertical()
                ? context.getHorizontalDirection().getAxis() == Direction.Axis.Z : context.isSecondaryUseActive());
        BlockState state = facing(face).setValue(ROTATED, rotated);
        Level level = context.getLevel();
        for (int part = 0; part < length; part++) {
            BlockPos pos = context.getClickedPos().relative(axis(state), part);
            if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos) || !level.hasChunkAt(pos)
                    || !mounts(level, pos, face)) return null;
            var player = context.getPlayer();
            if (player != null && (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, face, context.getItemInHand())))
                return null;
            if (part > 0 && !level.getBlockState(pos).canBeReplaced(BlockPlaceContext.at(context, pos, face))) return null;
        }
        return state;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide) return;
        for (int part = 1; part < length; part++) {
            level.setBlock(pos.relative(axis(state), part), state.setValue(PART, part), Block.UPDATE_ALL);
        }
        if (level.getBlockEntity(pos) instanceof FixtureEntity fixture && placer != null) {
            fixture.setOwner(placer.getUUID());
        }
    }

    private boolean mounts(LevelReader level, BlockPos pos, Direction face) {
        if (shape == Shape.DECK) return true;
        BlockPos backing = pos.relative(face.getOpposite());
        return level.hasChunkAt(backing) && level.getBlockState(backing).isFaceSturdy(level, backing, face);
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return mounts(level, pos, state.getValue(FACING));
    }

    @Override
    public BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level,
                                  BlockPos pos, BlockPos from) {
        if (side == state.getValue(FACING).getOpposite() && !canSurvive(state, level, pos)) {
            if (level instanceof ServerLevel server) server.scheduleTick(pos, this, 1);
        }
        return state;
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, net.minecraft.util.RandomSource random) {
        if (!canSurvive(state, level, pos)) level.destroyBlock(pos, true);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        super.onRemove(state, level, pos, replacement, moving);
        if (level.isClientSide || replacement.is(this) || length == 1) return;
        BlockPos root = root(pos, state);
        for (int index = 0; index < length; index++) {
            BlockPos other = root.relative(axis(state), index);
            if (!other.equals(pos) && level.hasChunkAt(other) && matches(state, level.getBlockState(other), index)) {
                level.removeBlock(other, false);
            }
        }
    }

    private VoxelShape bounds(Direction normal, boolean rotated) {
        if (shape == Shape.DECK) return Shapes.block();
        Direction.Axis lengthAxis = axis(normal, rotated).getAxis();
        double[] min = new double[3];
        double[] max = new double[3];
        for (Direction.Axis axis : Direction.Axis.values()) {
            int index = axis.ordinal();
            if (axis == normal.getAxis()) {
                min[index] = normal.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 0 : 16 - shape.depth;
                max[index] = min[index] + shape.depth;
            } else {
                int size = axis == lengthAxis ? shape.length : shape.width;
                min[index] = (16 - size) / 2.0;
                max[index] = min[index] + size;
            }
        }
        return box(min[0], min[1], min[2], max[0], max[1], max[2]);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return bounds[state.getValue(FACING).ordinal()][state.getValue(ROTATED) ? 1 : 0];
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FixtureEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != StationLighting.FIXTURE.get()) return null;
        return (world, pos, current, entity) -> ((FixtureEntity) entity).tick((ServerLevel) world);
    }
}
