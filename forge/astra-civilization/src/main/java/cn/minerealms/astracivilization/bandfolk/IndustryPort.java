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
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import java.util.*;

/** Resolve real ports on every visit. An assembled controller never authorizes an adjacent, unrelated bus. */
final class IndustryPort {
    final String key;
    final BlockPos at;
    final IRecipeLogicMachine machine;
    final long voltage,energy,capacity;
    final ServerLevel level;
    ItemStack circuit=ItemStack.EMPTY;
    final Map<BlockPos,IItemHandler> inputs=new TreeMap<>(), outputs=new TreeMap<>();
    final Map<BlockPos,IFluidHandler> sources=new TreeMap<>(), drains=new TreeMap<>();
    final Set<Long> locks=new TreeSet<>(), peers=new TreeSet<>();
    String error="";

    static boolean advanced(CrewOrder w) {
        if (w.job.getBoolean("Process")) return true;
        if (ProductionChain.direct(w) && !w.job.contains("Recipe") && ProductionChain.depth(w.job)==0
                && FactoryFleet.machines(w.book).stream().anyMatch(key->!ProductionChain.MILLS.contains(key))) return true;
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
        return resolve(w,key,w.book.getCompound(key));
    }

    // A former registration can only corroborate an existing lesson.
    // Never bind it to the order or substitute it for the working port.
    static IndustryPort original(CrewOrder w,String key,net.minecraft.nbt.CompoundTag mark) {
        if (!FactoryFleet.machine(key) || !mark.hasUUID("Issuer") || !w.band.canManage(mark.getUUID("Issuer"))
                || !mark.contains("At") || !mark.contains("Face") || mark.getInt("Face")<0 || mark.getInt("Face")>5
                || !w.level.dimension().location().toString().equals(mark.getString("World"))) return null;
        return resolve(w,key,mark);
    }

    private static IndustryPort resolve(CrewOrder w,String key,net.minecraft.nbt.CompoundTag mark) {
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
        at=pos;
        locks.add(pos.asLong());
        voltage=m.getOverclockVoltage();
        energy=m.energyContainer.getEnergyStored();
        capacity=m.energyContainer.getEnergyCapacity();
        if (side!=m.getOutputFacingItems() || m.isAllowInputFromOutputSideItems())
            add(inputs,pos,FactoryGT.port(level,pos,side));
        if (side!=m.getOutputFacingFluids() || m.isAllowInputFromOutputSideFluids())
            add(sources,pos,fluid(pos,side));
        add(outputs,pos,FactoryGT.port(level,pos,m.getOutputFacingItems()));
        add(drains,pos,fluid(pos,m.getOutputFacingFluids()));
        circuit(m.getCircuitInventory());
    }

    private IndustryPort(CrewOrder w,String key,BlockPos pos,WorkableElectricMultiblockMachine m) {
        this.key=key;
        level=w.level;
        machine=m;
        at=pos;
        locks.add(pos.asLong());
        voltage=m.isFormed()?m.getOverclockVoltage():0;
        energy=m.isFormed()?m.getEnergyContainer().getEnergyStored():0;
        capacity=m.isFormed()?m.getEnergyContainer().getEnergyCapacity():0;
        if (!m.isFormed()) { error="多方块未成型，请玩家检查结构"; return; }
        for (var part:m.getParts()) {
            if (part instanceof IMaintenanceMachine maintenance && maintenance.hasMaintenanceProblems())
                error="维护仓有故障，请先检修";
            if (!(part instanceof ItemBusPartMachine || part instanceof FluidHatchPartMachine)) continue;
            var bus=(MetaMachine)part;
            var site=bus.getPos();
            if (!part.hasController(pos) || !access(w,site) || MetaMachine.getMachine(level,site)!=bus) {
                error="仓口未加载或未授权"; return;
            }
            locks.add(site.asLong());
            for (var other:part.getControllers()) {
                if (other==m) continue;
                if (!(other instanceof WorkableElectricMultiblockMachine peer) || !authorizedPeer(w,peer)) {
                    error="共享仓口需登记所有控制器并授权共享"; return;
                }
                var logic=peer.getRecipeLogic();
                if (logic.isWaiting() || logic.isWorking() || logic.getProgress()>0) {
                    error="共享仓口另有批次加工中"; return;
                }
                peers.add(peer.getPos().asLong());
                locks.add(peer.getPos().asLong());
            }
            var side=bus.getFrontFacing();
            if (bus instanceof ItemBusPartMachine b) {
                if (b.getInventory().getHandlerIO()==IO.IN) {
                    add(inputs,site,FactoryGT.port(level,site,side));
                    circuit(b.getCircuitInventory());
                } else if (b.getInventory().getHandlerIO()==IO.OUT) {
                    add(outputs,site,FactoryGT.port(level,site,side));
                }
            } else if (bus instanceof FluidHatchPartMachine b) {
                if (b.tank.getHandlerIO()==IO.IN) {
                    add(sources,site,fluid(site,side));
                    circuit(b.getCircuitInventory());
                } else if (b.tank.getHandlerIO()==IO.OUT) {
                    add(drains,site,fluid(site,side));
                }
            }
        }
    }

    private static <T> void add(Map<BlockPos,T> ports,BlockPos site,T port) {
        if (port!=null) ports.put(site,port);
    }

    private boolean authorizedPeer(CrewOrder w,WorkableElectricMultiblockMachine peer) {
        if (!w.book.getBoolean("SharePorts") || !w.book.hasUUID("ShareIssuer")
                || !w.band.canManage(w.book.getUUID("ShareIssuer")) || !peer.isFormed()
                || !access(w,peer.getPos()) || MetaMachine.getMachine(level,peer.getPos())!=peer) return false;
        for (var name:FactoryFleet.machines(w.book))
            if (ProductionChain.permitted(w,name) && w.book.getCompound(name).getLong("At")==peer.getPos().asLong()) return true;
        return false;
    }

    BlockPos itemDock(ItemStack stack) {
        for (var entry:inputs.entrySet())
            if (ItemHandlerHelper.insertItemStacked(entry.getValue(),stack.copy(),true).isEmpty()) return entry.getKey();
        return null;
    }

    BlockPos fluidDock(ItemStack held,int amount) {
        if (amount<=0 || held.getCount()!=1) return null;
        var liquid=FluidUtil.getFluidContained(held).orElse(FluidStack.EMPTY);
        if (liquid.getAmount()!=amount) return null;
        for (var e:sources.entrySet()) {
            if (e.getValue().fill(liquid,IFluidHandler.FluidAction.SIMULATE)==amount
                    && FluidUtil.tryEmptyContainer(held,e.getValue(),amount,null,false).isSuccess()) return e.getKey();
        }
        return null;
    }

    int itemOutputs() {
        return machine instanceof SimpleTieredMachine m ? m.exportItems.getSlots() :
                outputs.values().stream().mapToInt(IItemHandler::getSlots).sum();
    }

    Collection<IFluidHandler> tanks(boolean input) {
        if (machine instanceof SimpleTieredMachine m) return List.of(input?m.importFluids:m.exportFluids);
        return (input?sources:drains).values();
    }

    long fluidOutput() {
        long n=0;
        for (var tank:tanks(false)) for (int i=0;i<tank.getTanks();i++) n+=tank.getFluidInTank(i).getAmount();
        return n;
    }

    boolean busy() {
        var logic=machine.getRecipeLogic();
        return logic.isWaiting() || logic.isWorking() || logic.getProgress()>0;
    }

    boolean outputOccupied() {
        if (machine instanceof SimpleTieredMachine m) return !m.exportItems.isEmpty();
        for (var pos:outputs.keySet()) if (MetaMachine.getMachine(level,pos) instanceof ItemBusPartMachine b
                && !b.getInventory().isEmpty()) return true;
        return false;
    }

    boolean emptyInput() {
        if (machine instanceof SimpleTieredMachine m) return m.importItems.isEmpty();
        for (var items:inputs.values()) for (int i=0;i<items.getSlots();i++) if (!items.getStackInSlot(i).isEmpty()) return false;
        return true;
    }

    String blocked() {
        if (!error.isEmpty()) return error;
        if (machine.getVoidingMode()!=IVoidable.VoidingMode.VOID_NONE) return "请先关闭销毁多余产物";
        if (!machine.getRecipeLogic().isWorkingEnabled()) return "设备已关闭";
        if (busy() || !emptyInput()) return "输入被占用或有在制品";
        if (outputs.isEmpty() && drains.isEmpty()) return "无授权输出面";
        if (outputOccupied()) return "请腾空物品输出槽或总线";
        for (var products:outputs.values()) for (int i=0;i<products.getSlots();i++) if (!products.extractItem(i,64,true).isEmpty()) return "请腾空物品输出总线";
        return "";
    }

    boolean matches(net.minecraft.nbt.CompoundTag lot) {
        if (lot.contains("Locks")) return lot.getString("Ports").equals(fingerprint());
        // Prior saves used a single location per direction and did not permit shared buses.
        if (!peers.isEmpty() || inputs.size()>1 || outputs.size()>1 || sources.size()>1 || drains.size()>1) return false;
        var fallback=machine instanceof SimpleTieredMachine?at:null;
        String old=level.getBlockState(at).getBlock()+"/"+at.asLong();
        for (var map:List.of(inputs,outputs,sources,drains)) old+="/"+(map.isEmpty()?fallback:map.keySet().iterator().next());
        return lot.getString("Ports").equals(old+"/"+circuit.getTag());
    }

    String fingerprint() {return fingerprint(circuit);}

    String fingerprint(ItemStack setting) {
        return level.getBlockState(at).getBlock()+"/"+at.asLong()+"/"+inputs.keySet()+"/"+outputs.keySet()
                +"/"+sources.keySet()+"/"+drains.keySet()+"/"+peers+"/"+setting.getTag();
    }
}
