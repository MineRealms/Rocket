package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

final class WorkflowExtension extends MultiblockControllerMachine implements IDisplayUIMachine {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(WorkflowExtension.class, MANAGED_FIELD_HOLDER);
    private static final Map<ServerLevel, List<WorkflowExtension>> LOADED = new WeakHashMap<>();
    private final WorkflowFacilities.Kind kind;
    @Persisted private UUID center;
    @DescSynced private boolean powered;
    private TickableSubscription ticks;

    WorkflowExtension(IMachineBlockEntity holder, WorkflowFacilities.Kind kind) {
        super(holder);
        this.kind = kind;
    }

    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }

    @Override public void onLoad() {
        super.onLoad();
        if (getLevel() instanceof ServerLevel level) {
            LOADED.computeIfAbsent(level, ignored -> new ArrayList<>()).add(this);
            if (center != null) remember(level, center);
            ticks = subscribeServerTick(this::tick);
        }
    }

    @Override public void onUnload() {
        if (getLevel() instanceof ServerLevel level) {
            var entries = LOADED.get(level);
            if (entries != null) {
                entries.remove(this);
                if (entries.isEmpty()) LOADED.remove(level);
            }
        }
        if (ticks != null) ticks.unsubscribe();
        ticks = null;
        powered = false;
        super.onUnload();
    }

    @Override public void onStructureInvalid() {
        powered = false;
        super.onStructureInvalid();
    }

    private void tick() {
        powered = false;
        if (center == null || !isFormed()) return;
        for (var part : getParts()) {
            if (part instanceof EnergyHatchPartMachine input && input.isWorkingEnabled()
                    && input.energyContainer.getEnergyStored() >= kind.draw
                    && input.energyContainer.removeEnergy(kind.draw) == kind.draw) {
                powered = true;
                return;
            }
        }
    }

    boolean bind(ServerLevel level, TelemetryAssets.Registered target, UUID actor) {
        var registration = TelemetryAssets.get(level.getServer()).registered(level, getPos());
        boolean owned = registration != null ? actor.equals(registration.owner())
                : actor.equals(getOwnerUUID()) || target.id().equals(center);
        if (!owned || !target.owner().equals(actor) || !target.dimension().equals(level.dimension())
                || target.pos().distSqr(getPos()) > 96 * 96 || !isFormed()
                || center != null && !center.equals(target.id())) return false;
        if (!remember(level, target.id())) return false;
        center = target.id();
        onChanged();
        return true;
    }

    boolean detach(ServerLevel level, UUID actor) {
        if (center == null) return false;
        var ledger = TelemetryAssets.get(level.getServer());
        var registration = ledger.registered(level, getPos());
        var core = ledger.registered(center);
        if (registration != null ? !actor.equals(registration.owner())
                : !actor.equals(getOwnerUUID()) && (core == null || !actor.equals(core.owner()))) return false;
        WorkflowStore.get(level.getServer()).unbind(center, endpointId(level));
        center = null;
        powered = false;
        onChanged();
        return true;
    }

    boolean boundTo(UUID core) { return core.equals(center); }

    String debugKind() { return kind.id; }

    boolean operational() { return isFormed() && powered; }

    private boolean remember(ServerLevel level, UUID core) {
        return WorkflowStore.get(level.getServer()).bind(core, endpointId(level), level, getPos());
    }

    private UUID endpointId(ServerLevel level) {
        return UUID.nameUUIDFromBytes((level.dimension().location() + ":" + getPos().asLong())
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    static EnumSet<WorkflowFacilities.Kind> online(ServerLevel level, UUID center) {
        var found = EnumSet.noneOf(WorkflowFacilities.Kind.class);
        for (var extension : LOADED.getOrDefault(level, List.of())) {
            if (center.equals(extension.center) && extension.isFormed() && extension.powered) found.add(extension.kind);
        }
        return found;
    }

    @Override public void addDisplayText(List<Component> text) {
        text.add(Component.translatable("immersiveastra.workflow.extension.draw", kind.draw));
        text.add(Component.translatable("immersiveastra.workflow.extension." + (!isFormed() ? "unformed"
                : center == null ? "unlinked" : powered ? "online" : "unpowered")));
    }
}
