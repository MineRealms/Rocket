package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcReasoning;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

/** Rank known sites without reading remote inventories. Each worker keeps at most
 * one small set of observations per activity. Changed traffic must beat the switch cost. */
final class SupplyPlan {
    enum Need { STOCK, BATCH, TAPE, TOOL, MATERIAL, BUILD, CUTTER }
    enum Failure { EMPTY, BLOCKED, DENIED, BUSY, UNLOADED, LOAN, AIR }
    record Site(String key, BlockPos pos) {}
    private final List<Site> sites = new ArrayList<>();
    private final HandEntity hand;
    private final ServerLevel level;
    private final CompoundTag state;
    private final long now;
    private final BlockPos destination;
    private final String task;
    private String estimate="";
    String estimate() { return estimate; }

    SupplyPlan(ServerLevel level, HandEntity hand, Need need, String goal, BlockPos destination) {
        this.level = level;
        this.hand = hand;
        this.destination = destination;
        task="取货/"+need.name();
        now = level.getGameTime();
        var root = hand.getPersistentData();
        String key = "BandfolkSupply" + need.name();
        String scope = hand.commander() + "/" + level.dimension().location() + "/" + goal;
        state = root.getCompound(key);
        if (!scope.equals(state.getString("Scope"))) {
            for (String k : List.copyOf(state.getAllKeys())) state.remove(k);
            state.putString("Scope", scope);
            root.put(key, state);
        }
    }

    SupplyPlan add(String key, BlockPos pos) {
        if (pos != null && sites.stream().noneMatch(s -> s.pos.equals(pos))) sites.add(new Site(key, pos.immutable()));
        return this;
    }

    private CompoundTag note(Site s) {
        var n = state.getCompound(s.key);
        if (!n.contains("Place") || n.getLong("Place") != s.pos.asLong()) {
            n = new CompoundTag();
            n.putLong("Place", s.pos.asLong());
            state.put(s.key, n);
            if (s.key.equals(state.getString("Choice"))) state.remove("Choice");
        }
        return n;
    }

    Site choose() {
        Site best = null;
        var team=BandData.get(level).forHand(hand.getUUID());
        Site committed=null;
        double low = Double.POSITIVE_INFINITY, prior=Double.POSITIVE_INFINITY;
        int bestWait=0,priorWait=0,options=0;
        boolean reconsider=now>=state.getLong("Review");
        for (var s : sites) {
            var n = note(s);
            if (n.getBoolean("Visited")) continue;
            String reason=n.getString("Reason");
            if (n.getLong("Retry")>now && !(reason.equals("UNLOADED") && level.hasChunkAt(s.pos))
                    && !(reason.equals("BLOCKED") && n.getBoolean("Deferred") && !hand.brain.routeDeferred(s.pos))
                    && !(reason.equals("LOAN") && level.hasChunkAt(s.pos) && HandStorage.inReach(level,hand,s.pos)
                    && !ToolReturn.out(level,s.pos))) continue;
            if (!level.hasChunkAt(s.pos)) {
                fail(s,Failure.UNLOADED);
                continue;
            }
            if (!s.pos.closerToCenterThan(hand.position(),48)
                    || hand.brain.routeDeferred(s.pos) && !HandStorage.inReach(level,hand,s.pos)) {
                fail(s, hand.brain.congested(s.pos) ? Failure.BUSY : Failure.BLOCKED);
                continue;
            }
            boolean current=state.getString("Choice").equals(s.key);
            if (!current && !reconsider && state.contains("Choice")) continue;
            if (team!=null && (!CrewSpace.mayUse(level,s.pos,team.commander) || !DockPermit.valid(level,s.pos,team))) {
                fail(s,Failure.DENIED);
                continue;
            }
            int waiting=HandJobs.delay(level,s.pos,hand);
            if (!DockRoute.safe(level,hand,s.pos,destination,waiting)) {
                fail(s,Failure.AIR);
                continue;
            }
            options++;
            double cost=DockRoute.cost(level,hand,s.pos,destination,waiting)+NpcReasoning.risk(hand,task,s.pos)
                    + NpcReasoning.approachCost(hand,task,s.pos)
                    + cn.minerealms.astracivilization.storage.NpcDiagnosis.extra(hand,s.pos)
                    + n.getInt("Misses") * Math.max(0, 1 - (now - n.getLong("Last")) / 600.0) * 3;
            if (n.contains("Success") && now - n.getLong("Success") < 1200) cost -= 3;
            if (current) { committed=s; prior=cost; priorWait=waiting; }
            if (cost < low) { best = s; low = cost; bestWait=waiting; }
        }
        if (reconsider) state.putLong("Review",now+12);
        if (committed!=null && prior<=low+3) {
            WorkLessons.advance(state,WorkLessons.pulse(state,now));
            estimate="，预计排队 "+priorWait+" 刻";
            return committed;
        }
        if (best != null) {
            estimate=(committed!=null?"，换仓":"")+"，预计排队 "+bestWait+" 刻";
            if (committed!=null) {
                hand.getNavigation().stop();
                cn.minerealms.astracivilization.storage.NpcStoragePath.withdraw(level,committed.pos,hand.getUUID());
                state.putInt("Reroutes",state.getInt("Reroutes")+1);
            }
            NpcReasoning.plan(hand,task,best.pos,"到"+best.key+"核对库存，按保留量取货"+(destination==null?"":"，送到"+destination.toShortString()),options);
            state.putString("Choice",best.key);
            state.putLong("Start", now);
            state.putLong("Origin",hand.blockPosition().asLong());
            state.putLong("Pulse",now);
            state.putInt("Effort",0);
            state.putDouble("Best",best.pos.distToCenterSqr(hand.position()));
        }
        return best;
    }

    boolean stalled(Site site) {
        if (hand.brain.routeDeferred(site.pos)) return true;
        double distance=site.pos.distToCenterSqr(hand.position());
        if (!state.contains("Best") || distance+.25<state.getDouble("Best")) {
            state.putLong("Start",now);
            state.putDouble("Best",distance);
        }
        return now - state.getLong("Start") >= 130;
    }

    // Unloaded destinations and rejected candidates have not actually been attempted.
    private void trip(Site site,boolean reached) {
        if (!site.key.equals(state.getString("Choice")) || !state.contains("Origin")
                || !level.hasChunkAt(site.pos) || !site.pos.closerToCenterThan(hand.position(),48)) return;
        int ticks=state.getInt("Effort")+WorkLessons.pulse(state,now);
        hand.mind.lessons.route(BlockPos.of(state.getLong("Origin")),site.pos,reached,ticks);
    }

    void fail(Site s, Failure why) {
        if (why==Failure.EMPTY || why==Failure.LOAN || why==Failure.BLOCKED) trip(s,why!=Failure.BLOCKED);
        var n = note(s);
        int times = now - n.getLong("Last") > 600 ? 1 : Math.min(4, n.getInt("Misses")+1);
        n.putInt("Misses",times);
        n.putString("Reason",why.name());
        NpcReasoning.failed(hand,task,s.pos,switch(why) {
            case EMPTY -> NpcReasoning.Cause.STOCK;
            case BLOCKED -> NpcReasoning.Cause.PATH;
            case DENIED -> NpcReasoning.Cause.ACCESS;
            case AIR -> NpcReasoning.Cause.AIR;
            case BUSY,LOAN -> NpcReasoning.Cause.BUSY;
            case UNLOADED -> NpcReasoning.Cause.OFFLINE;
        });
        n.putBoolean("Deferred",why==Failure.BLOCKED && hand.brain.routeDeferred(s.pos));
        n.putBoolean("Visited",true);
        n.putLong("Last",now);
        n.putLong("Retry",now + (why == Failure.BUSY || why == Failure.LOAN || why == Failure.AIR ? 20 : (40L << (times-1))));
        n.remove("Success");
        if (s.key.equals(state.getString("Choice"))) state.remove("Choice");
        if (why == Failure.BLOCKED) {
            hand.mind.blocked(s.pos);
            // A newly lost route changes the decision. Recheck a previously empty
            // alternative once before concluding that the whole job is blocked.
            if (times == 1) for (var other : sites) {
                var alternative = note(other);
                if (!alternative.getBoolean("Visited") && Failure.EMPTY.name().equals(alternative.getString("Reason")))
                    alternative.remove("Retry");
            }
        }
    }

    void success(Site s) {
        trip(s,true);
        hand.brain.arrived(s.pos);
        NpcReasoning.verified(hand,task,s.pos);
        var n = note(s);
        endSweep();
        n.remove("Retry");
        n.remove("Reason");
        n.remove("Misses");
        n.remove("Deferred");
        n.remove("Last");
        n.putLong("Success",now);
        state.remove("Choice");
    }

    boolean hasAlternative() {
        for (var s : sites) if (!note(s).getBoolean("Visited") && note(s).getLong("Retry") <= now) return true;
        return false;
    }

    void endSweep() {
        for (var s : sites) note(s).remove("Visited");
    }

    Site unknown() {
        for (var s : sites) {
            var n = note(s);
            if (!Failure.EMPTY.name().equals(n.getString("Reason"))) return s;
        }
        return null;
    }

    String report() {
        var lines = new java.util.StringJoiner("，");
        for (var s : sites) {
            String reason = switch (note(s).getString("Reason")) {
                case "BLOCKED" -> "无安全通道";
                case "UNLOADED" -> "区块未加载";
                case "AIR" -> "出舱防护或往返氧气不足";
                case "LOAN" -> "剪线钳仍在外借，等实物归还";
                case "DENIED" -> "未获准或已锁";
                case "BUSY" -> "占用中";
                case "EMPTY" -> "可用库存不足";
                default -> "待核实";
            };
            lines.add(s.key+" "+s.pos.toShortString()+" "+reason);
        }
        return lines.toString();
    }

    static BlockPos bound(ServerLevel level, BandData.Band band, String key) {
        var tag = band.workOrder.getCompound(key);
        return level.dimension().location().toString().equals(tag.getString("World")) ? BlockPos.of(tag.getLong("At")) : null;
    }
}
