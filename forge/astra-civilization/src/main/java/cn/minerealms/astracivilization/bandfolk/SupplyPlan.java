package cn.minerealms.astracivilization.bandfolk;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

/** Rank known sites without reading remote inventories. Each worker keeps at most
 * one small set of observations per activity. A chosen route is sticky until it fails. */
final class SupplyPlan {
    enum Need { STOCK, BATCH, TAPE, TOOL, MATERIAL, BUILD, CUTTER }
    enum Failure { EMPTY, BLOCKED, DENIED, BUSY }
    record Site(String key, BlockPos pos) {}
    private final List<Site> sites = new ArrayList<>();
    private final HandEntity hand;
    private final ServerLevel level;
    private final CompoundTag state;
    private final long now;
    private final BlockPos destination;

    SupplyPlan(ServerLevel level, HandEntity hand, Need need, String goal, BlockPos destination) {
        this.level = level;
        this.hand = hand;
        this.destination = destination;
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
        double low = Double.POSITIVE_INFINITY;
        for (var s : sites) {
            var n = note(s);
            if (n.getBoolean("Visited") || n.getLong("Retry") > now) continue;
            if (!level.hasChunkAt(s.pos) || !s.pos.closerToCenterThan(hand.position(),48)
                    || hand.brain.routeDeferred(s.pos) && !HandStorage.inReach(level,hand,s.pos)) {
                fail(s, Failure.BLOCKED);
                continue;
            }
            if (state.getString("Choice").equals(s.key)) {
                WorkLessons.advance(state,WorkLessons.pulse(state,now));
                return s;
            }
            // Estimate travel to the store and on to the job, not just the nearest chest.
            double cost = Math.sqrt(s.pos.distToCenterSqr(hand.position()))
                    + (destination == null ? 0 : Math.sqrt(s.pos.distSqr(destination)) * .7)
                    + n.getInt("Misses") * Math.max(0, 1 - (now - n.getLong("Last")) / 600.0) * 3;
            double history=hand.mind.lessons.routeCost(hand.blockPosition(),s.pos);
            if (history!=0 && !HandStorage.inReach(level,hand,s.pos)) cost+=history;
            if (n.contains("Success") && now - n.getLong("Success") < 1200) cost -= 3;
            if (cost < low) { best = s; low = cost; }
        }
        if (best != null) {
            state.putString("Choice",best.key);
            state.putLong("Start", now);
            state.putLong("Origin",hand.blockPosition().asLong());
            state.putLong("Pulse",now);
            state.putInt("Effort",0);
            state.putLong("At",hand.blockPosition().asLong());
        }
        return best;
    }

    boolean stalled(Site site) {
        if (hand.brain.routeDeferred(site.pos)) return true;
        if (hand.blockPosition().asLong() != state.getLong("At")) {
            state.putLong("Start",now);
            state.putLong("At",hand.blockPosition().asLong());
        }
        return now - state.getLong("Start") >= 80;
    }

    // Unloaded destinations and rejected candidates have not actually been attempted.
    private void trip(Site site,boolean reached) {
        if (!site.key.equals(state.getString("Choice")) || !state.contains("Origin")
                || !level.hasChunkAt(site.pos) || !site.pos.closerToCenterThan(hand.position(),48)) return;
        int ticks=state.getInt("Effort")+WorkLessons.pulse(state,now);
        hand.mind.lessons.route(BlockPos.of(state.getLong("Origin")),site.pos,reached,ticks);
    }

    void fail(Site s, Failure why) {
        trip(s,why!=Failure.BLOCKED);
        var n = note(s);
        int times = now - n.getLong("Last") > 600 ? 1 : Math.min(4, n.getInt("Misses")+1);
        n.putInt("Misses",times);
        n.putString("Reason",why.name());
        n.putBoolean("Visited",true);
        n.putLong("Last",now);
        n.putLong("Retry",now + (why == Failure.BUSY ? 20 : (40L << (times-1))));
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
        var n = note(s);
        endSweep();
        n.remove("Retry");
        n.remove("Reason");
        n.remove("Misses");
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
                case "BLOCKED" -> "无安全通道或未加载";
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
