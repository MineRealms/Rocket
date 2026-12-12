package cn.minerealms.ImmersiveAstra.orbitalmagic.astral;

import cn.minerealms.ImmersiveAstra.orbitalmagic.OrbitalMagic;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import java.util.UUID;

final class OrbitalObservation extends BlockEntity {
    private static final int CAPACITY = 4000;
    private static final int REQUIRED_EXPOSURE = 20;
    private static final int STARLIGHT_PER_SAMPLE = 50;
    private static final int EU_PER_SAMPLE = 8192;
    private static final double DARK_VISIBLE_FRACTION = .05;

    final FluidTank tank = new FluidTank(CAPACITY, fluid -> OrbitalAstral.STARLIGHT.equals(
            net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(fluid.getFluid()))) {
        @Override
        protected void onContentsChanged() {
            setChanged();
        }
    };

    private UUID observer;
    private UUID stationId;
    private ResourceLocation focus;
    private int exposure;
    private ItemStack result = ItemStack.EMPTY;
    private long lastProcessedTick = Long.MIN_VALUE;
    private String status = "waiting";

    OrbitalObservation(BlockPos position, BlockState state) {
        super(OrbitalAstral.OBSERVATION.get(), position, state);
    }

    static void tick(Level level, BlockPos position, BlockState state, OrbitalObservation observation) {
        if (!(level instanceof ServerLevel server)) return;
        long tick = server.getGameTime();
        if (observation.observer == null || tick % 20 != 0 || observation.lastProcessedTick == tick) return;
        observation.lastProcessedTick = tick;
        observation.sample(server);
    }

    void use(ServerPlayer player, InteractionHand hand, boolean container) {
        if (!OrbitalAstral.available()) {
            tell(player, "disabled");
            return;
        }
        var station = OrbitalMagic.station(player.serverLevel(), worldPosition);
        if (station == null) {
            tell(player, "station");
            return;
        }
        if (!station.owns(player.getUUID())) {
            tell(player, "owner");
            return;
        }
        if (container) {
            if (FluidUtil.interactWithFluidHandler(player, hand, tank)) tell(player, "tank", tank.getFluidAmount(), CAPACITY);
            else tell(player, "fluid");
            return;
        }
        if (!result.isEmpty()) {
            if (!player.addItem(result.copy())) {
                tell(player, "inventory");
                return;
            }
            result = ItemStack.EMPTY;
            setChanged();
            setActive(player.serverLevel(), false);
            tell(player, "collected");
            return;
        }
        if (!player.isShiftKeyDown()) {
            if (observer == null) tell(player, "idle", tank.getFluidAmount(), CAPACITY);
            else tell(player, "status", exposure, REQUIRED_EXPOSURE, text(status), tank.getFluidAmount());
            return;
        }
        if (observer != null) {
            clearRun();
            setActive(player.serverLevel(), false);
            tell(player, "cancelled");
            return;
        }
        var collector = worldPosition.above();
        var installed = OrbitalAstral.installedFocus(player.serverLevel(), collector);
        if (installed == null) {
            tell(player, "collector");
            return;
        }
        if (!apertureClear(player.serverLevel(), collector)) {
            tell(player, "blocked");
            return;
        }
        if (!OrbitalAstral.mayObserve(player, installed)) {
            tell(player, "research");
            return;
        }
        observer = player.getUUID();
        stationId = station.id;
        focus = installed;
        exposure = 0;
        status = "waiting";
        setChanged();
        tell(player, "start", OrbitalSpectrumItem.constellation(focus));
    }

    private void sample(ServerLevel server) {
        if (!OrbitalAstral.available()) {
            pause(server, "disabled");
            return;
        }
        var station = OrbitalMagic.station(server, worldPosition);
        if (station == null || !station.id.equals(stationId) || !station.owns(observer)) {
            pause(server, "station");
            return;
        }
        var collector = worldPosition.above();
        if (!focus.equals(OrbitalAstral.installedFocus(server, collector))) {
            pause(server, "collector");
            return;
        }
        if (!apertureClear(server, collector)) {
            pause(server, "blocked");
            return;
        }
        var view = cn.minerealms.ImmersiveAstra.station.StationService.view(station);
        if (view == null) {
            pause(server, "clock");
            return;
        }
        if (tank.getFluidAmount() < STARLIGHT_PER_SAMPLE || !tank.isFluidValid(tank.getFluid())) {
            pause(server, "fluid");
            return;
        }
        if (!OrbitalMagic.trySpend(server, station, EU_PER_SAMPLE)) {
            pause(server, "power");
            return;
        }

        tank.drain(STARLIGHT_PER_SAMPLE, IFluidHandler.FluidAction.EXECUTE);
        boolean dark = view.light().visibleFraction() <= DARK_VISIBLE_FRACTION;
        status = dark ? "dark" : "lit";
        exposure = Math.min(REQUIRED_EXPOSURE, exposure + (dark ? 2 : 1));
        if (exposure < REQUIRED_EXPOSURE) {
            setChanged();
            setActive(server, true);
            return;
        }

        result = OrbitalSpectrumItem.capture(observer, station.id, cn.minerealms.ImmersiveAstra.station.StationSystems.bodyAt(server,worldPosition), focus, view.light().seconds());
        OrbitalMagic.recordSpectrum(server, station, observer);
        var player = server.getServer().getPlayerList().getPlayer(observer);
        if (player != null) tell(player, "complete");
        clearRun();
        // The light remains on to mark a completed sample waiting for collection.
        setActive(server, true);
    }

    private static boolean apertureClear(ServerLevel level, BlockPos collector) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, collector.getX(), collector.getZ()) <= collector.getY() + 1;
    }

    private void pause(ServerLevel server, String reason) {
        status = reason;
        setActive(server, false);
    }

    private void clearRun() {
        observer = null;
        stationId = null;
        focus = null;
        exposure = 0;
        status = "waiting";
        setChanged();
    }

    private void setActive(ServerLevel level, boolean active) {
        var state = getBlockState();
        if (state.getValue(OrbitalObservatoryBlock.ACTIVE) != active)
            level.setBlock(worldPosition, state.setValue(OrbitalObservatoryBlock.ACTIVE, active), Block.UPDATE_ALL);
    }

    ItemStack takeDrop() {
        var drop = result;
        result = ItemStack.EMPTY;
        return drop;
    }

    private static Component text(String key, Object... arguments) {
        return Component.translatable("immersiveastra.orbital.astral." + key, arguments);
    }

    private static void tell(ServerPlayer player, String key, Object... arguments) {
        player.displayClientMessage(text(key, arguments), true);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.saveAdditional(tag,registries);
        if (observer != null) {
            tag.putUUID("Observer", observer);
            tag.putUUID("Station", stationId);
            tag.putString("Focus", focus.toString());
            tag.putInt("Exposure", exposure);
        }
        if (!tank.isEmpty()) tag.put("Starlight", tank.writeToNBT(registries,new CompoundTag()));
        if (!result.isEmpty()) tag.put("Spectrum", result.save(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(tag,registries);
        observer = null;
        stationId = null;
        focus = ResourceLocation.tryParse(tag.getString("Focus"));
        exposure = 0;
        status = "waiting";
        if (tag.hasUUID("Observer") && tag.hasUUID("Station") && focus != null) {
            observer = tag.getUUID("Observer");
            stationId = tag.getUUID("Station");
            exposure = Math.max(0, Math.min(REQUIRED_EXPOSURE - 1, tag.getInt("Exposure")));
        }
        if (tag.contains("Starlight", Tag.TAG_COMPOUND)) tank.readFromNBT(registries,tag.getCompound("Starlight"));
        else tank.setFluid(FluidStack.EMPTY);
        result = ItemStack.parseOptional(registries,tag.getCompound("Spectrum"));
        if (!result.isEmpty()) {
            observer = null;
            stationId = null;
            focus = null;
            exposure = 0;
        }
    }
}
