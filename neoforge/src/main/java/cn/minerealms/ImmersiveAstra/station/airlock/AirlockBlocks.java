package cn.minerealms.ImmersiveAstra.station.airlock;

import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.*;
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
import net.neoforged.bus.api.IEventBus;
public final class AirlockBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("immersiveastra");
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("immersiveastra");
    static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    static final net.minecraft.world.level.block.state.properties.BooleanProperty OPEN = BlockStateProperties.OPEN;
    static final EnumProperty<Detail> DETAIL = EnumProperty.create("detail", Detail.class);
    public static final DeferredBlock<Block> FRAME = BLOCKS.register("airlock_frame", Frame::new);
    public static final DeferredBlock<Block> CONTROLLER = BLOCKS.register("airlock_controller", Controller::new);
    public static final DeferredBlock<Block> PANEL = BLOCKS.register("airlock_panel", Panel::new);
    public static final DeferredItem<BlockItem> FRAME_ITEM = item(FRAME);
    public static final DeferredItem<BlockItem> CONTROLLER_ITEM = item(CONTROLLER);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "immersiveastra");
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AirlockController>> CONTROL_ENTITY =
            ENTITIES.register("airlock_controller", () -> BlockEntityType.Builder.of(AirlockController::new, CONTROLLER.get()).build(null));

    private AirlockBlocks() {}

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == net.minecraft.world.item.CreativeModeTabs.REDSTONE_BLOCKS) {
                event.accept(FRAME_ITEM.get());
                event.accept(CONTROLLER_ITEM.get());
            }
        });
    }

    private static DeferredItem<BlockItem> item(DeferredBlock<Block> block) {
        return ITEMS.registerSimpleBlockItem(block);
    }

    private static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of().strength(5, 12).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).sound(SoundType.METAL);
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
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            var hand = InteractionHand.MAIN_HAND;
            if (!player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
            return useGate(level, pos, player, hand, true);
        }
    }

    private static class Controller extends BaseEntityBlock {
        @Override protected com.mojang.serialization.MapCodec<Controller> codec() {
            return com.mojang.serialization.MapCodec.unit(this);
        }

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
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            var hand = InteractionHand.MAIN_HAND;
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
            super(BlockBehaviour.Properties.of().strength(-1, 3600000).noLootTable().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK).noOcclusion().sound(SoundType.METAL));
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(OPEN, false).setValue(DETAIL, Detail.PANEL));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, OPEN, DETAIL);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            var hand = InteractionHand.MAIN_HAND;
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

    }
}
