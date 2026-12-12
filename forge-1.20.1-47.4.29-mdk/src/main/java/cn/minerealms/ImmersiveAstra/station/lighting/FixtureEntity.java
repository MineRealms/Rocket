package cn.minerealms.ImmersiveAstra.station.lighting;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fml.ModList;

import java.util.UUID;

public final class FixtureEntity extends BlockEntity {
    public static final int DEFAULT_COLOR = 0xFFF4DC;
    private static final int INTERVAL = 5;
    static final int MAX_LEVEL = 4;
    private static final int BUFFER_EU = 256;
    private volatile int color = DEFAULT_COLOR;
    private UUID owner;
    private int target = MAX_LEVEL;
    private int bufferedFe;
    private int publishedColor = DEFAULT_COLOR;
    private final LazyOptional<IEnergyStorage> forgePower = LazyOptional.of(ForgeInput::new);
    private final LazyOptional<?> gregPower = gtInstalled() ? GtFixtureInput.create(this) : LazyOptional.empty();

    public FixtureEntity(BlockPos pos, BlockState state) {
        super(StationLighting.FIXTURE.get(), pos, state);
    }

    public int color() { return color; }
    int target() { return target; }
    UUID owner() { return owner; }

    void setOwner(UUID actor) {
        owner = actor;
        setChanged();
    }

    public int size() {
        return ((FixtureBlock) getBlockState().getBlock()).length;
    }

    FixtureEntity controller() {
        if (level == null || !(getBlockState().getBlock() instanceof FixtureBlock fixture)) return null;
        BlockState state = getBlockState();
        if (state.getValue(FixtureBlock.PART) == 0) return this;
        BlockPos root = FixtureBlock.root(worldPosition, state);
        if (!level.hasChunkAt(root) || !(level.getBlockEntity(root) instanceof FixtureEntity controller)) return null;
        return fixture.matches(state, controller.getBlockState(), 0) ? controller : null;
    }

    public void tune(ServerLevel server, int rgb, int brightness) {
        color = rgb & 0xFFFFFF;
        target = Mth.clamp(brightness, 0, MAX_LEVEL);
        setChanged();
        publish(server, target == 0 ? 0 : Math.min(getBlockState().getValue(FixtureBlock.LEVEL), target));
    }

    void tick(ServerLevel server) {
        if (Math.floorMod(server.getGameTime() + worldPosition.asLong(), INTERVAL) != 0) return;
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof FixtureBlock fixture)) return;
        if (state.getValue(FixtureBlock.PART) != 0) {
            BlockPos root = FixtureBlock.root(worldPosition, state);
            if (!server.hasChunkAt(root)) {
                if (state.getValue(FixtureBlock.LEVEL) != 0)
                    server.setBlock(worldPosition, state.setValue(FixtureBlock.LEVEL, 0), Block.UPDATE_CLIENTS);
            } else if (controller() == null) {
                server.removeBlock(worldPosition, false);
            }
            return;
        }
        boolean complete = true;
        for (int index = 0; index < fixture.length; index++) {
            BlockPos segment = worldPosition.relative(FixtureBlock.axis(state), index);
            if (!server.hasChunkAt(segment)) {
                complete = false;
            } else if (!fixture.matches(state, server.getBlockState(segment), index)) {
                server.removeBlock(worldPosition, false);
                return;
            }
        }
        int eu = INTERVAL * fixture.length * (fixture.shape == FixtureBlock.Shape.DECK ? 1 : target);
        boolean powered = complete && target > 0
                && (StationLightPower.draw(server, this, eu) || withdraw(eu));
        publish(server, powered ? target : 0);
    }

    private void publish(ServerLevel server, int actual) {
        BlockState root = getBlockState();
        FixtureBlock block = (FixtureBlock) root.getBlock();
        for (int index = 0; index < block.length; index++) {
            BlockPos pos = worldPosition.relative(FixtureBlock.axis(root), index);
            if (!server.hasChunkAt(pos)) continue;
            BlockState state = server.getBlockState(pos);
            if (!block.matches(root, state, index) || !(server.getBlockEntity(pos) instanceof FixtureEntity segment))
                continue;
            // On recolor the model needs a refresh even when the light level itself is unchanged.
            boolean recolored = segment.color != color || index == 0 && segment.publishedColor != color;
            segment.color = color;
            segment.publishedColor = color;
            if (recolored) segment.setChanged();
            if (state.getValue(FixtureBlock.LEVEL) != actual) {
                server.setBlock(pos, state.setValue(FixtureBlock.LEVEL, actual), Block.UPDATE_CLIENTS);
            } else if (recolored) {
                server.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
            }
        }
    }

    private static boolean gtInstalled() {
        return ModList.get().isLoaded("gtceu");
    }

    private static int ratio() {
        return gtInstalled() ? GtFixtureInput.ratio() : 4;
    }

    static int capacity() {
        return (int) Math.min(Integer.MAX_VALUE, (long) BUFFER_EU * ratio());
    }

    private boolean withdraw(int eu) {
        long cost = (long) eu * ratio();
        if (cost > bufferedFe) return false;
        bufferedFe -= (int) cost;
        setChanged();
        return true;
    }

    int chargeStored() { return bufferedFe; }

    int charge(int amount, boolean simulate) {
        int accepted = Math.max(0, Math.min(amount, capacity() - bufferedFe));
        if (accepted > 0 && !simulate) {
            bufferedFe += accepted;
            setChanged();
        }
        return accepted;
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
        if (capability == ForgeCapabilities.ENERGY || gtInstalled() && GtFixtureInput.matches(capability)) {
            FixtureEntity root = controller();
            if (root != null) return capability == ForgeCapabilities.ENERGY ? root.forgePower.cast() : root.gregPower.cast();
        }
        return super.getCapability(capability, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        forgePower.invalidate();
        gregPower.invalidate();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("Color", color);
        tag.putInt("Target", target);
        tag.putInt("Charge", bufferedFe);
        if (owner != null) tag.putUUID("Owner", owner);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Color")) color = tag.getInt("Color") & 0xFFFFFF;
        if (tag.contains("Target")) target = Mth.clamp(tag.getInt("Target"), 0, MAX_LEVEL);
        bufferedFe = Mth.clamp(tag.getInt("Charge"), 0, Integer.MAX_VALUE);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        publishedColor = color;
    }

    @Override
    public CompoundTag getUpdateTag() {
        var tag = new CompoundTag();
        tag.putInt("Color", color);
        tag.putInt("Target", target);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(net.minecraft.network.Connection connection, ClientboundBlockEntityDataPacket packet) {
        if (packet.getTag() != null) handleUpdateTag(packet.getTag());
    }

    @Override
    public void handleUpdateTag(CompoundTag tag) {
        int previous = color;
        super.handleUpdateTag(tag);
        if (level != null && level.isClientSide && previous != color) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    private final class ForgeInput implements IEnergyStorage {
        @Override public int receiveEnergy(int amount, boolean simulate) {
            return charge((int) Math.min(amount, (long) 32 * ratio()), simulate);
        }
        @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return bufferedFe; }
        @Override public int getMaxEnergyStored() { return capacity(); }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    }

}
