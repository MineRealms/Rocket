package cn.minerealms.ImmersiveAstra.telemetry;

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
    private static final int DRAW = 192;
    @DescSynced private boolean clear;
    @DescSynced private int output;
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

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    public boolean powered() { return powered; }

    public static List<TelemetryCenterMachine> loaded(Level level) {
        synchronized (LOADED) {
            return List.copyOf(LOADED.getOrDefault(level, Collections.emptyList()));
        }
    }

    @Override public void onLoad() {
        super.onLoad();
        if (getLevel() instanceof ServerLevel) synchronized (LOADED) {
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
        output = 0;
    }

    @Override public void onStructureInvalid() {
        output = 0;
        powered = false;
        super.onStructureInvalid();
    }

    @Override public void onPartUnload() {
        if (isFormed()) onStructureInvalid();
        super.onPartUnload();
    }

    private void runCenter() {
        if (!(getLevel() instanceof ServerLevel level)) return;
        if (solar) { generate(level); return; }
        boolean hasPower = false;
        if (isFormed()) {
            for (var part : getParts()) {
                if (part instanceof EnergyHatchPartMachine hatch && hatch.isWorkingEnabled()
                        && hatch.energyContainer.getEnergyStored() >= DRAW
                        && hatch.energyContainer.removeEnergy(DRAW) == DRAW) {
                    hasPower = true;
                    break;
                }
            }
        }
        powered = hasPower;
    }

    private void generate(ServerLevel level) {
        if (!isFormed()) return;
        if (level.getGameTime() % 20 == 0) {
            clear = true;
            var front = getFrontFacing();
            for (int x = -3; x <= 3 && clear; x++) {
                for (int z = 1; z <= 7; z++) {
                    var panel = getPos().relative(front.getClockWise(), x).relative(front.getOpposite(), z).above();
                    if (!level.isLoaded(panel) || !level.canSeeSky(panel)) {
                        clear = false;
                        break;
                    }
                }
            }
            double watts = clear ? CelestialService.photovoltaicPower(level.dimension().location(), 49, .2) : 0;
            output = Double.isFinite(watts) ? Math.clamp(Math.round(watts / 20), 0, 480) : 0;
        }
        if (output <= 0) return;
        for (var part : getParts()) {
            if (part instanceof EnergyHatchPartMachine hatch && hatch.isWorkingEnabled()) {
                long accepted = hatch.energyContainer.addEnergy(output);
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
        else if (!solar) text.add(message(powered ? "online" : "unpowered"));
        else {
            text.add(message(!clear ? "obstructed" : output == 0 ? "dark" : "generating", output));
            text.add(message("generated", generated));
        }
    }
}
