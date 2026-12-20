package cn.minerealms.ImmersiveAstra.elevator;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/** A separately formed industrial bay, with GT-owned recipe buffers and progress. */
public final class HeavyElevatorModuleMachine extends WorkableElectricMultiblockMachine {
    @Override public void onLoad() { super.onLoad(); ElevatorSystems.track(this); }
    private final HeavyElevatorModules.Bay bay;

    HeavyElevatorModuleMachine(IMachineBlockEntity holder, HeavyElevatorModules.Bay bay) {
        super(holder);
        this.bay = bay;
    }

    HeavyElevatorModules.Bay bay() { return bay; }

    @Override
    public boolean beforeWorking(GTRecipe recipe) {
        return attachedToActiveOrbit() && super.beforeWorking(recipe);
    }

    boolean attachedToActiveOrbit() {
        return getLevel() instanceof ServerLevel level && ElevatorSystems.connected(level, getPos(), bay.heavy);
    }

    static final class Drive extends MultiblockControllerMachine implements IDisplayUIMachine {
        @Override public void onLoad() { super.onLoad(); ElevatorSystems.track(this); }
        @Override public void asyncCheckPattern(long period) { ElevatorFormation.schedule(this,period); }

        private record Debit(IEnergyContainer buffer, long energy) {}

        private final int stage;

        Drive(IMachineBlockEntity holder, int stage) {
            super(holder);
            this.stage = stage;
        }

        int stage() {
            return stage;
        }

        private List<IEnergyContainer> inputBuffers() {
            List<IEnergyContainer> buffers = new ArrayList<>();
            for (var part : getParts()) {
                if (part instanceof EnergyHatchPartMachine hatch && hatch.isWorkingEnabled()
                        && hatch.energyContainer.getInputVoltage() >= GTValues.V[GTValues.UHV]) {
                    buffers.add(hatch.energyContainer);
                }
            }
            return buffers;
        }

        boolean powered() {
            return inputBuffers().stream().anyMatch(buffer -> buffer.getEnergyStored() > 0);
        }

        boolean canDraw(long energy) {
            for (var buffer : inputBuffers()) {
                energy -= Math.min(energy, buffer.getEnergyStored());
                if (energy == 0) return true;
            }
            return false;
        }

        long storedEnergy() {
            return inputBuffers().stream().mapToLong(IEnergyContainer::getEnergyStored).sum();
        }

        long recoverEnergy(long offered) {
            long remaining = offered;
            for (var buffer : inputBuffers()) {
                long space = Math.max(0,buffer.getEnergyCapacity()-buffer.getEnergyStored());
                remaining -= buffer.addEnergy(Math.min(remaining,space));
                if (remaining == 0) break;
            }
            return offered-remaining;
        }

        boolean draw(long requested) {
            if (requested < 0) return false;
            List<Debit> debits = new ArrayList<>();
            for (IEnergyContainer buffer : inputBuffers()) {
                long amount = Math.min(requested, buffer.getEnergyStored());
                if (amount > 0) debits.add(new Debit(buffer, amount));
                requested -= amount;
                if (requested == 0) break;
            }
            if (requested != 0) return false;

            for (int i = 0; i < debits.size(); i++) {
                Debit debit = debits.get(i);
                long taken = debit.buffer().removeEnergy(debit.energy());
                if (taken == debit.energy()) continue;
                // All participants are GT buffers being accessed on the server thread.
                if (taken > 0) debit.buffer().addEnergy(taken);
                for (int previous = 0; previous < i; previous++) {
                    Debit prior = debits.get(previous);
                    prior.buffer().addEnergy(prior.energy());
                }
                return false;
            }
            return true;
        }

        @Override
        public void addDisplayText(List<Component> text) {
            text.add(Component.translatable("immersiveastra.heavy_elevator.drive.stage", stage, stage * 2));
            text.add(Component.translatable(!isFormed() ? "gtceu.multiblock.invalid_structure"
                    : powered() ? "immersiveastra.heavy_elevator.drive.powered"
                    : "immersiveastra.heavy_elevator.drive.no_power"));
        }
    }
}
