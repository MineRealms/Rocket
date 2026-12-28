package cn.minerealms.ImmersiveAstra.freight;

import com.lowdragmc.lowdraglib.gui.modular.IUIHolder;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;

import java.util.UUID;

public final class FreightPortBlockEntity extends BlockEntity implements IUIHolder {
    private UUID owner;
    private UUID socketId = UUID.randomUUID();

    UUID socketId() { return socketId; }
    FreightSignal.Metric metric = FreightSignal.Metric.STOCK;
    FreightSignal.Operation operation = FreightSignal.Operation.AT_LEAST;
    int operand = 1;
    int threshold = 1;
    String channel = "";
    boolean relayReceiver;
    private int redstone;
    private LazyOptional<IItemHandler> exposed = LazyOptional.empty();
    private LazyOptional<net.minecraftforge.fluids.capability.IFluidHandler> exposedTank = LazyOptional.empty();

    FreightPortBlockEntity(BlockPos pos, BlockState state) {
        super(FreightBlocks.PORT.get(), pos, state);
    }

    FreightBlocks.Role role() { return ((FreightPortBlock) getBlockState().getBlock()).role; }
    UUID owner() { return owner; }

    /** A local maintenance station can draw only from its owner's unsealed receiving port. */
    public net.minecraft.world.item.ItemStack takeServiceStock(UUID actor, net.minecraft.world.item.Item item, int limit) {
        if (actor == null || !actor.equals(owner) || role() != FreightBlocks.Role.RECEIVE || limit <= 0)
            return net.minecraft.world.item.ItemStack.EMPTY;
        var port = port();
        if (port == null || !port.publicAccess()) return net.minecraft.world.item.ItemStack.EMPTY;
        for (int slot = 0; slot < port.stock.getSlots(); slot++) {
            if (port.stock.getStackInSlot(slot).is(item)) return port.stock.extractItem(slot, limit, false);
        }
        return net.minecraft.world.item.ItemStack.EMPTY;
    }
    int redstone() { return redstone; }

    static void updateOutput(net.minecraft.world.level.Level level, BlockPos pos, BlockState state, FreightPortBlockEntity tile) {
        if (Math.floorMod(level.getGameTime() + pos.asLong(), 20) != 0) return;
        if (level instanceof ServerLevel server) FreightSignal.heartbeat(tile, server);
        int output = Math.max(0, Math.min(15, FreightSignal.output(tile)));
        if (output != tile.redstone) {
            tile.redstone = output;
            level.updateNeighborsAt(pos, state.getBlock());
        }
    }
    FreightAddress address() { return new FreightAddress(level.dimension(), worldPosition); }
    FreightPort port() {
        if (!(level instanceof ServerLevel server) || isRemoved()) return null;
        var port = FreightData.get(server.getServer()).port(address());
        return port != null && matches(port) ? port : null;
    }

    boolean matches(FreightPort port) {
        return port.present && port.owner.equals(owner) && port.industrial.isEmpty()
                && role() == (port.sending ? FreightBlocks.Role.SEND : FreightBlocks.Role.RECEIVE);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && owner != null) {
            UUID resolved = cn.minerealms.ImmersiveAstra.ShowcaseTemplate.resolveControlOwner(server.getServer(), owner);
            if (!owner.equals(resolved)) {
                owner = resolved;
                setChanged();
            }
        }
    }

    void claim(UUID actor) {
        if (!(level instanceof ServerLevel server) || owner != null) return;
        owner = actor;
        if (role() == FreightBlocks.Role.SEND || role() == FreightBlocks.Role.RECEIVE) {
            FreightData.get(server.getServer()).place(address(), actor, role() == FreightBlocks.Role.SEND);
        }
        refreshMaterialCapabilities();
        setChanged();
    }

    boolean canOpen(ServerPlayer player) {
        if (worldPosition.distSqr(player.blockPosition()) > 64) return false;
        if (role() == FreightBlocks.Role.CONSOLE) {
            return owner != null && owner.equals(player.getUUID())
                    && cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenterMachine.freightAccess(player, worldPosition);
        }
        if (role() == FreightBlocks.Role.PROCESSOR || role() == FreightBlocks.Role.RELAY)
            return owner != null && owner.equals(player.getUUID());
        var port = port();
        return port != null && port.owner.equals(player.getUUID());
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
        if ((capability == ForgeCapabilities.ITEM_HANDLER || capability == ForgeCapabilities.FLUID_HANDLER)
                && (role() == FreightBlocks.Role.SEND || role() == FreightBlocks.Role.RECEIVE)) {
            var port = port();
            if (port != null && port.sealed) return LazyOptional.empty();
            if (port != null && port.present) {
                if (capability == ForgeCapabilities.FLUID_HANDLER) {
                    if (!exposedTank.isPresent()) exposedTank = LazyOptional.of(port::externalTank);
                    return exposedTank.cast();
                }
                if (!exposed.isPresent()) exposed = LazyOptional.of(port::external);
                return exposed.cast();
            }
        }
        return super.getCapability(capability, side);
    }

    void refreshMaterialCapabilities() {
        var items = exposed;
        var fluids = exposedTank;
        exposed = LazyOptional.empty();
        exposedTank = LazyOptional.empty();
        items.invalidate();
        fluids.invalidate();
        if (level instanceof ServerLevel server) {
            server.updateNeighborsAt(worldPosition, getBlockState().getBlock());
        }
    }

    @Override public void invalidateCaps() {
        exposed.invalidate();
        exposedTank.invalidate();
        super.invalidateCaps();
    }
    @Override public boolean isInvalid() { return isRemoved(); }
    @Override public boolean isRemote() { return level != null && level.isClientSide; }
    @Override public void markAsDirty() { setChanged(); }
    @Override public ModularUI createUI(Player player) {
        return role() == FreightBlocks.Role.PROCESSOR || role() == FreightBlocks.Role.RELAY
                ? FreightSignalPanel.open(this, player) : FreightPanel.open(this, player);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.hasUUID("SocketId")) socketId = tag.getUUID("SocketId");
        if (tag.hasUUID("Owner")) owner = tag.getUUID("Owner");
        if (tag.contains("SignalMetric")) {
            metric = FreightSignal.Metric.values()[Math.floorMod(tag.getInt("SignalMetric"), FreightSignal.Metric.values().length)];
            operation = FreightSignal.Operation.values()[Math.floorMod(tag.getInt("SignalOperation"), FreightSignal.Operation.values().length)];
            operand = tag.getInt("Operand");
            threshold = tag.getInt("Threshold");
            channel = tag.getString("Channel");
            relayReceiver = tag.getBoolean("Receiver");
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putUUID("SocketId", socketId);
        if (owner != null) tag.putUUID("Owner", owner);
        if (role() == FreightBlocks.Role.PROCESSOR || role() == FreightBlocks.Role.RELAY) {
            tag.putInt("SignalMetric", metric.ordinal());
            tag.putInt("SignalOperation", operation.ordinal());
            tag.putInt("Operand", operand);
            tag.putInt("Threshold", threshold);
            tag.putString("Channel", channel);
            tag.putBoolean("Receiver", relayReceiver);
        }
    }
}
