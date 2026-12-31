package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import cn.minerealms.astracivilization.storage.NpcStoragePath;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import static cn.minerealms.astracivilization.bandfolk.WorkshopRecipes.*;

/**
 * One child request per existing ticket. An offer lives in exactly one actor's
 * Claim; the only copy of the actual freight travels in that actor's saved bag.
 */
final class Workshop {
    static final String BOX = "协作箱";
    static final List<String> HELPERS = List.of("H1","H2","H3");
    static final List<String> ACTORS = List.of("A","B","H1","H2","H3");
    private static final List<String> STORES = List.of("仓库","仓库2","仓库3","原料箱");
    private final int slot;
    private final CrewOrder w;
    private final CompoundTag request, memories;
    private final ItemStack target;

    private Workshop(CrewOrder w) {
        this.w=w;
        // A moon manifest already owns slots 1-6, including the usual workshop pouch.
        slot=w.role.equals("A") && w.stage().equals("装货") ? 7 : 5;
        request=w.job.getCompound("Workshop");
        memories=request.getCompound("Stores");
        target=NeoCivilCompat.item(request.getCompound("Item"));
    }

    static boolean begin(CrewOrder w,ItemStack item,int quantity,String resume) {
        if (!w.book.contains(BOX) || !plain(item) || quantity<1 || quantity>item.getMaxStackSize()) return false;
        var r=new CompoundTag();
        r.put("Item",item.copyWithCount(quantity).save(NeoCivilCompat.REGISTRIES));
        r.putString("Resume",resume);
        r.put("Stores",new CompoundTag());
        w.job.put("Workshop",r);
        w.actor.putString("Message","请求协作 "+label(item));
        return true;
    }

    static String role(CompoundTag job,UUID worker) {
        if (!job.getBoolean("Active")) return null;
        if (CrewOrder.matches(job,"A",worker)) return "A";
        if (CrewOrder.matches(job,"B",worker)) return "B";
        if (job.contains("SiteIndex")) {
            String onSite=LineSite.extraRole(job,worker);
            if (onSite!=null) return onSite;
        }
        if (job.contains("Workshop")) for (String key : HELPERS)
            if (CrewOrder.matches(job,key,worker)) return key;
        return null;
    }

    static void tick(CrewOrder w) {
        var shop=new Workshop(w);
        if (!plain(shop.target) || w.site(BOX)==null) { w.pause("请回到协作箱所在维度并核对货单"); return; }
        if (w.actor.contains("Claim")) shop.perform(w.actor.getCompound("Claim"));
        else if (w.role.equals("A")) shop.dispatch();
    }

    private static String label(ItemStack stack) {
        return stack.getHoverName().getString()+" ×"+stack.getCount();
    }

    static String summary(CompoundTag job) {
        String report="";
        if (job.contains("Workshop")) report+="\n协作需求 "+label(NeoCivilCompat.item(job.getCompound("Workshop").getCompound("Item")));
        for(String key : ACTORS) {
            var a=job.getCompound(key);
            if (!a.contains("Claim")) continue;
            var claim=a.getCompound("Claim");
            report+="\n"+a.getString("Name")+" "+describe(claim)+" "+a.getString("Load")+" "+a.getString("Message");
        }
        if(job.contains("LastHelp")) report+="\n已搬 "+job.getInt("Hauled")+" 件，制作 "+job.getInt("Crafted")+" 次，投入燃料 "
                +job.getInt("Fuel")+" 件  "+job.getString("LastHelp");
        if (job.contains("Choice")) report+="\n本单分工  "+job.getString("Choice");
        return report;
    }

    private static String describe(CompoundTag claim) {
        return claim.getString("Task")+" "+claim.getString("Site")
                +(claim.contains("Item") ? " "+label(NeoCivilCompat.item(claim.getCompound("Item"))) : "");
    }

    private WorkFault.Cause obstacle(String key) {
        var pos=w.site(key);
        if (pos==null || !w.level.hasChunkAt(pos)) return WorkFault.Cause.UNLOADED;
        if (!w.band.canManage(w.job.getUUID("Issuer")) || !CrewSpace.mayUse(w.level,pos,w.band.commander))
            return WorkFault.Cause.ACCESS;
        var block=w.level.getBlockState(pos);
        if (!(block.is(Blocks.BARREL) || block.is(Blocks.CHEST) || block.is(Blocks.TRAPPED_CHEST))
                || !BandService.canonical(w.level,pos).pos().equals(pos) || HandStorage.streetBin(w.level,pos))
            return WorkFault.Cause.CHANGED;
        if (HandStorage.locked(w.level,pos)) return WorkFault.Cause.LOCK;
        return null;
    }

    private boolean safe(String key) { return obstacle(key)==null; }

    private Map<Item,Integer> inventory(String key,Container box) {
        var result=new LinkedHashMap<Item,Integer>();
        for(int i=0;i<box.getContainerSize();i++) {
            var stack=box.getItem(i);
            if (plain(stack)) result.merge(stack.getItem(),stack.getCount(),Integer::sum);
        }
        result.replaceAll((item,n) -> Math.max(0,n-w.reserve(key,new ItemStack(item))));
        return result;
    }

    private void observe(String key,Container box) {
        var tag=new CompoundTag();
        inventory(key,box).forEach((item,n)->tag.putInt(id(item),n));
        memories.put(key,tag);
        WorkFault.clear(w.job,w.level,"查仓",w.site(key));
        w.hand.mind.sawStock(w.job.getUUID("Issuer"),w.site(key));
    }

    private void blocked(String key,WorkFault.Cause cause) {
        var tag=new CompoundTag();
        var pos=w.site(key);
        tag.putLong("BlockedUntil",pos==null?w.now+40:WorkFault.record(w.job,w.level,"查仓",pos,cause));
        tag.putString("Obstacle",cause.label);
        memories.put(key,tag);
    }

    private void finish(String message) {
        var claim=w.actor.getCompound("Claim");
        w.job.putString("LastHelp",w.actor.getString("Name")+" "+message);
        if (w.role.equals("A")) {
            w.actor.remove("Claim");
            w.actor.remove("Message");
        } else {
            if (claim.getBoolean("Done") && w.level.getEntity(w.job.getCompound("A").getUUID("Worker")) instanceof HandEntity lead)
                lead.mind.receipt(w.hand,true);
            w.job.remove(w.role);
        }
        w.hand.jobs.routeTicks=0;
        w.hand.getNavigation().stop();
    }

    private HandEntity lead() {
        if (w.role.equals("A")) return w.hand;
        var actor=w.job.getCompound("A");
        if (actor.hasUUID("Worker") && w.level.getEntity(actor.getUUID("Worker")) instanceof HandEntity leader
                && w.band.commander.equals(leader.commander())) return leader;
        return null;
    }

    // Each completed leg produces one observation. The order owner's copy refers to the
    // approach from the bench, so evidence can be reused by a different runner next time.
    private void journey(CompoundTag claim,BlockPos to,boolean arrived) {
        if (!claim.contains("From")) return;
        int ticks=claim.getInt("Leg");
        var from=BlockPos.of(claim.getLong("From"));
        var bench=w.site(BOX);
        var leader=lead();
        w.hand.mind.lessons.route(from,to,arrived,ticks);
        if (leader!=null && !to.equals(bench)
                && (leader!=w.hand || !leader.mind.lessons.sameLeg(bench,from,to))) {
            // A helper already beside a remote store did not measure the whole trip.
            if (!arrived || from.closerThan(bench,5))
                leader.mind.lessons.routeReport(w.hand,bench,to,arrived,ticks);
        }
        claim.remove("From");
        claim.remove("Leg");
    }

    private void outcome(CompoundTag claim,WorkLessons.Job job,boolean ok) {
        int spent=claim.getInt("Effort");
        var leader=lead();
        double expected=claim.getDouble("Expected");
        if (ok) {
            w.hand.mind.lessons.feedback(w.hand,job,true,spent,expected);
            if (leader!=null && leader!=w.hand) leader.mind.lessons.feedback(w.hand,job,true,spent,expected);
        }
        if (job==WorkLessons.Job.MAKE) {
            String id=claim.getCompound("Step").getString("Recipe");
            int duration=claim.getInt("Making");
            w.hand.mind.lessons.production(id,ok,duration);
            if (leader!=null && leader!=w.hand) leader.mind.lessons.productionReport(w.hand,id,ok,duration);
        }
    }

    private void perform(CompoundTag claim) {
        claim.putLong("Heartbeat",w.now);
        // Make the reservation visible to every worker before an inventory can change.
        if (w.now-claim.getLong("Since")<5) return;
        String task=claim.getString("Task");
        boolean returning=task.equals("送回");
        boolean making=task.equals("制作");
        String key=returning || making ? BOX : claim.getString("Site");
        var pos=w.site(key);
        if (!returning && (w.role.equals("A") && w.stage().equals("装货") ? !w.bag.getItem(slot).isEmpty() : !w.bag.isEmpty())) { w.pause("背包已有货物，等待核对"); return; }
        int elapsed=WorkLessons.pulse(claim,w.now);
        var problem=obstacle(key);
        boolean allowed=problem==null;
        boolean arrived=allowed && HandStorage.inReach(w.level,w.hand,pos);
        boolean stalled=allowed && !arrived && (w.hand.brain.routeDeferred(pos)
                || w.hand.jobs.routeTicks>=48 && pos.equals(w.hand.jobs.routeTarget));
        if (allowed && !making && claim.contains("From")) {
            claim.putInt("Leg",claim.getInt("Leg")+elapsed);
            if (arrived || stalled) journey(claim,pos,arrived);
        }
        if (!allowed || stalled) {
            var cause=stalled?WorkFault.Cause.ROUTE:problem;
            String why=key+" "+cause.label+(pos==null?"":" "+pos.toShortString());
            if (returning) { w.pause(why+"，保留货物"); return; }
            if (!making) blocked(key,cause);
            else request.putLong("RetryCraft",w.now+80);
            finish(why);
            return;
        }
        WorkLessons.advance(claim,elapsed);
        if (making) {
            if (!atBench(pos,claim.getCompound("Step").contains("Raw"))) { claim.remove("Ready"); return; }
            if (claim.contains("Ready")) claim.putInt("Making",claim.getInt("Making")+elapsed);
            if (!claim.contains("Ready")) {
                w.hand.getNavigation().stop();
                w.hand.swing(InteractionHand.MAIN_HAND);
                claim.putLong("Ready",w.now+w.hand.mind.duration(HandMind.Skill.FACTORY,16));
                return;
            }
            if (claim.getLong("Ready")>w.now) return;
        }
        var box=w.box(key);
        if (box==null) {
            if (!returning && w.now-claim.getLong("Since")>240) {
                if (!making) blocked(key,HandJobs.availableTo(w.level,pos,w.hand)?WorkFault.Cause.ACCESS:WorkFault.Cause.BUSY);
                finish("容器占用或权限不足 "+key);
            }
            return;
        }
        if (returning) {
            var item=NeoCivilCompat.item(claim.getCompound("Item"));
            var freight=w.bag.getItem(slot);
            if (!CrewOrder.same(item,freight) || freight.getCount()!=item.getCount()) {
                w.pause("实物与领料记录不符，请核对背包"); return;
            }
            var n=w.put(box,slot,freight.getCount());
            w.job.putInt("Hauled",w.job.getInt("Hauled")+n);
            if (!w.bag.getItem(slot).isEmpty()) {
                claim.put("Item",w.bag.getItem(slot).save(NeoCivilCompat.REGISTRIES));
                w.pause("协作箱已满，保留未交材料"); return;
            }
            var manager=lead();
            if (manager!=null) manager.mind.lessons.reconsider(pos,w.site(claim.getString("Site")));
            outcome(claim,WorkLessons.Job.HAUL,true);
            w.hand.mind.success(HandMind.Skill.DELIVER,pos);
            claim.putBoolean("Done",true);
            finish("已送回 "+label(NeoCivilCompat.item(claim.getCompound("Reserved"))));
        } else if (making) {
            var step=claim.getCompound("Step");
            String reason=step.contains("Raw") ? WorkshopFurnace.run(w,box,step,request) : craft(w,box,step);
            if (WorkshopFurnace.RUNNING.equals(reason)) {
                w.actor.putString("Message",reason);
                w.hand.jobs.dispatchAfter=w.now+15;
                return;
            }
            if (reason!=null) {
                if (!step.contains("Raw")) outcome(claim,WorkLessons.Job.MAKE,false);
                if (reason.contains("缺燃料")) request.putBoolean("FuelNeeded",true);
                request.putString("Issue",reason);
                request.putLong("RetryCraft",w.now+40);
                finish(reason); return;
            }
            request.remove("Issue");
            request.remove("FuelNeeded");
            w.job.putInt("Crafted",w.job.getInt("Crafted")+1);
            outcome(claim,step.contains("Raw") ? WorkLessons.Job.SMELT : WorkLessons.Job.MAKE,true);
            w.hand.mind.success(HandMind.Skill.FACTORY,pos);
            w.hand.swing(InteractionHand.MAIN_HAND);
            claim.putBoolean("Done",true);
            finish("已制成 "+label(NeoCivilCompat.item(claim.getCompound("Item"))));
        } else if (task.equals("查仓")) {
            observe(key,box);
            finish("已核对 "+key);
        } else if (task.equals("领取")) {
            var item=NeoCivilCompat.item(claim.getCompound("Item"));
            if (!plain(item) || CrewOrder.count(box,item)-w.reserve(key,item)<item.getCount()) {
                observe(key,box);
                finish("库存发生变化，撤销预留 "+key); return;
            }
            int moved=w.take(key,box,item,item.getCount(),slot);
            observe(key,box);
            if (moved==0) { finish(key+" 未取到，重新核对"); return; }
            claim.putString("Task","送回");
            claim.putLong("From",w.hand.blockPosition().asLong());
            claim.put("Item",w.bag.getItem(slot).save(NeoCivilCompat.REGISTRIES));
            claim.put("Reserved",claim.getCompound("Item").copy());
            w.actor.putString("Message","正在运送 "+label(w.bag.getItem(slot)));
        }
    }

    private boolean atBench(BlockPos pos,boolean smelting) {
        var stands=new LinkedHashSet<BlockPos>();
        BlockPos furnace=null;
        for (var dir:Direction.Plane.HORIZONTAL) {
            var p=pos.relative(dir);
            if (!w.level.hasChunkAt(p) || !w.level.getBlockState(p).is(smelting ? Blocks.FURNACE : Blocks.CRAFTING_TABLE)
                    || smelting && !p.equals(w.site(WorkshopFurnace.KEY))
                    || !CrewSpace.mayUse(w.level,p,w.band.commander)) continue;
            if (HandStorage.inReach(w.level,w.hand,pos) && p.closerToCenterThan(w.hand.position(),2.75)
                    && (HandStorage.inReach(w.level,w.hand,p)
                    || HandTerrain.canTouch(w.level,w.hand,p,p.getCenter().add(0,.49,0)))) return true;
            if (smelting) furnace=p;
            // The barrel itself may hide the table. Approach the side that exposes both faces.
            for (var side:Direction.Plane.HORIZONTAL) for (var tile:List.of(pos,p)) {
                var feet=tile.relative(side);
                if (!w.level.hasChunkAt(feet) || !w.level.getFluidState(feet).isEmpty()
                        || !w.level.getBlockState(feet.below()).isFaceSturdy(w.level,feet.below(),Direction.UP)) continue;
                var center=Vec3.atBottomCenterOf(feet);
                var eyes=center.add(0,w.hand.getEyeHeight(),0);
                if (w.level.noCollision(w.hand,w.hand.getBoundingBox().move(center.subtract(w.hand.position())))
                        && NpcStoragePath.canReachFrom(w.level,w.hand,pos,eyes)
                        && NpcStoragePath.canReachFrom(w.level,w.hand,p,eyes)) stands.add(feet);
            }
        }
        if ((furnace!=null || !stands.isEmpty()) && w.now-w.actor.getCompound("Claim").getLong("Since")<200) {
            var nav=w.hand.getNavigation();
            if (!nav.isDone()) return false;
            if (stands.remove(w.hand.blockPosition())) {
                var center=Vec3.atBottomCenterOf(w.hand.blockPosition());
                if (w.hand.distanceToSqr(center)>.01) {
                    w.hand.getMoveControl().setWantedPosition(center.x,center.y,center.z,.8);
                    return false;
                }
            }
            if (furnace==null && stands.isEmpty()) return false;
            // Use the inventory transfer planner for the two required contact points.
            // Its second ring handles a return from the side hidden by the box.
            if (smelting && !w.hand.onGround()) return false;
            var path=furnace!=null ? NpcStoragePath.approach(w.level,w.hand,pos,furnace)
                    : nav.createPath(stands,0);
            if (path!=null && path.canReach() && nav.moveTo(path,1.0)) return false;
        }
        request.putString("Issue","协作箱侧面需要可够到的"+(smelting ? "授权熔炉 " : "工作台 ")+pos.toShortString());
        request.putLong("RetryCraft",w.now+60);
        finish(request.getString("Issue"));
        return false;
    }

    // While a request is in flight we never price the same missing units twice.
    // Only uncollected claims expire; the cargo of an unloaded carrier is still real.
    private boolean pending() {
        String waiting=null;
        for (String key : HELPERS) {
            var a=w.job.getCompound(key);
            if (!a.hasUUID("Worker")) continue;
            var id=a.getUUID("Worker");
            var claim=a.getCompound("Claim");
            if (!w.band.hands.containsKey(id)) {
                // Dismissal/death drops the real bag. Never recreate its contents.
                w.job.remove(key);
                memories.remove(claim.getString("Site"));
                continue;
            }
            boolean gone=w.now-claim.getLong("Heartbeat")>120 || w.band.effectiveOrder(id)!=BandData.Order.WORK;
            if ("送回".equals(claim.getString("Task")) && w.level.getEntity(id) instanceof HandEntity carrier
                    && (carrier.getHealth()<=.4f*carrier.getMaxHealth() || carrier.recovery.urgent() || Response.onDuty(carrier))
                    && relay(key,carrier,claim)) return true;
            if (gone && !claim.getString("Task").equals("送回")) {
                w.job.remove(key);
                memories.remove(claim.getString("Site"));
                continue;
            }
            waiting=(gone ? "等携货伙计返回干活 " : "等待 ")+a.getString("Name")+" "+describe(claim);
        }
        if (waiting==null) return false;
        w.actor.putString("Message",waiting);
        return true;
    }

    /** Relieve an injured runner. Only the existing leader may take over,
     * and only the current, uncredited remainder moves. An unloaded or off-duty
     * carrier keeps both the freight and the original reservation. */
    private boolean relay(String role,HandEntity carrier,CompoundTag claim) {
        if (!"A".equals(w.role) || carrier==w.hand || !carrier.isAlive() || carrier.isPassenger()
                || carrier.isTrading() || w.hand.recovery.urgent() || !w.hand.isAlive()
                || w.band.effectiveOrder(carrier.getUUID())!=BandData.Order.WORK
                || w.band.effectiveOrder(w.hand.getUUID())!=BandData.Order.WORK
                || !w.band.commander.equals(carrier.commander()) || !w.band.commander.equals(w.hand.commander())
                || !w.job.hasUUID("Issuer") || !w.band.canManage(w.job.getUUID("Issuer"))
                || !w.job.hasUUID("Team") || !w.band.commander.equals(w.job.getUUID("Team"))
                || !w.job.getBoolean("Active") || !CrewOrder.matches(w.job,"A",w.hand.getUUID())
                || !w.bag.getItem(slot).isEmpty() || claim.getBoolean("Done") || claim.contains("Relay")
                || w.actor.contains("Claim") || !safe(BOX)
                || !net.neoforged.neoforge.event.EventHooks.canEntityGrief(w.level,w.hand)
                || !net.neoforged.neoforge.event.EventHooks.canEntityGrief(w.level,carrier)) return false;
        var held=carrier.jobs.freight.getItem(5);
        var expected=NeoCivilCompat.item(claim.getCompound("Item"));
        var reserved=NeoCivilCompat.item(claim.getCompound("Reserved"));
        if (held.isEmpty() || !CrewOrder.same(held,expected) || held.getCount()!=expected.getCount()
                || !CrewOrder.same(reserved,held) || reserved.getCount()<held.getCount()) return false;
        var point=carrier.blockPosition();
        if (!w.level.hasChunkAt(point) || !CrewSpace.mayUse(w.level,point,w.band.commander)) return false;
        if (w.hand.distanceToSqr(carrier)>9 || !w.hand.hasLineOfSight(carrier)) {
            if (point.closerToCenterThan(w.hand.position(),24) && !w.hand.brain.routeDeferred(point)) {
                w.actor.putString("Message","前往接应 "+carrier.getName().getString()+" "+point.toShortString());
                w.hand.brain.walkToStorage(point,1.05);
                return true;
            }
            return false;
        }
        // Server thread, no callbacks or parallel operations between debit and credit.
        w.bag.setItem(slot,carrier.jobs.freight.removeItemNoUpdate(5));
        claim.putUUID("Relay",carrier.getUUID());
        claim.putLong("From",w.hand.blockPosition().asLong());
        claim.putLong("Heartbeat",w.now);
        claim.putLong("Pulse",w.now);
        claim.remove("Leg");
        w.actor.put("Claim",claim);
        w.job.remove(role);
        w.job.putInt("RelayCount",w.job.getInt("RelayCount")+1);
        w.actor.putString("Message","已接手 "+label(held)+"，送回协作箱");
        w.hand.getNavigation().stop();
        w.hand.jobs.routeTicks=0;
        w.receipt();
        return true;
    }

    private record Task(String action,String source,ItemStack item,CompoundTag step) {}

    private void offer(List<Task> tasks) {
        var center=w.site(BOX);
        var helpers=w.level.getEntitiesOfClass(HandEntity.class,new AABB(center).inflate(32),
                h -> h!=w.hand && w.band.hands.containsKey(h.getUUID()) && CrewOrders.eligible(h,w.band)
                        && !CrewOrder.assigned(w.level,h) && h.jobs.gatherId==null
                        && !h.isSleeping() && !HandTerrain.committed(w.band,h)
                        && (!w.book.hasUUID("Second") || w.job.getBoolean("Moon") || w.book.getUUID("Second").equals(h.getUUID())));
        int claimed=0;
        for (var task:tasks) {
            var dest=w.site(task.source);
            boolean craft=task.step!=null;
            boolean finishing=craft && !task.step.contains("Raw") && task.item.is(target.getItem());
            var candidates=helpers.stream().filter(h -> dest.closerToCenterThan(h.position(),48) && !h.brain.routeDeferred(dest)
                    && !h.recovery.hungry() && w.level.hasChunkAt(dest)
                    && CrewSpace.mayUse(w.level,dest,w.band.commander)
                    && DockRoute.safe(w.level,h,dest,center,HandJobs.delay(w.level,dest,h)));
            var skill=craft ? HandMind.Skill.FACTORY : HandMind.Skill.DELIVER;
            var job=!craft ? WorkLessons.Job.HAUL : task.step.contains("Raw") ? WorkLessons.Job.SMELT : WorkLessons.Job.MAKE;
            var pick=finishing ? w.hand : candidates.min(Comparator.comparingDouble(h ->
                    task.action.equals("查仓") ? Math.sqrt(dest.distToCenterSqr(h.position()))
                    : Math.sqrt(dest.distToCenterSqr(h.position()))+h.mind.assignmentCost(skill)
                            + h.hunger()*.08 - w.hand.mind.bond(h.getUUID())*.35
                            + h.mind.lessons.routeCost(h.blockPosition(),dest)
                            + w.hand.mind.lessons.colleague(h.getUUID(),job))).orElse(null);
            if (pick==null && claimed!=0) break;
            if (pick==null) pick=w.hand;
            if (task.action.equals("查仓") && safe(task.source)) {
                if (claimed==0 && DockRoute.inspection(w.level,w.hand,dest,center)
                        <DockRoute.inspection(w.level,pick,dest,center)-1) pick=w.hand;
                if (!craft && !Double.isFinite(DockRoute.inspection(w.level,pick,dest,center))) {
                    blocked(task.source,WorkFault.Cause.ROUTE);
                    continue;
                }
            }
            var actor=w.actor;
            if (pick!=w.hand) {
                helpers.remove(pick);
                actor=new CompoundTag();
                actor.putUUID("Worker",pick.getUUID());
                actor.putString("Name",pick.getName().getString());
                w.job.put(HELPERS.get(claimed),actor);
                pick.jobs.interrupt(pick);
                pick.getNavigation().stop();
                w.job.putInt("Assists",w.job.getInt("Assists")+1);
            }
            var claim=new CompoundTag();
            claim.putString("Task",task.action);
            claim.putString("Site",task.source);
            claim.putLong("Since",w.now);
            claim.putLong("Heartbeat",w.now);
            claim.putLong("Pulse",w.now);
            double distance=Math.sqrt(dest.distToCenterSqr(pick.position()));
            if (!craft) {
                claim.putLong("From",pick.blockPosition().asLong());
                distance+=Math.sqrt(dest.distSqr(center));
            }
            claim.putDouble("Expected",distance*5+(job==WorkLessons.Job.SMELT ? 230 : craft ? 25 : 10));
            if (!task.action.equals("查仓")) {
                double past=w.hand.mind.lessons.colleague(pick.getUUID(),job);
                w.job.putString("Choice",pick.getName().getString()+" "+job.label
                        +(past<-.4 ? "，有可靠实绩" : past>.4 ? "，复试" : "，按距离和状态选择")
                        +(craft ? "  "+task.step.getString("Recipe") : "  "+task.source));
            }
            if (!task.item.isEmpty()) claim.put("Item",task.item.save(NeoCivilCompat.REGISTRIES));
            if (craft) claim.put("Step",task.step);
            actor.put("Claim",claim);
            actor.putString("Message",describe(claim));
            if (++claimed>=HELPERS.size() || pick==w.hand) break;
        }
        w.job.putInt("Parallel",Math.max(claimed,w.job.getInt("Parallel")));
    }

    private void dispatch() {
        if (pending()) return;
        request.remove("Shortfall");
        if (!w.bag.getItem(slot).isEmpty()) { w.pause("还有未交材料，请核对货单"); return; }
        // A player can resolve the shortage at the original destination too.
        // Yield back to the parent for an on-site recount, never during a transfer.
        if (request.contains("Review") && w.now>=request.getLong("Review")) {
            w.job.remove("Workshop");
            if (request.getString("Resume").equals("施工")) w.job.remove("Restock");
            w.actor.remove("Message");
            return;
        }
        var problem=obstacle(BOX);
        if (problem!=null) { w.pause("协作箱 "+problem.label+" "+w.site(BOX).toShortString()); return; }
        var box=w.box(BOX);
        if (box==null) return;
        var local=inventory(BOX,box);
        int ready=local.getOrDefault(target.getItem(),0);
        if (!request.contains("Firing") && ready>=target.getCount()) { resume(box,target.getCount()); return; }

        var sites=new ArrayList<String>();
        var checks=new ArrayList<Task>();
        var detours=new ArrayList<Task>();
        var blocked=new StringJoiner("，");
        var total=new HashMap<>(local);
        for (var key:STORES) {
            if (w.site(key)==null) continue;
            var stock=memories.getCompound(key);
            if (stock.contains("BlockedUntil") && stock.getLong("BlockedUntil")>w.now) {
                blocked.add(key+" "+(stock.contains("Obstacle")?stock.getString("Obstacle"):"待复查")+" "+w.site(key).toShortString());
                continue;
            }
            if (!memories.contains(key) || stock.contains("BlockedUntil")) {
                boolean costly=w.hand.mind.lessons.routeCost(w.site(BOX),w.site(key))>5;
                (costly ? detours : checks).add(new Task("查仓",key,ItemStack.EMPTY,null));
                continue;
            }
            sites.add(key);
            for (String name:stock.getAllKeys()) total.merge(item(name),stock.getInt(name),Integer::sum);
        }
        if (!checks.isEmpty()) { offer(checks); return; }
        var plan=plan(local,total);
        if (!detours.isEmpty() && (plan.missing!=null || request.getBoolean("FuelNeeded"))) {
            offer(detours);
            return;
        }
        if (plan.missing!=null) {
            if (ready>0 && request.getString("Resume").equals("交货")) { resume(box,ready); return; }
            // Deliver available finished stock even when a recipe is not yet feasible.
            if (total.getOrDefault(target.getItem(),0)>ready)
                plan.pull.keySet().removeIf(i -> i!=target.getItem());
            else {
                if (w.now>=request.getLong("NextSurvey")) {
                    sites.forEach(memories::remove);
                    request.putLong("NextSurvey",w.now+160);
                }
                // Keep checking the original delivery target while waiting on a
                // route or a grant. The player may have supplied it directly.
                if (!request.contains("Review")) request.putLong("Review",w.now+220);
                if (blocked.length()>0) {
                    w.pause("库存未核实，"+blocked+"，保留原单，改查其他可用仓库或等候复查");
                    return;
                }
                boolean authorized=WorkshopRelief.permitted(w.band,w.job);
                if (!authorized && procure(box,local,total)) return;
                if (WorkshopRelief.request(w,request,box,target,target.getCount()-ready,
                        new ItemStack(plan.missing),plan.shortage)) return;
                if (authorized && procure(box,local,total)) return;
                String lack=new ItemStack(plan.missing).getHoverName().getString()+" ×"+plan.shortage;
                w.pause("协作缺 "+lack+"，请补料或提供成品");
                return;
            }
        }
        request.remove("Review");
        if (request.getBoolean("FuelNeeded") && plan.pull.isEmpty()
                && WorkshopFurnace.FUEL.stream().noneMatch(f -> local.getOrDefault(f,0)>0)
                && blocked.length()==0) {
            for (var fuel:WorkshopFurnace.FUEL)
                if (Demand.buy(w,box,new ItemStack(fuel),1)) return;
        }
        if (!plan.pull.isEmpty()) {
            var tasks=new ArrayList<Task>();
            sites.sort(Comparator.comparingDouble(k->Math.sqrt(w.site(k).distSqr(w.site(BOX)))
                    +w.hand.mind.lessons.routeCost(w.site(BOX),w.site(k))));
            for (var key:sites) {
                var stock=memories.getCompound(key);
                for (var demand:plan.pull.entrySet()) {
                    var part=demand.getKey();
                    int n=Math.min(demand.getValue(),Math.min(stock.getInt(id(part)),part.getDefaultInstance().getMaxStackSize()));
                    if (n<=0) continue;
                    tasks.add(new Task("领取",key,new ItemStack(part,n),null));
                    demand.setValue(demand.getValue()-n);
                    break; // One physical runner per source. Split the remainder on the next sweep.
                }
            }
            if (!tasks.isEmpty()) { offer(tasks); return; }
            sites.forEach(memories::remove);
            w.pause("材料记录已过期，重新查仓"); return;
        }
        if (plan.next==null) { w.pause("没有可执行的制作步骤，请核对材料和配方"); return; }
        if (request.getLong("RetryCraft")>w.now) {
            w.pause(request.contains("Issue") ? request.getString("Issue") : "工作台无法靠近，保留原单"); return;
        }
        var made=new ItemStack(item(plan.next.getString("Output")),plan.next.getInt("Yield"));
        offer(List.of(new Task("制作",BOX,made,plan.next)));
    }

    // Re-run the bounded planner against only quoted stock. Buy one material for a
    // feasible route, then replan against actual stock before making another payment.
    private boolean procure(Container box,Map<Item,Integer> local,Map<Item,Integer> total) {
        if (!w.book.contains("Prices") || !safe(Demand.MARKET)) return false;
        var pos = w.site(Demand.MARKET);
        if (pos.distManhattan(w.site(BOX))!=1 || !w.level.getBlockState(pos).is(Blocks.BARREL)) return false;
        var market=w.box(Demand.MARKET);
        if (market==null) return true;
        var quoted=new HashMap<>(total);
        var items=new ArrayList<Item>();
        for (var tag:w.book.getList("Prices",10)) {
            var row=(CompoundTag)tag;
            var sample=NeoCivilCompat.item(row);
            if (!plain(sample) || Demand.allowance(w,false,sample)==null) continue;
            int n=Math.min(row.getInt("Amount"),CrewOrder.count(market,sample)-w.reserve(Demand.MARKET,sample));
            if (n<=0) continue;
            items.add(sample.getItem());
            quoted.merge(sample.getItem(),n,Integer::sum);
        }
        if (items.isEmpty()) return false;
        var priced=plan(local,quoted);
        if (priced.missing!=null) return false;
        for (var item:items) {
            int need=priced.pull.getOrDefault(item,0)-total.getOrDefault(item,0)+local.getOrDefault(item,0);
            if (need>0 && Demand.buy(w,box,new ItemStack(item),need)) return true;
        }
        return false;
    }

    private Plan plan(Map<Item,Integer> local,Map<Item,Integer> total) {
        var next=request.contains("Firing") ? request.getCompound("Firing") : null;
        if (next==null) {
            var current=new WorkshopRecipes(w.level,w.hand.mind.lessons).plan(target.getItem(),target.getCount(),local,total);
            if (current.missing==null || w.site(WorkshopFurnace.KEY)==null
                    || total.getOrDefault(target.getItem(),0)>local.getOrDefault(target.getItem(),0)) return current;
            next=WorkshopFurnace.find(w.level,target.getItem(),total);
            if (next==null && current.missing!=target.getItem()) next=WorkshopFurnace.find(w.level,current.missing,total);
            if (next==null) return current;
        }
        var plan=new Plan(local,total);
        plan.next=next;
        if (!request.contains("Firing")) plan.consume(item(next.getString("Raw")),1);
        if (request.getBoolean("FuelNeeded")) {
            boolean found=false;
            for (var fuel:WorkshopFurnace.FUEL) if (plan.left.getOrDefault(fuel,0)>0) {
                plan.consume(fuel,1);
                found=true;
                break;
            }
            if (!found) {
                // The outstanding furnace input is a receipt, not permission to feed it again.
                if (w.now>=request.getLong("NextSurvey")) {
                    STORES.forEach(memories::remove);
                    request.putLong("NextSurvey",w.now+160);
                }
            }
        }
        return plan;
    }

    private void resume(Container box,int n) {
        String next=request.getString("Resume");
        if ("联产复查".equals(next) && w.job.getBoolean("Adaptive")) {
            TaskTrace.record(w,"复查",label(target)+" 已在协作箱，按实存重排下游");
            w.job.remove("Workshop");
            w.stage("清点");
            return;
        }
        int slot=switch(next) { case "投料","转补" -> 7; case "维护" -> 8; case "施工" -> 6; default -> 0; };
        if (!w.bag.getItem(slot).isEmpty() || w.take(BOX,box,target,n,slot)!=n) {
            w.pause("交接数量变化，请核对协作箱和背包"); return;
        }
        w.job.remove("Workshop");
        w.stage(next);
    }

    static boolean build(CrewOrder w,ItemStack item,int count) {
        int amount=Math.min(count,item.getMaxStackSize());
        if (!begin(w,item,amount,"施工")) return false;
        w.job.put("Restock",item.copyWithCount(amount).save(NeoCivilCompat.REGISTRIES));
        return true;
    }
}
