package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gregtechceu.gtceu.api.item.tool.GTToolType;
import com.gregtechceu.gtceu.api.item.tool.ToolHelper;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.common.blockentity.CableBlockEntity;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.ForgeEventFactory;

/** Optional GT bridge. Only an approved, intact build can acquire a new supply edge. */
final class LinePower {
    private LinePower() {}
    private record Edge(LinePlan.Cell cable, Direction side) {
        BlockPos source() { return cable.pos().relative(side); }
    }
    private static final int TOOL = 8;

    // Also covers the most recent finished build in saves made before automatic hookup.
    static boolean resume(CrewOrder w) {
        if (!w.level.dimension().location().toString().equals(w.job.getString("World"))
                || !w.job.hasUUID("Issuer") || !w.band.canManage(w.job.getUUID("Issuer"))
                || !w.band.commander.equals(w.job.getUUID("Team"))
                || !(w.level.getPlayerByUUID(w.job.getUUID("Issuer")) instanceof ServerPlayer player)
                || player.isSpectator() || !ForgeEventFactory.getMobGriefingEvent(w.level,w.hand)) return false;
        var plan=LineWork.layout(w);
        if (plan==null || w.job.getInt("Placed")!=plan.cells().size()
                || !plan.cells().get(0).pos().closerToCenterThan(w.hand.position(),48)) return false;
        if (!begin(w,player,plan)) return false;
        w.job.putBoolean("Active",true);
        BandData.get(w.level).setDirty();
        return true;
    }

    static boolean begin(CrewOrder w,ServerPlayer player,LinePlan plan) {
        Set<BlockPos> inside=new HashSet<>();
        for (var cell:plan.cells()) inside.add(cell.pos());
        for (var cell:plan.cells()) {
            if (!w.level.hasChunkAt(cell.pos()) || !(w.level.getBlockEntity(cell.pos()) instanceof CableBlockEntity node)) continue;
            for (Direction dir:Direction.values()) {
                if (cell.links(dir) || node.isConnected(dir)) continue;
                Edge edge=new Edge(cell,dir);
                var source=edge.source();
                if (inside.contains(source) || !w.level.hasChunkAt(source)
                        || MetaMachine.getMachine(w.level,source)==null) continue;
                var supply=GTCapabilityHelper.getEnergyContainer(w.level,source,dir.getOpposite());
                if (supply==null || !supply.outputsEnergy(dir.getOpposite())) continue;
                String problem=check(w,player,plan,edge);
                if (problem!=null) {
                    if (!problem.equals(w.job.getString("LinkIssue"))) {
                        w.job.putString("LinkIssue",problem);
                        player.sendSystemMessage(Component.literal("暂不接电，"+problem));
                    }
                    continue;
                }
                w.job.putLong("Cable",cell.pos().asLong());
                w.job.putInt("Side",dir.get3DDataValue());
                w.job.remove("LinkIssue");
                w.stage("接电");
                player.sendSystemMessage(Component.literal(w.hand.getName().getString()+"  正在准备剪线钳，接通电源 "+source.toShortString()));
                return true;
            }
        }
        return false;
    }

    private static boolean allowed(CrewOrder w,ServerPlayer p,BlockPos pos) {
        return w.level.hasChunkAt(pos) && w.level.mayInteract(p,pos) && VillageTerritories.at(w.level,pos)==null
                && CrewSpace.mayUse(w.level,pos,w.band.commander);
    }

    private static String check(CrewOrder w,ServerPlayer p,LinePlan plan,Edge edge) {
        var source=edge.source();
        var pos=edge.cable.pos();
        Direction out=edge.side.getOpposite();
        if (!allowed(w,p,source) || !FactoryGT.allowed(w.level,source,w.band.commander))
            return "电源未加载或未获授权 "+source.toShortString();
        var supply=GTCapabilityHelper.getEnergyContainer(w.level,source,out);
        if (supply==null || !supply.outputsEnergy(out) || supply.getOutputVoltage()<=0 || supply.getOutputAmperage()<=0)
            return "请检查电源输出面和档位 "+source.toShortString();
        long voltage=supply.getOutputVoltage(), amps=supply.getOutputAmperage();
        boolean consumer=false;
        for (var cell:plan.cells()) {
            var at=cell.pos();
            if (!allowed(w,p,at) || !LineGT.matches(w.level,cell))
                return "请检查产线和授权 "+at.toShortString();
            if (w.level.getBlockEntity(at) instanceof CableBlockEntity cable) {
                var rating=cable.getNodeData();
                if (voltage>rating.getVoltage() || amps>rating.getAmperage())
                    return "电源超过线缆额定电压或电流 "+at.toShortString();
                for (var side:Direction.values()) {
                    if (cable.isConnected(side)!=cell.links(side))
                        return "线路已有额外连接或内部断开，请人工核对 "+at.toShortString();
                }
            }
            var machine=MetaMachine.getMachine(w.level,at);
            if (machine!=null && !FactoryGT.allowed(w.level,at,w.band.commander))
                return "工位未获授权 "+at.toShortString();
            if (machine instanceof SimpleTieredMachine simple) {
                consumer=true;
                if (voltage>simple.energyContainer.getInputVoltage())
                    return "电源电压超过机器额定电压 "+at.toShortString();
            }
        }
        if (!consumer || !(w.level.getBlockEntity(pos) instanceof CableBlockEntity cable)
                || (cable.getBlockedConnections() & LinePlan.bit(edge.side))!=0
                || cable.getCoverContainer().getCoverAtSide(edge.side)!=null
                || !cable.getPipeBlock().canConnect(cable,edge.side))
            return "不能接通电缆端口 "+pos.toShortString();
        return null;
    }

    static void tick(CrewOrder w,ServerPlayer player,LinePlan plan) {
        if (w.stage().equals("还钳")) {
            if (!w.bag.getItem(TOOL).isEmpty()) {
                String key=w.job.getString("ToolBox");
                var home=w.site(key);
                if (home==null || home.asLong()!=w.job.getLong("ToolHome") || !w.level.mayInteract(player,home)) {
                    w.pause("请恢复原工具箱位置和权限 "+BlockPos.of(w.job.getLong("ToolHome")).toShortString()); return;
                }
                var box=w.box(key);
                if (box==null) return;
                if (w.put(box,TOOL,1)==0) { w.pause("原箱已满，剪线钳仍在伙计身上"); return; }
            }
            w.complete();
            return;
        }
        var pos=BlockPos.of(w.job.getLong("Cable"));
        var cell=plan.cells().stream().filter(c->c.pos().equals(pos)).findFirst().orElse(null);
        if (cell==null) { w.pause("接线位置不在原蓝图内"); return; }
        var edge=new Edge(cell,Direction.from3DDataValue(w.job.getInt("Side")));
        if (w.level.hasChunkAt(pos) && w.level.getBlockEntity(pos) instanceof CableBlockEntity node
                && node.isConnected(edge.side)) {
            w.job.putBoolean("PowerDone",true);
            w.stage("还钳");
            return;
        }
        var tool=w.bag.getItem(TOOL);
        if (tool.isEmpty()) {
            String key=findTool(w,player);
            if (key==null) { w.pause("等待接电 "+pos.toShortString()+"，请在已登记工具箱或建材箱放入可用的格雷剪线钳"); return; }
            var box=w.box(key);
            if (box==null) return;
            for (int i=0; i<box.getContainerSize(); i++) {
                ItemStack stack=box.getItem(i);
                if (cutter(stack) && w.take(key,box,stack,1,TOOL)==1) {
                    w.job.putString("ToolBox",key);
                    w.job.putLong("ToolHome",w.site(key).asLong());
                    w.actor.remove("Message");
                    return;
                }
            }
            return;
        }
        if (!cutter(tool)) { w.pause("请核对携带的剪线钳"); return; }
        if (!w.reach("接电点",pos)) return;
        String problem=check(w,player,plan,edge);
        if (problem!=null) { w.pause(problem); return; }
        // Same connection operation as GT's non-sneaking cutter click. Never toggle an existing edge.
        if (!LineGT.connect(w.level,cell,edge.side)) { w.pause("电缆接通失败 "+pos.toShortString()); return; }
        w.hand.getLookControl().setLookAt(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5);
        w.hand.swing(InteractionHand.MAIN_HAND);
        ToolHelper.damageItem(tool,w.hand,1);
        w.job.putBoolean("PowerDone",true);
        w.stage("还钳");
        player.sendSystemMessage(Component.literal("已用剪线钳接通外部电源 "+edge.source().toShortString()
                +(tool.isEmpty()?"，工具已耗尽":"，正在归还工具")));
    }

    private static boolean cutter(ItemStack stack) {
        return !stack.isEmpty() && ToolHelper.is(stack,GTToolType.WIRE_CUTTER)
                && (!stack.isDamageableItem() || stack.getDamageValue()<stack.getMaxDamage());
    }

    private static String findTool(CrewOrder w,ServerPlayer player) {
        for (String key:List.of("工具箱",LineOrders.BOX)) {
            var pos=w.site(key);
            if (pos==null || !w.level.hasChunkAt(pos) || !w.level.mayInteract(player,pos)
                    || !CrewSpace.mayUse(w.level,pos,w.band.commander) || HandStorage.locked(w.level,pos)
                    || HandStorage.streetBin(w.level,pos) || !HandStorage.unlocks(w.level,pos,w.hand)) continue;
            var box=HandStorage.forOrder(w.level,w.band,pos);
            if (box==null) continue;
            for (int i=0; i<box.getContainerSize(); i++) {
                var stack=box.getItem(i);
                if (cutter(stack) && CrewOrder.count(box,stack)>w.reserve(key,stack)) return key;
            }
        }
        return null;
    }
}
