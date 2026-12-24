package cn.minerealms.ImmersiveAstra.station.interior;

import cn.minerealms.ImmersiveAstra.station.TerminalService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Interior furniture uses north as the model's unrotated front. */
public class HabitatFurniture extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty STAGE = IntegerProperty.create("stage", 0, 3);
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final ResourceLocation SEEDS = ResourceLocation.tryParse("immersiveastra:dustroot_seeds");
    private static final ResourceLocation ROOT = ResourceLocation.tryParse("immersiveastra:dustroot");

    enum Kind {
        CHAIR("hab_chair", boxes(2,0,2,14,7,15, 2,7,12,14,16,15, 1,7,3,3,10,12, 13,7,3,15,10,12)),
        TABLE("hab_table", boxes(0,11,0,16,13,16, 5,0,5,11,11,11, 2,0,3,14,1,13)),
        LOCKER("hab_locker", boxes(0,0,0,16,16,16)),
        SINK("hab_sink", boxes(0,0,0,16,12,16, 6,12,9,10,16,15)),
        GALLEY("hab_galley", boxes(0,0,0,16,12,16)),
        MEAL("hab_meal", boxes(1,-3,2,15,-2,14, 10,-2,8,14,2,12, 2,-2,3,10,1,12)),
        DIVIDER("hab_divider", boxes(0,0,6,16,16,10)),
        LAMP("hab_lamp", boxes(3,0,4,13,2,14, 6,2,11,10,12,14, 3,10,2,13,13,12)),
        PLANTER("hab_planter", boxes(0,0,0,16,6,16)),
        LAB_BENCH("hab_lab_bench", boxes(0,0,0,16,11,16, 2,11,7,14,16,15)),
        TERMINAL("hab_terminal", boxes(0,0,0,16,9,16, 1,9,9,15,16,15, 2,9,1,14,10,8)),
        CRATE("hab_crate", boxes(0,0,0,16,16,16)),
        SWITCH("hab_switch", boxes(2,0,3,14,3,13, 5,3,5,11,7,11)),
        LADDER("hab_ladder", boxes(0,0,13,16,16,16));

        final String id;
        final VoxelShape[] shape;

        Kind(String id, VoxelShape[] shape) {
            this.id = id;
            this.shape = shape;
        }
    }

    private static final VoxelShape[][] PLANT_TOPS = {
            boxes(3,6,3,13,8,13), boxes(2,6,2,14,11,14), boxes(1,6,1,15,15,15)
    };

    private final Kind kind;

    HabitatFurniture(Kind kind) {
        super(properties(kind));
        this.kind = kind;
        BlockState state = defaultBlockState().setValue(FACING, Direction.NORTH);
        if (kind == Kind.SWITCH) state = state.setValue(POWERED, false);
        if (kind == Kind.PLANTER) state = state.setValue(STAGE, 0);
        registerDefaultState(state);
    }

    private static Properties properties(Kind kind) {
        var props = Properties.of().strength(1.5F, 4).sound(SoundType.METAL).noOcclusion()
                .pushReaction(PushReaction.BLOCK);
        if (kind == Kind.MEAL) props.strength(0.15F).sound(SoundType.WOOD).noCollission();
        if (kind == Kind.LAMP) props.lightLevel(state -> 12);
        if (kind == Kind.PLANTER) props.randomTicks();
        return props;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction face = kind == Kind.LADDER ? ctx.getClickedFace() : ctx.getHorizontalDirection().getOpposite();
        if (kind == Kind.LADDER && !face.getAxis().isHorizontal()) face = ctx.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING, face);
    }

    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        int face = state.getValue(FACING).get2DDataValue();
        if (kind == Kind.PLANTER && state.getValue(STAGE) > 0) {
            return Shapes.or(kind.shape[face], PLANT_TOPS[state.getValue(STAGE) - 1][face]);
        }
        return kind.shape[face];
    }

    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return kind == Kind.MEAL ? Shapes.empty() : kind.shape[state.getValue(FACING).get2DDataValue()];
    }

    @Override public boolean isLadder(BlockState state, LevelReader level, BlockPos pos, LivingEntity entity) {
        return kind == Kind.LADDER;
    }

    @Override public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        if (kind == Kind.LADDER) {
            Direction face = state.getValue(FACING);
            BlockPos back = pos.relative(face.getOpposite());
            return level.getBlockState(back).isFaceSturdy(level, back, face);
        }
        if (kind == Kind.MEAL) {
            return level.getBlockState(pos.below()).getBlock() instanceof HabitatFurniture table && table.kind == Kind.TABLE;
        }
        return true;
    }

    @Override public BlockState updateShape(BlockState state, Direction face, BlockState other, LevelAccessor level,
                                            BlockPos pos, BlockPos neighbor) {
        if ((kind == Kind.MEAL && face == Direction.DOWN || kind == Kind.LADDER && face == state.getValue(FACING).getOpposite())
                && !canSurvive(state, level, pos)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, face, other, level, pos, neighbor);
    }

    @Override public boolean isRandomlyTicking(BlockState state) {
        return kind == Kind.PLANTER && state.getValue(STAGE) > 0 && state.getValue(STAGE) < 3;
    }

    @Override public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (kind == Kind.PLANTER && level.getMaxLocalRawBrightness(pos.above()) >= 8 && isRandomlyTicking(state)) {
            level.setBlock(pos, state.cycle(STAGE), UPDATE_CLIENTS);
        }
    }

    @Override public boolean isSignalSource(BlockState state) {
        return kind == Kind.SWITCH;
    }

    @Override public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction face) {
        return kind == Kind.SWITCH && state.getValue(POWERED) ? 15 : 0;
    }

    @Override public int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction face) {
        // The query direction points from the receiver toward the switch.
        return kind == Kind.SWITCH && face == state.getValue(FACING) ? getSignal(state, level, pos, face) : 0;
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (kind == Kind.SWITCH && !state.is(next.getBlock()) && state.getValue(POWERED)) {
            level.updateNeighborsAt(pos.relative(state.getValue(FACING).getOpposite()), this);
        }
        super.onRemove(state, level, pos, next, moving);
    }

    final InteractionResult interact(BlockState state, Level level, BlockPos pos, Player player, ItemStack held) {
        if (player.isSpectator()) return InteractionResult.PASS;
        switch (kind) {
            case LOCKER, CRATE -> {
                if (level.getBlockEntity(pos) instanceof HabitatStorage storage) {
                    if (!level.isClientSide) player.openMenu(storage);
                } else return InteractionResult.PASS;
            }
            case CHAIR -> {
                if (player.isPassenger()) return InteractionResult.PASS;
                if (level instanceof ServerLevel server && !HabitatSeatBase.sit(server, state, pos, player)) {
                    return InteractionResult.FAIL;
                }
            }
            case TERMINAL -> {
                if (player instanceof ServerPlayer actor) TerminalService.reportHabitat(actor, pos);
            }
            case MEAL -> {
                if (!held.isEmpty() || !player.canEat(false)) return InteractionResult.PASS;
                if (!level.isClientSide && level.removeBlock(pos, false)) {
                    player.getFoodData().eat(6, 0.6F);
                    level.playSound(null, pos, SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 0.7F, 1.0F);
                }
            }
            case GALLEY -> {
                Item root = BuiltInRegistries.ITEM.getOptional(ROOT).orElseThrow();
                if (!held.is(root) || held.getCount() < 2) return InteractionResult.PASS;
                if (!level.isClientSide) {
                    if (!player.isCreative()) held.shrink(2);
                    player.getInventory().placeItemBackInInventory(new ItemStack(HabitatFurnitureRegistration.MEAL.get()));
                }
            }
            case PLANTER -> {
                int stage = state.getValue(STAGE);
                Item seeds = BuiltInRegistries.ITEM.getOptional(SEEDS).orElseThrow();
                if (stage == 0 && held.is(seeds)) {
                    if (!level.isClientSide && level.setBlock(pos, state.setValue(STAGE, 1), UPDATE_CLIENTS) && !player.isCreative()) {
                        held.shrink(1);
                    }
                } else if (stage == 3 && held.isEmpty()) {
                    if (!level.isClientSide && level.setBlock(pos, state.setValue(STAGE, 1), UPDATE_CLIENTS)) {
                        var crop = new ItemStack(BuiltInRegistries.ITEM.getOptional(ROOT).orElseThrow(), 2);
                        player.getInventory().placeItemBackInInventory(crop);
                    }
                } else return InteractionResult.PASS;
            }
            case SWITCH -> {
                if (!level.isClientSide) {
                    var next = state.cycle(POWERED);
                    level.setBlock(pos, next, UPDATE_ALL);
                    level.updateNeighborsAt(pos.relative(state.getValue(FACING).getOpposite()), this);
                    level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.3F,
                            next.getValue(POWERED) ? 0.6F : 0.5F);
                }
            }
            default -> { return InteractionResult.PASS; }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static VoxelShape[] boxes(int... coords) {
        var shape = new VoxelShape[4];
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            VoxelShape result = Shapes.empty();
            for (int i = 0; i < coords.length; i += 6) {
                int x0 = coords[i], y0 = coords[i+1], z0 = coords[i+2];
                int x1 = coords[i+3], y1 = coords[i+4], z1 = coords[i+5];
                // Called while Kind is being constructed. An enum switch would load the
                // synthetic switch table for Kind (used by interact) too early.
                VoxelShape piece;
                if (direction == Direction.NORTH) piece = box(x0, y0, z0, x1, y1, z1);
                else if (direction == Direction.EAST) piece = box(16-z1, y0, x0, 16-z0, y1, x1);
                else if (direction == Direction.SOUTH) piece = box(16-x1, y0, 16-z1, 16-x0, y1, 16-z0);
                else piece = box(z0, y0, 16-x1, z1, y1, 16-x0);
                result = Shapes.or(result, piece);
            }
            shape[direction.get2DDataValue()] = result.optimize();
        }
        return shape;
    }
}
