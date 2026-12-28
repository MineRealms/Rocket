package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcSocial;
import cn.minerealms.astracivilization.storage.NpcReasoning;
import cn.minerealms.astracivilization.storage.NpcDeliberation;
import cn.minerealms.astracivilization.storage.ResidentMind;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;

/** One bounded decision round per team and dimension. Candidates have already
 * passed consent checks. Scores rank them; only the executor can spend a resource. */
final class CrewBrain {
    enum Goal { RESCUE, LIFE_SUPPORT, REPAIR, RESTART, MAKE, RESERVE }
    private record Intent(Goal goal,int deadline,String slot,BlockPos site,Runnable action) {}
    private int cursor=-1;
    private int assessed=-1;
    private final Map<UUID,Double> coverage=new HashMap<>();
    private final Map<String,Integer> remaining=new HashMap<>();
    // Snapshot only for scoring this round. The chosen worker is removed from
    // the pool. Execution always re-reads the kit and the live machine interface.
    private final Map<String,Set<UUID>> readyBySlot=new HashMap<>();
    private int paths=4;
    // A spare is only a spare when the remaining carriers can still cover
    // the same number of live stations. Counting cells misses incompatible
    // inputs and two stations both relying on a single local volunteer.
    private final Map<BlockPos,Predicate<ItemStack>> lowStations=new LinkedHashMap<>();
    private int lastPool=-1;
    private final Set<UUID> protectedCells=new HashSet<>();
    private boolean shortReserve;

    void reserveCell(BlockPos station,Predicate<ItemStack> usable) {
        lowStations.put(station,usable);
        lastPool=-1;
    }

    boolean reserved(PathfinderMob actor,List<PathfinderMob> pool) {
        if (lowStations.isEmpty()) return false;
        cellCover(pool);
        return protectedCells.contains(actor.getUUID());
    }

    boolean saveSpare(List<PathfinderMob> pool) {
        if (lowStations.isEmpty()) return false;
        cellCover(pool);
        return shortReserve;
    }

    // The pool only shrinks during a decision. No cross-tick cache or path search.
    private void cellCover(List<PathfinderMob> pool) {
        if (lastPool==pool.size()) return;
        lastPool=pool.size();
        protectedCells.clear();
        if (pool.size()>32) {
            for (var member:pool) protectedCells.add(member.getUUID());
            shortReserve=true;
            return;
        }
        int[] reach=new int[lowStations.size()];
        for (int i=0;i<pool.size();i++) {
            var actor=pool.get(i);
            var kit=actor.getPersistentData().getCompound(Response.KEY);
            if (!Response.ready(kit,"Cell")) continue;
            var stack=ItemStack.of(kit.getCompound("Cell"));
            int j=0;
            for (var entry:lowStations.entrySet()) {
                var site=entry.getKey();
                if (site.closerToCenterThan(actor.position(),32) && Watch.canServe(actor,site)
                        && entry.getValue().test(stack)) reach[j]|=1<<i;
                j++;
            }
        }
        int all=cover(reach,0);
        shortReserve=all<reach.length;
        if (all>0) for (int i=0;i<pool.size();i++)
            if (cover(reach,1<<i)<all) protectedCells.add(pool.get(i).getUUID());
    }

    static int cover(int[] reach,int skip) {
        int[] assigned=new int[32];
        int total=0;
        int[] seen=new int[1];
        for (int station=0;station<reach.length;station++) {
            seen[0]=skip;
            if (place(station,reach,assigned,seen)) total++;
        }
        return total;
    }
    private static boolean place(int station,int[] reach,int[] assigned,int[] seen) {
        for (int ids=reach[station];ids!=0;ids&=ids-1) {
            int bit=Integer.lowestOneBit(ids);
            if ((seen[0]&bit)!=0) continue;
            seen[0]|=bit;
            int carrier=Integer.numberOfTrailingZeros(bit);
            if (assigned[carrier]==0 || place(assigned[carrier]-1,reach,assigned,seen)) {
                assigned[carrier]=station+1;
                return true;
            }
        }
        return false;
    }

    // A fresh decision round shares its path budget across concurrent lanes. Evacuation
    // and rescue do not queue behind ordinary freight. Never charge for an existing path.
    boolean canSearch(String task) {
        if ("撤离".equals(task) || "救援".equals(task)) return true;
        if (paths==0) return false;
        paths--;
        return true;
    }
    private final List<Intent> choices=new ArrayList<>();
    private final Map<UUID,ResidentMind> minds=new HashMap<>();
    private final CompoundTag job;
    private final long now;

    CrewBrain(CompoundTag job,long now) {
        this.job=job;
        this.now=now;
    }

    void propose(Goal goal,String slot,Runnable task) {
        propose(goal,0,slot,task);
    }

    void propose(Goal goal,int deadline,String slot,Runnable task) {
        propose(goal,deadline,slot,null,task);
    }

    void propose(Goal goal,int deadline,String slot,BlockPos site,Runnable task) {
        choices.add(new Intent(goal,deadline,slot,site,task));
        remaining.merge(slot,1,Integer::sum);
    }

    // When several requests compete for one versatile worker prefer a specialist.
    // This is a tie breaker, never a reason to defer a life-critical task.
    double opportunity(PathfinderMob actor,List<PathfinderMob> pool,String current) {
        double penalty=0;
        for (var entry:remaining.entrySet()) {
            String key=entry.getKey();
            if (current.equals(key)) continue;
            var carriers=readyBySlot.computeIfAbsent(key,k->carriers(pool,k));
            if (!carriers.contains(actor.getUUID())) continue;
            int spares=0;
            for (var other:pool) if (actor!=other && carriers.contains(other.getUUID())) spares++;
            if (spares<entry.getValue()) penalty+=24.0/(1+spares);
        }
        lookAhead(pool);
        return Math.max(penalty,coverage.getOrDefault(actor.getUUID(),0.0));
    }

    // Compare the next few destinations as well as equipment. Two carriers
    // with identical kits may cover different stations. No path searches here.
    private void lookAhead(List<PathfinderMob> pool) {
        if (assessed==cursor) return;
        assessed=cursor;
        coverage.clear();
        if (cursor<0 || pool.size()<2) return;
        var current=choices.get(cursor);
        if (current.goal==Goal.RESCUE) return;
        var stops=new ArrayList<Intent>(5);
        for (int i=cursor+1;i<choices.size() && i<=cursor+6;i++) {
            var next=choices.get(i);
            if (next.site==null || next.site.equals(current.site) && next.slot.equals(current.slot)) continue;
            if (current.goal==Goal.LIFE_SUPPORT && next.goal!=Goal.LIFE_SUPPORT) continue;
            if (stops.size()<5 && stops.stream().noneMatch(s->s.site.equals(next.site) && s.slot.equals(next.slot)))
                stops.add(next);
            var ids=readyBySlot.computeIfAbsent(next.slot,k->carriers(pool,k));
            PathfinderMob best=null;
            double first=Double.POSITIVE_INFINITY,second=first;
            for (var peer:pool) {
                if (!ids.contains(peer.getUUID()) || !next.site.closerToCenterThan(peer.position(),32)
                        || !Watch.canServe(peer,next.site)) continue;
                double cost=Math.sqrt(next.site.distToCenterSqr(peer.position()));
                if (cost<first) { second=first; first=cost; best=peer; }
                else if (cost<second) second=cost;
            }
            if (best==null) continue;
            double delay=Math.min(25,second-first);
            coverage.merge(best.getUUID(),delay,Math::max);
        }
        if (stops.size()<2 || pool.size()>32) return;
        double[][] gain=new double[pool.size()][stops.size()];
        for (int i=0;i<pool.size();i++) {
            var m=pool.get(i);
            for (int j=0;j<stops.size();j++) {
                var stop=stops.get(j);
                if (!readyBySlot.get(stop.slot).contains(m.getUUID()) || !stop.site.closerToCenterThan(m.position(),32)
                        || !Watch.canServe(m,stop.site)) continue;
                gain[i][j]=(stop.goal==Goal.LIFE_SUPPORT?64:36)-Math.sqrt(stop.site.distToCenterSqr(m.position()));
            }
        }
        double[] loss=DutyCover.losses(gain);
        for (int i=0;i<pool.size();i++) coverage.merge(pool.get(i).getUUID(),loss[i],Math::max);
    }

    private static Set<UUID> carriers(List<PathfinderMob> pool,String slot) {
        var ids=new HashSet<UUID>();
        for (var member:pool) if (Response.ready(member.getPersistentData().getCompound(Response.KEY),slot))
            ids.add(member.getUUID());
        return ids;
    }

    void danger(PathfinderMob victim,int air,Runnable rescue) {
        int priority=air*100+Math.round(40*victim.getHealth()/victim.getMaxHealth());
        choices.add(new Intent(Goal.RESCUE,priority,"Suit",victim.blockPosition(),rescue));
    }

    void run() {
        // Retain emergency ordering. Within routine work age past a long queue
        // without promoting it above a rescue or a life-support obligation.
        choices.sort(Comparator.comparingInt(this::rank).thenComparingInt(Intent::deadline));
        for (int i=0;i<choices.size();i++) {
            cursor=i;
            var choice=choices.get(i);
            remaining.computeIfPresent(choice.slot,(k,n)->n<=1?null:n-1);
            choice.action.run();
        }
    }

    private int rank(Intent offer) {
        int base=offer.goal.ordinal()*10;
        if (base<20) return base;
        var wait=job.getCompound("Unserved");
        if (!wait.contains(offer.slot)) return base;
        long age=Math.max(0,now-wait.getLong(offer.slot));
        return Math.max(19,base-(int)Math.min(36,age/80));
    }

    void service(String slot,boolean accepted) {
        var d=job.getCompound("Unserved");
        if (accepted) {
            d.remove(slot);
            if (d.isEmpty()) job.remove("Unserved");
        } else if (!d.contains(slot) || now<d.getLong(slot)) {
            d.putLong(slot,now);
            job.put("Unserved",d);
        }
    }

    // Both manual dispatch and unattended stock checks use the same ranking.
    static double leader(HandEntity hand,BlockPos target,boolean moon) {
        return Math.sqrt(hand.blockPosition().distSqr(target))+hand.mind.lessons.routeCost(hand.blockPosition(),target)
                +hand.hunger()/10.0-hand.loyalty()/10.0-(moon && CrewSpace.air(hand)>90?40:0)
                +hand.mind.assignmentCost(moon?HandMind.Skill.MOON:HandMind.Skill.FACTORY);
    }

    // Re-evaluate the obligation without replacing its ticket. A crew member may be
    // called away from production; neither emergency movement nor meals clear freight.
    static boolean committed(net.minecraft.server.level.ServerLevel level,HandEntity hand,BandData.Band band,boolean assigned) {
        if (assigned) return true;
        if (hand.jobs.delivery.active()) return false;
        // buildId only caches a parsed layout. It survives completion so that
        // latePower can reconnect the line when the player installs a source.
        return CrewOrder.latePower(level,hand,band) || Demand.poll(level,hand,band);
    }

    static boolean building(HandEntity hand,CompoundTag job) {
        return job.getBoolean("Active") && job.contains("Line")
                && (CrewOrder.matches(job,"A",hand.getUUID()) || CrewOrder.matches(job,"B",hand.getUUID())
                || LineSite.extraRole(job,hand.getUUID())!=null);
    }

    static void advance(net.minecraft.server.level.ServerLevel level,HandEntity hand,BandData.Band band) {
        if (hand.recovery.hungry() && !hand.recovery.urgent()) hand.recovery.feedOnDuty(level,band);
        else if (hand.recovery.critical()) hand.recovery.seek(level,band,true);
        else {
            hand.recovery.stopSeeking();
            CrewOrder.tick(level,hand,band);
        }
    }

    record Offer(PathfinderMob actor,net.minecraft.world.item.ItemStack stock) {}

    // Only supplies explicitly committed to the team are visible to the planner.
    static List<Offer> offers(CrewOrder w) {
        var registry=w.book.getCompound("Responders");
        if (registry.isEmpty()) return List.of();
        var offers=new ArrayList<Offer>();
        for (String key:registry.getAllKeys()) {
            if (!registry.hasUUID(key) || !(w.level.getEntity(registry.getUUID(key)) instanceof PathfinderMob helper)
                    || !Response.willing(w.level,helper,w.band)) continue;
            var kit=helper.getPersistentData().getCompound(Response.KEY);
            if (!kit.contains("Stock") || !kit.hasUUID("Issuer") || !w.band.canManage(kit.getUUID("Issuer"))
                    || !kit.hasUUID("Team") || !w.band.commander.equals(kit.getUUID("Team"))) continue;
            var lot=net.minecraft.world.item.ItemStack.of(kit.getCompound("Stock"));
            if (!lot.isEmpty()) offers.add(new Offer(helper,lot));
        }
        return offers;
    }

    static double route(HandEntity h,BlockPos pos) {
        return Math.sqrt(pos.distToCenterSqr(h.position()))*5+h.mind.lessons.routeCost(h.blockPosition(),pos)
                +h.mind.social.routeRisk(pos,"搬运");
    }

    private ResidentMind mind(PathfinderMob actor) {
        // The shared template uses the same journal and keys as the planet's normal goals.
        return minds.computeIfAbsent(actor.getUUID(),id->new ResidentMind(actor));
    }

    NpcSocial social(PathfinderMob actor) {
        return actor instanceof HandEntity hand ? hand.mind.social : mind(actor).social;
    }

    double cost(PathfinderMob mob,BlockPos pos,String task,PathfinderMob patient) {
        var kit=mob.getPersistentData().getCompound(Response.KEY);
        boolean rescue=patient!=null;
        boolean factory=task.equals("协产") || task.equals("联产备料") || task.equals("补充燃料") || task.equals("产线补电");
        double value=Math.sqrt(pos.distToCenterSqr(mob.position()));
        if (factory && !rescue && Response.gt()) value+=ShopWitness.support(mob,job,pos,now);
        if (Response.onDuty(mob) && task.equals(kit.getString("Task")) && pos.asLong()==kit.getLong("At")) value-=12;
        if (!rescue) {
            value+=social(mob).emotionalCost(task)+social(mob).routeRisk(pos,task)+NpcReasoning.risk(mob,task,pos)+NpcReasoning.approachCost(mob,task,pos);
            if (kit.getLong("RelayAfter")>now && task.equals(kit.getString("RelayTask"))
                && pos.asLong()==kit.getLong("RelaySite")
                && mob.level().dimension().location().toString().equals(kit.getString("RelayWorld"))) value-=10;
        }
        value-=NpcDeliberation.familiarity(mob,task);
        if (!(mob instanceof HandEntity)) value-=social(mob).disposition(task);
        if (rescue) {
            value+=social(mob).careCost(patient);
        }
        if (!rescue && WorkFault.waiting(kit,(net.minecraft.server.level.ServerLevel)mob.level(),task,pos))
            return Double.POSITIVE_INFINITY;
        if (mob instanceof HandEntity h) {
            var skill=rescue?HandMind.Skill.AID:factory?HandMind.Skill.FACTORY:HandMind.Skill.MOON;
            value+=h.mind.lessons.routeCost(h.blockPosition(),pos)+h.mind.assignmentCost(skill)
                    +h.mind.lessons.method("crew/"+task)+h.hunger()*.08;
            if (CrewOrder.matches(job,"A",h.getUUID()) || CrewOrder.matches(job,"B",h.getUUID())
                    || LineSite.extraRole(job,h.getUUID())!=null) value+=7;
        } else {
            var m=mind(mob);
            value+=m.routeCost(mob.blockPosition(),pos)+m.workCost("crew/"+task,pos)-m.social.mood()*.025;
        }
        if (job.getCompound("A").hasUUID("Worker")) {
            var id=job.getCompound("A").getUUID("Worker");
            value-=social(mob).bond(id)*.06;
            value+=social(mob).partnerGoalCost(id,task);
            if (!rescue && (task.equals("联产备料") || task.equals("协作补缺"))
                    && mob.level() instanceof net.minecraft.server.level.ServerLevel level
                    && level.getEntity(id) instanceof HandEntity lead && lead.isAlive()
                    && lead.distanceToSqr(mob)<=32*32)
                value+=lead.mind.social.referralCost(social(mob),task);
        }
        return value+(1-mob.getHealth()/mob.getMaxHealth())*10;
    }

    void feedback(PathfinderMob mob,BlockPos pos,String task,boolean ok) {
        feedback(mob,pos,task,ok,WorkFault.Cause.PORT);
    }

    void feedback(PathfinderMob mob,BlockPos pos,String task,boolean ok,WorkFault.Cause reason) {
        var kit=mob.getPersistentData().getCompound(Response.KEY);
        var world=(net.minecraft.server.level.ServerLevel)mob.level();
        if (ok) {
            WorkFault.clear(kit,world,task,pos);
            NpcReasoning.verified(mob,task,pos);
            if ((task.equals("协作补缺") || task.equals("联产备料")) && job.getCompound("A").hasUUID("Worker")
                    && world.getEntity(job.getCompound("A").getUUID("Worker")) instanceof HandEntity lead
                    && lead.isAlive() && lead.blockPosition().equals(pos))
                lead.mind.social.witnessDelivery(social(mob));
            if (task.equals(kit.getString("RelayTask")) && pos.asLong()==kit.getLong("RelaySite")
                    && world.dimension().location().toString().equals(kit.getString("RelayWorld"))) {
                kit.remove("RelayTask");
                kit.remove("RelaySite");
                kit.remove("RelayWorld");
            }
            if (pos.distSqr(mob.blockPosition())<=16 && (Response.safe(world,mob.blockPosition(),mob)
                    || CrewSpace.call("suit",world,mob.blockPosition(),mob,null).getInt("Seconds")>=40))
                social(mob).safePassage(pos);
        }
        else {
            WorkFault.record(kit,world,task,pos,reason);
            NpcReasoning.failed(mob,task,pos,switch(reason) {
                case ROUTE -> NpcReasoning.Cause.PATH;
                case MISSING -> NpcReasoning.Cause.STOCK;
                case LOCK,ACCESS -> NpcReasoning.Cause.ACCESS;
                case CHANGED -> NpcReasoning.Cause.CHANGED;
                case PORT -> NpcReasoning.Cause.INPUT;
                case BUSY -> NpcReasoning.Cause.BUSY;
                case UNLOADED -> NpcReasoning.Cause.OFFLINE;
            });
            kit.remove("Until");
        }
        // Many voltage packets or path polls still represent one decision.
        if (task.equals(kit.getString("Learned")) && pos.asLong()==kit.getLong("LearnedAt") && kit.getBoolean("Success")==ok && kit.getLong("Review")>now) return;
        kit.putString("Learned",task);
        kit.putLong("LearnedAt",pos.asLong());
        kit.putBoolean("Success",ok);
        kit.putLong("Review",now+120);
        int ticks=(int)Math.max(5,Math.min(1200,now-kit.getLong("Started")));
        NpcDeliberation.outcome(mob,task,ok,ticks);
        if (!ok) NpcDeliberation.consider(mob,"重新判断"+task, switch(reason) {
            case ROUTE -> "通道受阻，换路或请同伴接手。";
            case ACCESS,LOCK -> "权限不足，等待授权。";
            case MISSING -> "物资不足，要先补给。";
            default -> "现场条件有变化，稍后复查。";
        },true);
        if (mob instanceof HandEntity h) {
            h.mind.social.practiced(task,ok);
            h.mind.lessons.production("crew/"+task,ok,ticks);
            if (ok) h.mind.success(task.equals("救援")?HandMind.Skill.AID:
                    task.equals("协产") || task.equals("联产备料") || task.equals("补充燃料") || task.equals("产线补电")?HandMind.Skill.FACTORY:HandMind.Skill.MOON,pos);
        } else {
            social(mob).practiced(task,ok);
            mind(mob).result("crew/"+task,ok,ticks);
        }
    }

    void helped(PathfinderMob helper,PathfinderMob victim) {
        if (helper==victim) return;
        feedback(helper,victim.blockPosition(),"救援",true);
        social(helper).helped(social(victim));
    }
}
