package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import static cn.minerealms.ImmersiveAstra.launch.gt.ServiceHatches.Role.POWER_IN;

public final class ReturnDockMachine extends MultiblockControllerMachine implements IDisplayUIMachine {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(ReturnDockMachine.class, MANAGED_FIELD_HOLDER);
    private static final Map<Level, Set<ReturnDockMachine>> VISIBLE = new WeakHashMap<>();
    @DescSynced private boolean renderFormed;
    @DescSynced private boolean hasUnloadPower;
    private TickableSubscription recovery;
    private final boolean heavy;

    public ReturnDockMachine(IMachineBlockEntity holder, boolean heavy) {
        super(holder);
        this.heavy = heavy;
    }

    public boolean heavy() { return heavy; }

    private long unloadEu() { return heavy ? 32_768 : ReturnDock.UNLOAD_EU; }

    public BlockPos landing() {
        return heavy ? getPos().relative(getFrontFacing().getOpposite(), 7) : ReturnDock.landing(getPos(), getFrontFacing());
    }

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }

    public boolean renderFormed() { return renderFormed; }

    public static List<ReturnDockMachine> loadedClient(Level level) {
        return List.copyOf(VISIBLE.getOrDefault(level, Set.of()));
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (getLevel() instanceof ServerLevel && recovery == null) {
            recovery = subscribeServerTick(this::unload);
        } else if (getLevel().isClientSide) {
            VISIBLE.computeIfAbsent(getLevel(), ignored -> new HashSet<>()).add(this);
        }
    }

    @Override
    public void onUnload() {
        if (recovery != null) {
            recovery.unsubscribe();
            recovery = null;
        }
        if (getLevel().isClientSide) {
            var entries = VISIBLE.get(getLevel());
            if (entries != null) {
                entries.remove(this);
                if (entries.isEmpty()) VISIBLE.remove(getLevel());
            }
        }
        super.onUnload();
    }

    @Override
    public void onStructureFormed() {
        super.onStructureFormed();
        renderFormed = true;
    }

    @Override
    public void onStructureInvalid() {
        renderFormed = false;
        hasUnloadPower = false;
        super.onStructureInvalid();
    }

    private void unload() {
        if (!(getLevel() instanceof ServerLevel level) || !isFormed() || level.getGameTime() % 10 != 0) return;
        var server = level.getServer();
        for (var vehicle : level.getEntitiesOfClass(HvRocketEntity.class, new AABB(landing()).inflate(1, 2, 1),
                craft -> getPos().equals(craft.freightDock()) && craft.landedAtFreightDock())) {
            FreightData.get(server).unloadAtDock(server, vehicle);
        }
        hasUnloadPower = recoveryPower() != null;
    }

    private EnergyHatchPartMachine recoveryPower() {
        for (var part : getParts()) {
            if (part instanceof EnergyHatchPartMachine hatch
                    && POWER_IN.matches(hatch.getDefinition().getBlock(), heavy ? GTValues.IV : GTValues.HV)
                    && hatch.isWorkingEnabled() && hatch.energyContainer.getEnergyStored() >= unloadEu()) {
                return hatch;
            }
        }
        return null;
    }

    boolean payForUnload() {
        var hatch = recoveryPower();
        return isFormed() && hatch != null && hatch.energyContainer.removeEnergy(unloadEu()) == unloadEu();
    }

    @Override
    public void addDisplayText(List<Component> text) {
        var socket = ReturnDock.socket(getPos(), getFrontFacing());
        text.add(Component.translatable("immersiveastra.return_dock." +
                (!renderFormed ? "incomplete" : hasUnloadPower ? "ready" : "no_power")));
        text.add(Component.translatable("immersiveastra.return_dock.socket", socket.getX(), socket.getY(), socket.getZ()));
        text.add(Component.translatable("immersiveastra.return_dock.power", unloadEu()));
    }
}
