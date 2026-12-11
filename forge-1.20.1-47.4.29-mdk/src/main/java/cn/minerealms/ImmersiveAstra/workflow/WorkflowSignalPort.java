package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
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
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

public final class WorkflowSignalPort extends BaseEntityBlock {
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ExampleMod.MODID);
    public static final RegistryObject<Block> PORT = ExampleMod.BLOCKS.register("workflow_signal_port", WorkflowSignalPort::new);
    private static final RegistryObject<BlockEntityType<Port>> TYPE = TILES.register("workflow_signal_port",
            () -> BlockEntityType.Builder.of(Port::new, PORT.get()).build(null));
    private static final Map<MinecraftServer, Map<UUID, Port>> ONLINE = new WeakHashMap<>();

    private WorkflowSignalPort() { super(Properties.of().strength(3).requiresCorrectToolForDrops().sound(SoundType.METAL)); }

    static void register(IEventBus bus) {
        ExampleMod.ITEMS.register("workflow_signal_port", () -> new BlockItem(PORT.get(), new Item.Properties()));
        TILES.register(bus);
    }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Port(pos, state); }
    @Override public boolean isSignalSource(BlockState state) { return true; }
    @Override public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof Port port ? port.output() : 0;
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide && placer instanceof Player player && level.getBlockEntity(pos) instanceof Port port) {
            port.owner = player.getUUID();
            port.setChanged();
        }
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                           InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) return InteractionResult.PASS;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof Port port) {
            if (player.isShiftKeyDown() && player.getUUID().equals(port.owner)) port.switchMode();
            player.displayClientMessage(Component.translatable("immersiveastra.workflow.port." + (port.outputMode ? "output" : "input"),
                    port.center == null ? Component.translatable("immersiveastra.workflow.extension.unlinked")
                            : Component.literal(port.id.toString().substring(0, 8))), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && !level.isClientSide) level.updateNeighborsAt(pos, this);
        super.onRemove(state, level, pos, next, moving);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, TYPE.get(), (world, pos, block, port) -> port.tick());
    }

    static List<Port> list(MinecraftServer server, UUID center) {
        return ONLINE.getOrDefault(server, Map.of()).values().stream().filter(port -> center.equals(port.center)).toList();
    }

    static final class Port extends BlockEntity {
        private UUID id = UUID.randomUUID(), owner, center;
        private boolean outputMode;
        private long until;
        private int strength;
        private UUID lastCommand;

        Port(BlockPos pos, BlockState state) { super(TYPE.get(), pos, state); }
        UUID id() { return id; }
        boolean outputMode() { return outputMode; }
        boolean remote(ServerLevel world) { return level != world; }

        @Override public void onLoad() {
            super.onLoad();
            if (level instanceof ServerLevel world) {
                ONLINE.computeIfAbsent(world.getServer(), ignored -> new LinkedHashMap<>()).put(id, this);
                tick();
            }
        }

        @Override public void setRemoved() {
            forget();
            super.setRemoved();
        }

        @Override public void onChunkUnloaded() {
            forget();
            super.onChunkUnloaded();
        }

        private void forget() {
            if (level instanceof ServerLevel world) {
                var entries = ONLINE.get(world.getServer());
                if (entries != null) {
                    entries.remove(id, this);
                    if (entries.isEmpty()) ONLINE.remove(world.getServer());
                }
            }
        }

        boolean bind(TelemetryAssets.Registered target, UUID actor) {
            if (!target.owner().equals(actor) || !actor.equals(owner)) return false;
            if (!target.id().equals(center)) setOutput(0, 0);
            this.center = target.id();
            setChanged();
            return true;
        }

        int sample() { return level == null ? 0 : outputMode ? output() : level.getBestNeighborSignal(worldPosition); }

        int output() {
            return outputMode && level instanceof ServerLevel world && (until == 0 || now(world) < until) ? strength : 0;
        }

        private void tick() {
            if (level instanceof ServerLevel world && until != 0 && now(world) >= until) setOutput(0, 0);
        }

        void switchMode() {
            outputMode = !outputMode;
            setOutput(0, 0);
        }

        boolean emit(UUID request, int value, int ticks) {
            if (!outputMode || !(level instanceof ServerLevel world)) return false;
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

        @Override protected void saveAdditional(CompoundTag data) {
            super.saveAdditional(data);
            data.putUUID("PortId", id);
            if (owner != null) data.putUUID("Owner", owner);
            if (center != null) data.putUUID("Center", center);
            if (lastCommand != null) data.putUUID("LastCommand", lastCommand);
            data.putBoolean("IsOutput", outputMode);
            data.putLong("Until", until);
            data.putInt("Strength", strength);
        }

        @Override public void load(CompoundTag data) {
            super.load(data);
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
