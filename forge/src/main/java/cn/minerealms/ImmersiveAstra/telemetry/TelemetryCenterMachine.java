package cn.minerealms.ImmersiveAstra.telemetry;

import com.gregtechceu.gtceu.api.machine.trait.NotifiableComputationContainer;
import com.gregtechceu.gtceu.common.machine.multiblock.part.OpticalComputationHatchMachine;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.api.capability.IDataAccessHatch;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class TelemetryCenterMachine extends MultiblockControllerMachine implements IDisplayUIMachine {
    private static final ManagedFieldHolder FIELDS =
            new ManagedFieldHolder(TelemetryCenterMachine.class, MANAGED_FIELD_HOLDER);
    private static final Map<Level, List<TelemetryCenterMachine>> LOADED = new WeakHashMap<>();
    @DescSynced private int tier = GTValues.EV;
    private final Map<Integer, BlockPattern> patterns = new java.util.concurrent.ConcurrentHashMap<>();
    @DescSynced private boolean modelFormed;
    @DescSynced private boolean powered;
    private TickableSubscription subscription;

    public TelemetryCenterMachine(IMachineBlockEntity holder) { super(holder); }
    public boolean modularCore() { return getDefinition() == TelemetryCenter.compact; }
    public int workflowTier() { return tier; }
    private int selectedTier() {
        var level = getLevel();
        if (level != null) {
            var marker = level.getBlockState(getPos().relative(getFrontFacing().getClockWise()));
            for (int t = GTValues.IV; t <= GTValues.UHV; t++) {
                var hull = TelemetryCenter.PROCESSORS.get(t - GTValues.IV);
                if (marker.is(hull.get())) return t;
            }
        }
        return GTValues.EV;
    }

    @Override public BlockPattern getPattern() {
        int selected = selectedTier();
        return patterns.computeIfAbsent(selected, t -> TelemetryCenter.pattern(getDefinition(), modularCore(), t));
    }

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    public boolean renderFormed() { return modelFormed; }
    public boolean powered() { return powered; }

    public static boolean freightAccess(net.minecraft.server.level.ServerPlayer player, BlockPos console) {
        if (console.distSqr(player.blockPosition()) > 64) return false;
        var level = player.serverLevel();
        var ledger = TelemetryAssets.get(player.server);
        for (var center : loaded(level)) {
            if (center.modularCore() || !center.powered() || !TelemetryAssets.mayView(ledger.at(center.address()), player.getUUID())) continue;
            var facing = center.getFrontFacing();
            var delta = console.subtract(TelemetryLayout.origin(center.getPos(), facing));
            var right = facing.getClockWise();
            var back = facing.getOpposite();
            int x = delta.getX() * right.getStepX() + delta.getZ() * right.getStepZ();
            int z = delta.getX() * back.getStepX() + delta.getZ() * back.getStepZ();
            if (x >= -13 && x <= -5 && z == 23 && delta.getY() >= 1 && delta.getY() <= 3) return true;
        }
        return false;
    }

    public static List<TelemetryCenterMachine> loaded(Level level) {
        synchronized (LOADED) {
            return List.copyOf(LOADED.getOrDefault(level, Collections.emptyList()));
        }
    }

    @Override public void onLoad() {
        super.onLoad();
        synchronized (LOADED) {
            LOADED.computeIfAbsent(getLevel(), ignored -> new ArrayList<>()).add(this);
        }
        if (getLevel() instanceof ServerLevel && subscription == null) subscription = subscribeServerTick(this::runCenter);
    }

    @Override public void onUnload() {
        synchronized (LOADED) {
            var centers = LOADED.get(getLevel());
            if (centers != null) {
                centers.remove(this);
                if (centers.isEmpty()) LOADED.remove(getLevel());
            }
        }
        if (subscription != null) {
            subscription.unsubscribe();
            subscription = null;
        }
        super.onUnload();
    }

    @Override public void onStructureFormed() {
        super.onStructureFormed();
        tier = selectedTier();
        modelFormed = true;
    }

    @Override public void onStructureInvalid() {
        modelFormed = powered = false;
        super.onStructureInvalid();
    }

    @Override public void onPartUnload() {
        if (isFormed()) onStructureInvalid();
        super.onPartUnload();
    }

    private void runCenter() {
        if (!(getLevel() instanceof ServerLevel level)) return;
        int draw = switch (tier - GTValues.EV) {
            case 0 -> 192;
            case 1 -> 480;
            case 2 -> 1920;
            case 3 -> 7680;
            case 4 -> 30720;
            default -> 122880;
        };
        boolean local = localComputation();
        if (local) draw += 8192;
        int compute = 0;
        if (tier >= GTValues.ZPM) compute = 48 << (tier - GTValues.ZPM);
        else if (tier == GTValues.LuV && !local) compute = 16;
        boolean hasPower = false;
        if (isFormed() && (tier < GTValues.LuV || hasTargetResearch())) {
            for (var part : getParts()) {
                if (part instanceof EnergyHatchPartMachine hatch && hatch.isWorkingEnabled()
                        && hatch.energyContainer.getEnergyStored() >= draw
                        && receiveComputation(compute) && hatch.energyContainer.removeEnergy(draw) == draw) {
                    hasPower = true;
                    break;
                }
            }
        }
        powered = hasPower;
        if (isFormed() && level.getGameTime() % 20 == 0) TelemetryScreenNetwork.publish(level, this);
    }

    public boolean localComputation() {
        if (!isFormed() || tier != GTValues.LuV) return false;
        var front = getFrontFacing();
        var bay = modularCore() ? getPos().relative(front.getOpposite(), 2).relative(front.getClockWise())
                : getPos().relative(front.getClockWise(), 11);
        return getLevel().getBlockState(bay).is(TelemetryCenter.LOCAL_COMPUTER.get());
    }

    public boolean hasTargetResearch() {
        if (!isFormed() || tier < GTValues.LuV) return false;
        var recipes = GTRecipeTypes.ASSEMBLY_LINE_RECIPES
                .getDataStickEntry(TelemetryCenter.targetResearchId(tier));
        if (recipes == null || recipes.isEmpty()) return false;
        for (var part : getParts()) {
            if (part instanceof IDataAccessHatch data
                    && recipes.stream().anyMatch(data::isRecipeAvailable)) return true;
        }
        return false;
    }

    private boolean receiveComputation(int required) {
        if (required == 0) return true;
        for (var part : getParts()) {
            if (part instanceof OpticalComputationHatchMachine optical) {
                for (var trait : optical.getTraits()) {
                    if (trait instanceof NotifiableComputationContainer input
                            && input.requestCWUt(required, true) >= required) return input.requestCWUt(required, false) >= required;
                }
            }
        }
        return false;
    }

    public boolean canDesign(net.minecraft.server.level.ServerPlayer player) {
        return getLevel() == player.level() && getPos().closerToCenterThan(player.position(), 8)
                && isFormed() && powered() && TelemetryAssets.mayView(TelemetryAssets.get(player.server).at(address()), player.getUUID());
    }

    TelemetryAssets.Address address() { return TelemetryAssets.Address.at((ServerLevel)getLevel(), getPos()); }

    String serviceStatus() {
        if (!isFormed()) return "incomplete";
        if (powered) return "online";
        return tier >= GTValues.LuV && !hasTargetResearch() ? "research_required" : "unpowered";
    }

    @Override public void addDisplayText(List<Component> text) {
        text.add(TelemetryAssets.status("title"));
        text.add(TelemetryAssets.status(serviceStatus()));
    }

    @Override public ModularUI createUI(Player player) {
        return TelemetryDashboard.open(player, this, () -> address(), true);
    }
}
