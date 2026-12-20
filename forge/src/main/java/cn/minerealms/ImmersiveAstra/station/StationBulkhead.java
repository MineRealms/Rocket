package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A pressure panel can form a vertical door or a horizontal shaft hatch. */
public final class StationBulkhead extends Block {
    private static final VoxelShape X_PLATE = box(6, 0, 0, 10, 16, 16);
    private static final VoxelShape Y_PLATE = box(0, 6, 0, 16, 10, 16);
    private static final VoxelShape Z_PLATE = box(0, 0, 6, 16, 16, 10);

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
        super(Properties.of().strength(4, 10).requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.AXIS, Direction.Axis.Z)
                .setValue(BlockStateProperties.OPEN, false).setValue(FRAME, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.AXIS, BlockStateProperties.OPEN, FRAME);
    }

    static BlockState panel(Direction.Axis axis) {
        return StationBlocks.BULKHEAD.get().defaultBlockState().setValue(BlockStateProperties.AXIS, axis);
    }

    public static boolean seals(BlockState state, Direction.Axis axis) {
        if (!state.is(StationBlocks.BULKHEAD.get())) return false;
        var normal = state.getValue(BlockStateProperties.AXIS);
        int frame = state.getValue(FRAME);
        if (frame == 0) return normal == axis && !state.getValue(BlockStateProperties.OPEN);
        // The volume walk represents the clearance by the center cell. The topology
        // separately checks each frame, including diagonals and its synchronized state.
        return true;
    }

    public static boolean corridor(BlockGetter level, BlockPos center, Direction.Axis axis) {
        var middle = level.getBlockState(center);
        if (middle.is(StationBlocks.BULKHEAD.get()) && !middle.getValue(BlockStateProperties.OPEN)) return false;
        var side = axis == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
        var state = level.getBlockState(center.relative(side));
        return state.is(StationBlocks.BULKHEAD.get()) && state.getValue(BlockStateProperties.AXIS) == axis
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
        return switch (state.getValue(BlockStateProperties.AXIS)) {
            case X -> X_PLATE;
            case Y -> Y_PLATE;
            case Z -> Z_PLATE;
        };
    }

    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(FRAME) == 0 && state.getValue(BlockStateProperties.OPEN) ? Shapes.empty() : getShape(state, level, pos, context);
    }

    @Override public boolean isLadder(BlockState state, net.minecraft.world.level.LevelReader level, BlockPos pos, LivingEntity entity) {
        return state.getValue(FRAME) == 0 && state.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y && state.getValue(BlockStateProperties.OPEN);
    }

    static void migrateLegacy(ServerLevel level, StationData.Station station) {
        if (station.stacked() || station.isElevator()) return;
        boolean changed = replaceIronPair(level, StationTemplate.hatch(station), Direction.Axis.Z);
        for (var module : StationModule.values()) {
            if (!module.supported(station.layout())) continue;
            var controller = module.position(station.anchor(), station.layout());
            if (!level.hasChunkAt(controller) || level.getBlockState(controller).getBlock() != StationModules.machine(module).getBlock()) continue;
            changed |= replaceIronPair(level, module.cell(station.anchor(), 3, 1, 0, station.layout()),
                    module.facing(station.layout()).getAxis());
        }
        if (changed) StationPressure.invalidate(level, station);
    }

    private static boolean replaceIronPair(ServerLevel level, BlockPos lower, Direction.Axis axis) {
        var upper = lower.above();
        if (!level.hasChunkAt(lower) || !level.getEntities((net.minecraft.world.entity.Entity) null,
                new net.minecraft.world.phys.AABB(lower).expandTowards(0, 1, 0), e -> e instanceof LivingEntity).isEmpty()) return false;
        var bottom = level.getBlockState(lower);
        var top = level.getBlockState(upper);
        var iron = net.minecraft.world.level.block.Blocks.IRON_DOOR;
        if (!(bottom.is(iron) || top.is(iron)) || !(bottom.is(iron) || bottom.isAir())
                || !(top.is(iron) || top.isAir())) return false;
        // Deferring neighbor shape updates prevents the vanilla upper half from dropping during conversion.
        level.setBlock(lower, panel(axis), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
        level.setBlock(upper, panel(axis), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
        return true;
    }

    private static boolean cycleLegacy(ServerLevel level, StationData.Station station, BlockPos pos, boolean open) {
        if (station.isElevator() || open && station.travel != StationData.Travel.IDLE) return false;
        var lower = StationTemplate.hatch(station);
        if (pos.equals(lower) || pos.equals(lower.above())) {
            var lock = cn.minerealms.ImmersiveAstra.station.airlock.StationPorts.dockingAirlock(level, station);
            return (!open || lock != null && lock.secureForDeparture()) && cyclePair(level, lower, Direction.Axis.Z, open);
        }
        for (var module : StationModule.values()) {
            if (!module.supported(station.layout())) continue;
            var entrance = module.cell(station.anchor(), 3, 1, 0, station.layout());
            if (pos.equals(entrance) || pos.equals(entrance.above())) {
                return (!open || StationModules.formedAtPort(level, station, module))
                        && cyclePair(level, entrance, module.facing(station.layout()).getAxis(), open);
            }
        }
        return false;
    }

    private static boolean cyclePair(ServerLevel level, BlockPos lower, Direction.Axis axis, boolean open) {
        for (var cell : new BlockPos[]{lower, lower.above()}) {
            var state = level.getBlockState(cell);
            if (!state.is(StationBlocks.BULKHEAD.get()) || state.getValue(BlockStateProperties.AXIS) != axis
                    || !open && !level.getEntities((net.minecraft.world.entity.Entity) null,
                    new net.minecraft.world.phys.AABB(cell), e -> e instanceof LivingEntity).isEmpty()) return false;
        }
        for (var cell : new BlockPos[]{lower, lower.above()})
            level.setBlockAndUpdate(cell, level.getBlockState(cell).setValue(BlockStateProperties.OPEN, open));
        return true;
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                           InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !player.getItemInHand(hand).isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        var station = StationService.host(server.getServer()).equals(server.dimension())
                ? StationData.get(server.getServer()).at(pos.getX(), pos.getZ()) : null;
        if (station == null || !station.accessible(player.getUUID())) return InteractionResult.FAIL;
        boolean open = !state.getValue(BlockStateProperties.OPEN);
        var gate = station.stacked() ? StationTopology.gate(station, pos) : null;
        if (StationLunarPort.OUTER_GATE.equals(gate) && station.lander != null
                && server.getEntity(station.lander) instanceof cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity lander) {
            lander.boardFromStation(player,station);
            return InteractionResult.CONSUME;
        }
        boolean cycled = station.stacked() ? gate != null && StationTopology.cycle(server, station, gate, open)
                : cycleLegacy(server, station, pos, open);
        if (!cycled) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("immersiveastra.station.bulkhead.locked"), true);
            return InteractionResult.FAIL;
        }
        StationPressure.invalidate(server, station);
        return InteractionResult.CONSUME;
    }
}
