package cn.minerealms.ImmersiveAstra.telemetry;

import com.gregtechceu.gtceu.api.machine.trait.NotifiableComputationContainer;
import com.gregtechceu.gtceu.common.machine.multiblock.part.OpticalComputationHatchMachine;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.api.capability.IDataAccessHatch;
import com.gregtechceu.gtceu.api.multiblock.BlockPattern;
import com.gregtechceu.gtceu.api.GTValues;
import net.minecraft.core.BlockPos;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import cn.minerealms.ImmersiveAstra.platform.neo.CelestialService;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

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
    @DescSynced private boolean modelFormed;
    private final Map<Integer, BlockPattern> patterns = new java.util.concurrent.ConcurrentHashMap<>();
    @DescSynced private boolean clear;
    @Persisted private double solarCarry;
    @DescSynced private double availableWatts;
    @Persisted @DescSynced private long generated;
    @Persisted boolean shared;
    @Persisted String identity = java.util.UUID.randomUUID().toString();
    final boolean solar;
    @DescSynced private boolean powered;
    private TickableSubscription subscription;

    public TelemetryCenterMachine(IMachineBlockEntity holder) { this(holder, false); }

    TelemetryCenterMachine(IMachineBlockEntity holder, boolean solar) {
        super(holder);
        this.solar = solar;
    }

    public boolean modularCore() { return getDefinition() == TelemetrySystems.compact; }
    public int workflowTier() { return tier; }
    private int selectedTier() {
        var level = getLevel();
        if (level != null) {
            var marker = level.getBlockState(getPos().relative(getFrontFacing().getClockWise()));
            for (int t = GTValues.IV; t <= GTValues.UHV; t++) {
                var hull = TelemetrySystems.PROCESSORS.get(t - GTValues.IV);
                if (marker.is(hull.get()) && com.gregtechceu.gtceu.data.machine.GTMachines.ENERGY_INPUT_HATCH[t] != null) return t;
            }
        }
        return GTValues.EV;
    }

    @Override public BlockPattern getPattern() {
        if (solar) return super.getPattern();
        int selected = selectedTier();
        return patterns.computeIfAbsent(selected, t -> TelemetrySystems.pattern(getDefinition(), modularCore(), t));
    }

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    public boolean renderFormed() { return !solar && modelFormed; }
    public boolean powered() { return powered; }

    public static boolean freightAccess(net.minecraft.server.level.ServerPlayer player, BlockPos console) {
        if (console.distSqr(player.blockPosition()) > 64) return false;
        var level = player.serverLevel();
        var ledger = TelemetryAssets.get(player.server);
        for (var center : loaded(level)) {
            if (center.solar || center.modularCore() || !center.powered() || !TelemetryAssets.mayView(ledger.at(center.address()), player.getUUID())) continue;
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
        if (getLevel() != null) synchronized (LOADED) {
            LOADED.computeIfAbsent(getLevel(), ignored -> new ArrayList<>()).add(this);
        }
        if (getLevel() instanceof ServerLevel && subscription == null) subscription = subscribeServerTick(this::runCenter);
    }

    @Override public void onUnload() {
        powered = false;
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
        if (!solar) tier = selectedTier();
        modelFormed = true;
        availableWatts=0;
    }

    @Override public void onStructureInvalid() {
        availableWatts=0;
        powered = false;
        modelFormed = false;
        super.onStructureInvalid();
    }

    @Override public void onPartUnload() {
        if (isFormed()) onStructureInvalid();
        super.onPartUnload();
    }

    private void runCenter() {
        if (!(getLevel() instanceof ServerLevel level)) return;
        if (solar) { generate(level); return; }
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
        if (isFormed() && level.getGameTime() % 20 == 0) TelemetryAssets.get(level.getServer()).ensure(this);
    }

    public boolean localComputation() {
        if (!isFormed() || tier != GTValues.LuV) return false;
        var front = getFrontFacing();
        var bay = modularCore() ? getPos().relative(front.getOpposite(), 2).relative(front.getClockWise())
                : getPos().relative(front.getClockWise(), 11);
        return getLevel().getBlockState(bay).is(TelemetrySystems.LOCAL_COMPUTER.get());
    }

    public boolean hasTargetResearch() {
        if (!isFormed() || tier < GTValues.LuV) return false;
        var recipes = GTRecipeTypes.ASSEMBLY_LINE_RECIPES
                .getDataStickEntry(TelemetrySystems.targetResearchId(tier));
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

    private void generate(ServerLevel level) {
        if (!isFormed()) return;
        if (level.getGameTime() % 20 == 0) {
            clear = true;
            var front = getFrontFacing();
            for (int x = -3; x <= 3 && clear; x++) {
                for (int z = 1; z <= 7; z++) {
                    var panel = getPos().relative(front.getClockWise(), x).relative(front.getOpposite(), z).above();
                    if (!CelestialService.exposed(level,panel)) {
                        clear = false;
                        break;
                    }
                }
            }
            double watts = clear ? CelestialService.photovoltaicPower(level.dimension().location(), 49, .2) : 0;
            if (watts > 0) watts *= cn.minerealms.ImmersiveAstra.environment.weather.PlanetWeather.transmission(level,
                    getPos().relative(front.getOpposite(),4).above());
            long stored=-1;
            for (var part:getParts()) if(part instanceof EnergyHatchPartMachine hatch && hatch.isWorkingEnabled()) {
                stored=hatch.energyContainer.getEnergyStored();
                break;
            }
            availableWatts = cn.minerealms.ImmersiveAstra.environment.industry.Industry.solar(level,
                    getPos().relative(front.getOpposite(),4).above(),getOwnerUUID(),Double.isFinite(watts)?Math.max(0,watts):0,stored);
        }
        if (availableWatts <= 0) return;
        var credit=cn.minerealms.ImmersiveAstra.core.celestial.SolarPower.credit(availableWatts,1,solarCarry);
        solarCarry=credit.remainder();
        if (credit.whole()==0) return;
        for (var part : getParts()) {
            if (part instanceof EnergyHatchPartMachine hatch && hatch.isWorkingEnabled()) {
                long accepted = hatch.energyContainer.addEnergy(credit.whole());
                if (accepted > 0) {
                    generated += accepted;
                    markDirty();
                }
                break;
            }
        }
    }

    static Component message(String id, Object... values) {
        return Component.translatable("astra.telemetry." + id, values);
    }

    boolean allows(java.util.UUID viewer) {
        var owner = getOwnerUUID();
        return viewer != null && owner != null && (owner.equals(viewer) || shared && TelemetryTeams.sameTeam(viewer, owner));
    }

    @Override public void addDisplayText(List<Component> text) {
        if (!isFormed()) text.add(message("incomplete"));
        else if (!solar) text.add(message(serviceStatus()));
        else {
            text.add(message(!clear ? "obstructed" : availableWatts <= 0 ? "dark" : "generating", String.format(java.util.Locale.ROOT,"%.3f", Math.min(480,availableWatts/20))));
            text.add(message("generated", generated));
        }
    }
}
