package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcReasoning;
import cn.minerealms.astracivilization.storage.NpcStoragePath;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;

/**
 * A bounded search over live carriers. Only an adjacent, visible volunteer can inherit
 * a kit. The destination and both authorizations are checked again at each handoff.
 * No serialized escrow: at every save boundary exactly one kit owns the item.
 */
final class ReliefRoute {
    private ReliefRoute() {}

    record Move(PathfinderMob donor, PathfinderMob receiver, double cost) {}
    private static CompoundTag bag(PathfinderMob m) { return m.getPersistentData().getCompound(Response.KEY); }

    static boolean allowed(ServerLevel world,BandData.Band team,PathfinderMob m) {
        var data=bag(m);
        var board=team.workOrder.getCompound("Responders");
        return m.level()==world && board.hasUUID(m.getStringUUID()) && m.getUUID().equals(board.getUUID(m.getStringUUID()))
            && data.hasUUID("Team") && team.commander.equals(data.getUUID("Team"))
            && data.hasUUID("Issuer") && team.canManage(data.getUUID("Issuer")) && Response.willing(world,m,team)
            && !(m instanceof HandEntity h && CrewOrder.assigned(world,h))
            && m.getHealth()>=m.getMaxHealth()*.45f && net.neoforged.neoforge.event.EventHooks.canEntityGrief(world,m);
    }

    private static boolean touching(PathfinderMob a,PathfinderMob b) {
        return a!=b && a.distanceToSqr(b)<=6.25 && a.hasLineOfSight(b) && b.hasLineOfSight(a);
    }

    private static boolean available(PathfinderMob m,String slot) {
        var data=bag(m);
        // A responder who just emptied a standard bucket can take the full one
        // in a face-to-face exchange. Never overwrite medicine or a partial cell.
        var held=slot.equals("Supply") && data.contains(slot)?NeoCivilCompat.item(data.getCompound(slot)):ItemStack.EMPTY;
        boolean swap=slot.equals("Supply") && held.getCount()==1 && EmergencyDrum.empty(held);
        return (!data.contains(slot) || swap) && (!Response.onDuty(m) || "接力交接".equals(data.getString("Task")));
    }

    // Only the public aid slots can move. Recipe tickets identify the exact owner of Stock.
    static boolean transferable(String slot) {
        return switch (slot) { case "Supply","Tape","Cell" -> true; default -> false; };
    }

    static List<Move> alternatives(ServerLevel world,BandData.Band team,CrewBrain brain,
                                   List<PathfinderMob> members,List<PathfinderMob> sources,
                                   String slot,String task,BlockPos destination,Predicate<PathfinderMob> safe) {
        if (!transferable(slot) || members.size()<2 || sources.isEmpty()) return List.of();
        var moves=new ArrayList<Move>();
        for (var to:members) {
            if (!available(to,slot) || !destination.closerToCenterThan(to.position(),32) || !Watch.canServe(to,destination)) continue;
            double cost=brain.cost(to,destination,task,null);
            if (!Double.isFinite(cost) || !allowed(world,team,to) || !safe.test(to)) continue;
            cost+=brain.opportunity(to,members,slot);
            for (var from:sources) {
                if (bag(from).getLong("RelayAfter")>world.getGameTime() || from==to || from.distanceToSqr(to)>256) continue;
                boolean here=touching(from,to);
                if (!here && (WorkFault.waiting(bag(to),world,"接力交接",from.blockPosition())
                        || Response.onDuty(from) && !"接力交接".equals(bag(from).getString("Task")))) continue;
                if (!allowed(world,team,from) || !bag(to).getUUID("Issuer").equals(bag(from).getUUID("Issuer"))) continue;
                boolean continuing=Response.onDuty(to) && bag(to).hasUUID("MeetWho") && from.getUUID().equals(bag(to).getUUID("MeetWho"));
                moves.add(new Move(from,to,cost+from.distanceTo(to)+(here?0:continuing?10:30)));
            }
        }
        moves.sort(Comparator.comparingDouble(Move::cost).thenComparing(m->m.receiver.getUUID())
            .thenComparing(m->m.donor.getUUID()));
        return moves;
    }

    // Walk to the window. A short renewable reservation prevents idle wandering.
    // Interruptions leave the item in its original bag; only pass() moves inventory.
    static boolean approach(ServerLevel world,CrewBrain brain,Move move) {
        var donor=move.donor;
        var worker=move.receiver;
        var kit=bag(worker);
        long now=world.getGameTime();
        var site=donor.blockPosition();
        String action="接力交接";
        if (touching(donor,worker) || !Response.safe(world,BlockPos.containing(donor.getEyePosition()),worker)) return false;
        boolean same=Response.onDuty(worker) && action.equals(kit.getString("Task")) && kit.hasUUID("MeetWho")
            && donor.getUUID().equals(kit.getUUID("MeetWho")) && kit.getLong("At")==site.asLong();
        var nav=worker.getNavigation();
        if (!same || nav.isDone() || now-kit.getLong("MeetStart")>140) {
            if (!brain.canSearch(action)) return false;
            var path=same && now-kit.getLong("MeetStart")>140 ? null : NpcStoragePath.meet(world,worker,donor);
            if (path==null || !path.canReach() || !Response.safe(world,path.getTarget().above(),worker)
                    || !nav.moveTo(path,1.15)) {
                brain.feedback(worker,site,action,false,WorkFault.Cause.ROUTE);
                return false;
            }
        }
        if (!same) {
            kit.putUUID("MeetWho",donor.getUUID());
            kit.putLong("MeetStart",now);
            NpcReasoning.plan(worker,action,site,"去"+site.toShortString()+"附近接过物资，再送往设备",1);
        }
        donor.getNavigation().stop();
        for (var bag:List.of(kit,bag(donor))) {
            bag.putLong("Until",now+9);
            bag.putString("Task",action);
            bag.putLong("At",site.asLong());
        }
        return true;
    }

    static boolean pass(ServerLevel world,BandData.Band team,Move move,String slot,String task,
                        BlockPos site,Predicate<ItemStack> filter) {
        var donor=move.donor;
        var receiver=move.receiver;
        if (!transferable(slot) || !world.hasChunkAt(site) || !CrewSpace.mayUse(world,site,team.commander)
                || !allowed(world,team,donor) || !allowed(world,team,receiver) || !touching(donor,receiver)
                || !available(receiver,slot) || !site.closerToCenterThan(receiver.position(),32)) return false;
        var src=bag(donor);
        var dest=bag(receiver);
        long now=world.getGameTime();
        if (!src.getUUID("Issuer").equals(dest.getUUID("Issuer")) || !Response.ready(src,slot)
                || src.getLong("RelayAfter")>now || WorkFault.waiting(dest,world,task,site)
                || filter!=null && !filter.test(NeoCivilCompat.item(src.getCompound(slot)))) return false;
        var stack=src.getCompound(slot);
        if (dest.contains(slot)) src.put(slot,dest.getCompound(slot));
        else src.remove(slot);
        dest.put(slot,stack);
        dest.putLong("RelayAfter",now+200);
        dest.putLong("RelaySite",site.asLong());
        dest.putString("RelayTask",task);
        dest.putString("RelayWorld",world.dimension().location().toString());
        src.remove("Until");
        if ("接力交接".equals(dest.getString("Task"))) {
            NpcReasoning.verified(receiver,"接力交接",donor.blockPosition());
            dest.remove("Until");
            dest.remove("MeetWho");
            dest.remove("MeetStart");
            receiver.getNavigation().stop();
        }
        donor.getNavigation().stop();
        NpcReasoning.plan(donor,task,site,"由同伴接力，等待现场回报",1);
        NpcReasoning.plan(receiver,task,site,"接过物资，前往"+site.toShortString()+"完成"+task,2);
        BandData.get(world).setDirty();
        return true;
    }
}
