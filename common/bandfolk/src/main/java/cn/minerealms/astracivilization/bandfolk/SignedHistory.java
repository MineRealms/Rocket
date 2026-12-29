package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcRehearsal;
import java.util.Comparator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/** The journal belongs to one order. Only its verified, unspent receipts can
 * support a continuation. A signed lesson survives separately on the worker. */
final class SignedHistory {
    static final String JOURNAL="SignedProcesses";
    static final int CAP=6;

    static boolean record(CompoundTag job,CompoundTag note,long now) {
        var history=job.getList(JOURNAL,10);
        if (history.size()>CAP || !note.hasUUID("Ticket") || note.getInt("Actual")<=0
                || !note.contains("Start") || note.getLong("Start")>now) return false;
        for (var raw:history) {
            var prior=(CompoundTag)raw;
            if (!prior.hasUUID("Ticket") || prior.getUUID("Ticket").equals(note.getUUID("Ticket"))) return false;
        }
        note.putInt("Amount",note.getInt("Actual"));
        note.putLong("End",now);
        if (history.size()==CAP) history.remove(0);
        int links=NpcRehearsal.parents(history,note);
        if (links>0) note.putInt("InputsSeen",links);
        history.add(note);
        job.put(JOURNAL,history);
        return true;
    }

    static String index(CompoundTag note) {
        return note.getString("Key")+"/"+note.getString("Recipe");
    }

    static void save(CompoundTag saved,CompoundTag note) {
        String key=index(note);
        var prior=saved.getCompound(key);
        var copy=note.copy();
        if (prior.getCompound("Scopes").equals(copy.getCompound("Scopes"))
                && prior.getString("Setup").equals(copy.getString("Setup"))
                && prior.getString("Definition").equals(copy.getString("Definition"))
                && prior.hasUUID("Teacher") && prior.getUUID("Teacher").equals(copy.getUUID("Teacher"))) {
            if (prior.contains("Rehearsals")) copy.put("Rehearsals",prior.getCompound("Rehearsals").copy());
            copy.putInt("InputsSeen",Math.max(prior.getInt("InputsSeen"),copy.getInt("InputsSeen")));
        }
        if (saved.size()>=CAP && !saved.contains(key)) saved.getAllKeys().stream()
                .min(Comparator.comparingLong(k->saved.getCompound(k).getLong("End"))).ifPresent(saved::remove);
        saved.put(key,copy);
    }

    static double preference(CompoundTag note,long now) {
        double confidence=NpcRehearsal.confidence(note,"Repeat",now);
        long duration=Math.max(0,note.getLong("End")-note.getLong("Start"));
        return -confidence*Math.max(.5,4.0/(1+duration/600.0));
    }

    static double continuation(ListTag history,CompoundTag learned,CompoundTag planned,long now) {
        if (learned.getInt("InputsSeen")<=0 || !learned.getCompound("Debit").equals(planned.getCompound("Debit"))) return 0;
        int links=NpcRehearsal.parents(history,planned);
        return -Math.min(2,Math.min(links,learned.getInt("InputsSeen")))*NpcRehearsal.confidence(learned,"Repeat",now);
    }
}
