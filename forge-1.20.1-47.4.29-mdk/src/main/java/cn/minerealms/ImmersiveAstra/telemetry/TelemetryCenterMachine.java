package cn.minerealms.ImmersiveAstra.telemetry;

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
    private static final int DRAW = 192;
    @DescSynced private boolean modelFormed;
    @DescSynced private boolean powered;
    private TickableSubscription subscription;

    public TelemetryCenterMachine(IMachineBlockEntity holder) { super(holder); }
    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    public boolean renderFormed() { return modelFormed; }
    public boolean powered() { return powered; }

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
        if (isFormed() && level.getGameTime() % 20 == 0) TelemetryScreenNetwork.publish(level, this);
    }

    TelemetryAssets.Address address() { return TelemetryAssets.Address.at((ServerLevel)getLevel(), getPos()); }

    @Override public void addDisplayText(List<Component> text) {
        text.add(TelemetryAssets.status("title"));
        text.add(TelemetryAssets.status(!isFormed() ? "incomplete" : powered ? "online" : "unpowered"));
    }

    @Override public ModularUI createUI(Player player) {
        return TelemetryDashboard.open(player, this, () -> address(), true);
    }
}
