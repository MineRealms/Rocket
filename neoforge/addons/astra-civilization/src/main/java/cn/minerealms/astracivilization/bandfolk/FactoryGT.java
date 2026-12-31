package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.data.item.GTItems;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.*;

/** Only resolved behind the gtceu mod gate. Never drives a recipe, clears a fault, or changes a circuit. */
final class FactoryGT {
    private FactoryGT() {}

    record Batch(Ingredient input, int amount, int produced, String id, long voltage, int ticks) {}
    record Line(Batch batch, IItemHandler input, IItemHandler output, boolean busy, String problem) {}

    static void probe(net.minecraft.nbt.CompoundTag job,IndustryPort port,long now) {
        long at=port.at.asLong();
        FactoryScenario.inspect(job,at,"结构与仓口",port.error,now);
        if (!port.error.isEmpty()) return;
        // The recovered destination may wait through several upstream lots
        // before receiving its own ticket. Reconcile the visible diagnosis
        // on this authorised reading, even if another machine runs first.
        PowerInquiry.recheck(job,port.at,port.energy);
        var logic=port.machine.getRecipeLogic();
        FactoryScenario.inspect(job,at,"开关",logic.isWorkingEnabled()?"":"设备已关闭",now);
        FactoryScenario.inspect(job,at,"电源",port.energy==0?"储能为零":"",now);
        if (!port.busy()) FactoryScenario.inspect(job,at,"清仓",port.outputOccupied()?"输出占用":"",now);
    }

    static boolean allowed(ServerLevel level, BlockPos pos, UUID owner) {
        var machine = MetaMachine.getMachine(level, pos);
        return machine != null && (machine.getOwnerUUID() == null || machine.getOwnerUUID().equals(owner));
    }

    static IItemHandler port(ServerLevel level, BlockPos pos, Direction face) {
        return level.getCapability(Capabilities.ItemHandler.BLOCK, pos, face);
    }

    static boolean hatch(ServerLevel level, BlockPos pos) {
        return MetaMachine.getMachine(level, pos) instanceof IMaintenanceMachine;
    }

    static boolean broken(ServerLevel level, BlockPos pos) {
        return MetaMachine.getMachine(level, pos) instanceof IMaintenanceMachine hatch
                && !hatch.isFullAuto() && hatch.hasMaintenanceProblems();
    }

    static ItemStack otherOutput(ServerLevel level, BlockPos pos, IItemHandler port, ItemStack target) {
        if (port == null || !(MetaMachine.getMachine(level,pos) instanceof WorkableTieredMachine machine)) return ItemStack.EMPTY;
        for (int i=0; i<machine.exportItems.getSlots(); i++) {
            var stack=machine.exportItems.getStackInSlot(i);
            if (stack.isEmpty() || CrewOrder.same(stack,target)) continue;
            for (int slot=0;slot<port.getSlots();slot++) {
                var actual=port.extractItem(slot,stack.getCount(),true);
                if (CrewOrder.same(actual,stack)) return port.extractItem(slot,actual.getCount(),false);
            }
        }
        return ItemStack.EMPTY;
    }

    static ItemStack tape() {
        var item=BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("gtceu","duct_tape"));
        return item == net.minecraft.world.item.Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    // Return a report for machine kinds with no supported automatic intervention.
    static String report(ServerLevel level, BlockPos pos) {
        var m = MetaMachine.getMachine(level, pos);
        if (m instanceof IMaintenanceMachine h) return h.hasMaintenanceProblems() ? "维护仓仍有故障，请检查胶带或手工检修" : "";
        if (m instanceof com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine controller) {
            if (!controller.isFormed()) {
                var result = GregTechInspection.inspect(level, pos);
                return "结构未形成，请玩家修复 " + (result == null ? "正在复核" : result.getString());
            }
            for (var part : controller.getParts())
                if (part instanceof IMaintenanceMachine h && h.hasMaintenanceProblems())
                    return "关联维护仓有故障，请指定该维护仓";
        }
        if (m instanceof IRecipeLogicMachine machine) {
            var logic = machine.getRecipeLogic();
            if (logic.isWorking()) return "";
            return "设备未工作 " + logic.getStatus() + " " + reason(machine) + "，请检查电源、输入及工作开关";
        }
        return "设备未提供可读取的工作状态，请玩家检查";
    }

    private static String reason(IRecipeLogicMachine machine) {
        var logic = machine.getRecipeLogic();
        if (!logic.isWorkingEnabled()) return "工作开关已关闭，请玩家开启";
        if (logic.isWaiting() && logic.getWaitingReason() != null) return logic.getWaitingReason().getString();
        if (machine instanceof WorkableTieredMachine mill && mill.energyContainer.getEnergyStored() == 0) return "无电，请恢复供电";
        return "";
    }

    static Batch batch(GTRecipe recipe, ItemStack sample, ItemStack circuit) {
        var items = ItemRecipeCapability.CAP;
        var outputs = recipe.getOutputContents(items);
        if (outputs.size() != 1 || recipe.inputs.size() != 1 || recipe.outputs.size() != 1
                || !recipe.conditions.isEmpty() || !recipe.tickOutputs.isEmpty() || recipe.tickInputs.size()!=1
                || recipe.getInputEUt().voltage()<=0 || !recipe.getTickInputContents(items).isEmpty()) return null;
        var out = outputs.get(0);
        if (out.chance != out.maxChance || !(GtPart.item(out.content) instanceof GtPart.Item result)) return null;
        var products = result.getItems();
        if (products.length != 1 || !NeoCivilCompat.same(products[0], sample)) return null;
        Batch batch = null;
        for (var content : recipe.getInputContents(items)) {
            if (!(GtPart.item(content.content) instanceof GtPart.Item ingredient)) return null;
            if (content.chance == 0) {
                if (circuit.isEmpty() || !ingredient.test(circuit)) return null;
                continue;
            }
            if (content.chance != content.maxChance || batch != null) return null;
            int count = ingredient.getAmount();
            if (count < 1 || count > 64) return null;
            batch = new Batch(ingredient.ingredient(), count, products[0].getCount(), recipe.id.toString(), recipe.getInputEUt().voltage(), Math.max(1,recipe.duration));
        }
        return batch;
    }

    static Line line(ServerLevel level, BlockPos pos, Direction face, ItemStack sample) {
        if (!(MetaMachine.getMachine(level, pos) instanceof SimpleTieredMachine mill)
                || (mill.getRecipeType() != GTRecipeTypes.WIREMILL_RECIPES
                    && mill.getRecipeType() != GTRecipeTypes.BENDER_RECIPES
                    && mill.getRecipeType() != GTRecipeTypes.COMPRESSOR_RECIPES))
            return new Line(null, null, null, false, "请绑定单方块拉丝机、卷板机或压缩机");
        var in = port(level, pos, face);
        var out = port(level, pos, mill.getOutputFacingItems());
        var circuit = mill.getCircuitInventory();
        ItemStack setting = circuit == null || circuit.getSlots() == 0 ? ItemStack.EMPTY : circuit.getStackInSlot(0);
        var logic = mill.getRecipeLogic();
        boolean busy = logic.isWorking() || logic.isWaiting() || logic.getProgress() > 0;
        String problem = reason(mill);
        if (busy) return new Line(null, in, out, true, problem);
        for (var recipe : ProcessPlanner.candidates(level,mill.getRecipeType(),sample)) {
            Batch batch = batch(recipe, sample, setting);
            if (batch == null) continue;
            if (batch.voltage() > mill.getOverclockVoltage()) continue;
            for (int i = 0; i < mill.importItems.getSlots(); i++) {
                if (!mill.importItems.getStackInSlot(i).isEmpty())
                    return new Line(batch, in, out, true, problem.isEmpty() ? "输入已有材料，等待原批次或检查配方" : problem);
            }
            if (face == mill.getOutputFacingItems() && !mill.isAllowInputFromOutputSideItems()) in = null;
            return new Line(batch, in, out, false, problem);
        }
        return new Line(null, in, out, false, "无匹配的一步配方，请核对样品、电路、机器电压及附加条件");
    }
}
