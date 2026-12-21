package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import cn.minerealms.astracivilization.storage.NpcStoragePath;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.items.ItemHandlerHelper;
import static cn.minerealms.astracivilization.bandfolk.Response.*;

/** One pass per team and loaded dimension. Rescue > life support > production. */
final class Watch {
    private final ServerLevel level;
    private final BandData.Band band;
    private final CompoundTag book,job,log;
    private final List<PathfinderMob> available;
    private final StringJoiner status;
    private final long now;

    Watch(ServerLevel level,BandData.Band band,CompoundTag log,List<PathfinderMob> actors,StringJoiner status) {
        this.level=level;
        this.band=band;
        this.log=log;
        book=band.workOrder;
        job=book.getCompound("Job");
        available=actors;
        this.status=status;
        now=level.getGameTime();
    }

    private BlockPos location(String name) {
        var mark=book.getCompound(name);
        if (!level.dimension().location().toString().equals(mark.getString("World"))
                || mark.hasUUID("Issuer") && !band.canManage(mark.getUUID("Issuer"))) return null;
        var pos=BlockPos.of(mark.getLong("At"));
        return level.hasChunkAt(pos) && CrewSpace.mayUse(level,pos,band.commander) ? pos : null;
    }

    private static CompoundTag kit(PathfinderMob mob) { return mob.getPersistentData().getCompound(KEY); }

    void run() {
        // Suit consumption for an active expedition is already handled by LunarService.
        var exposed=new ArrayList<PathfinderMob>();
        for (var mob:available) {
            boolean nativeAir=safe(level,BlockPos.containing(mob.getEyePosition()),mob);
            boolean mission=mob instanceof HandEntity h && CrewOrder.assigned(level,h)
                    && job.getBoolean("Moon") && CrewSpace.moon(level);
            if (!nativeAir) {
                String mode=!mission && now%20==0 ? "consume" : "suit";
                int air=CrewSpace.call(mode,level,mob.blockPosition(),mob,band.commander).getInt("Seconds");
                if (air<40) exposed.add(mob);
            }
        }
        available.removeAll(exposed);
        for (var mob:exposed) rescue(mob);
        available.removeIf(mob -> mob.getHealth()<mob.getMaxHealth()*.45f
                || !ForgeEventFactory.getMobGriefingEvent(level,mob)
                || mob instanceof HandEntity h && (h.recovery.urgent() || h.jobs.delivery.active()
                    || h.jobs.gatherId!=null || h.jobs.buildId!=null || h.jobs.pursuingWork()));
        boolean active=job.getBoolean("Active") && job.hasUUID("Issuer") && band.canManage(job.getUUID("Issuer"));
        String base=book.contains("值守站") ? "值守站" : active && job.getBoolean("Moon") ? "供氧机" : null;
        if (base!=null && location(base)!=null) habitat(base,location(base));
        if (!gt() || !active || job.contains("Line") || job.getBoolean("Cooperate")) return;
        boolean moon=job.getString("Stage").equals("月面");
        String mill=moon?"月面机器":job.contains("Mill")?job.getString("Mill"):"机器";
        var pos=location(mill);
        if (pos!=null && FactoryGT.allowed(level,pos,band.commander)
                && (moon || job.getString("Inspecting").equals(mill)
                && (job.getInt("Need")>0 || job.getInt("Pending")>0))) {
            long stored=GridPlan.stored(level,pos);
            if (stored>=0 && stored<Math.max(128,job.getLong("MinEU"))) job.putBoolean("Blackout",true);
            if (job.getBoolean("Blackout") && stored>=Math.max(1024,job.getLong("MinEU")*2)) job.remove("Blackout");
            if (job.getBoolean("Blackout") && stored>=0 && GridPlan.enabled(level,pos))
                power(mill,pos,"产线补电");
            if (!moon && job.getLong("RequestUntil")>now && job.getString("Stage").equals("备料")
                    && job.getInt("Pending")==0 && job.getInt("Need")>0 && job.hasUUID("Team")
                    && band.commander.equals(job.getUUID("Team")) && job.getCompound("A").hasUUID("Worker")
                    && level.getEntity(job.getCompound("A").getUUID("Worker")) instanceof HandEntity lead
                    && band.commander.equals(lead.commander()) && band.effectiveOrder(lead.getUUID())==BandData.Order.WORK
                    && lead.getTarget()==null && lead.isAlive() && lead.jobs.freight.getItem(7).isEmpty())
                produce(new CrewOrder(level,lead,band),pos);
        }
        String hatch=moon?"月面维护仓":"维护仓";
        var at=location(hatch);
        if ((moon || job.getString("Stage").equals("巡检") || job.getString("Stage").equals("领胶带")
                || job.getInt("Pending")>0) && at!=null && FactoryGT.allowed(level,at,band.commander) && FactoryGT.hatch(level,at)
                && FactoryGT.broken(level,at) && !job.contains("Workshop") && !job.contains("TapeFrom"))
            patch(hatch,at);
    }

    private void habitat(String name,BlockPos pos) {
        var state=CrewSpace.call("read",level,pos,null,band.commander);
        if (!state.getBoolean("Known")) { status.add("值守设备不可读 "+pos.toShortString()); return; }
        int minimum=state.getInt("MinPower");
        int energy=state.getInt("Power");
        int pressure=state.getInt("Pressure");
        boolean active=state.getBoolean("Active");
        String need=state.getString("Need");
        status.add("供氧 "+pos.toShortString()+" 电量 "+energy+" 气压 "+pressure);
        if (!state.getBoolean("Enabled")) { status.add("手动关闭，等玩家开启"); return; }
        if (state.contains("Breach")) {
            status.add("请玩家修复破口 "+BlockPos.of(state.getLong("Breach")).toShortString());
            return;
        }
        // Recharging a low reserve is not another outage. Keep the two thresholds separate.
        boolean crisis=energy<minimum || !need.isEmpty() || !active || !state.getBoolean("Breathable");
        if (crisis && !book.contains("Outage")) {
            book.putLong("Outage",now);
            log.putInt("Incidents",log.getInt("Incidents")+1);
            changed();
        }
        if (energy<minimum*3) book.putBoolean("ChargingStation",true);
        if (energy>=minimum*8) book.remove("ChargingStation");
        if (book.getBoolean("ChargingStation")) power(name,pos,"供氧抢电");
        if (!need.isEmpty() && !job.contains("BaseRun")) fluid(name,pos,need);
        if (now-log.getLong("Sample")<20 && log.contains("Sample")) return;
        int earlier=log.contains("Pressure")?log.getInt("Pressure"):pressure;
        if (active && pressure<earlier) status.add("设备运行但气压下降 "+earlier+"→"+pressure);
        if (!crisis && pressure>=earlier && (pressure>earlier || pressure>=95) && book.contains("Outage")) {
            book.remove("Outage");
            log.putInt("Restored",log.getInt("Restored")+1);
        }
        log.putInt("Pressure",pressure);
        log.putLong("Sample",now);
        changed();
    }

    private void produce(CrewOrder order,BlockPos pos) {
        if (available.stream().noneMatch(m->ready(kit(m),"Stock"))) { job.remove("RequestUntil"); return; }
        var maker=assign("Stock","协产",pos,stack -> GridPlan.canMake(order,stack));
        if (maker==null) return;
        var bag=kit(maker);
        var lot=ItemStack.of(bag.getCompound("Stock"));
        boolean sent=GridPlan.supply(order,lot);
        if (lot.isEmpty()) bag.remove("Stock");
        else bag.put("Stock",lot.save(new CompoundTag()));
        job.remove("RequestUntil");
        if (sent) {
            job.putString("Partner",maker.getName().getString());
            log.putInt("Produced",log.getInt("Produced")+1);
        }
        changed();
    }

    private void changed() { BandData.get(level).setDirty(); }

    private void rescue(PathfinderMob victim) {
        var armor=victim.getItemBySlot(EquipmentSlot.CHEST);
        if (armor.isEmpty() || suit(armor)) {
            PathfinderMob helper=ready(kit(victim),"Suit") ? victim
                    : assign("Suit","救援",victim.blockPosition(),null);
            if (helper!=null && (helper==victim || helper.distanceToSqr(victim)<=6.25 && helper.hasLineOfSight(victim))) {
                var bag=kit(helper);
                var spare=ItemStack.of(bag.getCompound("Suit"));
                if (armor.isEmpty()) bag.remove("Suit");
                else bag.put("Suit",armor.save(new CompoundTag()));
                victim.setItemSlot(EquipmentSlot.CHEST,spare);
                log.putInt("Rescued",log.getInt("Rescued")+1);
                status.add(helper.getName().getString()+" 换装救援 "+victim.getName().getString());
                changed();
                return;
            }
        }
        var safe=location("避难点");
        if (safe==null || !safe.closerToCenterThan(victim.position(),32) || !safe(level,safe.above(),null)
                || !safe(level,safe.above(2),null) || !level.isEmptyBlock(safe.above()) || !level.isEmptyBlock(safe.above(2))
                || !level.getBlockState(safe).isFaceSturdy(level,safe,Direction.UP)) {
            status.add(victim.getName().getString()+" 缺氧，无可用避难点 "+victim.blockPosition().toShortString());
            return;
        }
        if (approach(victim,safe.above(),"撤离",true)) status.add(victim.getName().getString()+" 撤往 "+safe.toShortString());
        else status.add("撤离受阻 "+victim.blockPosition().toShortString());
    }

    private boolean approach(PathfinderMob mob,BlockPos pos,String task,boolean feet) {
        var kit=kit(mob);
        if (kit.contains("Blocked") && kit.getLong("Blocked")==pos.asLong() && kit.getLong("Retry")>now) return false;
        boolean continuing=kit.getLong("Until")>now && kit.getLong("At")==pos.asLong();
        boolean there=feet ? mob.blockPosition().equals(pos)
                : pos.closerToCenterThan(mob.position(),2.75) && NpcStoragePath.canReachFrom(level,mob,pos,mob.getEyePosition());
        var nav=mob.getNavigation();
        if (there) nav.stop();
        else if (!continuing || nav.isDone() || now%40==0) {
            var path=feet ? nav.createPath(pos,0) : NpcStoragePath.approach(level,mob,pos);
            if (!feet && (path==null || !path.canReach())) {
                // A sealed controller may only have one reachable face. Also consider standing
                // two blocks out, including diagonals; never carve a path through the seal.
                Set<BlockPos> options=new LinkedHashSet<>();
                for (var candidate:BlockPos.betweenClosed(pos.offset(-2,-1,-2),pos.offset(2,1,2))) {
                    if (!level.hasChunkAt(candidate) || !level.isEmptyBlock(candidate)
                            || !level.isEmptyBlock(candidate.above())
                            || !level.getBlockState(candidate.below()).isFaceSturdy(level,candidate.below(),Direction.UP)) continue;
                    var spot=net.minecraft.world.phys.Vec3.atBottomCenterOf(candidate);
                    if (pos.closerToCenterThan(spot,2.75)
                            && NpcStoragePath.canReachFrom(level,mob,pos,spot.add(0,mob.getEyeHeight(),0)))
                        options.add(candidate.immutable());
                }
                if (!options.isEmpty()) path=nav.createPath(options,0);
            }
            if (path==null || !path.canReach() || !nav.moveTo(path,1.15)
                    || continuing && now-kit.getLong("Since")>180) {
                kit.putLong("Blocked",pos.asLong());
                // Navigation can return no path during the first tick after disembarking.
                // A worker exposed to vacuum cannot wait the five-second logistics cooldown.
                kit.putLong("Retry",now+(feet || !mob.onGround()?5:100));
                kit.remove("Until");
                return false;
            }
        }
        if (!continuing || there) kit.putLong("Since",now);
        kit.putString("Task",task);
        kit.putLong("At",pos.asLong());
        kit.putLong("Until",now+9);
        return true;
    }

    private PathfinderMob assign(String item,String task,BlockPos pos,java.util.function.Predicate<ItemStack> check) {
        var options=available.stream().filter(m -> pos.closerToCenterThan(m.position(),32) && ready(kit(m),item)
                && (check==null || check.test(ItemStack.of(kit(m).getCompound(item)))))
                .sorted(Comparator.comparingDouble(m -> score(m,pos,task))).toList();
        for (var m:options) {
            if (!approach(m,pos,task,false)) continue;
            available.remove(m);
            status.add(m.getName().getString()+" "+task);
            if (pos.closerToCenterThan(m.position(),2.75) && NpcStoragePath.canReachFrom(level,m,pos,m.getEyePosition())) return m;
            return null;
        }
        status.add(task+" 缺人、物资或安全通路");
        return null;
    }

    private double score(PathfinderMob m,BlockPos pos,String task) {
        double score=Math.sqrt(pos.distToCenterSqr(m.position()));
        if (onDuty(m) && kit(m).getString("Task").equals(task)) score-=40;
        if (m instanceof HandEntity h) score+=h.mind.lessons.routeCost(h.blockPosition(),pos)
                +h.mind.assignmentCost(HandMind.Skill.MOON);
        return score;
    }

    private Direction face(String name) { return Direction.from3DDataValue(book.getCompound(name).getInt("Face")); }

    private void power(String name,BlockPos pos,String task) {
        var actor=assign("Cell",task,pos,null);
        if (actor==null) return;
        var kit=kit(actor);
        var original=ItemStack.of(kit.getCompound("Cell"));
        var copy=original.copy();
        String units="EU";
        long delivered=0;
        if (gt() && GridPower.available(original)>0) delivered=GridPower.deliver(level,pos,face(name),copy);
        else {
            var tile=level.getBlockEntity(pos);
            var sink=tile==null?null:tile.getCapability(ForgeCapabilities.ENERGY,face(name)).orElse(null);
            var source=copy.getCapability(ForgeCapabilities.ENERGY).orElse(null);
            if (sink!=null && source!=null && sink.canReceive()) {
                int n=sink.receiveEnergy(source.extractEnergy(4096,true),true);
                if (n>0 && source.extractEnergy(n,false)==n) {
                    delivered=sink.receiveEnergy(n,false);
                    if (delivered!=n) {
                        if (delivered>0) status.add("设备实际接收量低于模拟，检查电能接口");
                    }
                }
            }
            units="FE";
        }
        if (delivered<=0) { status.add("检查电池、输入面和电压 "+pos.toShortString()); return; }
        kit.put("Cell",copy.save(new CompoundTag()));
        log.putLong(units,log.getLong(units)+delivered);
        changed();
    }

    private void patch(String name,BlockPos pos) {
        var actor=assign("Tape","抢修维护仓",pos,null);
        if (actor==null) return;
        var port=FactoryGT.port(level,pos,face(name));
        var tape=ItemStack.of(kit(actor).getCompound("Tape"));
        if (port==null || !ItemHandlerHelper.insertItem(port,tape.copy(),true).isEmpty()
                || !ItemHandlerHelper.insertItem(port,tape,false).isEmpty()) return;
        kit(actor).remove("Tape");
        log.putInt("Repairs",log.getInt("Repairs")+1);
        changed();
    }

    private void fluid(String name,BlockPos pos,String need) {
        var tile=level.getBlockEntity(pos);
        var tank=tile==null ? null : tile.getCapability(ForgeCapabilities.FLUID_HANDLER,face(name)).orElse(null);
        if (tank==null) { status.add("供氧机未开放流体面"); return; }
        int index=need.equals("水")?1:0;
        var actor=assign("Supply","补"+need,pos,stack -> FluidUtil.getFluidContained(stack)
                .map(f -> tank.isFluidValid(index,f) && tank.fill(f,FluidAction.SIMULATE)==f.getAmount()).orElse(false));
        if (actor==null) return;
        var held=ItemStack.of(kit(actor).getCompound("Supply"));
        int before=tank.getFluidInTank(index).getAmount();
        var result=FluidUtil.tryEmptyContainer(held,tank,Integer.MAX_VALUE,null,true);
        if (!result.isSuccess()) return;
        kit(actor).put("Supply",result.getResult().save(new CompoundTag()));
        log.putInt("Fluid",log.getInt("Fluid")+tank.getFluidInTank(index).getAmount()-before);
        changed();
    }
}
