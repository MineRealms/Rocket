package cn.minerealms.ImmersiveAstra.workflow;

import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.HolderLookup;
import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.UUID;

public final class WorkflowSignalPort extends BaseEntityBlock {
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Astra.MOD_ID);
    public static final Supplier<Block> PORT = Astra.BLOCKS.register("workflow_signal_port", () -> new WorkflowSignalPort());
    static final Supplier<Block> RELAY = Astra.BLOCKS.register("signal_wire_relay", () -> new WorkflowSignalPort());
    static final Supplier<Block> RADIO = Astra.BLOCKS.register("signal_radio_relay", () -> new WorkflowSignalPort());
    private static final Supplier<BlockEntityType<Port>> TYPE = TILES.register("workflow_signal_port",
            () -> BlockEntityType.Builder.of(Port::new, PORT.get(), RELAY.get(), RADIO.get()).build(null));

    private static final com.mojang.serialization.MapCodec<WorkflowSignalPort> CODEC = simpleCodec(WorkflowSignalPort::new);
    @Override protected com.mojang.serialization.MapCodec<WorkflowSignalPort> codec() { return CODEC; }

    private WorkflowSignalPort(Properties properties) { super(properties); }

    private WorkflowSignalPort() {
        super(Properties.of().strength(3).requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion());
    }

    static void register(IEventBus bus) {
        Astra.ITEMS.register("workflow_signal_port", () -> new BlockItem(PORT.get(), new Item.Properties()));
        Astra.ITEMS.register("signal_wire_relay", () -> new BlockItem(RELAY.get(), new Item.Properties()));
        Astra.ITEMS.register("signal_radio_relay", () -> new BlockItem(RADIO.get(), new Item.Properties()));
        TILES.register(bus);
    }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Port(pos, state); }
    @Override public boolean isSignalSource(BlockState state) { return state.is(PORT.get()); }
    @Override public net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos,
            net.minecraft.world.phys.shapes.CollisionContext context) {
        return state.is(RELAY.get()) ? box(3, 0, 3, 13, 13, 13) : state.is(RADIO.get()) ? box(2, 0, 2, 14, 15, 14)
                : super.getShape(state, level, pos, context);
    }
    @Override public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof Port port ? port.output() : 0;
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide && placer instanceof Player player && level.getBlockEntity(pos) instanceof Port port) {
            port.id = UUID.randomUUID();
            port.owner = player.getUUID();
            port.center = null;
            port.until = 0;
            port.strength = 0;
            port.lastCommand = null;
            port.setChanged();
        }
    }

    @Override public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                           BlockHitResult hit) {
        if (player.isSpectator()) return InteractionResult.PASS;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof Port port) {
            if (port.relay()) {
                var live = port.connected();
                player.displayClientMessage(Component.translatable("immersiveastra.workflow.wire."
                        + (live ? "online" : "offline")), true);
                return InteractionResult.CONSUME;
            }
            if (player.isShiftKeyDown() && player.getUUID().equals(port.owner)) port.switchMode();
            player.displayClientMessage(Component.translatable("immersiveastra.workflow.port." + (port.outputMode ? "output" : "input"),
                    port.center == null ? Component.translatable("immersiveastra.workflow.extension.unlinked")
                            : Component.literal(port.id.toString().substring(0, 8))), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && level instanceof ServerLevel world) {
            if (level.getBlockEntity(pos) instanceof Port port) port.detach(port.owner());
            super.onRemove(state, level, pos, next, moving);
            world.updateNeighborsAt(pos, this);
            return;
        }
        super.onRemove(state, level, pos, next, moving);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, TYPE.get(), (world, pos, block, port) -> port.tick());
    }

    static final class Port extends BlockEntity implements SignalEndpoint {
        private UUID id = UUID.randomUUID(), owner, center;
        private boolean outputMode;
        private long until;
        private int strength;
        private UUID lastCommand;

        Port(BlockPos pos, BlockState state) { super(TYPE.get(), pos, state); }
        @Override public void onLoad() {
            super.onLoad();
            if (level instanceof ServerLevel && strength > 0) setOutput(0, 0);
        }

        @Override public UUID id() { return id; }
        @Override public UUID owner() { return owner; }
        @Override public UUID center() { return center; }
        @Override public BlockPos position() { return worldPosition; }
        @Override public boolean relay() { return !getBlockState().is(PORT.get()); }
        @Override public boolean radioRelay() { return getBlockState().is(RADIO.get()); }
        boolean outputMode() { return outputMode && !relay(); }

        @Override public boolean bind(TelemetryAssets.Registered target, UUID actor) {
            if (!(level instanceof ServerLevel world) || !actor.equals(owner) || !actor.equals(target.owner())
                    || !world.dimension().equals(target.dimension())
                    || center != null && !center.equals(target.id())) return false;
            var store = WorkflowStore.get(world.getServer());
            if (!store.bind(target.id(), id, world, worldPosition)) return false;
            if (center == null) FreightWiring.forget(world, owner, id);
            this.center = target.id();
            setChanged();
            return true;
        }

        @Override public boolean detach(UUID actor) {
            if (!(level instanceof ServerLevel world) || actor == null || !actor.equals(owner)) return false;
            if (center == null) return FreightWiring.forget(world, owner, id);
            if (WorkflowStore.matchesAddress(WorkflowStore.get(world.getServer()).endpoints(center).get(id), world, worldPosition)) {
                SignalLinks.get(world.getServer()).forget(center, id);
                WorkflowStore.get(world.getServer()).unbind(center, id);
            }
            center = null;
            lastCommand = null;
            setOutput(0, 0);
            return true;
        }

        boolean connected() {
            if (!(level instanceof ServerLevel world) || isRemoved()) return false;
            if (center == null) return FreightWiring.connected(world, owner, id);
            var core = TelemetryAssets.get(world.getServer()).registered(center);
            return core != null && registered(world, core) && SignalLinks.get(world.getServer()).reachable(world, core).contains(id);
        }

        int sample() { return level == null ? 0 : outputMode ? output() : level.getBestNeighborSignal(worldPosition); }

        int output() {
            return outputMode() && level instanceof ServerLevel world && (until == 0 || now(world) < until) ? strength : 0;
        }

        private void tick() {
            if (strength > 0 && level instanceof ServerLevel world
                    && (until != 0 && now(world) >= until || !connected()
                    || !WorkflowExtension.online(world, center).contains(WorkflowFacilities.Kind.SIGNALS))) setOutput(0, 0);
        }

        void switchMode() {
            outputMode = !outputMode;
            setOutput(0, 0);
        }

        boolean emit(UUID request, int value, int ticks) {
            if (!outputMode() || !(level instanceof ServerLevel world) || !connected()) return false;
            if (request.equals(lastCommand)) return true;
            lastCommand = request;
            setOutput(value, ticks <= 0 ? 0 : now(world) + ticks);
            return true;
        }

        private static long now(ServerLevel world) { return world.getServer().overworld().getGameTime(); }

        private void setOutput(int value, long expiry) {
            strength = Math.max(0, Math.min(15, value));
            until = expiry;
            setChanged();
            if (level instanceof ServerLevel world) world.updateNeighborsAt(worldPosition, getBlockState().getBlock());
        }

        @Override protected void saveAdditional(CompoundTag data, HolderLookup.Provider registries) {
            super.saveAdditional(data, registries);
            data.putUUID("PortId", id);
            if (owner != null) data.putUUID("Owner", owner);
            if (center != null) data.putUUID("Center", center);
            if (lastCommand != null) data.putUUID("LastCommand", lastCommand);
            data.putBoolean("IsOutput", outputMode);
            data.putLong("Until", until);
            data.putInt("Strength", strength);
        }

        @Override public void loadAdditional(CompoundTag data, HolderLookup.Provider registries) {
            super.loadAdditional(data, registries);
            if (data.hasUUID("PortId")) id = data.getUUID("PortId");
            owner = data.hasUUID("Owner") ? data.getUUID("Owner") : null;
            center = data.hasUUID("Center") ? data.getUUID("Center") : null;
            lastCommand = data.hasUUID("LastCommand") ? data.getUUID("LastCommand") : null;
            outputMode = data.getBoolean("IsOutput");
            until = data.getLong("Until");
            strength = Math.max(0, Math.min(15, data.getInt("Strength")));
        }
    }
}
