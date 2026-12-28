package cn.minerealms.astracivilization.bandfolk;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.ForgeEventFactory;

/** One owner per automatic job. A new carrier must physically meet the old one.
 * During processing the GT receipt stays with the order, never copied to either NPC. */
final class OfficeRelief {
    private OfficeRelief() {}

    private static final Set<String> SURVEY = Set.of("清点","现货","巡检","联产清查");
    private static boolean automatic(CompoundTag job) {
        if (!job.getBoolean("Active") || !job.hasUUID("Rule") || !job.hasUUID("Id")
                || !job.hasUUID("Issuer") || !job.hasUUID("Team") || !job.getCompound("A").hasUUID("Worker")
                || !FactoryFleet.parallel(job) || job.getInt("Pending")!=0) return false;
        for (String k : List.of("B","Line","Trial","Workshop","Inspection","HaulTeacher",
                "Ticket","Tool","Batch","ToolLoan","Cancel","Aborting")) if (job.contains(k)) return false;
        // ProcessPlanner.inspect keeps this mark throughout a production cycle.
        // A separate inspection must not be transferred with the batch.
        if (job.contains("Inspecting")) {
            String key=job.getString("Inspecting");
            if (key.isEmpty() || !"联产加工".equals(job.getString("Stage")) || !key.equals(job.getString("Mill"))
                    || !key.equals(job.getCompound("Industrial").getCompound("Lot").getString("Key"))) return false;
        }
        return true;
    }

    static boolean clean(CompoundTag job) {
        return automatic(job) && SURVEY.contains(job.getString("Stage")) && !job.getCompound("Industrial").contains("Lot");
    }

    static boolean invited(HandEntity h,long now) {
        return h.jobs.reliefFor!=null && now<h.jobs.reliefUntil && h.jobs.reliefUntil-now<=85;
    }

    static boolean approach(ServerLevel l,HandEntity h,BandData.Band b) {
        if (!invited(h,l.getGameTime()) || !CrewOrders.eligible(h,b) || h.getTarget()!=null
                || h.recovery.hungry() || h.jobs.gatherId!=null || CrewOrder.assigned(l,h)
                || HandTerrain.committed(b,h)) return false;
        if (!(l.getEntity(h.jobs.reliefFor) instanceof HandEntity old) || !old.isAlive()
                || !b.commander.equals(old.commander()) || old.distanceToSqr(h)>40*40
                || old.getHealth()>.4F*old.getMaxHealth() || !CrewOrder.assigned(l,old)) {
            h.jobs.reliefFor=null;
            return false;
        }
        if (near(old,h)) h.getNavigation().stop();
        else h.brain.walk(old.blockPosition(),1.12);
        return true;
    }

    private static boolean near(HandEntity h,HandEntity p) {
        return h.distanceToSqr(p)<=6.25 && h.hasLineOfSight(p);
    }

    private enum Kind { SURVEY, CARGO, RECEIPT }

    private static Kind kind(ServerLevel level,HandEntity h,BandData.Band team,CompoundTag job) {
        var bag=h.jobs.freight;
        if (clean(job)) return bag.isEmpty()?Kind.SURVEY:null;
        if (!automatic(job) || job.contains("Tank") || job.contains("Steps") || job.getBoolean("Cycle")) return null;
        var state=job.getCompound("Industrial");
        if ("交货".equals(job.getString("Stage")) && !state.contains("Lot")) {
            var held=bag.getItem(0);
            if (held.isEmpty() || held.getCount()>held.getMaxStackSize() || !CrewOrder.same(held,
                    net.minecraft.world.item.ItemStack.of(job.getCompound("Product")))) return null;
            for(int i=1;i<bag.getContainerSize();i++) if(!bag.getItem(i).isEmpty()) return null;
            return Kind.CARGO;
        }
        if (!"联产加工".equals(job.getString("Stage")) || !bag.isEmpty() || state.contains("Help")
                || state.getBoolean("Return") || !net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) return null;
        var lot=state.getCompound("Lot");
        if (!lot.hasUUID("Ticket") || !lot.getBoolean("Sent") || lot.getBoolean("Checked")
                || lot.contains("Carrier") || lot.contains("Buy") || lot.contains("Reagent")) return null;
        var order=new CrewOrder(level,h,team);
        var port=IndustryPort.open(order,lot.getString("Key"));
        if (port==null || !port.error.isEmpty() || !port.matches(lot)) return null;
        var receipt=CycleReceipt.read(port);
        return CycleReceipt.owns(lot,receipt) && !receipt.getBoolean("Mismatch")?Kind.RECEIPT:null;
    }

    static void check(ServerLevel world,BandData.Band team,List<CompoundTag> jobs,long now) {
        for (var job: jobs) {
            if (!automatic(job) || !team.commander.equals(job.getUUID("Team")) || !team.canManage(job.getUUID("Issuer"))) continue;
            var rule=FactoryOffice.rule(team.workOrder,job);
            if (!rule.hasUUID("Issuer") || !job.getUUID("Issuer").equals(rule.getUUID("Issuer"))) continue;
            var actor=job.getCompound("A");
            var site=rule.getCompound(rule.contains("Depot")?"Depot":rule.contains("Freight")?"Freight":"Destination");
            var dimension=net.minecraft.resources.ResourceLocation.tryParse(site.getString("World"));
            if (!site.contains("At") || dimension==null) continue;
            var level=world.getServer().getLevel(net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.DIMENSION,dimension));
            var pos=PlanetSupply.pos(site);
            if (level==null || !level.hasChunkAt(pos)
                    || !(level.getEntity(actor.getUUID("Worker")) instanceof HandEntity h) || !h.isAlive()
                    || h.getHealth()>.4F*h.getMaxHealth() || !team.commander.equals(h.commander())
                    || !team.hands.containsKey(h.getUUID()) || team.effectiveOrder(h.getUUID())!=BandData.Order.WORK
                    || h.jobs.isCarrying() || h.jobs.delivery.active()
                    || h.isPassenger() || !h.canUpdate() || !level.isPositionEntityTicking(h.blockPosition())
                    || Response.onDuty(h) || HandTerrain.committed(team,h)) continue;
            if (rule.contains("Depot") && (!site.hasUUID("Issuer") || !team.canManage(site.getUUID("Issuer"))
                    || ColonyCare.hold(level,team))) continue;
            var kind=kind(level,h,team,job);
            if (kind==null) continue;
            var anchor=kind==Kind.SURVEY?pos:h.blockPosition();
            var replacement=level.getEntitiesOfClass(HandEntity.class,new AABB(anchor).inflate(32),p->p!=h
                    && (!invited(p,now) || h.getUUID().equals(p.jobs.reliefFor))
                    && p.getHealth()>=.75F*p.getMaxHealth() && CrewOrders.eligible(p,team)
                    && p.canUpdate() && level.isPositionEntityTicking(p.blockPosition()) && !p.isSleeping()
                    && !p.isNoAi() && !p.recovery.hungry() && p.getTarget()==null && !p.combatReady()
                    && !p.jobs.pursuingWork() && !p.jobs.storingSupplies() && p.jobs.gatherId==null
                    && !CrewOrder.assigned(level,p) && !HandTerrain.committed(team,p)
                    && ForgeEventFactory.getMobGriefingEvent(level,p)
                    && (!rule.contains("Depot") || PlanetSupply.safe(level,p))).stream()
                    .min(Comparator.comparingDouble(p->CrewBrain.leader(p,anchor,false)+(invited(p,now)?-1000:0))).orElse(null);
            if (replacement!=null) {
                if (kind==Kind.CARGO && !near(h,replacement)) {
                    replacement.jobs.reliefFor=h.getUUID();
                    replacement.jobs.reliefUntil=now+80;
                    rule.putString("Shift","持货人受伤，"+replacement.getName().getString()+" 正前往当面接货");
                    return;
                }
                replacement.jobs.reliefFor=null;
                replacement.jobs.interrupt(replacement);
                replacement.getNavigation().stop();
                var fresh=new CompoundTag();
                fresh.putUUID("Worker",replacement.getUUID());
                fresh.putString("Name",replacement.getName().getString());
                String action;
                if (kind==Kind.CARGO) {
                    var bag=replacement.jobs.freight;
                    if (!bag.isEmpty()) return;
                    bag.setItem(0,h.jobs.freight.removeItemNoUpdate(0));
                    h.jobs.freight.setChanged();
                    action="当面交货，接手实物 ×"+bag.getItem(0).getCount();
                } else if (kind==Kind.RECEIPT) {
                    var lot=job.getCompound("Industrial").getCompound("Lot");
                    // A second worker cannot claim credit for a demonstration they did not see.
                    lot.remove("SignedObservation");
                    lot.putBoolean("Relieved",true);
                    action="沿用在机批次，只收取原批成品";
                } else {
                    job.remove("Industrial");
                    job.remove("Surveyed");
                    job.putString("Stage","清点");
                    action="从实物复查";
                }
                job.put("A",fresh);
                replacement.jobs.routeTicks=0;
                replacement.jobs.dispatchAfter=now;
                new CrewOrder(level,replacement,team).receipt();
                rule.putInt("Shifts",Math.min(999,rule.getInt("Shifts")+1));
                rule.putUUID("Relieved",h.getUUID());
                rule.putUUID("Relief",replacement.getUUID());
                rule.putLong("ShiftAt",now);
                rule.putString("Shift",h.getName().getString()+" 受伤，"+replacement.getName().getString()+" 接手原单，"+action);
                BandData.get(world).setDirty();
            }
            return; // at most one local candidate search per office window
        }
    }
}
