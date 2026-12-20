package cn.minerealms.ImmersiveAstra.docking.gt;

import cn.minerealms.ImmersiveAstra.docking.DockContent;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.IMachineModifyDrops;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.UUID;

final class DockController extends WorkableElectricMultiblockMachine implements IMachineModifyDrops {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(DockController.class,
            WorkableElectricMultiblockMachine.MANAGED_FIELD_HOLDER);

    final int tier;
    final boolean ship;
    final DockGrid grid;
    long lastService = Long.MIN_VALUE;
    long lastCargo = Long.MIN_VALUE;
    @Persisted private UUID serial;
    @Persisted private BlockPos bindingPos;
    @Persisted private String bindingWorld = "";
    @Persisted private long gridReserve;
    private TickableSubscription gridTick;

    DockController(IMachineBlockEntity holder, int tier, boolean ship) {
        super(holder);
        this.tier = tier;
        this.ship = ship;
        this.grid = ship ? new DockGrid() : null;
    }

    @Override public ManagedFieldHolder getFieldHolder() {
        return FIELDS;
    }

    UUID serial() {
        if (serial == null && getLevel() instanceof ServerLevel) {
            serial = UUID.randomUUID();
            markDirty();
        }
        return serial;
    }

    boolean bound() {
        return bindingPos != null || !bindingWorld.isEmpty();
    }

    boolean usableHere() {
        return !bound() || getLevel() instanceof ServerLevel level
                && getPos().equals(bindingPos) && level.dimension().location().toString().equals(bindingWorld);
    }

    UUID boundSerial() {
        return bound() && usableHere() ? serial : null;
    }

    boolean bind(UUID id) {
        if (id == null || !(getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()) return false;
        if (bound()) return id.equals(boundSerial());
        if (serial != null && !serial.equals(id)) return false;
        serial = id;
        bindingPos = getPos().immutable();
        bindingWorld = level.dimension().location().toString();
        markDirty();
        return true;
    }

    @Override public void onDrops(List<ItemStack> drops) {
        if (!bound()) return;
        var original = getDefinition().asStack().getItem();
        var spent = DockContent.item("vessel_spent_pair");
        for (int i = 0; i < drops.size(); i++) {
            ItemStack stack = drops.get(i);
            if (stack.is(original)) drops.set(i, new ItemStack(spent, stack.getCount()));
        }
    }

    @Override public void onLoad() {
        super.onLoad();
        if (ship && getLevel() instanceof ServerLevel && gridTick == null) {
            gridTick = subscribeServerTick(this::powerGrid);
        }
    }

    @Override public void onUnload() {
        if (gridTick != null) {
            gridTick.unsubscribe();
            gridTick = null;
        }
        super.onUnload();
    }

    private long gridCapacity() {
        // Ninety seconds at the standard two-amp berth rating.
        return GTValues.V[GTValues.IV + tier - 1] * 3600;
    }

    long gridRoom() {
        return Math.max(0, gridCapacity() - gridReserve);
    }

    long acceptShore(long amount) {
        long accepted = Math.min(amount, gridRoom());
        if (accepted > 0) {
            gridReserve += accepted;
            markDirty();
        }
        return accepted;
    }

    long gridStored() {
        return gridReserve;
    }

    long spendGrid(long amount) {
        long removed = Math.min(amount, gridReserve);
        if (removed > 0) {
            gridReserve -= removed;
            markDirty();
        }
        return removed;
    }

    private void powerGrid() {
        if (gridReserve <= 0 || !(getLevel() instanceof ServerLevel level)
                || !cn.minerealms.ImmersiveAstra.belt.vessel.VesselDocks.gridEnabled(level,getPos(),boundSerial())
                || !isFormed() || getMultiblockState().hasError()
                || !getRecipeLogic().isWorkingEnabled()
                || !(DockMachines.part(this, "energy") instanceof EnergyHatchPartMachine hatch)
                || !hatch.isWorkingEnabled() || hatch.getControllers().size() != 1
                || !hatch.getControllers().contains(this)) return;
        var energy = hatch.energyContainer;
        long amps = energy.getOutputAmperage();
        long rate = energy.getOutputVoltage() * (amps - grid.frameAmps(amps));
        long moved = energy.addEnergy(Math.min(gridReserve, Math.min(rate, energy.getEnergyCanBeInserted())));
        if (moved > 0) {
            gridReserve -= moved;
            markDirty();
        }
    }

    @Override protected RecipeLogic createRecipeLogic(Object... args) {
        // Berth ownership and one-time construction are committed by the vessel ledger.
        return new RecipeLogic(this) {
            @Override public void findAndHandleRecipe() {}
        };
    }

    @Override public void addDisplayText(List<Component> text) {
        super.addDisplayText(text);
        if (getLevel() instanceof ServerLevel && !usableHere()) {
            text.add(Component.translatable("ia.docking.gt.offline"));
        } else if (!ship) {
            text.add(Component.translatable("ia.docking.gt.port_help"));
        } else if (getLevel() instanceof ServerLevel && isFormed()
                && DockMachines.part(this, "energy") instanceof EnergyHatchPartMachine hatch) {
            var energy = hatch.energyContainer;
            text.add(Component.translatable("ia.docking.gt.shore_data", gridReserve + energy.getEnergyStored(),
                    gridCapacity() + energy.getEnergyCapacity()));
        }
    }
}
