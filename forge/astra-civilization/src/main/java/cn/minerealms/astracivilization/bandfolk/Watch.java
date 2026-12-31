package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import cn.minerealms.astracivilization.storage.NpcStoragePath;
import cn.minerealms.astracivilization.storage.NpcReasoning;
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
    private final CompoundTag book,job,log,colony;
    private final List<PathfinderMob> available;
    private final StringJoiner status;
    private final long now;
    private final CrewBrain brain;
    // Parallel lanes share the set for one decision, not a persistent lock.
    private final Set<BlockPos> fuelDispatches;
    private boolean airNeedsSupply;

    Watch(ServerLevel level,BandData.Band band,CompoundTag log,List<PathfinderMob> actors,StringJoiner status) {
        this.level=level;
        this.band=band;
        this.log=log;
        book=band.workOrder;
        colony=ColonyCycle.local(book,level);
        job=book.getCompound("Job");
        available=actors;
        this.status=status;
        now=level.getGameTime();
        brain=new CrewBrain(job,now);
        fuelDispatches=new HashSet<>();
    }

    private Watch(Watch parent,CompoundTag order) {
        level=parent.level;
        colony=parent.colony;
        band=parent.band;
        book=PlanetSupply.view(parent.book,order);
        job=order;
        log=parent.log;
        available=parent.available;
        status=parent.status;
        now=parent.now;
        brain=parent.brain;
        fuelDispatches=parent.fuelDispatches;
        airNeedsSupply=parent.airNeedsSupply;
    }

    private CompoundTag mark(String name) {
        if (name.startsWith("本队")) return book.getCompound(name.substring(2));
        return ColonyCycle.FACILITIES.contains(name) && colony.contains(name)?colony.getCompound(name):book.getCompound(name);
    }

    private BlockPos location(String name) {
        return location(mark(name));
    }

    private BlockPos location(CompoundTag mark) {
        if (!level.dimension().location().toString().equals(mark.getString("World"))
                || mark.hasUUID("Issuer") && !band.canManage(mark.getUUID("Issuer"))) return null;
        var pos=BlockPos.of(mark.getLong("At"));
        return level.hasChunkAt(pos) && CrewSpace.mayUse(level,pos,band.commander) ? pos : null;
    }

    private static CompoundTag kit(PathfinderMob mob) { return mob.getPersistentData().getCompound(KEY); }

    void run() {
        observe();
        brain.run();
    }

    private void observe() {
        // Suit consumption for an active expedition is already handled by LunarService.
        var exposed=new ArrayList<PathfinderMob>();
        for (var mob:available) {
            boolean nativeAir=safe(level,BlockPos.containing(mob.getEyePosition()),mob);
            boolean mission=mob instanceof HandEntity h && CrewOrder.assigned(level,h)
                    && job.getBoolean("Moon") && CrewSpace.moon(level);
            if (!nativeAir) {
                String mode=!mission && Math.floorMod(now+band.commander.hashCode(),20)==0 ? "consume" : "suit";
                int air=CrewSpace.call(mode,level,mob.blockPosition(),mob,band.commander).getInt("Seconds");
                if (air<40) {
                    var memory=kit(mob);
                    if (!memory.contains("ExposureAt") || now-memory.getLong("ExposureAt")>200)
                        brain.social(mob).airIncident(mob.blockPosition(),"缺氧撤离");
                    memory.putLong("ExposureAt",now);
                    exposed.add(mob);
                    brain.danger(mob,air,()->rescue(mob));
                }
            }
        }
        available.removeAll(exposed);
        available.removeIf(mob -> mob.getHealth()<mob.getMaxHealth()*.45f
                || !ForgeEventFactory.getMobGriefingEvent(level,mob)
                || mob instanceof HandEntity h && (h.recovery.urgent() || h.jobs.delivery.active()
                    || h.jobs.gatherId!=null || CrewBrain.building(h,job) || h.jobs.pursuingWork()));
        boolean active=job.getBoolean("Active") && job.hasUUID("Issuer") && band.canManage(job.getUUID("Issuer"));
        var checked=new HashSet<BlockPos>();
        for (String station:StationWatch.STATIONS) {
            if (colony.contains(station)) {
                var at=location(station);
                if (at!=null && checked.add(at)) habitat(station,at);
            }
            if (!book.contains(station)) continue;
            var at=location(book.getCompound(station));
            if (at!=null && checked.add(at)) habitat("本队"+station,at);
        }
        if (active && job.getBoolean("Moon") && book.contains("供氧机")) {
            var at=location("供氧机");
            if (at!=null && checked.add(at)) habitat("供氧机",at);
        }
        if (available.isEmpty()) return;
        if (active && job.contains("Workshop")) WorkshopRelief.propose(level,band,job,brain,this::relieve);
        if (!gt()) return;
        if (job.contains("Lanes")) {
            available.removeIf(mob->mob instanceof HandEntity h && CrewOrder.assigned(level,h));
            var lanes=FactoryFleet.jobs(job);
            if (!lanes.isEmpty()) {
                // Rotate equal-priority work. Rescue and life support are still proposed exactly once.
                java.util.Collections.rotate(lanes,-(int)((now/80)%lanes.size()));
                lanes.sort(java.util.Comparator.<CompoundTag>comparingInt(l->l.getCompound("Industrial")
                        .getCompound("Lot").hasUUID("Ticket")?10:l.contains("Rank")?l.getInt("Rank"):5).reversed());
                for (var lane:lanes) new Watch(this,lane).industrial();
            }
        } else industrial();
    }

    private void industrial() {
        if (job.contains("Depot") && !job.contains("Freight") && !job.getBoolean("Cycle")) return;
        if (job.contains("Depot") && colony.getBoolean("Suspended")) return;
        if (!job.getBoolean("Active") || !job.hasUUID("Issuer") || !band.canManage(job.getUUID("Issuer"))
                || job.contains("Line") || job.getBoolean("Cooperate")) return;
        boolean moon=job.getString("Stage").equals("月面");
        String mill=moon?"月面机器":job.contains("Mill")?job.getString("Mill"):"机器";
        var pos=location(mill);
        if (pos!=null && FactoryGT.allowed(level,pos,band.commander)
                && (moon || job.getString("Inspecting").equals(mill)
                && (job.getInt("Need")>0 || job.getInt("Pending")>0))) {
            long stored=GridPlan.stored(level,pos);
            PowerInquiry.recheck(job,pos,stored);
            if (stored>=0 && stored<Math.max(128,job.getLong("MinEU"))) job.putBoolean("Blackout",true);
            boolean down=job.getBoolean("Blackout");
            if (down && stored>=0 && GridPlan.enabled(level,pos))
                PowerProof.observe(level,job,pos,stored,now);
            if (down && stored>=PowerProof.target(job)) job.remove("Blackout");
            if (job.getBoolean("Blackout") && stored>=0 && GridPlan.enabled(level,pos) && !PowerProof.waitForGrid(job)) {
                if (!moon && StationWatch.GENERATORS.stream().anyMatch(book::contains))
                    brain.propose(CrewBrain.Goal.RESTART,0,"Cell",pos,()->restart(mill,pos));
                else brain.propose(CrewBrain.Goal.RESTART,0,"Cell",pos,()->power(mill,pos,"产线补电"));
            }
            if (job.contains("FuelCheck") && job.getLong("FuelCheck")==pos.asLong() && stored>job.getLong("FuelBefore")) {
                job.remove("FuelCheck");
                job.remove("FuelGrace");
                job.putLong("PowerReturned",now);
                job.putString("FuelReport","补给后机器储能已回升至 "+stored+" EU，继续核对加工产出");
                job.putString("Reason",job.getString("FuelReport"));
                job.remove("TraceAgain");
                job.remove("TraceAt");
                job.remove("TraceNeed");
                job.remove("TraceReason");
                changed();
            }
            if (!moon && job.getCompound("Industrial").contains("Help") && job.getCompound("A").hasUUID("Worker")
                    && level.getEntity(job.getCompound("A").getUUID("Worker")) instanceof HandEntity lead
                    && band.commander.equals(lead.commander()) && band.effectiveOrder(lead.getUUID())==BandData.Order.WORK
                    && lead.getTarget()==null && lead.isAlive() && ForgeEventFactory.getMobGriefingEvent(level,lead))
                brain.propose(CrewBrain.Goal.MAKE,0,"Stock",lead.blockPosition(),()->handover(lead));
            if (!moon && job.getLong("RequestUntil")>now && job.getString("Stage").equals("备料")
                    && job.getInt("Pending")==0 && job.getInt("Need")>0 && job.hasUUID("Team")
                    && band.commander.equals(job.getUUID("Team")) && job.getCompound("A").hasUUID("Worker")
                    && level.getEntity(job.getCompound("A").getUUID("Worker")) instanceof HandEntity lead
                    && band.commander.equals(lead.commander()) && band.effectiveOrder(lead.getUUID())==BandData.Order.WORK
                    && lead.getTarget()==null && lead.isAlive() && lead.jobs.freight.getItem(7).isEmpty())
                brain.propose(CrewBrain.Goal.MAKE,0,"Stock",pos,()->produce(new CrewOrder(level,lead,band),pos));
        }
        String hatch=moon?"月面维护仓":"维护仓";
        var at=location(hatch);
        if ((moon || job.getString("Stage").equals("巡检") || job.getString("Stage").equals("领胶带")
                || job.getInt("Pending")>0) && at!=null && FactoryGT.allowed(level,at,band.commander) && FactoryGT.hatch(level,at)
                && FactoryGT.broken(level,at) && !job.contains("Workshop") && !job.contains("TapeFrom"))
            brain.propose(CrewBrain.Goal.REPAIR,0,"Tape",at,()->patch(hatch,at));
    }

    private void habitat(String name,BlockPos pos) {
        boolean managed=colony.contains(name);
        boolean primary=name.equals("本队值守站");
        var record=managed?colony:primary?book:mark(name);
        var history=primary?log:record.getCompound("Watch");
        if (!primary && !record.contains("Watch")) record.put("Watch",history);
        var state=CrewSpace.call("read",level,pos,null,band.commander);
        if (managed && (!record.contains("Checked") || now-record.getLong("Checked")>=20))
            ColonyCare.sample(record,state,now);
        var incident=AirIncident.evaluate(history,state,now);
        if (incident.hold()) {
            StationWatch.hold(book,level,pos,now);
            status.add(level.dimension().location()+" "+name+" "+incident.text());
            if (available.isEmpty()) status.add("无可出勤人员，请求当地支援");
            if (!record.contains("Outage")) {
                record.putLong("Outage",now);
                log.putInt("Incidents",log.getInt("Incidents")+1);
                changed();
            }
        }
        if (!state.getBoolean("Known")) { status.add("值守设备不可读 "+pos.toShortString()); return; }
        int minimum=state.getInt("MinPower");
        int energy=state.getInt("Power");
        int pressure=state.getInt("Pressure");
        boolean active=state.getBoolean("Active");
        String need=state.getString("Need");
        status.add(name+" 供氧 "+pos.toShortString()+" 电量 "+energy+" 气压 "+pressure);
        boolean falling=history.contains("Sample") && now-history.getLong("Sample")<=60
                && pressure<history.getInt("Pressure");
        boolean crisis=energy<minimum || !need.isEmpty() || !active || !state.getBoolean("Breathable")
                || falling || state.contains("Breach");
        if (falling) history.putLong("FallingUntil",now+20);
        if (crisis || history.getLong("FallingUntil")>now)
            StationWatch.hold(book,level,pos,now);
        if (incident.isolation()) return;
        // Recharging a low reserve is not another outage. Keep the two thresholds separate.
        int deadline=StationWatch.deadline(history,pressure,energy,minimum,now);
        int runway=FactoryReview.remaining(history,now,energy,minimum);
        int travel=18;
        for (var worker:available)
            travel=Math.min(travel,(int)Math.ceil(Math.max(0,worker.blockPosition().distManhattan(pos)-2)/3.0));
        var plan=LifeSupportPlan.forecast(history,state,now,travel);
        if (!plan.warning().isEmpty()) status.add(plan.warning());
        boolean soon=runway>=0 && runway<=200 && energy<minimum*8;
        if (soon) status.add("供氧电量按当前消耗约 "+runway+" 刻到下限，提前备电");
        if (energy<minimum*3 || soon || plan.preparePower()) record.putBoolean("ChargingStation",true);
        if (energy>=minimum*8 && !plan.preparePower()) record.remove("ChargingStation");
        if (soon || energy<2L*minimum || plan.preparePower()) brain.reserveCell(pos,stack->acceptsCell(name,pos,stack));
        if (plan.late(travel)) {
            StationWatch.hold(book,level,pos,now);
            if (plan.preparePower() && plan.powerCycles()<=3 && !available.isEmpty()
                    && available.stream().noneMatch(m->ready(kit(m),"Cell")
                            && acceptsCell(name,pos,ItemStack.of(kit(m).getCompound("Cell"))))) {
                status.add("供氧将断电，未见可用随身电源，请补电 "+pos.toShortString());
                // A precautionary move cannot consume a suit or cancel the
                // existing order. Rescue of actual casualties still goes first.
                for (var worker:new ArrayList<>(available)) {
                    if (!pos.closerToCenterThan(worker.position(),9) || suit(worker.getItemBySlot(EquipmentSlot.CHEST))) continue;
                    brain.propose(CrewBrain.Goal.LIFE_SUPPORT,deadline,"Refuge",pos,()->{
                        if (available.contains(worker) && shelter(worker)) available.remove(worker);
                    });
                }
            }
        }
        int cellDue=crisis?deadline:plan.deadline(deadline,true,travel);
        if (record.getBoolean("ChargingStation"))
            brain.propose(crisis || soon || plan.preparePower()?CrewBrain.Goal.LIFE_SUPPORT:CrewBrain.Goal.RESERVE,cellDue,"Cell",pos,()->power(name,pos,"供氧抢电"));
        if (!need.isEmpty() && !job.contains("BaseRun")) {
            airNeedsSupply=true;
            brain.propose(CrewBrain.Goal.LIFE_SUPPORT,deadline,"Supply",pos,()->fluid(name,pos,need));
        } else if (!crisis && plan.prepareFluid() && !job.contains("BaseRun")) {
            airNeedsSupply=true;
            // Keep a healthy room in operation. A real outage preempts the trip.
            brain.propose(plan.fluidCycles()<=3+travel?CrewBrain.Goal.LIFE_SUPPORT:CrewBrain.Goal.RESERVE,plan.deadline(deadline,false,travel),"Supply",pos,
                    ()->fluid(name,pos,plan.fluid()));
        }
        if (now-history.getLong("Sample")<20 && history.contains("Sample")) return;
        int earlier=history.contains("Pressure")?history.getInt("Pressure"):pressure;
        if (active && pressure<earlier) status.add("设备运行但气压下降 "+earlier+"→"+pressure);
        if (incident.verified() && !crisis && pressure>=earlier && record.contains("Outage")) {
            record.remove("Outage");
            status.add(AirIncident.report(history,now));
            log.putInt("Restored",log.getInt("Restored")+1);
        }
        history.putInt("Power",energy);
        history.putInt("Pressure",pressure);
        history.putLong("Sample",now);
        changed();
    }

    private void relieve(HandEntity lead,ItemStack needed) {
        var pos=lead.blockPosition();
        var courier=assign("Stock","协作补缺",pos,stack->CrewOrder.same(stack,needed));
        if (courier!=null) {
            boolean ok=WorkshopRelief.transfer(level,band,lead,courier,needed);
            brain.feedback(courier,pos,"协作补缺",ok);
            if (ok) changed();
        }
    }

    private void produce(CrewOrder order,BlockPos pos) {
        if (available.stream().noneMatch(m->ready(kit(m),"Stock"))) { job.remove("RequestUntil"); return; }
        var maker=assign("Stock","协产",pos,stack -> GridPlan.canMake(order,stack));
        if (maker==null) return;
        var bag=kit(maker);
        var lot=ItemStack.of(bag.getCompound("Stock"));
        boolean sent=GridPlan.supply(order,lot);
        brain.feedback(maker,pos,"协产",sent);
        if (lot.isEmpty()) bag.remove("Stock");
        else bag.put("Stock",lot.save(new CompoundTag()));
        job.remove("RequestUntil");
        if (sent) {
            job.putString("Partner",maker.getName().getString());
            log.putInt("Produced",log.getInt("Produced")+1);
        }
        changed();
    }

    private void handover(HandEntity lead) {
        var state=job.getCompound("Industrial");
        var row=state.getCompound("Help");
        int slot=row.getInt("Slot");
        int amount=row.getInt("Qty");
        if (slot<1 || slot>7 || amount<=0 || !lead.jobs.freight.getItem(slot).isEmpty()) return;
        var target=lead.blockPosition();
        var helper=assign("Stock","联产备料",target,stack -> CrewOrder.same(stack,ItemStack.of(row))
                && stack.getCount()>=amount,null,row.getString("From"));
        if (helper==null) return;
        var bag=kit(helper);
        var stack=ItemStack.of(bag.getCompound("Stock"));
        lead.jobs.freight.setItem(slot,stack.split(amount));
        state.getCompound("Lot").getList("Rows",10).getCompound(slot-1).putBoolean("Loaded",true);
        if (stack.isEmpty()) bag.remove("Stock");
        else bag.put("Stock",stack.save(new CompoundTag()));
        brain.feedback(helper,target,"联产备料",true);
        job.putString("Partner",helper.getName().getString());
        state.remove("Help");
        changed();
    }

    private void changed() { BandData.get(level).setDirty(); }

    private void rescue(PathfinderMob victim) {
        var armor=victim.getItemBySlot(EquipmentSlot.CHEST);
        if (armor.isEmpty() || suit(armor)) {
            PathfinderMob helper=ready(kit(victim),"Suit") ? victim
                    : assign("Suit","救援",victim.blockPosition(),null,victim);
            if (helper!=null && (helper==victim || helper.distanceToSqr(victim)<=6.25 && helper.hasLineOfSight(victim))) {
                var bag=kit(helper);
                var spare=ItemStack.of(bag.getCompound("Suit"));
                if (armor.isEmpty()) bag.remove("Suit");
                else bag.put("Suit",armor.save(new CompoundTag()));
                victim.setItemSlot(EquipmentSlot.CHEST,spare);
                brain.helped(helper,victim);
                log.putInt("Rescued",log.getInt("Rescued")+1);
                status.add(helper.getName().getString()+" 换装救援 "+victim.getName().getString());
                changed();
                return;
            }
        }
        shelter(victim);
    }

    private boolean shelter(PathfinderMob victim) {
        var shelters=new LinkedHashSet<BlockPos>();
        for (String key:StationWatch.SHELTERS) {
            if (colony.contains(key)) shelters.add(location(key));
            if (book.contains(key)) shelters.add(location(book.getCompound(key)));
        }
        shelters.removeIf(p -> p==null || !p.closerToCenterThan(victim.position(),32)
                || !safe(level,p.above(),null) || !safe(level,p.above(2),null)
                || !level.isEmptyBlock(p.above()) || !level.isEmptyBlock(p.above(2))
                || !level.getBlockState(p).isFaceSturdy(level,p,Direction.UP));
        var routes=new ArrayList<>(shelters);
        routes.sort(Comparator.comparingDouble(p->p.distSqr(victim.blockPosition())));
        for (var safe:routes) {
            if (!approach(victim,safe.above(),"撤离",true)) continue;
            status.add(victim.getName().getString()+" 撤往 "+safe.toShortString());
            return true;
        }
        status.add(victim.getName().getString()+(routes.isEmpty()?" 缺氧，无可用避难点 ":" 撤离受阻 ")
                +victim.blockPosition().toShortString());
        return false;
    }

    private boolean approach(PathfinderMob mob,BlockPos pos,String task,boolean feet) {
        var kit=kit(mob);
        if (!feet && !"救援".equals(task) && WorkFault.waiting(kit,level,task,pos)) return false;
        boolean continuing=kit.getLong("Until")>now && kit.getLong("At")==pos.asLong() && task.equals(kit.getString("Task"));
        if (!continuing) kit.putLong("Started",now);
        boolean there=feet ? mob.blockPosition().equals(pos)
                : pos.closerToCenterThan(mob.position(),2.75) && NpcStoragePath.canReachFrom(level,mob,pos,mob.getEyePosition());
        var nav=mob.getNavigation();
        if (there) nav.stop();
        else if (!continuing || nav.isDone() || Math.floorMod(now+band.commander.hashCode(),40)==0) {
            if (!brain.canSearch(task)) {
                if (continuing) kit.putLong("Until",now+9);
                return continuing;
            }
            var path=feet ? nav.createPath(pos,0) : NpcStoragePath.approach(level,mob,pos);
            // Shared approach already checks both rings, headroom and floor hazards.
            if (path==null || !path.canReach() || !nav.moveTo(path,1.15)
                    || continuing && now-kit.getLong("Since")>180) {
                if (!feet && mob.onGround()) brain.feedback(mob,pos,task,false,WorkFault.Cause.ROUTE);
                kit.remove("Until");
                return false;
            }
        }
        if (!continuing || there) kit.putLong("Since",now);
        if (!continuing) cn.minerealms.astracivilization.storage.NpcDeliberation.consider(mob,task,switch(task) {
            case "撤离","救援","供氧抢电" -> "先保住呼吸和同伴的安全，随后再核对原工作。";
            case "补充燃料" -> "机器断电，已确认上游缺燃料，先补给再检查送电。";
            case "产线补电" -> "机器储能不足，先补电再检查生产。";
            default -> "我带着匹配的物资，可以接手这一步。";
        },true);
        kit.putString("Task",task);
        kit.putLong("At",pos.asLong());
        kit.putLong("Until",now+9);
        return true;
    }

    private PathfinderMob assign(String item,String task,BlockPos pos,java.util.function.Predicate<ItemStack> check) {
        return assign(item,task,pos,check,null);
    }

    private PathfinderMob assign(String item,String task,BlockPos pos,java.util.function.Predicate<ItemStack> check,
                                 PathfinderMob patient) {
        return assign(item,task,pos,check,patient,"");
    }

    private PathfinderMob assign(String item,String task,BlockPos pos,java.util.function.Predicate<ItemStack> check,
                                 PathfinderMob patient,String supplier) {
        record Option(PathfinderMob mob,double cost) {}
        var options=new ArrayList<Option>();
        var stalled=new ArrayList<PathfinderMob>();
        boolean nearby=false, supplied=false, deferred=false;
        for (var mob:available) {
            if (!supplier.isEmpty() && !supplier.equals("@"+mob.getUUID())) continue;
            if (task.equals("产线补电") && brain.reserved(mob,available)) continue;
            if (!pos.closerToCenterThan(mob.position(),32)) continue;
            if (task.equals("协作补缺") && mob instanceof HandEntity h && CrewOrder.assigned(level,h)) continue;
            nearby=true;
            var bag=kit(mob);
            if (!ready(bag,item) || check!=null && !check.test(ItemStack.of(bag.getCompound(item)))) continue;
            supplied=true;
            if (!canServe(mob,pos)) {
                deferred=true;
                stalled.add(mob);
                continue;
            }
            boolean remembered=brain.social(mob).checkAir(pos);
            boolean needsCheck=remembered || !item.equals("Stock") || patient!=null;
            boolean enough=!needsCheck || returnAir(mob,pos,patient!=null,true);
            if (remembered) brain.social(mob).airCheck(enough);
            if (!enough) {
                deferred=true;
                stalled.add(mob);
                NpcReasoning.failed(mob,task,pos,NpcReasoning.Cause.AIR);
                status.add(mob.getName().getString()+" 预计往返氧气不足，留在安全处");
                continue;
            }
            double cost=brain.cost(mob,pos,task,patient);
            if (!Double.isFinite(cost)) { deferred=true; stalled.add(mob); continue; }
            if (task.equals("产线补电")) {
                // Use the same reserve and load evidence for choosing the
                // carrier as for choosing between the cell and generator.
                var cell=ItemStack.of(bag.getCompound(item));
                String site=job.getString("Stage").equals("月面")?"月面机器":job.getString("Inspecting");
                long packet=GridPower.preview(level,pos,face(site),cell);
                long missing=PowerProof.target(job)-GridPlan.stored(level,pos);
                long charge=GridPower.available(cell);
                int ticks=PowerProof.ticks(job,missing,packet,charge);
                cost+=ticks>0?PowerProof.reserveCost(job,ticks,packet,charge,missing):16;
            }
            options.add(new Option(mob,cost+brain.opportunity(mob,available,item)));
        }
        options.sort(Comparator.comparingDouble(Option::cost).thenComparing(o->o.mob.getUUID()));
        for (var option:options) {
            var m=option.mob();
            if (!approach(m,pos,task,false)) {
                if (WorkFault.waiting(kit(m),level,task,pos)) stalled.add(m);
                continue;
            }
            if (options.size()>1 || !stalled.isEmpty()) NpcReasoning.plan(m,task,pos,
                "带现货去"+pos.toShortString()+"，执行"+task+"再复查",options.size()+stalled.size());
            available.remove(m);
            brain.service(item,true);
            status.add(m.getName().getString()+" "+task);
            if (pos.closerToCenterThan(m.position(),2.75) && NpcStoragePath.canReachFrom(level,m,pos,m.getEyePosition())) return m;
            return null;
        }
        // A blocked owner is evidence of stock, not proof that it can be delivered.
        if (supplier.isEmpty() && patient==null && !stalled.isEmpty()) {
            var moves=ReliefRoute.alternatives(level,band,brain,available,stalled,item,task,pos,
                    m->returnAir(m,pos,false,true));
            for (var move:moves) {
                if (!ReliefRoute.pass(level,band,move,item,task,pos,check)) continue;
                available.remove(move.donor());
                available.remove(move.receiver());
                log.putInt("Relays",log.getInt("Relays")+1);
                status.add(move.donor().getName().getString()+" 当面交给 "+move.receiver().getName().getString()+" 接力"+task);
                brain.service(item,true);
                return null;
            }
            // At most one extra approach attempt per decision. Never reserve a rescue.
            if (!moves.isEmpty() && CrewSpace.mayUse(level,pos,band.commander)) {
                var move=moves.get(0);
                if (ReliefRoute.approach(level,brain,move)) {
                    available.remove(move.donor());
                    available.remove(move.receiver());
                    status.add(move.receiver().getName().getString()+" 正在接应 "+move.donor().getName().getString());
                    brain.service(item,true);
                    return null;
                }
            }
        }
        if (supplied && nearby) brain.service(item,false);
        if (supplier.isEmpty() && (!supplied || !stalled.isEmpty() && options.isEmpty())
                && replenish(item,check,pos,task)) return null;
        String reason=!nearby?"没有空闲且获准的近邻":!supplied?"未携带匹配物资":
                deferred && options.isEmpty()?"此前尝试失败，稍后复查":"当前未能抵达，改派或复查路线";
        status.add(task+" "+pos.toShortString()+" "+reason);
        return null;
    }

    // Only the explicitly authorised public reserve is accessible to volunteers.
    // Exchange a spent container and its replacement in one server-side visit.
    // Check both ends before handing out the only spare. A sentry can reach a
    // barrel from its post yet have no permitted stance near the regulator.
    static boolean canServe(PathfinderMob actor,BlockPos site) {
        if (!actor.hasRestriction() || actor.isWithinRestriction(site)) return true;
        if (actor.isWithinRestriction(actor.blockPosition()) && site.closerToCenterThan(actor.position(),2.75)) return true;
        for (int x=-2;x<=2;x++) for (int z=-2;z<=2;z++) {
            if (x*x+z*z>5) continue;
            for (int y=-2;y<=2;y++) {
                var feet=site.offset(x,y,z);
                if (actor.isWithinRestriction(feet)
                    && site.closerToCenterThan(net.minecraft.world.phys.Vec3.atBottomCenterOf(feet),2.75)) return true;
            }
        }
        return false;
    }

    private boolean replenish(String item,java.util.function.Predicate<ItemStack> check,BlockPos target,String task) {
        if (!colony.contains("应急箱") || !Set.of("Supply","Cell","Suit","Tape").contains(item)) return false;
        if (task.equals("产线补电") && brain.saveSpare(available)) return false;
        var at=location("应急箱");
        if (at==null) return false;
        var box=PlanetSupply.store(level,band,at);
        if (box==null) return false;
        List<PathfinderMob> candidates=null;
        for (int slot=0;slot<box.getContainerSize();slot++) {
            var stock=box.getItem(slot);
            if (stock.isEmpty() || !item.equals(Response.slot(stock)) || check!=null && !check.test(stock.copyWithCount(1))) continue;
            // Rank the round trip, not responder NBT iteration order. Keep a local
            // porter at the dock when a technician is already next to the supplies.
            if (candidates==null) {
                record Trip(PathfinderMob mob,double cost) {}
                candidates=available.stream()
                        .filter(m->!(m instanceof HandEntity h && CrewOrder.assigned(level,h))
                                && at.closerToCenterThan(m.position(),32) && target.closerToCenterThan(m.position(),32)
                                && canServe(m,at) && canServe(m,target)
                                && !WorkFault.waiting(kit(m),level,task,target)
                                && circuitAir(m,at,target))
                        .map(m->new Trip(m,brain.cost(m,at,"领取应急物资",null)
                                + Math.sqrt(target.distSqr(at)) + brain.opportunity(m,available,item)))
                        .filter(t->Double.isFinite(t.cost()))
                        .sorted(Comparator.comparingDouble(Trip::cost)).map(Trip::mob).toList();
            }
            for (var actor:candidates) {
                if (Response.onDuty(actor) && "到港交接".equals(kit(actor).getString("Task"))) continue;
                if (task.equals("产线补电") && brain.reserved(actor,available)) continue;
                var supplies=kit(actor);
                var old=ItemStack.of(supplies.getCompound(item));
                if (airNeedsSupply && task.equals("补充燃料") && ready(supplies,"Supply")) continue;
                if (!old.isEmpty() && (stock.getCount()!=1 || ready(supplies,item) && (check==null || check.test(old)))) continue;
                if (!approach(actor,at,"领取应急物资",false)) continue;
                available.remove(actor);
                NpcReasoning.plan(actor,task,target,"到应急箱取货，去"+target.toShortString()+"执行"+task+"再复查",candidates.size());
                status.add(actor.getName().getString()+" 领取应急物资");
                if (!at.closerToCenterThan(actor.position(),2.75) ||
                        !NpcStoragePath.canReachFrom(level,actor,at,actor.getEyePosition())) return true;
                var one=box.removeItem(slot,1);
                if (one.isEmpty()) return true;
                if (!old.isEmpty()) box.setItem(slot,old);
                box.setChanged();
                supplies.put(item,one.save(new CompoundTag()));
                brain.feedback(actor,at,"领取应急物资",true);
                log.putInt("Refills",log.getInt("Refills")+1);
                changed();
                return true;
            }
        }
        return false;
    }

    private boolean circuitAir(PathfinderMob m,BlockPos depot,BlockPos target) {
        var start=m.blockPosition();
        if (safe(level,start.above(),m) && safe(level,depot.above(),m) && safe(level,target.above(),m)
                && safe(level,midpoint(start,depot),m) && safe(level,midpoint(depot,target),m)
                && safe(level,midpoint(target,start),m)) return true;
        int seconds=CrewSpace.call("suit",level,start,m,band.commander).getInt("Seconds");
        return seconds>=StationWatch.airVia(start,depot,target);
    }

    private static BlockPos midpoint(BlockPos a,BlockPos b) {
        return BlockPos.containing(net.minecraft.world.phys.Vec3.atCenterOf(a)
                .lerp(net.minecraft.world.phys.Vec3.atCenterOf(b),.5)).above();
    }

    // Only for an exposed trip. Never spend the last 20s of suit air on a job.
    private boolean returnAir(PathfinderMob actor,BlockPos target,boolean rescue,boolean remembered) {
        if (!remembered && target.closerToCenterThan(actor.position(),2.75)) return true;
        if (safe(level,target.above(),actor) && safe(level,BlockPos.containing(actor.getEyePosition()),actor)
                && (!remembered || safe(level,BlockPos.containing(actor.position().lerp(
                        net.minecraft.world.phys.Vec3.atCenterOf(target),.5)).above(),actor))) return true;
        var route=actor.getNavigation().getPath();
        double blocks=Math.sqrt(target.distSqr(actor.blockPosition()));
        if (route!=null && !route.isDone() && route.getTarget().closerThan(target,3))
            blocks=Math.max(blocks,route.getNodeCount()-route.getNextNodeIndex());
        int seconds=CrewSpace.call("suit",level,actor.blockPosition(),actor,band.commander).getInt("Seconds");
        return seconds>=StationWatch.airFor(blocks,rescue);
    }

    private Direction face(String name) { return Direction.from3DDataValue(mark(name).getInt("Face")); }

    // Do not dispatch both a fuel bucket and a battery for the same outage.
    // A small shortfall can be bridged by an already nearby compatible cell;
    // larger interruptions favour sustained supply. Reconsider on new meter readings.
    private void restart(String name,BlockPos mill) {
        if (available.isEmpty() || !StationWatch.pause(band.workOrder,level,now).isEmpty()) return;
        long before=GridPlan.stored(level,mill);
        if (before<0 || !GridPlan.enabled(level,mill)) return;
        long missing=PowerProof.target(job)-before;
        if (missing<=0) return;
        if (job.contains("FuelCheck") && mill.asLong()==job.getLong("FuelCheck")
                && now<job.getLong("FuelGrace")) return;
        PowerInquiry.Survey grid=null;
        if (!fuelDispatches.isEmpty()) {
            grid=PowerInquiry.survey(level,band.commander,mill);
            // A different lane may see a second dry source on the very same
            // network. Wait one decision instead of withdrawing a second drum.
            if (fuelDispatches.contains(mill) || !Collections.disjoint(grid.dry(),fuelDispatches)) {
                job.putString("PowerPlan","同网已有送油人员，下一轮复核回电和供电路径");
                return;
            }
        }
        // Estimate only. The exact cell passing the estimate must also pass the
        // live check at the machine. A spent closer cell cannot win this branch.
        double bridge=Double.POSITIVE_INFINITY;
        if (!PowerProof.pauseCell(job,now)) for (var m:available) {
            var kit=kit(m);
            if (!kit.contains("Cell") || !canServe(m,mill) || WorkFault.waiting(kit,level,"产线补电",mill)
                    || !mill.closerToCenterThan(m.position(),32) || brain.reserved(m,available)) continue;
            var cell=ItemStack.of(kit.getCompound("Cell"));
            long packet=GridPower.preview(level,mill,face(name),cell);
            long charge=GridPower.available(cell);
            int eta=PowerProof.ticks(job,missing,packet,charge);
            if (eta<0 || !returnAir(m,mill,false,true)) continue;
            double cost=Math.sqrt(mill.distToCenterSqr(m.position()))+brain.opportunity(m,available,"Cell")
                    +PowerProof.reserveCost(job,eta,packet,charge,missing);
            if (cost<bridge) {
                bridge=cost;
                PowerProof.forecast(job,m,eta,packet,missing,charge);
            }
        }
        int free=available.size();
        if (bridge<6) {
            job.putString("PowerPlan","近处电池能补足 "+missing+" EU，优先补电，保留燃料");
            power(name,mill,"产线补电",missing);
            if (available.size()<free) return;
        }
        if (now>=job.getLong("FuelProbe")) {
            generator(mill,name,missing,bridge>=6?bridge:Double.POSITIVE_INFINITY,grid);
            if (available.size()<free) return;
        }
        power(name,mill,"产线补电");
    }

    // Getting a cell to the line may be cheaper even when the generator really is dry.
    // A tie favours sustained supply. The executor checks ports and access again.
    static boolean preferCell(double bridge,double fuel) {
        return Double.isFinite(bridge) && (bridge+6<fuel);
    }

    private record FuelRoute(double distance,String why,boolean stocked,boolean carried,DrumRoute.Trip trip) {
        FuelRoute(double distance,String why,boolean stocked,boolean carried) {
            this(distance,why,stocked,carried,null);
        }
    }
    private record Feeder(String key,BlockPos at,FuelRoute route,java.util.function.Predicate<ItemStack> accepts) {}
    private FuelRoute surveyFuel(BlockPos at,java.util.function.Predicate<ItemStack> matches) {
        double best=Double.POSITIVE_INFINITY;
        String why="没人携带匹配燃料";
        boolean blocked=false;
        for (var m:available) {
            var kit=kit(m);
            if (!kit.contains("Supply") || !matches.test(ItemStack.of(kit.getCompound("Supply")))) continue;
            if (!at.closerToCenterThan(m.position(),32) || !canServe(m,at)
                    || WorkFault.waiting(kit,level,"补充燃料",at) || !returnAir(m,at,false,true)) {
                blocked=true;
                continue;
            }
            best=Math.min(best,Math.sqrt(at.distToCenterSqr(m.position())));
        }
        if (Double.isFinite(best)) return new FuelRoute(best,"有人携带匹配燃料，复核通道",true,true);
        if (blocked) why="有燃料但直送受限，尝试接力";
        if (!colony.contains("应急箱")) return new FuelRoute(best,why+"，未登记应急箱",blocked,blocked);
        var depot=location("应急箱");
        var box=depot==null?null:PlanetSupply.store(level,band,depot);
        if (box==null) return new FuelRoute(best,why+"，应急箱不可读",blocked,blocked);
        boolean found=false;
        for (int i=0;i<box.getContainerSize();i++) {
            var stack=box.getItem(i);
            if (!stack.isEmpty() && matches.test(stack.copyWithCount(1))) { found=true; break; }
        }
        if (!found) return new FuelRoute(best,why+"，应急箱无适配燃料",blocked,blocked);
        for (var m:available) {
            if (!at.closerToCenterThan(m.position(),32) || !depot.closerToCenterThan(m.position(),32)
                    || !canServe(m,at) || !canServe(m,depot)
                    || WorkFault.waiting(kit(m),level,"补充燃料",at)
                    || WorkFault.waiting(kit(m),level,"领取应急物资",depot) || !circuitAir(m,depot,at)) continue;
            best=Math.min(best,Math.sqrt(depot.distToCenterSqr(m.position()))+Math.sqrt(depot.distSqr(at))+4);
        }
        return new FuelRoute(best,why+(Double.isFinite(best)?"，可从应急箱补给":"，应急箱有货但需重查往返路线和氧气"),true,blocked);
    }

    private void generator(BlockPos mill,String name,long missing,double bridge,PowerInquiry.Survey grid) {
        if (available.isEmpty() || !StationWatch.pause(band.workOrder,level,now).isEmpty()) return;
        var options=new ArrayList<Feeder>(3);
        var reasons=new StringJoiner("；","机器 "+mill.toShortString()+" 缺电 → ","");
        for (String key:StationWatch.GENERATORS) {
            if (!book.contains(key)) continue;
            var mark=mark(key);
            var at=location(mark);
            if (at==null || !mark.hasUUID("Issuer")) {
                reasons.add(key+" 未加载、异地或授权失效");
                continue;
            }
            if (fuelDispatches.contains(at)) {
                reasons.add(key+" 已有人负责");
                continue;
            }
            if (grid==null) grid=PowerInquiry.survey(level,band.commander,mill);
            var finding=GeneratorCare.diagnose(level,mill,at,face(key),band.commander,grid);
            var tank=finding.port();
            String why=key+" "+at.toShortString()+" "+finding.state().why;
            if (tank==null) {
                reasons.add(why);
                continue;
            }
            var eligible=new java.util.function.Predicate<ItemStack>() {
                // Identical drums share a recipe check only within this survey.
                ItemStack previous=ItemStack.EMPTY;
                boolean result;
                public boolean test(ItemStack stack) {
                    if (!stack.isEmpty() && ItemStack.isSameItemSameTags(previous,stack)) return result;
                    previous=stack.copy();
                    return result=GeneratorCare.matches(level,at,tank,stack);
                }
            };
            var route=surveyFuel(at,eligible);
            if (!route.carried && hasDrums()) {
                var refill=new DrumRoute(level,band,brain).choose(available,at,"补充燃料",eligible);
                if (refill.trip()!=null && refill.trip().cost()+4<route.distance)
                    route=new FuelRoute(refill.trip().cost(),refill.reason(),true,false,refill.trip());
                else if (!route.stocked) why+=" → "+refill.reason();
            }
            reasons.add(why+" → "+route.why);
            if (route.stocked) options.add(new Feeder(key,at,route,eligible));
        }
        String explanation=reasons.toString();
        if (!explanation.equals(job.getString("SupplyChain"))) {
            job.putString("SupplyChain",explanation);
            changed();
        }
        if (options.isEmpty()) {
            job.putString("PowerPlan","暂不领取燃料，检查能否用合规电池过渡");
            job.putLong("FuelProbe",now+40);
            return;
        }
        // Stable ties keep the original registration order. A relay is still
        // possible even when no direct route can be priced this tick.
        options.sort(Comparator.comparingDouble(f->f.route.distance));
        if (preferCell(bridge,options.get(0).route.distance)) {
            int free=available.size();
            job.putString("PowerPlan","燃料运输受阻或绕路，电池能补足 "+missing+" EU，先保本批");
            power(name,mill,"产线补电",missing);
            if (free!=available.size()) return;
        }
        for (var feeder:options) {
            int count=available.size();
            PathfinderMob actor=null;
            if (feeder.route.trip!=null) drumStep(feeder.route.trip,feeder.at,feeder.accepts);
            else actor=assign("Supply","补充燃料",feeder.at,feeder.accepts);
            if (count==available.size()) continue;
            fuelDispatches.add(mill);
            fuelDispatches.add(feeder.at);
            job.putString("PowerPlan","已选"+feeder.key+" "+feeder.at.toShortString()+"，"+feeder.route.why);
            if (actor!=null) refuel(mill,feeder,actor);
            return;
        }
        job.putLong("FuelProbe",now+40);
        job.putString("FuelReport","仍未送达 "+options.get(0).at.toShortString()+"，保留原单，复查电池与接力点");
    }

    private void refuel(BlockPos mill,Feeder feeder,PathfinderMob actor) {
        var at=feeder.at;
        if (!at.equals(location(feeder.key)) || !mark(feeder.key).hasUUID("Issuer")) return;
        // Re-read the physical path at handover. Neither a prior pickup nor a
        // cached recipe ever authorizes a fill after a facing/owner change.
        var tank=GeneratorCare.dry(level,mill,at,face(feeder.key),band.commander);
        if (tank==null) return;
        var kit=kit(actor);
        var held=ItemStack.of(kit.getCompound("Supply"));
        var fuel=FluidUtil.getFluidContained(held.copy()).orElse(null);
        if (fuel==null || !GeneratorCare.matches(level,at,tank,held)) return;
        var result=FluidUtil.tryEmptyContainer(held,tank,fuel.getAmount(),null,true);
        if (!result.isSuccess()) {
            brain.feedback(actor,at,"补充燃料",false);
            job.putLong("FuelProbe",now+60);
            return;
        }
        kit.put("Supply",result.getResult().save(new CompoundTag()));
        job.putLong("FuelProbe",now+200);
        job.putLong("FuelCheck",mill.asLong());
        job.putLong("FuelGrace",now+40);
        job.putString("PowerPlan","已向"+feeder.key+" "+at.toShortString()+" 补给 "+fuel.getAmount()+" mB，等待回电再决定是否补电");
        job.putLong("FuelBefore",GridPlan.stored(level,mill));
        job.remove("PowerReturned");
        job.putString("FuelReport","已向 "+at.toShortString()+" 补充燃料，等待机器实际回电");
        log.putLong("FuelMB",log.getLong("FuelMB")+fuel.getAmount());
        brain.feedback(actor,at,"补充燃料",true);
        changed();
    }

    private void power(String name,BlockPos pos,String task) {
        power(name,pos,task,0);
    }

    private boolean acceptsCell(String name,BlockPos pos,ItemStack stack) {
        if (gt() && GridPower.available(stack)>0) return GridPower.preview(level,pos,face(name),stack)>0;
        var tile=level.getBlockEntity(pos);
        var input=tile==null?null:tile.getCapability(ForgeCapabilities.ENERGY,face(name)).orElse(null);
        var cell=stack.getCapability(ForgeCapabilities.ENERGY).orElse(null);
        return input!=null && cell!=null && input.canReceive() && cell.canExtract()
                && input.receiveEnergy(cell.extractEnergy(4096,true),true)>0;
    }

    private void power(String name,BlockPos pos,String task,long bridge) {
        boolean line=task.equals("产线补电");
        if (line && !StationWatch.pause(band.workOrder,level,now).isEmpty()) return;
        if (line && PowerProof.pauseCell(job,now)) {
            job.putString("PowerPlan","未见有效增益，暂停重复放电，继续复查现场供能与燃料");
            return;
        }
        if (line && available.stream().anyMatch(m->brain.reserved(m,available)))
            job.putString("PowerPlan","先保住供氧站的应急电池，复查可用燃料和备电");
        var actor=assign("Cell",task,pos,stack->bridge>0
                ? PowerProof.ticks(job,bridge,GridPower.preview(level,pos,face(name),stack),GridPower.available(stack))>0
                : acceptsCell(name,pos,stack));
        if (actor==null) return;
        var kit=kit(actor);
        var original=ItemStack.of(kit.getCompound("Cell"));
        var copy=original.copy();
        String units="EU";
        long delivered=0;
        if (gt() && GridPower.available(original)>0) {
            if (line) {
                long packet=GridPower.preview(level,pos,face(name),original);
                long gap=PowerProof.target(job)-GridPlan.stored(level,pos);
                long charge=GridPower.available(original);
                PowerProof.forecast(job,actor,PowerProof.ticks(job,gap,packet,charge),packet,gap,charge);
            }
            delivered=GridPower.deliver(level,pos,face(name),copy);
        }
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
        brain.feedback(actor,pos,task,delivered>0);
        if (delivered<=0) { status.add("检查电池、输入面和电压 "+pos.toShortString()); return; }
        if (units.equals("EU") && task.equals("产线补电")) {
            if (job.contains("FuelCheck") && job.getLong("FuelCheck")==pos.asLong()) {
                job.remove("FuelCheck");
                job.remove("FuelGrace");
                job.putString("FuelReport","补给后未独立确认回电，已改用电池，待核对实际产出");
            }
            PowerProof.charged(job,level,pos,delivered);
            job.putUUID("Charging",actor.getUUID());
            job.putLong("ChargeUntil",now+5);
        }
        kit.put("Cell",copy.save(new CompoundTag()));
        log.putLong(units,log.getLong(units)+delivered);
        changed();
    }

    // One packet per tick, including the four ticks between decisions. A lease is
    // valid only at this very port, with the same duty, authorization and actor.
    static void sustain(ServerLevel world,BandData.Band team,CompoundTag job) {
        long now=world.getGameTime();
        if (job.getLong("ChargeUntil")<=now || !job.hasUUID("Charging") || !job.getBoolean("Blackout")
                || !job.getBoolean("Active") || !job.hasUUID("Issuer") || !team.canManage(job.getUUID("Issuer"))
                || !gt()) return;
        String name=job.getString("Stage").equals("月面")?"月面机器":job.getString("Inspecting");
        var mark=job.contains("Depot") ? team.workOrder.getCompound("Office").getCompound("Bases")
                .getCompound(job.getCompound("Depot").getString("World")).getCompound(name)
                : team.workOrder.getCompound(name);
        if (name.isEmpty() || !mark.contains("At") || mark.hasUUID("Issuer") && !team.canManage(mark.getUUID("Issuer"))) return;
        var id=job.getUUID("Charging");
        if (!team.workOrder.getCompound("Responders").hasUUID(id.toString())) return;
        var pos=BlockPos.of(mark.getLong("At"));
        for (var level:world.getServer().getAllLevels()) {
            if (!level.dimension().location().toString().equals(mark.getString("World")) || !level.hasChunkAt(pos)
                    || !(level.getEntity(id) instanceof PathfinderMob mob)) continue;
            if (!StationWatch.pause(team.workOrder,level,now).isEmpty()) return;
            var kit=kit(mob);
            if (!kit.hasUUID("Team") || !team.commander.equals(kit.getUUID("Team")) || !kit.hasUUID("Issuer")
                    || !team.canManage(kit.getUUID("Issuer")) || !onDuty(mob) || !"产线补电".equals(kit.getString("Task"))
                    || kit.getLong("At")!=pos.asLong() || !pos.closerToCenterThan(mob.position(),2.75)
                    || !willing(level,mob,team) || !ForgeEventFactory.getMobGriefingEvent(level,mob)
                    || !NpcStoragePath.canReachFrom(level,mob,pos,mob.getEyePosition())
                    || !CrewSpace.mayUse(level,pos,team.commander) || !FactoryGT.allowed(level,pos,team.commander)
                    || !GridPlan.enabled(level,pos) || PowerProof.pauseCell(job,now)
                    || GridPlan.stored(level,pos)>=PowerProof.target(job)) return;
            var copy=ItemStack.of(kit.getCompound("Cell"));
            long n=GridPower.deliver(level,pos,Direction.from3DDataValue(mark.getInt("Face")),copy);
            if (n>0) {
                kit.put("Cell",copy.save(new CompoundTag()));
                PowerProof.charged(job,level,pos,n);
                var stats=team.workOrder.getCompound("ResponseLog");
                stats.putLong("EU",stats.getLong("EU")+n);
                BandData.get(world).setDirty();
            }
            return;
        }
    }

    private void patch(String name,BlockPos pos) {
        var actor=assign("Tape","抢修维护仓",pos,null);
        if (actor==null) return;
        var port=FactoryGT.port(level,pos,face(name));
        var tape=ItemStack.of(kit(actor).getCompound("Tape"));
        if (port==null || !ItemHandlerHelper.insertItem(port,tape.copy(),true).isEmpty()
                || !ItemHandlerHelper.insertItem(port,tape,false).isEmpty()) {
            brain.feedback(actor,pos,"抢修维护仓",false);
            status.add("维护仓未接收胶带，请核对接口方向及剩余容量 "+pos.toShortString());
            return;
        }
        brain.feedback(actor,pos,"抢修维护仓",true);
        kit(actor).remove("Tape");
        log.putInt("Repairs",log.getInt("Repairs")+1);
        changed();
    }

    private boolean hasDrums() {
        return gt() && (colony.contains("储液桶") || colony.contains("储液桶2"));
    }

    // Exactly one visit per decision. The kit is the checkpoint after a trip to
    // the depot, after decanting, and after a possible handoff to a peer.
    private void drumStep(DrumRoute.Trip trip,BlockPos target,java.util.function.Predicate<ItemStack> accepts) {
        var actor=trip.actor();
        var at=trip.next();
        if (!available.contains(actor) || !approach(actor,at,trip.action(),false)) return;
        available.remove(actor);
        brain.service("Supply",true);
        NpcReasoning.plan(actor,trip.action(),at,"从"+trip.name()+"分装，送往"+target.toShortString()+"并复查",1);
        status.add(actor.getName().getString()+" "+trip.action()+" "+at.toShortString());
        if (!at.closerToCenterThan(actor.position(),2.75) ||
                !NpcStoragePath.canReachFrom(level,actor,at,actor.getEyePosition())) return;
        boolean ok=new DrumRoute(level,band,brain).visit(trip,accepts,log);
        brain.feedback(actor,at,trip.action(),ok,WorkFault.Cause.CHANGED);
    }

    private void fluid(String name,BlockPos pos,String need) {
        var tile=level.getBlockEntity(pos);
        var tank=tile==null ? null : tile.getCapability(ForgeCapabilities.FLUID_HANDLER,face(name)).orElse(null);
        if (tank==null) { status.add("供氧机未开放流体面"); return; }
        int index=need.equals("水")?1:0;
        if (index>=tank.getTanks()) { status.add("供氧机接口缺少对应流体仓"); return; }
        java.util.function.Predicate<ItemStack> accepts=stack -> FluidUtil.getFluidContained(stack)
                .map(f -> tank.isFluidValid(index,f) && tank.fill(f,FluidAction.SIMULATE)==f.getAmount()).orElse(false);
        int free=available.size();
        var actor=assign("Supply","补"+need,pos,accepts);
        if (actor==null) {
            // Never draw a second bucket while the first is being brought in or relayed.
            if (free>0 && free==available.size() && hasDrums() && available.stream().noneMatch(m->
                    kit(m).contains("Supply") && accepts.test(ItemStack.of(kit(m).getCompound("Supply"))))) {
                var plan=new DrumRoute(level,band,brain).choose(available,pos,"补"+need,accepts);
                status.add("补"+need+" "+plan.reason());
                if (plan.trip()!=null) drumStep(plan.trip(),pos,accepts);
            }
            return;
        }
        var held=ItemStack.of(kit(actor).getCompound("Supply"));
        int before=tank.getFluidInTank(index).getAmount();
        var result=FluidUtil.tryEmptyContainer(held,tank,Integer.MAX_VALUE,null,true);
        brain.feedback(actor,pos,"补"+need,result.isSuccess());
        if (!result.isSuccess()) return;
        kit(actor).put("Supply",result.getResult().save(new CompoundTag()));
        log.putInt("Fluid",log.getInt("Fluid")+tank.getFluidInTank(index).getAmount()-before);
        changed();
    }
}
