package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcSocial;
import cn.minerealms.astracivilization.storage.ResidentMind;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.PathfinderMob;

/** One bounded decision round per team and dimension. Candidates have already
 * passed consent checks. Scores rank them; only the executor can spend a resource. */
final class CrewBrain {
    enum Goal { RESCUE, LIFE_SUPPORT, REPAIR, RESTART, MAKE, RESERVE }
    private record Intent(Goal goal,int deadline,Runnable action) {}
    private final List<Intent> choices=new ArrayList<>();
    private final Map<UUID,ResidentMind> minds=new HashMap<>();
    private final CompoundTag job;
    private final long now;

    CrewBrain(CompoundTag job,long now) {
        this.job=job;
        this.now=now;
    }

    void propose(Goal goal,Runnable task) { choices.add(new Intent(goal,0,task)); }

    void danger(PathfinderMob victim,int air,Runnable rescue) {
        int priority=air*100+Math.round(40*victim.getHealth()/victim.getMaxHealth());
        choices.add(new Intent(Goal.RESCUE,priority,rescue));
    }

    void run() {
        choices.sort(Comparator.comparing(Intent::goal).thenComparingInt(Intent::deadline));
        for (var choice:choices) choice.action.run();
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
        return job.getBoolean("Active") && job.contains("Line") && CrewOrder.matches(job,"A",hand.getUUID());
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
        return Math.sqrt(pos.distToCenterSqr(h.position()))*5+h.mind.lessons.routeCost(h.blockPosition(),pos);
    }

    private ResidentMind mind(PathfinderMob actor) {
        // The shared template uses the same journal and keys as the planet's normal goals.
        return minds.computeIfAbsent(actor.getUUID(),id->new ResidentMind(actor));
    }

    private NpcSocial social(PathfinderMob actor) {
        return actor instanceof HandEntity hand ? hand.mind.social : mind(actor).social;
    }

    double cost(PathfinderMob mob,BlockPos pos,String task,PathfinderMob patient) {
        var kit=mob.getPersistentData().getCompound(Response.KEY);
        boolean rescue=patient!=null;
        boolean factory=task.equals("协产") || task.equals("联产备料") || task.equals("产线补电");
        double value=Math.sqrt(pos.distToCenterSqr(mob.position()));
        if (Response.onDuty(mob) && task.equals(kit.getString("Task")) && pos.asLong()==kit.getLong("At")) value-=12;
        if (rescue) {
            value+=social(mob).careCost(patient);
        }
        if (kit.getLong("RejectedUntil")>now && task.equals(kit.getString("RejectedTask"))
                && kit.getLong("RejectedSite")==pos.asLong()) return Double.POSITIVE_INFINITY;
        if (mob instanceof HandEntity h) {
            var skill=rescue?HandMind.Skill.AID:factory?HandMind.Skill.FACTORY:HandMind.Skill.MOON;
            value+=h.mind.lessons.routeCost(h.blockPosition(),pos)+h.mind.assignmentCost(skill)
                    +h.mind.lessons.method("crew/"+task)+h.hunger()*.08;
            if (CrewOrder.matches(job,"A",h.getUUID()) || CrewOrder.matches(job,"B",h.getUUID())) value+=7;
        } else {
            var m=mind(mob);
            value+=m.routeCost(mob.blockPosition(),pos)+m.workCost("crew/"+task,pos)-m.social.mood()*.025;
        }
        if (job.getCompound("A").hasUUID("Worker")) {
            var id=job.getCompound("A").getUUID("Worker");
            value-=social(mob).bond(id)*.06;
        }
        // Preserve a sole water carrier during a simultaneous power and water failure.
        if (task.equals("供氧抢电") && Response.ready(kit,"Supply")) value+=18;
        return value+(1-mob.getHealth()/mob.getMaxHealth())*10;
    }

    void feedback(PathfinderMob mob,BlockPos pos,String task,boolean ok) {
        var kit=mob.getPersistentData().getCompound(Response.KEY);
        if (!ok) {
            kit.putLong("RejectedSite",pos.asLong());
            kit.putString("RejectedTask",task);
            kit.putLong("RejectedUntil",now+40);
            kit.remove("Until");
        }
        // Many voltage packets or path polls still represent one decision.
        if (task.equals(kit.getString("Learned")) && kit.getBoolean("Success")==ok && kit.getLong("Review")>now) return;
        kit.putString("Learned",task);
        kit.putBoolean("Success",ok);
        kit.putLong("Review",now+120);
        int ticks=(int)Math.max(5,Math.min(1200,now-kit.getLong("Started")));
        if (mob instanceof HandEntity h) {
            h.mind.lessons.production("crew/"+task,ok,ticks);
            if (ok) h.mind.success(task.equals("救援")?HandMind.Skill.AID:
                    task.equals("协产") || task.equals("联产备料") || task.equals("产线补电")?HandMind.Skill.FACTORY:HandMind.Skill.MOON,pos);
        } else mind(mob).result("crew/"+task,ok,ticks);
    }

    void helped(PathfinderMob helper,PathfinderMob victim) {
        if (helper==victim) return;
        feedback(helper,victim.blockPosition(),"救援",true);
        social(helper).helped(social(victim));
    }
}
