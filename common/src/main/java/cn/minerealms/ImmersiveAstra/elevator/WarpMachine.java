package cn.minerealms.ImmersiveAstra.elevator;

import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import java.util.*;

import static cn.minerealms.ImmersiveAstra.elevator.WarpLayout.*;

/** One GT controller owns both the startup debit and the balance of a partially used cartridge. */
public class WarpMachine extends MultiblockControllerMachine implements IDisplayUIMachine {
    private static final ManagedFieldHolder FIELDS=new ManagedFieldHolder(WarpMachine.class,MANAGED_FIELD_HOLDER);
    static final Set<WarpMachine> CLIENT=Collections.newSetFromMap(new WeakHashMap<>());
    private TickableSubscription subscription;
    @Persisted private long primed, credit;
    @DescSynced long phaseStart;
    @DescSynced boolean assembled;
    @Persisted private int startup, nextBus;
    @DescSynced private String state="structure";
    @DescSynced int load;
    private int packets, elapsed;
    private boolean clear;
    private long nextScan;

    WarpMachine(IMachineBlockEntity holder){super(holder);}
    @Override public ManagedFieldHolder getFieldHolder(){return FIELDS;}
    @Override public void onLoad(){
        super.onLoad();
        if(getLevel() instanceof ServerLevel){
            if(subscription==null)subscription=subscribeServerTick(this::step);
        }else CLIENT.add(this);
    }
    @Override public void onUnload(){
        if(subscription!=null){subscription.unsubscribe();subscription=null;}
        if(getLevel()!=null && getLevel().isClientSide)CLIENT.remove(this);
        super.onUnload();
    }
    @Override public void onPartUnload(){
        if(isFormed())onStructureInvalid();
        super.onPartUnload();
    }
    @Override public void onStructureFormed(){
        super.onStructureFormed();
        nextScan=0;
        assembled=true;
    }
    @Override public void onStructureInvalid(){
        assembled=false;
        super.onStructureInvalid();
        nextScan=0;
        stop("structure");
    }
    @Override public void asyncCheckPattern(long period){
        ElevatorFormation.schedule(this,period);
    }

    BlockPos corner(){return HeavyElevatorModules.warpCorner(this);}
    boolean loaded(ServerLevel world){
        BlockPos p=corner();
        return Math.floorMod(p.getX(),16)==0 && Math.floorMod(p.getZ(),16)==0
                && !world.isOutsideBuildHeight(p.above(HEIGHT))
                && world.hasChunksAt(p,p.offset(31,HEIGHT,31));
    }
    private void stop(String reason){
        state=reason;
        if(!reason.equals("spin"))phaseStart=0;
        load=packets=elapsed=0;
    }
    private boolean unobstructed(ServerLevel level, BlockPos base){
        // Never look up a block outside the four loaded columns. The visual beam does not create tickets.
        for(int dx=14;dx<=17;dx++)for(int dz=14;dz<=17;dz++)
            if(level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,
                    base.getX()+dx,base.getZ()+dz)>base.getY()+2)return false;
        for(var p:BlockPos.betweenClosed(base.offset(0,1,0),base.offset(31,19,31)))
            if(WarpLayout.cell(p.getX()-base.getX(),p.getY()-base.getY(),p.getZ()-base.getZ())==' '
                    && !level.isEmptyBlock(p))return false;
        return true;
    }

    private boolean feed(List<ItemBusPartMachine> buses){
        for(int k=0;k<4;k++){
            int index=(nextBus+k)&3;
            var bus=buses.get(index);
            if(!bus.isWorkingEnabled())continue;
            var inv=bus.getInventory();
            for(int slot=0;slot<inv.getSlots();slot++){
                if(!inv.getStackInSlot(slot).is(HeavyElevatorModules.cartridge()))continue;
                var paid=inv.extractItemInternal(slot,1,false);
                if(!paid.isEmpty()){
                    nextBus=(index+1)&3;
                    credit=CARTRIDGE;
                    markDirty();
                    return true;
                }
            }
        }
        return false;
    }
    private void step(){
        if(!isFormed() || !(getLevel() instanceof ServerLevel level)){stop("structure");return;}
        if(!loaded(level)){nextScan=0;stop("chunks");return;}
        var base=corner();
        if(!HeavyElevatorModules.warpOrbit(level,base,getOwnerUUID())){stop("orbit");return;}
        if(level.getGameTime()>=nextScan){
            clear=unobstructed(level,base);
            nextScan=level.getGameTime()+20;
        }
        if(!clear){stop("clearance");return;}
        IMaintenanceMachine service=null;
        IEnergyContainer input=null;
        var outputs=new ArrayList<EnergyHatchPartMachine>(4);
        var buses=new ArrayList<ItemBusPartMachine>(4);
        for(var part:getParts()){
            if(!(part instanceof MetaMachine m) || MetaMachine.getMachine(level,m.getPos())!=m
                    || part.getControllers().size()!=1 || !part.getControllers().contains(this)){
                stop("structure");return;
            }
            if(part instanceof IMaintenanceMachine maintenance)service=maintenance;
            if(part instanceof ItemBusPartMachine bus)buses.add(bus);
            if(part instanceof EnergyHatchPartMachine hatch){
                if(hatch.energyContainer.getOutputVoltage()==PACKET)
                    outputs.add(hatch);
                else if(hatch.energyContainer.getInputVoltage()>=PACKET && hatch.isWorkingEnabled())
                    input=hatch.energyContainer;
            }
        }
        if(service==null || service.hasMaintenanceProblems()){stop("service");return;}
        if(outputs.size()!=4 || buses.size()!=4 || input==null){stop("ports");return;}
        if(primed<BOOT){
            long requested=Math.min(BOOT-primed,Math.min(PACKET,input.getEnergyStored()));
            if(requested>0){
                primed+=Math.max(0,input.removeEnergy(requested));
                markDirty();
            }
            stop("charge");return;
        }
        if(phaseStart==0)phaseStart=level.getGameTime()-startup;
        if(startup<200){startup++;markDirty();stop("spin");return;}
        boolean ran=false;
        long delivered=0;
        for(var hatch:outputs){
            var tank=hatch.energyContainer;
            if(!hatch.isWorkingEnabled() || tank.getEnergyCanBeInserted()<PACKET)continue;
            if(credit<=0 && !feed(buses))break;
            long amount=Math.min(PACKET,credit);
            long accepted=tank.addEnergy(amount);
            if(accepted<=0)continue;
            credit-=accepted;
            delivered+=accepted;
            packets++;
            ran=true;
            markDirty();
        }
        if(ran) {
            service.calculateMaintenance(service,1);
            cn.minerealms.ImmersiveAstra.freight.ColonyNetwork.generated(level,getPos(),getOwnerUUID(),delivered);
        }
        else load=0;
        state=ran?"active":credit==0?"fuel":"idle";
        if(++elapsed>=20){load=ran?packets:0;elapsed=packets=0;}
    }
    @Override public void addDisplayText(List<Component> lines){
        lines.add(Component.translatable("ia.warp."+(!isFormed()?"structure":state)));
        lines.add(Component.translatable("ia.warp.balance",primed,credit,load*PACKET/20));
        lines.add(Component.translatable("ia.warp.corner",corner().toShortString()));
    }
}
