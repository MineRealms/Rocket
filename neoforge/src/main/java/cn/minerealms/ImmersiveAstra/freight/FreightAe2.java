package cn.minerealms.ImmersiveAstra.freight;

import appeng.api.networking.GridFlags;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import appeng.api.config.Actionable;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.crafting.ICraftingSimulationRequester;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.storage.StorageHelper;
import appeng.api.util.AECableType;
import cn.minerealms.ImmersiveAstra.Astra;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.data.tag.CustomTags;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Loaded through the AE2 mod gate. This is a real channel-using, powered local grid node. */
final class FreightAe2 implements FreightIntegration.Connector {
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE, Astra.MOD_ID);
    static final DeferredHolder<Block, Block> BRIDGE = Astra.BLOCKS.register("freight_me_bridge", BridgeBlock::new);
    private static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BridgeTile>> TILE = TILES.register("freight_me_bridge",
            () -> BlockEntityType.Builder.of(BridgeTile::new, BRIDGE.get()).build(null));
    private static final int TRANSFER_PER_SECOND = 128;
    private static final int FLUID_PER_SECOND = 2000;
    private static final Map<UUID, PendingCraft> CRAFTS = new ConcurrentHashMap<>();

    private static final class PendingCraft {
        final UUID operation, actor;
        final AEItemKey key;
        final int amount;
        final long initialAvailable;
        final BridgeTile bridge;
        final Future<ICraftingPlan> calculation;
        ICraftingLink link;
        boolean failed;

        PendingCraft(UUID operation, UUID actor, AEItemKey key, int amount, long initialAvailable, BridgeTile bridge,
                     Future<ICraftingPlan> calculation) {
            this.operation = operation;
            this.actor = actor;
            this.key = key;
            this.amount = amount;
            this.initialAvailable = initialAvailable;
            this.bridge = bridge;
            this.calculation = calculation;
        }
    }

    static void register(IEventBus bus) {
        TILES.register(bus);
        bus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event) ->
                event.registerBlockEntity(appeng.api.AECapabilities.IN_WORLD_GRID_NODE_HOST, TILE.get(), (tile, context) -> tile));
        Astra.ITEMS.register("freight_me_bridge", () -> new BlockItem(BRIDGE.get(), new Item.Properties()));
        FreightIntegration.install(new FreightAe2());
    }

    static void recipes(RecipeOutput provider) {
        var bus = BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2:export_bus"));
        if (bus == net.minecraft.world.item.Items.AIR) return;
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "freight/me_bridge"))
                .inputItems(bus).inputItems(CustomTags.HV_CIRCUITS, 2).inputItems(FreightBlocks.LINKER.get())
                .outputItems(BRIDGE.get().asItem()).EUt(GTValues.VA[GTValues.HV]).duration(240).save(provider);
    }

    private static BridgeTile bridge(MinecraftServer server, FreightPort port) {
        var level = port.address.level(server);
        if (level == null) return null;
        for (var dir : Direction.Plane.HORIZONTAL) {
            var pos = port.address.pos().relative(dir);
            if (!level.hasChunkAt(pos)) continue;
            if (level.getBlockEntity(pos) instanceof BridgeTile bridge
                    && port.owner.equals(bridge.owner) && bridge.front() == dir.getOpposite()) return bridge;
        }
        return null;
    }

    @Override
    public boolean available(MinecraftServer server, FreightPort port) {
        var bridge = bridge(server, port);
        return bridge == null || bridge.grid() != null;
    }

    @Override
    public boolean sameNetwork(MinecraftServer server, FreightPort source, FreightPort target) {
        var first = bridge(server, source);
        var second = bridge(server, target);
        return first != null && second != null && first.grid() != null && first.grid() == second.grid();
    }

    @Override
    public int stock(MinecraftServer server, FreightPort port, FreightFilter filter) {
        var bridge = bridge(server, port);
        var grid = bridge == null ? null : bridge.grid();
        if (grid == null) return 0;
        long count = 0;
        // The grid cache can still include cargo pulled by another bridge this tick.
        var storage = grid.getStorageService();
        var inventory = port.sending && port.keep > 0
                ? storage.getInventory().getAvailableStacks() : storage.getCachedInventory();
        for (var entry : inventory) {
            if (entry.getKey() instanceof AEItemKey item && filter.matches(item.getReadOnlyStack())
                    && (!port.sending || port.filter == null || port.filter.matches(item.getReadOnlyStack()))) {
                count = Math.min(Integer.MAX_VALUE, count + Math.min(Integer.MAX_VALUE, entry.getLongValue()));
            } else if (entry.getKey() instanceof AEFluidKey fluid && filter.matches(fluid.toStack(1))
                    && (!port.sending || port.filter == null || port.filter.matches(fluid.toStack(1)))) {
                count = Math.min(Integer.MAX_VALUE, count + Math.min(Integer.MAX_VALUE, entry.getLongValue()));
            }
        }
        return (int) count;
    }

    @Override
    public void supply(MinecraftServer server, FreightPort port, FreightFilter filter, int amount) {
        var bridge = bridge(server, port);
        var grid = bridge == null ? null : bridge.grid();
        if (grid == null) return;
        int local = port.count(filter);
        int available = stock(server, port, filter);
        if (filter.fluid()) {
            supplyFluid(port, filter, amount, grid, bridge, local, available);
            return;
        }
        // Staged stock already counts towards the lot. Pull only the missing part of the
        // dispatchable total, keeping the reserve in ME when the local bus can cover it.
        int left = Math.min(TRANSFER_PER_SECOND, Math.min(amount - local, available - port.keep));
        if (left <= 0) return;
        var action = IActionSource.ofMachine(bridge);
        var storage = grid.getStorageService();
        // Stable item order keeps repeated mixed-tag runs predictable.
        var items = storage.getCachedInventory().keySet().stream()
                .filter(AEItemKey.class::isInstance).map(AEItemKey.class::cast)
                .filter(item -> filter.matches(item.getReadOnlyStack())
                        && (port.filter == null || port.filter.matches(item.getReadOnlyStack())))
                .sorted(java.util.Comparator.comparing(AEItemKey::getId).thenComparing(AEItemKey::toString)).toList();
        for (var item : items) {
            if (left <= 0) break;
            var sample = item.toStack(Math.min(left, item.getMaxStackSize()));
            int fit = sample.getCount() - FreightPort.insert(port.stock, sample, true).getCount();
            if (fit <= 0) continue;
            int took = (int) StorageHelper.poweredExtraction(grid.getEnergyService(), storage.getInventory(), item, fit, action);
            if (took > 0) {
                port.receive(java.util.List.of(item.toStack(took)));
                left -= took;
            }
        }
    }

    private static void supplyFluid(FreightPort port, FreightFilter filter, int amount, IGrid grid, BridgeTile bridge,
                                    int local, int available) {
        int remaining = Math.min(FLUID_PER_SECOND, Math.min(amount - local, available - port.keep));
        if (remaining <= 0) return;
        var storage = grid.getStorageService();
        var keys = storage.getCachedInventory().keySet().stream()
                .filter(AEFluidKey.class::isInstance).map(AEFluidKey.class::cast)
                .filter(key -> filter.matches(key.toStack(1))
                        && (port.filter == null || port.filter.matches(key.toStack(1))))
                .sorted(java.util.Comparator.comparing(AEFluidKey::getId).thenComparing(AEFluidKey::toString)).toList();
        for (var key : keys) {
            int capacity = port.tank.fill(key.toStack(remaining), FluidAction.SIMULATE);
            if (capacity <= 0) continue;
            int taken = (int) StorageHelper.poweredExtraction(grid.getEnergyService(), storage.getInventory(),
                    key, capacity, IActionSource.ofMachine(bridge));
            if (taken > 0) {
                port.tank.fill(key.toStack(taken), FluidAction.EXECUTE);
                break;
            }
        }
    }

    @Override
    public int unload(MinecraftServer server, FreightPort port) {
        var bridge = bridge(server, port);
        var grid = bridge == null ? null : bridge.grid();
        if (grid == null) return 0;
        var action = IActionSource.ofMachine(bridge);
        var liquid = port.tank.getFluid();
        int fluidMoved = 0;
        if (!liquid.isEmpty()) {
            fluidMoved = (int) StorageHelper.poweredInsert(grid.getEnergyService(), grid.getStorageService().getInventory(),
                    AEFluidKey.of(liquid), Math.min(FLUID_PER_SECOND, liquid.getAmount()), action);
            if (fluidMoved > 0) port.tank.drain(fluidMoved, FluidAction.EXECUTE);
        }
        int left = TRANSFER_PER_SECOND;
        for (int slot = 0; slot < FreightPort.SLOTS && left > 0; slot++) {
            var stack = port.stock.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            int sent = (int) StorageHelper.poweredInsert(grid.getEnergyService(), grid.getStorageService().getInventory(),
                    AEItemKey.of(stack), Math.min(left, stack.getCount()), action);
            if (sent > 0) {
                port.stock.extractItem(slot, sent, false);
                left -= sent;
            }
        }
        return TRANSFER_PER_SECOND - left + fluidMoved;
    }

    @Override
    public FreightIntegration.BridgeView bridgeView(MinecraftServer server, FreightPort port) {
        var bridge = bridge(server, port);
        if (bridge == null || bridge.isRemoved() || !bridge.node.isReady()) return null;
        var node = bridge.node.getNode();
        return node == null ? null : new FreightIntegration.BridgeView(node.isPowered(),
                node.meetsChannelRequirements(), node.isActive());
    }

    @Override
    public boolean craftingAvailable(MinecraftServer server, FreightPort port) {
        var bridge = bridge(server, port);
        return bridge != null && bridge.grid() != null && bridge.grid().getCraftingService() != null;
    }

    @Override
    public FreightIntegration.CraftRequest requestCraft(MinecraftServer server, FreightPort port, UUID actor,
                                                        UUID operation, String item, int amount) {
        var existing = CRAFTS.get(operation);
        if (existing != null) return new FreightIntegration.CraftRequest(!existing.failed, existing.failed ? "failed" : "queued");
        if (amount < 1 || amount > Integer.MAX_VALUE || actor == null) return new FreightIntegration.CraftRequest(false, "invalid_request");
        var bridge = bridge(server, port);
        var key = ResourceLocation.tryParse(item);
        var stackItem = key == null ? null : BuiltInRegistries.ITEM.get(key);
        if (bridge == null || bridge.grid() == null || bridge.owner == null || !bridge.owner.equals(actor)
                || stackItem == null || stackItem == net.minecraft.world.item.Items.AIR) {
            return new FreightIntegration.CraftRequest(false, "crafting_unavailable");
        }
        var itemKey = AEItemKey.of(stackItem);
        var service = bridge.grid().getCraftingService();
        if (service == null || !service.isCraftable(itemKey)) return new FreightIntegration.CraftRequest(false, "not_craftable");
        IActionSource action = IActionSource.ofMachine(bridge);
        ICraftingSimulationRequester requester = () -> action;
        Future<ICraftingPlan> calculation;
        try {
            calculation = service.beginCraftingCalculation(bridge.getLevel(), requester, itemKey, amount,
                    CalculationStrategy.REPORT_MISSING_ITEMS);
        } catch (RuntimeException ex) {
            return new FreightIntegration.CraftRequest(false, "calculation_failed");
        }
        CRAFTS.put(operation, new PendingCraft(operation, actor, itemKey, amount,
                storedAmount(bridge.grid(), itemKey), bridge, calculation));
        return new FreightIntegration.CraftRequest(true, "queued");
    }

    @Override
    public FreightIntegration.CraftView craftStatus(MinecraftServer server, UUID operation, UUID actor) {
        var pending = CRAFTS.get(operation);
        if (pending == null || !pending.actor.equals(actor)) return null;
        if (pending.failed) return new FreightIntegration.CraftView("failed", pending.amount);
        var grid = pending.bridge.grid();
        if (grid == null || grid.getCraftingService() == null) {
            pending.failed = true;
            return new FreightIntegration.CraftView("failed", pending.amount);
        }
        if (pending.link == null) {
            if (!pending.calculation.isDone()) return new FreightIntegration.CraftView("queued", pending.amount);
            try {
                var plan = pending.calculation.get();
                var result = grid.getCraftingService().submitJob(plan, pending.bridge, null, true,
                        IActionSource.ofMachine(pending.bridge));
                if (!result.successful() || result.link() == null) {
                    pending.failed = true;
                    return new FreightIntegration.CraftView("failed", pending.amount);
                }
                pending.link = result.link();
                pending.bridge.jobs.add(pending.link);
            } catch (Exception ex) {
                pending.failed = true;
                return new FreightIntegration.CraftView("failed", pending.amount);
            }
        }
        long available = storedAmount(grid, pending.key);
        long produced = Math.max(0, available - pending.initialAvailable);
        long remaining = Math.max(0, pending.amount - produced);
        if (pending.link.isCanceled()) return new FreightIntegration.CraftView("failed", remaining);
        if (pending.link.isDone() || remaining == 0) return new FreightIntegration.CraftView("complete", remaining);
        return new FreightIntegration.CraftView("running", remaining);
    }

    private static long storedAmount(IGrid grid, AEItemKey key) {
        if (grid == null || grid.getStorageService() == null) return 0;
        for (var entry : grid.getStorageService().getCachedInventory())
            if (entry.getKey().equals(key)) return Math.min(Integer.MAX_VALUE, entry.getLongValue());
        return 0;
    }

    private static final class BridgeBlock extends BaseEntityBlock {
        @Override protected com.mojang.serialization.MapCodec<BridgeBlock> codec() {
            return com.mojang.serialization.MapCodec.unit(this);
        }
        BridgeBlock() {
            super(BlockBehaviour.Properties.of().strength(3, 6).requiresCorrectToolForDrops().pushReaction(PushReaction.BLOCK));
            registerDefaultState(stateDefinition.any().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(HorizontalDirectionalBlock.FACING);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, context.getHorizontalDirection().getOpposite());
        }

        @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BridgeTile(pos, state); }

        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
            if (!level.isClientSide && placer instanceof Player player && level.getBlockEntity(pos) instanceof BridgeTile tile) {
                tile.owner = player.getUUID();
                tile.node.setOwningPlayer(player);
                tile.setChanged();
            }
        }
    }

    private static final class BridgeTile extends BlockEntity implements IInWorldGridNodeHost, ICraftingRequester {
        private final IManagedGridNode node;
        private UUID owner;
        private final Set<ICraftingLink> jobs = new HashSet<>();

        BridgeTile(BlockPos pos, BlockState state) {
            super(TILE.get(), pos, state);
            var sides = EnumSet.allOf(Direction.class);
            sides.remove(front());
            node = GridHelper.createManagedNode(this, (tile, changed) -> tile.setChanged())
                    .setFlags(GridFlags.REQUIRE_CHANNEL)
                    .setInWorldNode(true).setExposedOnSides(sides).setIdlePowerUsage(1).setVisualRepresentation(BRIDGE.get());
        }

        Direction front() { return getBlockState().getValue(HorizontalDirectionalBlock.FACING); }
        IGrid grid() { return node.isActive() ? node.getGrid() : null; }
        @Override public IGridNode getGridNode(Direction side) { return side == front() ? null : node.getNode(); }
        @Override public IGridNode getActionableNode() { return node.getNode(); }
        @Override public com.google.common.collect.ImmutableSet<ICraftingLink> getRequestedJobs() {
            return com.google.common.collect.ImmutableSet.copyOf(jobs);
        }
        @Override public long insertCraftedItems(ICraftingLink link, appeng.api.stacks.AEKey what, long amount,
                                                 Actionable mode) {
            var grid = grid();
            return grid == null ? 0 : StorageHelper.poweredInsert(grid.getEnergyService(), grid.getStorageService().getInventory(),
                    what, amount, IActionSource.ofMachine(this), mode);
        }
        @Override public void jobStateChange(ICraftingLink link) { setChanged(); }
        @Override public AECableType getCableConnectionType(Direction side) {
            return side == front() ? AECableType.NONE : AECableType.GLASS;
        }

        @Override public void onLoad() {
            super.onLoad();
            if (level != null && !level.isClientSide) GridHelper.onFirstTick(this, tile -> {
                if (!tile.isRemoved() && !tile.node.isReady()) tile.node.create(tile.level, tile.worldPosition);
            });
        }

        @Override public void onChunkUnloaded() { node.destroy(); super.onChunkUnloaded(); }
        @Override public void setRemoved() { node.destroy(); super.setRemoved(); }
        @Override protected void loadAdditional(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            if (tag.hasUUID("Owner")) owner = tag.getUUID("Owner");
            node.loadFromNBT(tag);
        }
        @Override protected void saveAdditional(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            if (owner != null) tag.putUUID("Owner", owner);
            node.saveToNBT(tag);
        }
    }
}
