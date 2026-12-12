package cn.minerealms.ImmersiveAstra.launch;

import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
import cn.minerealms.ImmersiveAstra.lunar.LunarResearchData;
import cn.minerealms.ImmersiveAstra.lunar.LunarSystems;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.common.machine.multiblock.part.*;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

import java.util.List;

public final class ResearchMachine extends MultiblockControllerMachine implements IDisplayUIMachine {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(ResearchMachine.class, MANAGED_FIELD_HOLDER);
    private final boolean test;
    private TickableSubscription tick;
    @Persisted @DescSynced private int job;
    @Persisted @DescSynced private int progress;
    @DescSynced private String status = "idle";

    ResearchMachine(IMachineBlockEntity holder, boolean test) {
        super(holder);
        this.test = test;
    }
    @Override public ManagedFieldHolder getFieldHolder() { return FIELDS; }
    @Override public void onLoad() {
        super.onLoad();
        if (getLevel() instanceof ServerLevel && tick == null) tick = subscribeServerTick(this::run);
    }
    @Override public void onUnload() {
        if (tick != null) { tick.unsubscribe(); tick = null; }
        super.onUnload();
    }
    @Override public void onPartUnload() {
        if (isFormed()) onStructureInvalid();
        super.onPartUnload();
    }

    private MetaMachine at(int x) {
        var pos = getPos().relative(getFrontFacing().getClockWise(), x);
        return getLevel().isLoaded(pos) ? MetaMachine.getMachine(getLevel(), pos) : null;
    }

    private static int find(NotifiableItemStackHandler items, net.minecraft.world.item.Item target) {
        for (int i = 0; i < items.getSlots(); i++) if (items.getStackInSlot(i).is(target)) return i;
        return -1;
    }

    private static boolean available(FluidHatchPartMachine hatch, FluidStack request) {
        return !request.isEmpty() && hatch.isWorkingEnabled()
                && hatch.tank.drainInternal(request, FluidAction.SIMULATE).getAmount() == request.getAmount();
    }

    private int duration() { return job == 1 ? 400 : job == 2 ? 600 : 200; }

    private void run() {
        if (!isFormed() || !(getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        if (progress == 0 && level.getGameTime() % 10 != 0) return;
        int half = test ? 4 : 2;
        if (!(at(-half) instanceof ItemBusPartMachine feed) || !(at(half) instanceof ItemBusPartMachine delivery)
                || !(at(half-1) instanceof EnergyHatchPartMachine hatch) || !feed.isWorkingEnabled()
                || !delivery.isWorkingEnabled() || !hatch.isWorkingEnabled()) return;
        var input = feed.getInventory();
        var output = delivery.getInventory();
        if (job == 0) {
            if (test) {
                if (find(input, Propulsion.GROUND_ARTICLE.get()) >= 0) job = 1;
                else if (find(input, CrewSystems.LIFE_SUPPORT.get()) >= 0) job = 2;
            } else {
                if (find(input, Propulsion.FLIGHT_DATA.get()) >= 0) job = 3;
                else if (find(input, LunarSystems.LUNAR_SAMPLE.get()) >= 0) job = 4;
                else if (find(input, Items.PAPER) >= 0) job = 5;
            }
            status = "idle";
            if (job == 0) return;
        }
        var article = switch (job) {
            case 1 -> Propulsion.GROUND_ARTICLE.get();
            case 2 -> CrewSystems.LIFE_SUPPORT.get();
            case 3 -> Propulsion.FLIGHT_DATA.get();
            case 4 -> LunarSystems.LUNAR_SAMPLE.get();
            default -> Items.PAPER;
        };
        int slot = find(input, article);
        if (slot < 0) {
            progress = job = 0;
            status = "idle";
            markDirty();
            return;
        }
        if ((job == 2 || job == 5) && find(input, Propulsion.ORBITAL_DATA.get()) < 0) {
            status = "data";
            return;
        }
        if (job == 2) {
            int seals = 0;
            for (int i = 0; i < input.getSlots(); i++) if (input.getStackInSlot(i).is(Propulsion.SEAL.get()))
                seals += input.getStackInSlot(i).getCount();
            if (seals < 4) { status = "seals"; return; }
        }
        if (job == 4 && (getOwnerUUID() == null ||
                !LunarResearchData.get(level.getServer()).validSample(input.getStackInSlot(slot), getOwnerUUID()))) {
            status = "sample";
            return;
        }

        if (progress < duration()) {
            int draw = job == 1 ? 250 : 480;
            if (hatch.energyContainer.getEnergyStored() < draw) { status = "power"; return; }
            if (job == 2 || job == 1 && progress >= 200) {
                if (!(at(-3) instanceof FluidHatchPartMachine fuel) || !(at(-2) instanceof FluidHatchPartMachine oxygen)) return;
                var oxidizer = new FluidStack(BuiltInRegistries.FLUID.get(ResourceLocation.parse(
                        job == 1 ? "gtceu:liquid_oxygen" : "gtceu:oxygen")), 2);
                status = "fluid";
                if (!available(oxygen, oxidizer)) return;
                if (job == 1) {
                    var request = fuel.tank.getFluidInTank(0).copyWithAmount(1);
                    var id = BuiltInRegistries.FLUID.getKey(request.getFluid()).toString();
                    if (!List.of("gtceu:light_fuel", "gtceu:kerosene", "gtceu:rp_1_rocket_fuel").contains(id)
                            || !available(fuel, request)) return;
                    fuel.tank.drainInternal(request, FluidAction.EXECUTE);
                }
                oxygen.tank.drainInternal(oxidizer, FluidAction.EXECUTE);
            }
            hatch.energyContainer.removeEnergy(draw);
            progress++;
            status = "active";
            markDirty();
            return;
        }

        ItemStack result = new ItemStack(switch (job) {
            case 1 -> Propulsion.GROUND_CERTIFICATE.get();
            case 2 -> CrewSystems.VACUUM_CERTIFICATE.get();
            case 3 -> Propulsion.GUIDANCE_DATA.get();
            case 4 -> LunarSystems.LUNAR_DATA.get();
            default -> CrewSystems.CREW_CERTIFICATE.get();
        });
        status = "output";
        for (int i = 0; i < output.getSlots(); i++) {
            if (!output.insertItemInternal(i, result.copy(), true).isEmpty()) continue;
            if (job == 4) {
                result = LunarResearchData.get(level.getServer()).analyze(input.getStackInSlot(slot), getOwnerUUID());
                if (result.isEmpty()) return;
            }
            input.extractItemInternal(slot, 1, false);
            if (job == 2) {
                int remaining = 4;
                for (int n = 0; n < input.getSlots() && remaining > 0; n++)
                    if (input.getStackInSlot(n).is(Propulsion.SEAL.get()))
                        remaining -= input.extractItemInternal(n, remaining, false).getCount();
            }
            var excess = output.insertItemInternal(i, result, false);
            if (!excess.isEmpty()) net.minecraft.world.level.block.Block.popResource(level, getPos().above(), excess);
            progress = job = 0;
            status = "complete";
            markDirty();
            return;
        }
    }

    @Override public void addDisplayText(List<Component> lines) {
        if (!isFormed()) { lines.add(Component.translatable("gtceu.multiblock.invalid_structure")); return; }
        if (getLevel() != null && getLevel().dimension() != Level.OVERWORLD) {
            lines.add(Component.translatable("astra.crew.earth_only"));
            return;
        }
        lines.add(Component.translatable(test ? "astra.lab.test" : "astra.lab.analysis"));
        lines.add(Component.translatable("astra.lab." + status));
        if (job != 0) lines.add(Component.literal(progress + " / " + duration() + " t"));
    }
}
