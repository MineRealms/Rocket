package cn.minerealms.ImmersiveAstra.frontier.biology;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fml.ModList;

public final class BiofuelGenerator extends BlockEntity {
    static final int ENERGY_PER_FUEL = 32_000;
    private static final int CAPACITY = ENERGY_PER_FUEL * 4;
    private static final int OUTPUT = 512;
    private static final Direction[] SIDES = Direction.values();
    private int energy;
    private final LazyOptional<IEnergyStorage> power = LazyOptional.of(() -> new IEnergyStorage() {
        @Override public int receiveEnergy(int amount, boolean simulate) { return 0; }
        @Override public int extractEnergy(int amount, boolean simulate) {
            int extracted = Math.min(energy, Mth.clamp(amount, 0, OUTPUT));
            if (extracted > 0 && !simulate) {
                energy -= extracted;
                setChanged();
            }
            return extracted;
        }
        @Override public int getEnergyStored() { return energy; }
        @Override public int getMaxEnergyStored() { return CAPACITY; }
        @Override public boolean canExtract() { return true; }
        @Override public boolean canReceive() { return false; }
    });

    public BiofuelGenerator(BlockPos pos, BlockState state) {
        super(BioResources.GENERATOR_ENTITY.get(), pos, state);
    }

    boolean addFuel() {
        if (energy > CAPACITY - ENERGY_PER_FUEL) return false;
        energy += ENERGY_PER_FUEL;
        setChanged();
        return true;
    }

    private int transfer(IEnergyStorage receiver, int limit) {
        if (!receiver.canReceive() || limit <= 0 || energy <= 0) return 0;
        int amount = receiver.receiveEnergy(Math.min(energy, limit), false);
        if (amount > 0) {
            energy -= amount;
            setChanged();
        }
        return amount;
    }

    private static void tick(Level level, BlockPos pos, BlockState state, BiofuelGenerator generator) {
        if (generator.energy == 0) return;
        int remaining = OUTPUT;
        int start = (int) (level.getGameTime() % SIDES.length);
        for (int index = 0; index < SIDES.length && remaining > 0 && generator.energy > 0; index++) {
            var side = SIDES[(start + index) % SIDES.length];
            var target = pos.relative(side);
            if (!level.hasChunkAt(target)) continue;
            var neighbor = level.getBlockEntity(target);
            if (neighbor == null) continue;
            var receiver = neighbor.getCapability(ForgeCapabilities.ENERGY, side.getOpposite()).orElse(null);
            if (receiver != null) remaining -= generator.transfer(receiver, remaining);
        }
    }

    @Override public <T> LazyOptional<T> getCapability(Capability<T> capability, @Nullable Direction side) {
        if (!isRemoved() && capability == ForgeCapabilities.ENERGY) return power.cast();
        return super.getCapability(capability, side);
    }

    @Override public void invalidateCaps() {
        super.invalidateCaps();
        power.invalidate();
    }

    @Override protected void saveAdditional(CompoundTag data) {
        super.saveAdditional(data);
        data.putInt("Energy", energy);
    }

    @Override public void load(CompoundTag data) {
        super.load(data);
        energy = Mth.clamp(data.getInt("Energy"), 0, CAPACITY);
    }

    static final class BlockForm extends BaseEntityBlock {
        BlockForm(Properties properties) { super(properties); }

        @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new BiofuelGenerator(pos, state);
        }

        @Nullable @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
                Level level, BlockState state, BlockEntityType<T> type) {
            return level.isClientSide ? null : createTickerHelper(type, BioResources.GENERATOR_ENTITY.get(), BiofuelGenerator::tick);
        }

        @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                               InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) return InteractionResult.PASS;
            if (level.isClientSide) return InteractionResult.SUCCESS;
            if (!(level.getBlockEntity(pos) instanceof BiofuelGenerator generator)) return InteractionResult.PASS;
            var held = player.getItemInHand(hand);
            if (held.is(BioResources.FAT.get())) {
                if (generator.addFuel() && !player.getAbilities().instabuild) held.shrink(1);
            } else {
                var receiver = held.getCapability(ForgeCapabilities.ENERGY).orElse(null);
                if (receiver != null) generator.transfer(receiver, OUTPUT);
                else if (ModList.get().isLoaded("gtceu")) {
                    int spent = BiofuelGtCharge.charge(held, Math.min(generator.energy, OUTPUT));
                    if (spent > 0) {
                        generator.energy -= spent;
                        generator.setChanged();
                    }
                }
            }
            player.displayClientMessage(Component.translatable("biology.immersiveastra.generator_energy", generator.energy, CAPACITY), true);
            return InteractionResult.CONSUME;
        }
    }
}
