package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.common.blockentity.CableBlockEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.LongFunction;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

/** One read-only snapshot per station and survey, shared by all candidate recipes. */
final class FactoryPower implements LongFunction<String> {
    private final ServerLevel level;
    private final SimpleTieredMachine machine;
    private final UUID owner;
    private final Predicate<BlockPos> allowed;
    private final List<Feed> feeds=new ArrayList<>();
    private boolean checked,partial;
    private long recent,inputLimit;
    private String blocked="";

    private record Feed(BlockPos at,long voltage,long stored,boolean cable) {}

    FactoryPower(ServerLevel level,SimpleTieredMachine machine,UUID owner,Predicate<BlockPos> allowed) {
        this.level=level;
        this.machine=machine;
        this.owner=owner;
        this.allowed=allowed;
    }

    private boolean visible(BlockPos at) {
        if (!level.hasChunkAt(at) || !allowed.test(at)) return false;
        var neighbor=MetaMachine.getMachine(level,at);
        return neighbor==null || neighbor.getOwnerUUID()==null || owner.equals(neighbor.getOwnerUUID());
    }

    private void read() {
        checked=true;
        var start=machine.getPos();
        if (!visible(start) || MetaMachine.getMachine(level,start)!=machine) {
            partial=true;
            return;
        }
        recent=machine.energyContainer.getInputPerSec();
        if (recent>0) return;
        inputLimit=machine.energyContainer.getInputVoltage();
        for (var side:Direction.values()) {
            var at=start.relative(side);
            if (!visible(at)) {partial=true;continue;}
            var back=side.getOpposite();
            var tile=level.getBlockEntity(at);
            if (tile instanceof CableBlockEntity wire) {
                if (!wire.isConnected(back) || wire.isBlocked(back) || !machine.energyContainer.inputsEnergy(side)) {
                    blocked="邻线 "+at.toShortString()+" 接口未通，复查接线与输入面";
                } else if (wire.getCoverContainer().hasCover(back) || machine.getCoverContainer().hasCover(side)) {
                    partial=true;
                } else {
                    feeds.add(new Feed(at,wire.getMaxVoltage(),0,true));
                }
                continue;
            }
            var source=MetaMachine.getMachine(level,at);
            if (source==null) continue;
            var out=GTCapabilityHelper.getEnergyContainer(level,at,back);
            if (out==null && source instanceof SimpleGeneratorMachine) {
                blocked="邻机 "+at.toShortString()+" 未开放该输出面，核对朝向与覆盖板";
                continue;
            }
            if (out==null || out.getOutputVoltage()<=0 || out.getOutputAmperage()<=0) continue;
            if (!out.outputsEnergy(back) || !machine.energyContainer.inputsEnergy(side)) {
                blocked="邻机 "+at.toShortString()+" 供电面未对接，核对朝向";
            } else if (source.getCoverContainer().hasCover(back) || machine.getCoverContainer().hasCover(side)) {
                partial=true;
            } else {
                feeds.add(new Feed(at,out.getOutputVoltage(),out.getEnergyStored(),false));
            }
        }
    }

    @Override public String apply(long required) {
        if (!checked) read();
        if (recent>0) return "上秒入电 "+recent+" EU，复查储能是否回升";
        String result=blocked;
        int best=0;
        for (var feed:feeds) {
            String at=feed.at.toShortString();
            long voltage=feed.voltage;
            String detail;
            int rank;
            if (voltage<required) {
                detail=(feed.cable?"邻线额定 ":"邻机输出 ")+voltage+" V，低于配方 "+required+" V，核对档位 "+at;
                rank=1;
            } else if (feed.cable) {
                detail="邻线 "+at+" 已接，复查上游电源、线损和负载";
                rank=3;
            } else if (voltage>inputLimit) {
                detail="邻机 "+at+" 输出 "+voltage+" V 超过输入上限，先核对档位";
                rank=5;
            } else if (feed.stored>0) {
                detail="邻机 "+at+" 有储能，复查输出与负载";
                rank=4;
            } else {
                detail="邻机 "+at+" 当前储能为零，复查发电与燃料";
                rank=2;
            }
            if (rank>best) {best=rank;result=detail;}
        }
        if (partial) return "部分邻面未核实，复查区块、授权或覆盖板"+(result.isEmpty()?"":"，"+result);
        return result.isEmpty()?"邻面未见格雷供电端，复查接线与输入面":result;
    }
}
