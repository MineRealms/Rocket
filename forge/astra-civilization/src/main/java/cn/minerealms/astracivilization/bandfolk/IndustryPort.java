package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.feature.IRecipeLogicMachine;
import com.gregtechceu.gtceu.api.machine.feature.IVoidable;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.machine.multiblock.part.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;

/** Resolve real ports on every visit. An assembled controller never authorizes an adjacent, unrelated bus. */
final class IndustryPort {
    final String key;
    final BlockPos at;
    final IRecipeLogicMachine machine;
    final long voltage,energy;
    final ServerLevel level;
    ItemStack circuit=ItemStack.EMPTY;
    BlockPos input,output,liquid,drain;
    IItemHandler items,products;
    IFluidHandler fluids,effluent;
    String error="";

    static boolean advanced(CrewOrder w) {
        if (w.job.getBoolean("Process")) return true;
        if (!ProductionChain.direct(w) || ProductionChain.depth(w.job)>0 || w.job.contains("Recipe")) return false;
        var pos=w.site("机器");
        if (pos==null || !w.level.hasChunkAt(pos)) return false;
        if (!(MetaMachine.getMachine(w.level,pos) instanceof IRecipeLogicMachine m)) return false;
        if (m instanceof WorkableElectricMultiblockMachine) return true;
        var type=m.getRecipeType();
        return type!=GTRecipeTypes.WIREMILL_RECIPES && type!=GTRecipeTypes.BENDER_RECIPES
                && type!=GTRecipeTypes.COMPRESSOR_RECIPES;
    }

    static IndustryPort open(CrewOrder w,String key) {
        if (!ProductionChain.permitted(w,key)) return null;
        var mark=w.book.getCompound(key);
        var pos=BlockPos.of(mark.getLong("At"));
        if (!access(w,pos)) return null;
        var m=MetaMachine.getMachine(w.level,pos);
        if (m instanceof SimpleTieredMachine s) return new IndustryPort(w,key,pos,s,
                Direction.from3DDataValue(mark.getInt("Face")));
        if (m instanceof WorkableElectricMultiblockMachine multi) return new IndustryPort(w,key,pos,multi);
        return null;
    }

    private static boolean access(CrewOrder w,BlockPos pos) {
        return w.level.hasChunkAt(pos) && CrewSpace.mayUse(w.level,pos,w.band.commander)
                && FactoryGT.allowed(w.level,pos,w.band.commander);
    }

    private IFluidHandler fluid(BlockPos pos,Direction side) {
        var tile=level.getBlockEntity(pos);
        return tile==null ? null : tile.getCapability(ForgeCapabilities.FLUID_HANDLER,side).orElse(null);
    }

    private void circuit(IItemHandler inventory) {
        if (inventory==null || inventory.getSlots()==0 || inventory.getStackInSlot(0).isEmpty()) return;
        var sample=inventory.getStackInSlot(0);
        if (!circuit.isEmpty() && !CrewOrder.same(circuit,sample)) error="仓口电路冲突";
        circuit=sample.copy();
    }

    private IndustryPort(CrewOrder w,String key,BlockPos pos,SimpleTieredMachine m,Direction side) {
        this.key=key;
        level=w.level;
        machine=m;
        at=input=output=liquid=drain=pos;
        voltage=m.getOverclockVoltage();
        energy=m.energyContainer.getEnergyStored();
        if (side!=m.getOutputFacingItems() || m.isAllowInputFromOutputSideItems())
            items=FactoryGT.port(level,pos,side);
        if (side!=m.getOutputFacingFluids() || m.isAllowInputFromOutputSideFluids())
            fluids=fluid(pos,side);
        products=FactoryGT.port(level,pos,m.getOutputFacingItems());
        effluent=fluid(pos,m.getOutputFacingFluids());
        circuit(m.getCircuitInventory());
    }

    private IndustryPort(CrewOrder w,String key,BlockPos pos,WorkableElectricMultiblockMachine m) {
        this.key=key;
        level=w.level;
        machine=m;
        at=pos;
        voltage=m.isFormed()?m.getOverclockVoltage():0;
        energy=m.isFormed()?m.getEnergyContainer().getEnergyStored():0;
        if (!m.isFormed()) { error="多方块未成型，请玩家检查结构"; return; }
        for (var part:m.getParts()) {
            if (part instanceof IMaintenanceMachine maintenance && maintenance.hasMaintenanceProblems())
                error="维护仓有故障，请先检修";
            if (!(part instanceof ItemBusPartMachine || part instanceof FluidHatchPartMachine)) continue;
            var bus=(MetaMachine)part;
            var site=bus.getPos();
            if (part.getControllers().size()!=1 || !part.hasController(pos) || !access(w,site)
                    || MetaMachine.getMachine(level,site)!=bus) { error="仓口共享、未加载或未授权"; return; }
            var side=bus.getFrontFacing();
            if (bus instanceof ItemBusPartMachine b) {
                if (b.getInventory().getHandlerIO()==IO.IN) {
                    if (input!=null) { error="物品输入总线不唯一"; return; }
                    input=site;
                    items=FactoryGT.port(level,site,side);
                    circuit(b.getCircuitInventory());
                } else if (b.getInventory().getHandlerIO()==IO.OUT) {
                    if (output!=null) { error="物品输出总线不唯一"; return; }
                    output=site;
                    products=FactoryGT.port(level,site,side);
                }
            } else if (bus instanceof FluidHatchPartMachine b) {
                if (b.tank.getHandlerIO()==IO.IN) {
                    if (liquid!=null) { error="流体输入仓不唯一"; return; }
                    liquid=site;
                    fluids=fluid(site,side);
                    circuit(b.getCircuitInventory());
                } else if (b.tank.getHandlerIO()==IO.OUT) {
                    if (drain!=null) { error="流体输出仓不唯一"; return; }
                    drain=site;
                    effluent=fluid(site,side);
                }
            }
        }
    }

    int itemOutputs() {
        return machine instanceof SimpleTieredMachine m ? m.exportItems.getSlots() : products.getSlots();
    }

    long fluidOutput() {
        IFluidHandler tank=machine instanceof SimpleTieredMachine m ? m.exportFluids : effluent;
        long n=0;
        if (tank!=null) for (int i=0;i<tank.getTanks();i++) n+=tank.getFluidInTank(i).getAmount();
        return n;
    }

    boolean busy() {
        var logic=machine.getRecipeLogic();
        return logic.isWaiting() || logic.isWorking() || logic.getProgress()>0;
    }

    boolean outputOccupied() {
        if (machine instanceof SimpleTieredMachine m) return !m.exportItems.isEmpty();
        return output!=null && MetaMachine.getMachine(level,output) instanceof ItemBusPartMachine b
                && !b.getInventory().isEmpty();
    }

    boolean emptyInput() {
        if (machine instanceof SimpleTieredMachine m) return m.importItems.isEmpty();
        if (items!=null) for (int i=0;i<items.getSlots();i++) if (!items.getStackInSlot(i).isEmpty()) return false;
        return true;
    }

    String blocked() {
        if (!error.isEmpty()) return error;
        if (machine.getVoidingMode()!=IVoidable.VoidingMode.VOID_NONE) return "请先关闭销毁多余产物";
        if (!machine.getRecipeLogic().isWorkingEnabled()) return "设备已关闭";
        if (busy() || !emptyInput()) return "输入被占用或有在制品";
        if (products==null) return "无授权物品输出面";
        if (outputOccupied()) return "请腾空物品输出槽或总线";
        for (int i=0;i<products.getSlots();i++) if (!products.extractItem(i,64,true).isEmpty()) return "请腾空物品输出总线";
        return "";
    }

    String fingerprint() {
        return level.getBlockState(at).getBlock()+"/"+at.asLong()+"/"+input+"/"+output+"/"+liquid+"/"+drain+"/"+circuit.getTag();
    }
}
