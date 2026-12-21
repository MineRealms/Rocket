package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gregtechceu.gtceu.api.capability.forge.GTCapability;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** Optional GT integration. Discharge a private copy, publish its balance only on acceptance. */
final class GridPower {
    private GridPower() {}

    static long available(ItemStack item) {
        var cell=item.getCapability(GTCapability.CAPABILITY_ELECTRIC_ITEM).orElse(null);
        return cell!=null && cell.canProvideChargeExternally() ? cell.getCharge() : 0;
    }

    static long deliver(ServerLevel level,BlockPos pos,Direction side,ItemStack copy) {
        var port=GTCapabilityHelper.getEnergyContainer(level,pos,side);
        var cell=copy.getCapability(GTCapability.CAPABILITY_ELECTRIC_ITEM).orElse(null);
        if (cell==null || !cell.canProvideChargeExternally() || port==null || !port.inputsEnergy(side)
                || port.getInputAmperage()<=0) return 0;
        long packet=Math.min(cell.getTransferLimit(),port.getInputVoltage());
        packet=Math.min(packet,port.getEnergyCapacity()-port.getEnergyStored());
        if (packet<=0 || cell.getCharge()<packet) return 0;
        long before=cell.getCharge();
        if (cell.discharge(packet,cell.getTier(),false,true,true)!=packet
                || cell.discharge(packet,cell.getTier(),false,true,false)!=packet
                || before-cell.getCharge()!=packet) return 0;
        return port.acceptEnergyFromNetwork(side,packet,1)==1 ? packet : 0;
    }
}
