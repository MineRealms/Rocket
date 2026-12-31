package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.fml.ModList;
import static cn.minerealms.astracivilization.bandfolk.CrewOrder.*;
import static cn.minerealms.astracivilization.bandfolk.CrewSpace.call;

final class LunarService {
    static void life(ServerLevel level,HandEntity h) {
        if (h.tickCount%20!=0 || !CrewOrder.assigned(level,h) || !CrewSpace.moon(level)) return;
        var band=BandData.get(level).forHand(h.getUUID());
        var w=new CrewOrder(level,h,band);
        if (!w.job.getBoolean("Moon")) return;
        var suit=call("consume",level,h.blockPosition(),h,band.commander);
        w.actor.putInt("Air",suit.getInt("Seconds"));
        w.receipt();
        BandData.get(level).setDirty();
        if (!h.isPassenger() && w.actor.getBoolean("Outside")) {
            int seconds=suit.getInt("Seconds");
            int budget=budget(w);
            if (seconds<budget/2) w.actor.putBoolean("Retreat",true);
            else if (seconds>=budget) w.actor.remove("Retreat");
        }
        if (!h.isPassenger() || !band.canManage(w.job.getUUID("Issuer")) || !band.commander.equals(w.job.getUUID("Team"))
                || band.effectiveOrder(h.getUUID())!=BandData.Order.WORK) return;
        var player=level.getPlayerByUUID(band.commander);
        if (player==null || player.isPassenger() || player.distanceToSqr(h)>32*32) return;
        if (suit.getInt("Seconds")<budget(w)) {
            w.actor.putString("Message","留舱整理物资，需要已充电宇航服和往返氧气 "+budget(w)+" 秒");
            return;
        }
        // Only leave through the landed craft's validated surface exit, near its disembarked pilot.
        for (var spot:BlockPos.withinManhattan(player.blockPosition(),3,1,3)) {
            if (!HandFollow.safeLanding(h,level,spot,false) || !CrewSpace.mayUse(level,spot,band.commander)) continue;
            var bounds=h.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(Vec3.atBottomCenterOf(spot));
            if (!level.getEntitiesOfClass(LivingEntity.class,bounds,e->e!=h).isEmpty()) continue;
            var result=call("exit",level,spot,h,band.commander);
            if (!result.hasUUID("Ship")) continue;
            w.actor.putLong("Exit",spot.asLong());
            w.actor.putUUID("Ship",result.getUUID("Ship"));
            w.actor.putBoolean("Outside",true);
            w.actor.remove("Retreat");
            w.stage("月面");
            h.brain.prepareTeleport();
            BandData.get(level).remember(h,band.hands.get(h.getUUID()));
            return;
        }
        w.actor.putString("Message","等待船主在登月艇出口附近留出安全站位");
    }

    private static int budget(CrewOrder w) {
        double farthest=0;
        for (String key : List.of("基地仓","供氧机","安全点","月面维护仓","月面机器")) {
            BlockPos p=w.site(key);
            if (p!=null) farthest=Math.max(farthest, Math.sqrt(p.distSqr(w.hand.blockPosition())));
        }
        return 60+(int)Math.ceil(farthest*2/2.5);
    }

    static void tick(CrewOrder w) {
        if (!w.actor.getBoolean("Outside") || !CrewSpace.moon(w.level)) { w.pause("等待载人飞船和登月艇抵达"); return; }
        var suit=call("suit",w.level,w.hand.blockPosition(),w.hand,w.band.commander);
        int seconds=suit.getInt("Seconds");
        w.actor.putInt("Air",seconds);
        var destination=w.site(w.job.getBoolean("ServiceDone")?"基地仓":"供氧机");
        boolean cautious=destination!=null && w.hand.mind.social.checkAir(destination);
        int minimum=budget(w);
        if (cautious) w.hand.mind.social.airCheck(seconds>=minimum);
        if (seconds<minimum/2 || (cautious || w.actor.getBoolean("Retreat")) && seconds<minimum) {
            if (!w.actor.getBoolean("Retreat") && seconds<minimum/2)
                w.hand.mind.social.airIncident(w.hand.blockPosition(),"月面维护");
            retreat(w);
            return;
        }
        w.actor.remove("Retreat");
        if (w.job.contains("BaseRun") && w.now>=w.job.getCompound("BaseRun").getLong("Until")) w.job.remove("BaseRun");
        if (w.job.contains("BaseRun") && w.job.getCompound("BaseRun").getString("Runner").equals(w.role)) {
            collect(w);
            return;
        }
        if (!w.job.getBoolean("ServiceDone")) {
            if (w.book.contains("月面维护仓") && !w.job.getBoolean("LunarGT")) {
                if (ModList.get().isLoaded("gtceu")) FactoryWork.lunar(w);
                else w.pause("缺少 GTCEu，无法确认维护仓状态");
                return;
            }
            if (w.book.contains("月面机器") && !w.job.getBoolean("MachineRunning")) {
                if (ModList.get().isLoaded("gtceu")) FactoryWork.verifyRunning(w,"月面机器");
                else w.pause("缺少 GTCEu，无法确认设备运行");
                return;
            }
            if (!w.book.contains("供氧机") && w.book.contains("月面机器")) w.job.putBoolean("ServiceDone",true);
            else inspect(w);
            return;
        }
        if (w.actor.getBoolean("Unloaded")) {
            if (w.job.getCompound("A").getBoolean("Unloaded") && w.job.getCompound("B").getBoolean("Unloaded")) w.complete();
            else w.pause("已交货，等待同伴完成卸货");
            return;
        }
        for (int i=0;i<w.bag.getContainerSize();i++) {
            var stack=w.bag.getItem(i);
            if (stack.isEmpty()) continue;
            var box=w.box("基地仓");
            if (box==null) return;
            boolean wire=same(stack,w.product);
            int delivered=w.put(box,i,stack.getCount());
            if (delivered<=0) { w.pause("基地仓已满，请腾出空间"); return; }
            if (wire) w.job.putInt("Delivered",w.job.getInt("Delivered")+delivered);
            w.actor.putInt("UnloadedItems",w.actor.getInt("UnloadedItems")+delivered);
            return;
        }
        if (w.actor.getInt("UnloadedItems") > 0) w.hand.mind.success(HandMind.Skill.MOON, w.hand.blockPosition());
        w.actor.putBoolean("Unloaded",true);
        w.actor.putString("Message","已交货");
        w.hand.getPersistentData().remove("AstraCrewCaptain");
    }

    // Evacuation must remain possible even if a combat target or a revoked work order
    // preempts normal work. It never accesses an inventory or operates a machine.
    static boolean evacuate(ServerLevel level,HandEntity hand,BandData.Band band) {
        var job=band.workOrder.getCompound("Job");
        if (!job.getBoolean("Moon") || hand.isPassenger()) return false;
        var actor=job.getCompound(matches(job,"A",hand.getUUID())?"A":"B");
        if (!actor.getBoolean("Outside") || !actor.getBoolean("Retreat") || !CrewSpace.moon(level)) return false;
        retreat(new CrewOrder(level,hand,band));
        BandData.get(level).setDirty();
        return true;
    }

    private static void retreat(CrewOrder w) {
        w.actor.putBoolean("Retreat",true);
        w.actor.putString("Message","氧气或电量低，撤回安全处");
        var safe=w.site("安全点");
        if (safe!=null && w.level.hasChunkAt(safe)
                && call("environment",w.level,safe.above(),w.hand,w.band.commander).getBoolean("Safe")) {
            if (w.hand.blockPosition().closerThan(safe.above(),1.5)) { w.pause("安全区等待更换宇航服"); return; }
            if (w.hand.brain.walk(safe.above(),1.1)) return;
        }
        if (w.actor.hasUUID("Ship") && call("return",w.level,w.hand.blockPosition(),w.hand,w.band.commander).getBoolean("Ok")) {
            w.actor.putBoolean("Outside",false);
            w.actor.putString("Message","已回舱，等待更换宇航服");
            return;
        }
        var exit=BlockPos.of(w.actor.getLong("Exit"));
        if (!w.hand.brain.walk(exit,1.15) && w.hand.brain.routeDeferred(exit)) w.pause("氧气不足，撤离受阻 "+exit.toShortString());
    }

    private static void inspect(CrewOrder w) {
        if (!w.reach("供氧机")) return;
        var pos=w.site("供氧机");
        var r=call("read",w.level,pos,w.hand,w.band.commander);
        if (!r.getBoolean("Known")) { w.pause("无法读取供氧设备或无权限，请检查 " + pos.toShortString()); return; }
        int pressure=r.getInt("Pressure");
        boolean active=r.getBoolean("Active");
        String readings="供氧运行="+active+" 气压="+pressure+" 电量="+r.getInt("Power")
                +" 储氧="+r.getInt("Oxygen")+" mB 水="+r.getInt("Water")+" mB";
        w.job.putString("Readings",readings);
        if (!r.getBoolean("Enabled")) { w.pause("设备关闭，请玩家开启 "+pos.toShortString()); return; }
        if (r.contains("Breach")) { w.pause("密封或支柱异常，请玩家修复 "+BlockPos.of(r.getLong("Breach")).toShortString()); return; }
        if (r.getInt("Power")<r.getInt("MinPower")) { w.pause("外部供电不足，请检查电源 "+pos.toShortString()); return; }
        if (!r.getString("Need").isEmpty()) {
            w.job.remove("ReadingTime");
            supply(w,r.getString("Need"));
            return;
        }
        if (!active) { w.pause("已补给，等待设备运行 "+pos.toShortString()); return; }
        long prev=w.job.getLong("ReadingTime");
        if (prev>0 && w.now-prev<21) return;
        int earlier=w.job.getInt("PriorPressure");
        w.job.putInt("PriorPressure",pressure);
        w.job.putLong("ReadingTime",w.now);
        if (prev==0) return;
        if (pressure<earlier) {
            w.pause(readings+" 气压从 "+earlier+" 下降，请检查舱室泄漏 "+pos.toShortString());
            return;
        }
        if (r.getBoolean("Breathable") && (pressure>earlier || pressure>=95)) {
            w.job.putBoolean("ServiceDone",true);
            w.job.putString("Readings",readings+" 复核通过");
        } else w.actor.putString("Message","复测舱内气压 "+earlier+" → "+pressure);
    }

    private static void supply(CrewOrder w,String need) {
        var oxygen = w.site("供氧机");
        var tank=oxygen==null?null:w.level.getCapability(Capabilities.FluidHandler.BLOCK, oxygen, w.face("供氧机"));
        if (tank==null) { w.pause("供氧设备无可用注液面，请检查配置"); return; }
        for (int i=1;i<=6;i++) {
            var stack=w.bag.getItem(i);
            if (stack.isEmpty()) continue;
            var fluid=FluidUtil.getFluidContained(stack).orElse(null);
            int index=need.equals("水")?1:0;
            if (fluid==null || !tank.isFluidValid(index,fluid) || tank.fill(fluid,net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE)!=fluid.getAmount()) continue;
            if (stack.getCount()>1 && !w.bag.getItem(8).isEmpty()) continue;
            int before=tank.getFluidInTank(index).getAmount();
            var result=FluidUtil.tryEmptyContainer(stack.copyWithCount(1),tank,fluid.getAmount(),null,true);
            if (!result.isSuccess()) continue;
            stack.shrink(1);
            w.bag.setItem(stack.isEmpty()?i:8,result.getResult());
            int delta=tank.getFluidInTank(index).getAmount()-before;
            w.job.putInt("Filled",w.job.getInt("Filled")+delta);
            w.actor.putString("Message","实际补入"+need+" "+delta+" mB，等待复查");
            return;
        }
        int tankSlot=need.equals("水")?1:0;
        if (request(w,need,stack -> FluidUtil.getFluidContained(stack).map(fluid ->
                tank.isFluidValid(tankSlot,fluid)
                && tank.fill(fluid,net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE)==fluid.getAmount())
                .orElse(false))) return;
        w.pause("设备缺"+need+"，等待带罐同伴或玩家补给 "+w.site("供氧机").toShortString());
    }

    // One request per team. Only actual readings at the equipment can create it.
    static boolean request(CrewOrder w,String reason,java.util.function.Predicate<ItemStack> accepts) {
        if (!w.book.contains("BaseSupply") || w.site("基地仓")==null) return false;
        if (w.job.contains("BaseRun")) {
            w.actor.putString("Message","等待同伴从基地仓取 "+w.job.getCompound("BaseRun").getString("Need"));
            return true;
        }
        for (String role:ROLES) {
            var actor=w.job.getCompound(role);
            if (!actor.hasUUID("Worker")) continue;
            if (!(w.level.getEntity(actor.getUUID("Worker")) instanceof HandEntity worker)) {
                w.pause("同伴暂未加载，先核对在途补给"); return true;
            }
            for (int i=1;i<=6;i++) {
                var item=worker.jobs.freight.getItem(i);
                if (!item.isEmpty() && accepts.test(item)) {
                    w.pause("等待携带"+reason+"的同伴处理"); return true;
                }
            }
        }
        for (var entry:w.book.getList("BaseSupply",10)) {
            var row=(CompoundTag)entry;
            var sample=NeoCivilCompat.item(row);
            if (sample.isEmpty() || !accepts.test(sample) || row.getInt("Amount")<=0
                    || Demand.allowance(w,true,sample)==null) continue;
            String best=null;
            double score=Double.MAX_VALUE;
            for (String name:ROLES) {
                var candidate=w.job.getCompound(name);
                if (!candidate.getBoolean("Outside") || candidate.getBoolean("Retreat")
                        || !candidate.hasUUID("Worker") || !(w.level.getEntity(candidate.getUUID("Worker")) instanceof HandEntity h)
                        || !h.isAlive() || h.isPassenger() || h.getTarget()!=null || h.recovery.urgent()
                        || w.band.effectiveOrder(h.getUUID())!=BandData.Order.WORK || space(h)<0
                        || CrewSpace.air(h)<budget(new CrewOrder(w.level,h,w.band))) continue;
                double cost=Math.sqrt(w.site("基地仓").distToCenterSqr(h.position()))
                        + h.mind.assignmentCost(HandMind.Skill.MOON) + h.mind.lessons.routeCost(h.blockPosition(),w.site("基地仓"));
                if (cost<score) { score=cost; best=name; }
            }
            if (best==null) { w.pause("没有氧气和背包余量充足的同伴"); return true; }
            var request=(CompoundTag)sample.copyWithCount(1).save(NeoCivilCompat.REGISTRIES);
            request.putString("Runner",best);
            request.putString("Need",reason);
            request.putLong("Until",w.now+300);
            w.job.put("BaseRun",request);
            w.actor.putString("Message","向"+w.job.getCompound(best).getString("Name")+"求助补给 "+reason);
            return true;
        }
        return false;
    }

    private static int space(HandEntity worker) {
        for (int i=1;i<=6;i++) if (worker.jobs.freight.getItem(i).isEmpty()) return i;
        return -1;
    }

    private static void collect(CrewOrder w) {
        var task=w.job.getCompound("BaseRun");
        var supply=NeoCivilCompat.item(task);
        var row=Demand.allowance(w,true,supply);
        int slot=space(w.hand);
        if (row==null || row.getInt("Amount")<1 || slot<0 || w.now>=task.getLong("Until")
                || w.job.getBoolean("ServiceDone") || task.getString("Need").equals("胶带") && w.job.getBoolean("LunarGT")) {
            w.job.remove("BaseRun");
            return;
        }
        var box=w.box("基地仓");
        if (box==null) return;
        if (count(box,supply)<=row.getInt("Min") || w.take("基地仓",box,supply,1,slot)!=1) {
            w.job.remove("BaseRun");
            w.pause("基地仓缺货或触及保留量 "+supply.getHoverName().getString());
            return;
        }
        row.putInt("Amount",row.getInt("Amount")-1);
        w.job.putInt("BaseTaken",w.job.getInt("BaseTaken")+1);
        w.actor.putString("Message","领到 "+task.getString("Need")+"，回设备复检");
        w.job.remove("BaseRun");
    }

    private LunarService() {}
}
