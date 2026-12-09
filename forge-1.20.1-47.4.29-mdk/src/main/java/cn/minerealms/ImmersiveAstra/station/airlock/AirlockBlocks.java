package cn.minerealms.ImmersiveAstra.station.airlock;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class AirlockBlocks {
    static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    static final net.minecraft.world.level.block.state.properties.BooleanProperty OPEN = BlockStateProperties.OPEN;
    static final EnumProperty<Detail> DETAIL = EnumProperty.create("detail", Detail.class);
    public static final RegistryObject<Block> FRAME = ExampleMod.BLOCKS.register("airlock_frame", Frame::new);
    public static final RegistryObject<Block> CONTROLLER = ExampleMod.BLOCKS.register("airlock_controller", Controller::new);
    public static final RegistryObject<Block> PANEL = ExampleMod.BLOCKS.register("airlock_panel", Panel::new);
    public static final RegistryObject<Item> FRAME_ITEM = item(FRAME);
    public static final RegistryObject<Item> CONTROLLER_ITEM = item(CONTROLLER);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ExampleMod.MODID);
    static final RegistryObject<BlockEntityType<AirlockController>> CONTROL_ENTITY =
            ENTITIES.register("airlock_controller", () -> BlockEntityType.Builder.of(AirlockController::new, CONTROLLER.get()).build(null));

    private AirlockBlocks() {}

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
    }

    private static RegistryObject<Item> item(RegistryObject<Block> block) {
        return ExampleMod.ITEMS.register(block.getId().getPath(), () -> new BlockItem(block.get(), new Item.Properties()));
    }

    private static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of().strength(5, 12).requiresCorrectToolForDrops().sound(SoundType.METAL);
    }

    enum Detail implements StringRepresentable {
        PANEL, GASKET, SEAM, STRIPE;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private static InteractionResult useGate(Level level, BlockPos pos, Player player, InteractionHand hand, boolean perimeter) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) return InteractionResult.PASS;
        if (level.isClientSide) return perimeter ? InteractionResult.PASS : InteractionResult.SUCCESS;
        return player instanceof ServerPlayer server && AirlockController.useGate(server, pos, perimeter)
                ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    private static final class Frame extends Block {
        Frame() { super(metal()); }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (!player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
            return useGate(level, pos, player, hand, true);
        }
    }

    private static class Controller extends BaseEntityBlock {
        Controller() {
            super(metal());
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
        }

        @Override
        public RenderShape getRenderShape(BlockState state) {
            return RenderShape.MODEL;
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new AirlockController(pos, state);
        }

        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            return level.isClientSide ? null : createTickerHelper(type, CONTROL_ENTITY.get(), AirlockController::tick);
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof AirlockController controller) {
                controller.use(serverPlayer, player.isShiftKeyDown());
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
            if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof AirlockController controller) controller.disassemble();
            super.onRemove(state, level, pos, next, moved);
        }
    }

    private static class Panel extends Block {
        private static final VoxelShape X_PANEL = box(5, 0, 0, 11, 16, 16);
        private static final VoxelShape Z_PANEL = box(0, 0, 5, 16, 16, 11);

        Panel() {
            super(BlockBehaviour.Properties.of().strength(-1, 12).noOcclusion().sound(SoundType.METAL));
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(OPEN, false).setValue(DETAIL, Detail.PANEL));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, OPEN, DETAIL);
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            return useGate(level, pos, player, hand, false);
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            if (state.getValue(OPEN)) return Shapes.empty();
            return state.getValue(FACING).getAxis() == Direction.Axis.X ? X_PANEL : Z_PANEL;
        }

        @Override
        public RenderShape getRenderShape(BlockState state) {
            return state.getValue(OPEN) ? RenderShape.INVISIBLE : RenderShape.MODEL;
        }

        @Override
        public net.minecraft.world.level.material.PushReaction getPistonPushReaction(BlockState state) {
            return net.minecraft.world.level.material.PushReaction.BLOCK;
        }
    }
}
