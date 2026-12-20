package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import static cn.minerealms.astracivilization.bandfolk.ErrandPlan.Reason;

/** Per worker, scoped to the employer and dimension. Never queries a level. */
final class ErrandMemory {
    private CompoundTag notes = new CompoundTag();
    private static final int LIMIT = 72;

    void scope(UUID team, String dimension) {
        String scope = team + "/" + dimension;
        if (!scope.equals(notes.getString("Scope"))) {
            notes = new CompoundTag();
            notes.putString("Scope", scope);
        }
    }

    void save(CompoundTag out) {
        if (!notes.isEmpty()) out.put("ErrandMemory", notes.copy());
    }
    void load(CompoundTag in) { notes = in.getCompound("ErrandMemory").copy(); }

    private CompoundTag edit(String key, long now) {
        if (!notes.contains(key)) {
            if (notes.size() >= LIMIT) notes.getAllKeys().stream().filter(k -> !k.equals("Scope"))
                    .min(Comparator.comparingLong(k -> notes.getCompound(k).getLong("Touched"))).ifPresent(notes::remove);
            notes.put(key, new CompoundTag());
        }
        CompoundTag entry = notes.getCompound(key);
        entry.putLong("Touched", now);
        return entry;
    }

    private static String key(BlockPos pos, String item) { return item + "/" + pos.asLong(); }
    CompoundTag at(BlockPos pos, String item) { return notes.getCompound(key(pos, item)); }

    void witness(BlockPos pos, String item, int quantity, UUID self, long now) {
        var fact = edit(key(pos, item), now);
        if (fact.hasUUID("Reporter") && !fact.getUUID("Reporter").equals(self)) {
            rate(fact.getUUID("Reporter"), "News", (fact.getInt("Quantity") > 0) == (quantity > 0), now);
            rate(fact.getUUID("Reporter"), "Directions", true, now);
        }
        fact.putUUID("Reporter", self);
        fact.putInt("Quantity", quantity);
        fact.putLong("Seen", now);
        fact.putInt("Confidence", 100);
        if (quantity > 0) clearFailure(fact);
    }

    boolean hear(BlockPos pos, String item, UUID speaker, CompoundTag report, long now) {
        var prior = at(pos, item);
        if (!report.hasUUID("Reporter") || !speaker.equals(report.getUUID("Reporter"))
                || report.getInt("Quantity") <= 0 || now - report.getLong("Seen") > 48000
                || prior.contains("Seen") && prior.getLong("Seen") >= report.getLong("Seen")) return false;
        var fact = edit(key(pos, item), now);
        fact.putUUID("Reporter", speaker);
        fact.putInt("Quantity", report.getInt("Quantity"));
        fact.putLong("Seen", report.getLong("Seen"));
        fact.putInt("Confidence", 65 + 5 * rating(speaker, "News"));
        if (Reason.EMPTY.name().equals(fact.getString("Failure"))) clearFailure(fact);
        return true;
    }

    int rating(UUID id, String skill) { return notes.getCompound(id.toString()).getInt(skill); }
    void rate(UUID id, String skill, boolean success, long now) {
        edit(id.toString(), now).putInt(skill, Math.max(-5, Math.min(5, rating(id, skill) + (success ? 1 : -1))));
    }

    // A shelf depleted by our own successful collection is different from a failed visit.
    // Estimate time lost to another visit using the same retry horizon as the executor.
    double risk(BlockPos pos, String item, long now) {
        var fact = at(pos, item);
        if (!fact.contains("Failure")) return 0;
        String reason = fact.getString("Failure");
        if (Reason.RESERVED.name().equals(reason)) return 0;
        double freshness = Math.max(0, 1 - (now - fact.getLong("FailedAt")) / 6000.0);
        double probability = fact.getInt("Streak") / (fact.getInt("Streak") + 0.5);
        return 100 * probability * freshness;
    }

    void collected(BlockPos pos, String item, long now) {
        var fact = edit(key(pos, item), now);
        fact.putLong("Collected", now);
        fact.putInt("Collections", fact.getInt("Collections") + 1);
    }

    double uncertainty(BlockPos pos, String item, long now) {
        var fact = at(pos, item);
        if (!fact.contains("Seen")) return 18;
        if (fact.getInt("Quantity") <= 0) {
            // A productive source may replenish. Never treat this prediction as confirmed stock.
            return fact.contains("Collected") && fact.getLong("Collected") == fact.getLong("Seen")
                    && now - fact.getLong("Collected") >= 100 ? 20 : 30;
        }
        return (100 - fact.getInt("Confidence")) / 5.0 + Math.min(16, (now - fact.getLong("Seen")) / 3000.0);
    }

    boolean deferred(BlockPos pos, String item, long now) {
        return at(pos, item).getLong("Retry") > now;
    }

    private static void clearFailure(CompoundTag fact) {
        fact.remove("Failure");
        fact.remove("FailedAt");
        fact.remove("Retry");
        fact.remove("Streak");
    }

    int failed(BlockPos pos, String item, Reason reason, long now) {
        var fact = edit(key(pos, item), now);
        int repeats = reason.name().equals(fact.getString("Failure")) ? fact.getInt("Streak") + 1 : 1;
        fact.putString("Failure", reason.name());
        fact.putLong("FailedAt", now);
        fact.putInt("Streak", repeats);
        fact.putLong("Retry", now + (reason == Reason.RESERVED ? 20 : 100L * Math.min(4, repeats)));
        if ((reason == Reason.BLOCKED || reason == Reason.DOOR) && fact.hasUUID("Reporter")
                && fact.getInt("Confidence") < 100) rate(fact.getUUID("Reporter"), "Directions", false, now);
        return repeats;
    }

    private static String route(BlockPos start, BlockPos goal) {
        return "Path/" + (start.getX() >> 3) + "/" + (start.getY() >> 3) + "/" + (start.getZ() >> 3) + "/" + goal.asLong();
    }

    void travelled(BlockPos start, BlockPos goal, boolean success, long elapsed, long now) {
        var trip = edit(route(start, goal), now);
        String result = success ? "Reached" : "Blocked";
        trip.putInt(result, trip.getInt(result) + 1);
        trip.putLong("Ticks", trip.getLong("Ticks") + elapsed);
    }

    double cost(BlockPos start, BlockPos goal, long now) {
        var trip = notes.getCompound(route(start, goal));
        return ErrandPlan.routeCost(Math.sqrt(start.distSqr(goal)), trip.getInt("Reached"), trip.getInt("Blocked"),
                trip.getLong("Ticks"), now - trip.getLong("Touched"));
    }
}
