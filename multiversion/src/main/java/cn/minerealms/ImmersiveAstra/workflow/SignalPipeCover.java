package cn.minerealms.ImmersiveAstra.workflow;

import net.minecraft.core.registries.BuiltInRegistries;
import cn.minerealms.ImmersiveAstra.freight.FreightFilter;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import com.gregtechceu.gtceu.api.capability.ICoverable;
import com.gregtechceu.gtceu.api.cover.CoverBehavior;
import com.gregtechceu.gtceu.api.cover.CoverDefinition;
import com.gregtechceu.gtceu.api.item.ComponentItem;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.pipenet.IPipeNode;
import com.gregtechceu.gtceu.api.transfer.fluid.IFluidHandlerModifiable;
import cn.minerealms.ImmersiveAstra.client.workflow.SignalJacketRenderer;
import com.gregtechceu.gtceu.common.blockentity.CableBlockEntity;
import com.gregtechceu.gtceu.common.blockentity.FluidPipeBlockEntity;
import com.gregtechceu.gtceu.common.blockentity.ItemPipeBlockEntity;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.RegisterEvent;
import com.gregtechceu.gtceu.common.item.behavior.CoverPlaceBehavior;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

import java.util.ArrayDeque;
import java.util.Locale;
import java.util.UUID;

public final class SignalPipeCover extends CoverBehavior implements SignalEndpoint {
    private static final ManagedFieldHolder FIELDS =
            new ManagedFieldHolder(SignalPipeCover.class, CoverBehavior.MANAGED_FIELD_HOLDER);
    private static CoverDefinition meter, gate;

    enum Metric {
        CONNECTED, ACCEPTED_IN, ACCEPTED_OUT, RATE_IN, RATE_OUT, FLUID_STORED, VOLTAGE, AMPERAGE, PEAK_VOLTAGE, PEAK_AMPERAGE;

        static Metric parse(String name) {
            try { return valueOf(name.toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException e) { return null; }
        }
    }

    static void register(IEventBus bus) {
        // The cover items need their exact definition before item registration. Register
        // those same instances when NeoForge reaches gtceu:cover, independent of registry order.
        meter = new CoverDefinition(WorkflowFacilities.id("pipe_signal_meter"), SignalPipeCover::new,
                () -> () -> new SignalJacketRenderer(false));
        gate = new CoverDefinition(WorkflowFacilities.id("pipe_signal_gate"), SignalPipeCover::new,
                () -> () -> new SignalJacketRenderer(true));
        bus.addListener((RegisterEvent event) -> event.register(GTRegistries.COVER_REGISTRY, helper -> {
            helper.register(meter.getId(), meter);
            helper.register(gate.getId(), gate);
        }));
    }

    static Item item(boolean actuator) {
        var item = new ComponentItem(new Item.Properties());
        item.attachComponents(new CoverPlaceBehavior(actuator ? gate : meter));
        return item;
    }

    @Persisted private UUID id = UUID.randomUUID(), owner, center;
    @Persisted @DescSynced private boolean open;
    private static final int RESOURCE_LIMIT = 128, RATE_TICKS = 20;
    @Persisted private long acceptedIn, acceptedOut;
    @Persisted private CompoundTag resourcesIn = new CompoundTag(), resourcesOut = new CompoundTag();
    private final ArrayDeque<Interval> inbound = new ArrayDeque<>(), outbound = new ArrayDeque<>();
    private TickableSubscription subscription;

    private record Interval(long tick, CompoundTag resources) {}

    private SignalPipeCover(CoverDefinition definition, ICoverable holder, Direction face) {
        super(definition, holder, face);
        // PipeCoverContainer publishes the side before markAllDirty(). Initialize here so
        // LDLib's asynchronous scanner never observes an uninitialized cover storage.
        getSyncStorage().init();
    }

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    @Override public UUID id() { return id; }
    @Override public UUID owner() { return owner; }
    @Override public UUID center() { return center; }
    @Override public BlockPos position() { return coverHolder.getPos(); }

    boolean actuator() { return coverDefinition == gate; }

    private IPipeNode<?, ?> pipe() {
        return coverHolder.getLevel().getBlockEntity(position()) instanceof IPipeNode<?, ?> pipe
                && pipe.getCoverContainer() == coverHolder ? pipe : null;
    }

    @Override public boolean canAttach() {
        return pipe() instanceof ItemPipeBlockEntity || pipe() instanceof FluidPipeBlockEntity
                || pipe() instanceof CableBlockEntity;
    }

    double cableOffset() {
        var node = pipe();
        return node == null ? .37 : SignalPipeJacket.outerEnd(SignalPipeJacket.radius(node));
    }

    @Override public void onAttached(ItemStack stack, ServerPlayer player) {
        super.onAttached(stack, player);
        owner = player == null ? null : player.getUUID();
        open = false;
        onChanged();
        startSafetyTick();
    }

    @Override public void onLoad() {
        super.onLoad();
        if (coverHolder.getLevel() instanceof ServerLevel && actuator()) open = false;
        startSafetyTick();
    }

    private void startSafetyTick() {
        if (actuator() && coverHolder.getLevel() instanceof ServerLevel && subscription == null) {
            subscription = coverHolder.subscribeServerTick(this::safetyTick);
        }
    }

    @Override public void onUnload() {
        if (subscription != null) {
            coverHolder.unsubscribe(subscription);
            subscription = null;
        }
        super.onUnload();
    }

    @Override public void onRemoved() {
        if (owner != null) detach(owner);
        onUnload();
        super.onRemoved();
    }

    @Override public CompoundTag copyConfig(CompoundTag tag) { return tag; }
    @Override public void pasteConfig(ServerPlayer player, CompoundTag tag) {}

    @Override public boolean bind(TelemetryAssets.Registered core, UUID actor) {
        if (!(coverHolder.getLevel() instanceof ServerLevel level) || !actor.equals(owner)
                || !actor.equals(core.owner()) || !level.dimension().equals(core.dimension())
                || center != null && !center.equals(core.id())) return false;
        if (!WorkflowStore.get(level.getServer()).bind(core.id(), id, level, position())) return false;
        center = core.id();
        onChanged();
        return true;
    }

    @Override public boolean detach(UUID actor) {
        if (!(coverHolder.getLevel() instanceof ServerLevel level) || !actor.equals(owner) || center == null) return false;
        var store = WorkflowStore.get(level.getServer());
        if (WorkflowStore.matchesAddress(store.endpoints(center).get(id), level, position())) {
            SignalLinks.get(level.getServer()).forget(center, id);
            store.unbind(center, id);
        }
        center = null;
        if (actuator()) setGate(false);
        onChanged();
        return true;
    }

    private void safetyTick() {
        if (!(coverHolder.getLevel() instanceof ServerLevel level)
                || coverHolder.getCoverAtSide(attachedSide) != this) return;
        var node = pipe();
        if (node == null || !open && !node.isConnected(attachedSide)) return;
        var core = center == null ? null : TelemetryAssets.get(level.getServer()).registered(center);
        if (!open || core == null || !registered(level, core)
                || !SignalLinks.get(level.getServer()).reachable(level, core).contains(id)
                || !WorkflowExtension.online(level, center).contains(WorkflowFacilities.Kind.SIGNALS)) {
            setGate(false);
        }
    }

    @Override public boolean shouldRenderPlate() { return false; }

    @Override public boolean canPipePassThrough() { return !actuator() || open; }

    boolean setGate(boolean enabled) {
        if (!actuator() || !(coverHolder.getLevel() instanceof ServerLevel level)) return false;
        var node = pipe();
        if (node == null || coverHolder.getCoverAtSide(attachedSide) != this) return false;
        var adjacent = position().relative(attachedSide);
        if (!level.hasChunkAt(adjacent)) {
            if (!enabled && open) {
                open = false;
                onChanged();
            }
            return false;
        }
        if (enabled && !(level.getBlockEntity(adjacent) instanceof IPipeNode<?, ?> neighbor
                && neighbor.getPipeType().getDeclaringClass() == node.getPipeType().getDeclaringClass()
                && neighbor.getCoverContainer().getCoverAtSide(attachedSide.getOpposite()) == null)) return false;
        boolean previous = open;
        open = enabled;
        node.setConnection(attachedSide, enabled, false);
        boolean committed = node.isConnected(attachedSide) == enabled;
        if (enabled && !committed) open = false;
        if (previous != open) onChanged();
        return committed;
    }

    Long sample(Metric metric) { return sample(metric, ""); }

    Long sample(Metric metric, String material) {
        var node = pipe();
        if (node == null || metric == null) return null;
        var filter = material.isBlank() ? null : FreightFilter.parse(material);
        if (!material.isBlank() && filter == null) return null;
        return switch (metric) {
            case CONNECTED -> node.isConnected(attachedSide) ? 1L : 0L;
            case ACCEPTED_IN, ACCEPTED_OUT, RATE_IN, RATE_OUT -> flow(node, metric, filter);
            case FLUID_STORED -> node instanceof FluidPipeBlockEntity fluid ? stored(fluid.getTankList(), filter) : null;
            case VOLTAGE -> node instanceof CableBlockEntity cable ? Math.round(cable.getAverageVoltage()) : null;
            case AMPERAGE -> node instanceof CableBlockEntity cable ? Math.round(cable.getAverageAmperage()) : null;
            case PEAK_VOLTAGE -> node instanceof CableBlockEntity cable ? cable.getMaxVoltage() : null;
            case PEAK_AMPERAGE -> node instanceof CableBlockEntity cable ? cable.getMaxAmperage() : null;
        };
    }

    private static long stored(IFluidHandlerModifiable tanks, FreightFilter filter) {
        long total = 0;
        for (int i = 0; i < tanks.getTanks(); i++) {
            var stack = tanks.getFluidInTank(i);
            if (filter == null || filter.matches(stack)) total += stack.getAmount();
        }
        return total;
    }

    private Long flow(IPipeNode<?, ?> node, Metric metric, FreightFilter filter) {
        if (actuator() || node instanceof CableBlockEntity) return null;
        boolean fluid = node instanceof FluidPipeBlockEntity;
        if (filter != null && filter.fluid() != fluid) return null;
        if (metric == Metric.ACCEPTED_IN) return filter == null ? Long.valueOf(acceptedIn) : sum(resourcesIn, filter);
        if (metric == Metric.ACCEPTED_OUT) return filter == null ? Long.valueOf(acceptedOut) : sum(resourcesOut, filter);
        var history = metric == Metric.RATE_IN ? inbound : outbound;
        prune(history, coverHolder.getLevel().getGameTime());
        long result = 0;
        for (var interval : history) {
            Long count = filter == null ? Long.valueOf(interval.resources().getLong("Total")) : sum(interval.resources(), filter);
            if (count == null) return null;
            result = add(result, count);
        }
        return result;
    }

    private static Long sum(CompoundTag counts, FreightFilter filter) {
        if (!filter.tag() && counts.contains(filter.id().toString())) return counts.getLong(filter.id().toString());
        if (counts.getBoolean("Overflow")) return null;
        if (!filter.tag()) return 0L;
        long total = 0;
        for (String key : counts.getAllKeys()) {
            if (key.equals("Total")) continue;
            var id = ResourceLocation.tryParse(key);
            if (id == null) continue;
            boolean match;
            if (filter.fluid()) {
                var fluid = BuiltInRegistries.FLUID.get(id);
                match = fluid != null && filter.matches(new FluidStack(fluid, 1));
            } else {
                var item = BuiltInRegistries.ITEM.get(id);
                match = item != null && filter.matches(new ItemStack(item));
            }
            if (match) total = add(total, counts.getLong(key));
        }
        return total;
    }

    private static long add(long total, long count) { return total + Math.min(count, Long.MAX_VALUE - total); }

    private static void count(CompoundTag counts, ResourceLocation id, int amount) {
        if (id == null) return;
        String key = id.toString();
        if (!counts.contains(key) && counts.size() >= RESOURCE_LIMIT) {
            counts.putBoolean("Overflow", true);
            return;
        }
        counts.putLong(key, add(counts.getLong(key), amount));
    }

    private static void prune(ArrayDeque<Interval> history, long now) {
        while (!history.isEmpty() && now - history.getFirst().tick() >= RATE_TICKS) history.removeFirst();
    }

    private void record(boolean incoming, int amount, ResourceLocation id) {
        if (amount <= 0 || !(coverHolder.getLevel() instanceof ServerLevel level)
                || coverHolder.getCoverAtSide(attachedSide) != this) return;
        if (incoming) acceptedIn = add(acceptedIn, amount);
        else acceptedOut = add(acceptedOut, amount);
        count(incoming ? resourcesIn : resourcesOut, id, amount);
        var history = incoming ? inbound : outbound;
        long now = level.getGameTime();
        prune(history, now);
        if (history.isEmpty() || history.getLast().tick() != now) history.addLast(new Interval(now, new CompoundTag()));
        var bucket = history.getLast().resources();
        bucket.putLong("Total", add(bucket.getLong("Total"), amount));
        count(bucket, id, amount);
        coverHolder.markDirty();
    }

    @Override public IItemHandlerModifiable getItemHandlerCap(IItemHandlerModifiable target) {
        if (target == null) return null;
        return new IItemHandlerModifiable() {
            @Override public int getSlots() { return target.getSlots(); }
            @Override public ItemStack getStackInSlot(int slot) { return target.getStackInSlot(slot); }
            @Override public int getSlotLimit(int slot) { return target.getSlotLimit(slot); }
            @Override public boolean isItemValid(int slot, ItemStack stack) { return target.isItemValid(slot, stack); }
            @Override public void setStackInSlot(int slot, ItemStack stack) {
                if (canPipePassThrough()) target.setStackInSlot(slot, stack);
            }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                if (!canPipePassThrough()) return stack;
                int amount = stack.getCount();
                var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
                var rest = target.insertItem(slot, stack, simulate);
                if (!simulate && !actuator()) record(true, amount - rest.getCount(), id);
                return rest;
            }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
                if (!canPipePassThrough()) return ItemStack.EMPTY;
                var stack = target.extractItem(slot, amount, simulate);
                if (!simulate && !actuator()) record(false, stack.getCount(), BuiltInRegistries.ITEM.getKey(stack.getItem()));
                return stack;
            }
        };
    }

    public static boolean pipeBlocked(IPipeNode<?, ?> pipe, Direction side) {
        return pipe != null && side != null && pipe.getCoverContainer().getCoverAtSide(side) instanceof SignalPipeCover cover
                && !cover.canPipePassThrough();
    }

    public static void meterOutlet(ItemPipeBlockEntity pipe, Direction side, ItemStack stack, int amount) {
        if (amount > 0 && side != null && pipe.getCoverContainer().getCoverAtSide(side) instanceof SignalPipeCover cover
                && !cover.actuator()) {
            cover.record(false, amount, BuiltInRegistries.ITEM.getKey(stack.getItem()));
        }
    }

    public static void meterFluid(FluidPipeBlockEntity pipe, Direction side, FluidStack resource, int amount, boolean input) {
        if (amount > 0 && side != null && pipe.getCoverContainer().getCoverAtSide(side) instanceof SignalPipeCover cover
                && !cover.actuator()) {
            cover.record(input, amount, BuiltInRegistries.FLUID.getKey(resource.getFluid()));
        }
    }

    @Override public IFluidHandlerModifiable getFluidHandlerCap(IFluidHandlerModifiable target) {
        if (target == null || target instanceof com.gregtechceu.gtceu.common.pipelike.fluidpipe.PipeTankList) return target;
        return new IFluidHandlerModifiable() {
            @Override public int getTanks() { return target.getTanks(); }
            @Override public FluidStack getFluidInTank(int tank) { return target.getFluidInTank(tank); }
            @Override public int getTankCapacity(int tank) { return target.getTankCapacity(tank); }
            @Override public boolean isFluidValid(int tank, FluidStack stack) { return target.isFluidValid(tank, stack); }
            @Override public boolean supportsFill(int tank) { return canPipePassThrough() && target.supportsFill(tank); }
            @Override public boolean supportsDrain(int tank) { return canPipePassThrough() && target.supportsDrain(tank); }
            @Override public void setFluidInTank(int tank, FluidStack stack) {
                if (canPipePassThrough()) target.setFluidInTank(tank, stack);
            }
            @Override public int fill(FluidStack stack, FluidAction action) {
                if (!canPipePassThrough()) return 0;
                int accepted = target.fill(stack, action);
                if (action.execute() && !actuator()) record(true, accepted, BuiltInRegistries.FLUID.getKey(stack.getFluid()));
                return accepted;
            }
            @Override public FluidStack drain(FluidStack stack, FluidAction action) {
                if (!canPipePassThrough()) return FluidStack.EMPTY;
                var accepted = target.drain(stack, action);
                if (action.execute() && !actuator()) record(false, accepted.getAmount(),
                        BuiltInRegistries.FLUID.getKey(accepted.getFluid()));
                return accepted;
            }
            @Override public FluidStack drain(int amount, FluidAction action) {
                if (!canPipePassThrough()) return FluidStack.EMPTY;
                var accepted = target.drain(amount, action);
                if (action.execute() && !actuator()) record(false, accepted.getAmount(),
                        BuiltInRegistries.FLUID.getKey(accepted.getFluid()));
                return accepted;
            }
        };
    }
}
