package cn.minerealms.astracivilization.bandfolk;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.ForgeEventFactory;

/** Only automatic office assignments may change hands. No inventory, player-pinned
 * role, live maintenance tool, or machine ticket is reassigned by this path. */
final class OfficeRelief {
    private OfficeRelief() {}

    private static final Set<String> SURVEY = Set.of("清点","现货","巡检","联产清查");
    static boolean clean(CompoundTag job) {
        if (!job.getBoolean("Active") || !job.hasUUID("Rule") || !job.hasUUID("Id")
                || !job.hasUUID("Issuer") || !job.hasUUID("Team") || !job.getCompound("A").hasUUID("Worker")
                || !SURVEY.contains(job.getString("Stage")) || !FactoryFleet.parallel(job)
                || job.getCompound("Industrial").contains("Lot") || job.getInt("Pending")!=0) return false;
        for (String k : List.of("B","Line","Trial","Workshop","Inspection","Inspecting","HaulTeacher",
                "Ticket","Tool","Batch","ToolLoan","Cancel","Aborting")) if (job.contains(k)) return false;
        return true;
    }

    static void check(ServerLevel world,BandData.Band team,List<CompoundTag> jobs,long now) {
        for (var job: jobs) {
            if (!clean(job) || !team.commander.equals(job.getUUID("Team")) || !team.canManage(job.getUUID("Issuer"))) continue;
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
                    || !h.jobs.freight.isEmpty() || h.jobs.isCarrying() || h.jobs.delivery.active()
                    || h.isPassenger() || !h.canUpdate() || !level.isPositionEntityTicking(h.blockPosition())
                    || Response.onDuty(h) || HandTerrain.committed(team,h)) continue;
            if (rule.contains("Depot") && (!site.hasUUID("Issuer") || !team.canManage(site.getUUID("Issuer"))
                    || ColonyCare.hold(level,team))) continue;
            var replacement=level.getEntitiesOfClass(HandEntity.class,new AABB(pos).inflate(32),p->p!=h
                    && p.getHealth()>=.75F*p.getMaxHealth() && CrewOrders.eligible(p,team)
                    && p.canUpdate() && level.isPositionEntityTicking(p.blockPosition()) && !p.isSleeping()
                    && !p.isNoAi() && !p.recovery.hungry() && p.getTarget()==null && !p.combatReady()
                    && !p.jobs.pursuingWork() && !p.jobs.storingSupplies() && p.jobs.gatherId==null
                    && !CrewOrder.assigned(level,p) && !HandTerrain.committed(team,p)
                    && ForgeEventFactory.getMobGriefingEvent(level,p)
                    && (!rule.contains("Depot") || PlanetSupply.safe(level,p))).stream()
                    .min(Comparator.comparingDouble(p->CrewBrain.leader(p,pos,false))).orElse(null);
            if (replacement!=null) {
                replacement.jobs.interrupt(replacement);
                replacement.getNavigation().stop();
                var fresh=new CompoundTag();
                fresh.putUUID("Worker",replacement.getUUID());
                fresh.putString("Name",replacement.getName().getString());
                job.put("A",fresh);
                job.remove("Industrial");
                job.remove("Surveyed");
                job.putString("Stage","清点");
                rule.putUUID("Relieved",h.getUUID());
                rule.putUUID("Relief",replacement.getUUID());
                rule.putLong("ShiftAt",now);
                rule.putString("Shift",h.getName().getString()+" 受伤，"+replacement.getName().getString()+" 接手原单，从实物复查");
                BandData.get(world).setDirty();
            }
            return; // at most one local candidate search per office window
        }
    }
}
