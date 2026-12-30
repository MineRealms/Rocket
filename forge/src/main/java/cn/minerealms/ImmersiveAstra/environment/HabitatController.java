package cn.minerealms.ImmersiveAstra.environment;

import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.UUID;

public final class HabitatController extends BlockEntity implements cn.minerealms.ImmersiveAstra.environment.industry.PlantReceiver {
    public enum Kind {
        SHELTER(8, 6, 600, 4, 3, 512),
        GREENHOUSE(10, 7, 1200, 12, 10, 2_048),
        OASIS(24, 14, 5000, 48, 35, 32_768),
        DISTRICT(48, 20, 16000, 160, 120, 131_072);

        final int radius, height, power, air, water;
        final long voltage;

        Kind(int radius, int height, int power, int air, int water, long voltage) {
            this.radius = radius;
            this.height = height;
            this.power = power;
            this.air = air;
            this.water = water;
            this.voltage = voltage;
        }

        boolean needsSeal() { return this == SHELTER || this == GREENHOUSE; }
    }

    private static final int ENERGY_CAPACITY = 2_000_000;
    private static final int FLUID_CAPACITY = 32_000;
    private static final ResourceLocation GT_OXYGEN = ResourceLocation.parse("gtceu:oxygen");
    private static final ResourceLocation GCYR_OXYGEN = ResourceLocation.parse("gcyr:oxygen");
    private static final ResourceLocation AD_ASTRA_OXYGEN = ResourceLocation.parse("ad_astra:oxygen");
    private static final ResourceLocation GT_WATER = ResourceLocation.parse("gtceu:distilled_water");
    private UUID id = UUID.randomUUID();
    private UUID owner;
    private boolean pendingRoom;
    private boolean enabled = true, irrigation = true, shareReserve, electrolysis;
    boolean active;
    private boolean humid;
    int pressure, temperature = 20, moisture;
    boolean legacy, breathable, humidifying, vent, exchange;
    int transfer, flow;
    BlockPos outlet, target;
    String status = "pending", ventStatus = "off", exchangeStatus = "off";
    private long nextSeal, nextUpdate, nextEcology;
    private BlockPos breach;
    private boolean sealed;

    final EnergyStorage battery = new EnergyStorage(ENERGY_CAPACITY, ENERGY_CAPACITY, 64_000) {
        @Override public int receiveEnergy(int amount, boolean simulate) {
            int accepted = super.receiveEnergy(amount, simulate);
            if (!simulate && accepted > 0) setChanged();
            return accepted;
        }
    };
    final FluidTank oxygen = new FluidTank(FLUID_CAPACITY, HabitatController::isOxygen) {
        @Override protected void onContentsChanged() { setChanged(); }
    };
    final FluidTank water = new FluidTank(FLUID_CAPACITY, HabitatController::isWater) {
        @Override protected void onContentsChanged() { setChanged(); }
    };
    private LazyOptional<IEnergyStorage> energyView = LazyOptional.of(this::inputBattery);
    private LazyOptional<IFluidHandler> fluidView = LazyOptional.of(this::inputTanks);
    private LazyOptional<?> gregPower = LazyOptional.empty();

    HabitatController(BlockPos pos, BlockState state) {
        super(HabitatBlocks.CONTROLLER.get(), pos, state);
        gregPower = gregInput();
    }

    Kind kind() { return ((HabitatRegulatorBlock) getBlockState().getBlock()).kind; }
    UUID owner() { return owner; }
    boolean enabled() { return enabled; }
    boolean irrigation() { return irrigation; }
    boolean sharing() { return shareReserve; }
    boolean electrolysing() { return electrolysis; }
    int storedPower() { return battery.getEnergyStored(); }
    int storedOxygen() { return oxygen.getFluidAmount(); }
    int storedWater() { return water.getFluidAmount(); }
    BlockPos breach() { return breach; }
    int radius() { return kind().radius; }
    LongSet sealedCells() { return level instanceof ServerLevel server ? HabitatRooms.cells(server, this) : LongSet.of(); }

    void place(UUID placer) {
        if (owner != null) return;
        owner = placer;
        if (level instanceof ServerLevel server) HabitatRooms.attach(server, this);
        setChanged();
    }

    boolean canConfigure(Player player) {
        return owner != null && owner.equals(player.getUUID()) && player.distanceToSqr(
                worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) <= 64;
    }

    void toggleEnabled() { enabled = !enabled; setChanged(); }
    void toggleIrrigation() { irrigation = !irrigation; setChanged(); }
    void toggleSharing() { if (kind() == Kind.DISTRICT) shareReserve = !shareReserve; setChanged(); }
    void toggleElectrolysis() { electrolysis = !electrolysis; setChanged(); }

    Habitats.Snapshot snapshot() {
        return new Habitats.Snapshot(id, kind().needsSeal() ? breathable : pressure >= 65, temperature, humid, pressure, active);
    }

    boolean covers(BlockPos at) {
        if (owner == null || level == null) return false;
        var kind = kind();
        if (kind.needsSeal()) return sealedCells().contains(at.asLong());
        return Math.abs(at.getX() - worldPosition.getX()) < kind.radius
                && Math.abs(at.getY() - worldPosition.getY()) <= kind.height
                && Math.abs(at.getZ() - worldPosition.getZ()) < kind.radius;
    }

    static void tick(ServerLevel level, HabitatController machine) {
        if (machine.owner == null) return;
        if (machine.kind().needsSeal()) {
            // Structure/colony restores can supply Owner after onLoad. Rejoin
            // the room once on the server thread, never during NBT decoding.
            if (machine.pendingRoom) {
                HabitatRooms.attach(level, machine);
                machine.pendingRoom = false;
            }
            return;
        }
        long now = level.getGameTime();
        if (machine.nextUpdate == 0) {
            machine.nextUpdate = now + Math.floorMod(machine.worldPosition.asLong() ^ (machine.worldPosition.asLong() >>> 32), 20);
        }
        if (now < machine.nextUpdate) return;
        machine.nextUpdate = now + 20;
        machine.cycle(level, now);
    }

    private void cycle(ServerLevel level, long now) {
        var kind = kind();
        if (now >= nextSeal) {
            breach = missingPylon(level);
            sealed = breach == null;
            nextSeal = now + 40;
        }
        var ambient = Habitats.ambient(level, worldPosition, false);
        boolean splitWater = electrolysis && oxygen.getFluidAmount() < kind.air;
        int power = kind.power * (splitWater ? 3 : 1);
        boolean supplied = enabled && sealed && battery.getEnergyStored() >= power
                && (splitWater ? water.getFluidAmount() >= kind.air * 2 : oxygen.getFluidAmount() >= kind.air);
        if (supplied) {
            battery.extractEnergy(power, false);
            if (splitWater) water.drain(kind.air * 2, IFluidHandler.FluidAction.EXECUTE);
            else oxygen.drain(kind.air, IFluidHandler.FluidAction.EXECUTE);
        }
        boolean wet = supplied && irrigation && water.getFluidAmount() >= kind.water;
        if (wet) water.drain(kind.water, IFluidHandler.FluidAction.EXECUTE);
        int previousSignal = signal();
        pressure = approach(pressure, supplied ? 95 : Math.min(95, ambient.pressure()),
                supplied ? 12 : 5);
        temperature = approach(temperature, supplied ? 21 : ambient.temperature(), supplied ? 4 : 3);
        moisture = approach(moisture, wet ? 100 : 0, wet ? 16 : 5);
        humid = moisture >= 40;
        active = supplied;
        if (supplied && shareReserve && kind == Kind.DISTRICT) Habitats.distribute(level, this);
        if (wet && snapshot().growing() && now >= nextEcology) {
            nextEcology = now + 80;
            int irrigationBudget = Math.min(water.getFluidAmount(), kind.water * 4);
            int irrigated = HabitatEcology.irrigate(level, this, irrigationBudget);
            if (irrigated > 0) water.drain(irrigated, IFluidHandler.FluidAction.EXECUTE);
        }
        if (previousSignal != signal()) level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        setChanged();
    }

    Direction facing() { return getBlockState().getValue(HorizontalDirectionalBlock.FACING); }
    BlockPos interior() { return worldPosition.relative(facing()); }

    boolean pump(int cost) {
        if (storedPower() < cost) return false;
        battery.extractEnergy(cost, false);
        setChanged();
        return true;
    }

    boolean supply(boolean recovery) {
        var kind = kind();
        boolean splitWater = electrolysis && storedOxygen() < kind.air;
        int power = kind.power * (splitWater ? 3 : 1);
        if (recovery) power -= kind.power / 4;
        status = !enabled ? "off" : storedPower() < power ? "power"
                : splitWater && storedWater() < kind.air * 2 ? "water"
                : !splitWater && storedOxygen() < kind.air ? "air" : "running";
        active = status.equals("running");
        humidifying = false;
        if (!active) return false;
        pump(power);
        if (splitWater) water.drain(kind.air * 2, IFluidHandler.FluidAction.EXECUTE);
        else oxygen.drain(kind.air, IFluidHandler.FluidAction.EXECUTE);
        humidifying = irrigation && storedWater() >= kind.water;
        if (humidifying) water.drain(kind.water, IFluidHandler.FluidAction.EXECUTE);
        return true;
    }

    void pause(ServerLevel level, BlockPos at) {
        breach = at;
        if (at != null) pressure = 0;
        active = false;
        breathable = false;
        status = at == null ? "pending" : "leak";
        flow = transfer = 0;
        ventStatus = exchangeStatus = "off";
    }

    void publish(ServerLevel level, Habitats.Snapshot climate, int moisture) {
        int previousSignal = signal();
        breach = null;
        pressure = climate.pressure();
        temperature = climate.temperature();
        breathable = climate.breathable();
        this.moisture = moisture;
        humid = climate.humid();
        if (humidifying && climate.growing() && level.getGameTime() >= nextEcology) {
            nextEcology = level.getGameTime() + 80;
            int irrigated = HabitatEcology.irrigate(level, this, Math.min(storedWater(), kind().water * 4));
            if (irrigated > 0) water.drain(irrigated, IFluidHandler.FluidAction.EXECUTE);
        }
        if (previousSignal != signal()) level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        setChanged();
    }


    private static int approach(int value, int target, int by) {
        return value + Mth.clamp(target - value, -by, by);
    }

    int signal() { return pressure * 15 / 95; }

    @Override public boolean acceptBatch(UUID operator, cn.minerealms.ImmersiveAstra.environment.industry.TreatmentPlant plant, boolean commit) {
        if (!(level instanceof ServerLevel world) || !enabled || !operator.equals(owner)
                || !kind().name().equals(plant.name()) || missingPylon(world) != null) return false;
        var fluid = net.minecraft.core.registries.BuiltInRegistries.FLUID.getOptional(GT_OXYGEN).orElse(null);
        if (fluid == null) return false;
        var air = new FluidStack(fluid, kind().air * 10);
        var wet = new FluidStack(net.minecraft.world.level.material.Fluids.WATER, kind().water * 10);
        int power = kind().power * 10;
        if (battery.receiveEnergy(power, true) != power
                || oxygen.fill(air, IFluidHandler.FluidAction.SIMULATE) != air.getAmount()
                || water.fill(wet, IFluidHandler.FluidAction.SIMULATE) != wet.getAmount()) return false;
        if (commit) {
            battery.receiveEnergy(power, false);
            oxygen.fill(air, IFluidHandler.FluidAction.EXECUTE);
            water.fill(wet, IFluidHandler.FluidAction.EXECUTE);
            setChanged();
        }
        return true;
    }

    private BlockPos missingPylon(ServerLevel level) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var pos = worldPosition.relative(side, kind().radius - 2);
            if (!level.hasChunkAt(pos) || !level.getBlockState(pos).is(HabitatBlocks.PYLON.get())) return pos;
        }
        return null;
    }

    void support(HabitatController peer) {
        if (peer == this || peer.kind() == Kind.DISTRICT || !peer.enabled || !owner.equals(peer.owner)) return;
        int grant = Math.min(peer.kind().power * 2, battery.getEnergyStored() - kind().power * 10);
        if (grant > 0 && peer.storedPower() < peer.kind().power * 4)
            battery.extractEnergy(peer.battery.receiveEnergy(grant, false), false);
        transfer(oxygen, peer.oxygen, kind().air * 15, peer.kind().air * 3);
        if (peer.irrigation || peer.electrolysis) transfer(water, peer.water, kind().water * 15, peer.kind().water * 3);
    }

    private static void transfer(FluidTank from, FluidTank to, int keep, int limit) {
        int grant = Math.min(limit, from.getFluidAmount() - keep);
        if (grant <= 0 || to.getFluidAmount() >= limit * 2) return;
        var offered = from.drain(grant, IFluidHandler.FluidAction.SIMULATE);
        from.drain(to.fill(offered, IFluidHandler.FluidAction.EXECUTE), IFluidHandler.FluidAction.EXECUTE);
    }

    private static boolean isOxygen(FluidStack stack) {
        var key = ForgeRegistries.FLUIDS.getKey(stack.getFluid());
        return GT_OXYGEN.equals(key) || GCYR_OXYGEN.equals(key) || AD_ASTRA_OXYGEN.equals(key);
    }

    private static boolean isWater(FluidStack stack) {
        return stack.getFluid() == net.minecraft.world.level.material.Fluids.WATER
                || GT_WATER.equals(ForgeRegistries.FLUIDS.getKey(stack.getFluid()));
    }

    private IEnergyStorage inputBattery() {
        return new IEnergyStorage() {
            @Override public int receiveEnergy(int amount, boolean simulate) { return battery.receiveEnergy(Math.max(0, amount), simulate); }
            @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
            @Override public int getEnergyStored() { return battery.getEnergyStored(); }
            @Override public int getMaxEnergyStored() { return battery.getMaxEnergyStored(); }
            @Override public boolean canExtract() { return false; }
            @Override public boolean canReceive() { return true; }
        };
    }

    private IFluidHandler inputTanks() {
        return new IFluidHandler() {
            @Override public int getTanks() { return 2; }
            @Override public FluidStack getFluidInTank(int tank) { return tank == 0 ? oxygen.getFluid().copy() : tank == 1 ? water.getFluid().copy() : FluidStack.EMPTY; }
            @Override public int getTankCapacity(int tank) { return tank == 0 || tank == 1 ? FLUID_CAPACITY : 0; }
            @Override public boolean isFluidValid(int tank, FluidStack stack) { return tank == 0 ? isOxygen(stack) : tank == 1 && isWater(stack); }
            @Override public int fill(FluidStack stack, FluidAction action) {
                return isOxygen(stack) ? oxygen.fill(stack, action) : isWater(stack) ? water.fill(stack, action) : 0;
            }
            @Override public FluidStack drain(FluidStack stack, FluidAction action) { return FluidStack.EMPTY; }
            @Override public FluidStack drain(int amount, FluidAction action) { return FluidStack.EMPTY; }
        };
    }

    @Override public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
        if (cap == ForgeCapabilities.ENERGY) return energyView.cast();
        if (cap == ForgeCapabilities.FLUID_HANDLER) return fluidView.cast();
        if (ModList.get().isLoaded("gtceu") && HabitatGtPower.matches(cap)) return gregPower.cast();
        return super.getCapability(cap, side);
    }

    private LazyOptional<?> gregInput() {
        return ModList.get().isLoaded("gtceu") ? HabitatGtPower.create(this, battery, kind().voltage) : LazyOptional.empty();
    }

    @Override public void invalidateCaps() {
        super.invalidateCaps();
        energyView.invalidate();
        fluidView.invalidate();
        gregPower.invalidate();
    }
    @Override public void reviveCaps() {
        super.reviveCaps();
        energyView = LazyOptional.of(this::inputBattery);
        fluidView = LazyOptional.of(this::inputTanks);
        gregPower = gregInput();
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            Habitats.attach(server, this);
            HabitatRooms.attach(server, this);
            pendingRoom = false;
        }
    }
    @Override public void onChunkUnloaded() {
        if (level instanceof ServerLevel server) {
            Habitats.detach(server, this);
            HabitatRooms.detach(server, this);
        }
        super.onChunkUnloaded();
    }
    @Override public void setRemoved() {
        if (level instanceof ServerLevel server) {
            Habitats.detach(server, this);
            HabitatRooms.detach(server, this);
        }
        super.setRemoved();
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.hasUUID("Region")) id = tag.getUUID("Region");
        if (tag.hasUUID("Owner")) {
            var restored = tag.getUUID("Owner");
            pendingRoom |= !restored.equals(owner);
            owner = restored;
        }
        enabled = !tag.contains("Enabled") || tag.getBoolean("Enabled");
        irrigation = !tag.contains("Irrigation") || tag.getBoolean("Irrigation");
        shareReserve = tag.getBoolean("ShareReserve");
        electrolysis = tag.getBoolean("Electrolysis");
        pressure = Mth.clamp(tag.getInt("Pressure"), 0, 95);
        if (tag.contains("Temperature")) temperature = Mth.clamp(tag.getInt("Temperature"), -273, 3000);
        moisture = Mth.clamp(tag.getInt("Moisture"), 0, 100);
        humid = moisture >= 40;
        battery.deserializeNBT(net.minecraft.nbt.IntTag.valueOf(Mth.clamp(tag.getInt("Energy"), 0, ENERGY_CAPACITY)));
        oxygen.readFromNBT(tag.getCompound("Oxygen"));
        water.readFromNBT(tag.getCompound("Water"));
        legacy = !tag.contains("RoomManaged") && tag.getLongArray("SealedVolume").length > 0;
        vent = tag.getBoolean("Vent");
        exchange = tag.getBoolean("Exchange");
    }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putUUID("Region", id);
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putBoolean("Enabled", enabled);
        tag.putBoolean("Irrigation", irrigation);
        tag.putBoolean("ShareReserve", shareReserve);
        tag.putBoolean("Electrolysis", electrolysis);
        tag.putInt("Pressure", pressure);
        tag.putInt("Temperature", temperature);
        tag.putInt("Moisture", moisture);
        tag.putInt("Energy", battery.getEnergyStored());
        tag.put("Oxygen", oxygen.writeToNBT(new CompoundTag()));
        tag.put("Water", water.writeToNBT(new CompoundTag()));
        if (kind().needsSeal()) {
            tag.putBoolean("RoomManaged", true);
            tag.putBoolean("Vent", vent);
            tag.putBoolean("Exchange", exchange);
        }
    }
}
