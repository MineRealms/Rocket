package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/** A wait belongs to a recipe at one physical site. A single failed probe,
 * a planning estimate or an unloaded interval is not a measured delay. */
final class FactoryDelays {
    private static final String LOG="FactoryDelays";
    private FactoryDelays() {}

    static void observe(CompoundTag lot,long now,boolean held) {
        if (!held) {lot.remove("HeldAt");return;}
        long elapsed=now-lot.getLong("HeldAt");
        if (lot.contains("HeldAt") && elapsed>0 && elapsed<=60)
            lot.putLong("ObservedWait",Math.min(24000,Math.max(0,lot.getLong("ObservedWait"))+elapsed));
        lot.putLong("HeldAt",now);
    }

    private static boolean matches(CompoundTag row,String world,long at,String recipe) {
        return row.getLong("At")==at && world.equals(row.getString("World")) && recipe.equals(row.getString("Recipe"));
    }

    static void finish(CompoundTag book,String world,CompoundTag lot,UUID ticket,long now) {
        String id=lot.getString("Recipe");
        if (id.isEmpty() || !lot.contains("At") || lot.getBoolean("Relieved") || lot.getBoolean("OutputChanged")) return;
        long at=lot.getLong("At");
        var rows=book.getList(LOG,10);
        var row=new CompoundTag();
        for (int i=0;i<rows.size();i++) {
            var old=rows.getCompound(i);
            if (!matches(old,world,at,id)) continue;
            if (old.hasUUID("Ticket") && ticket.equals(old.getUUID("Ticket"))) return;
            if (now>=old.getLong("Time") && now-old.getLong("Time")<48000) row=old;
            rows.remove(i);
            break;
        }
        long delay=Math.max(0,Math.min(600,lot.getLong("ObservedWait")));
        if (delay>0 || !row.isEmpty()) {
            row.putString("World",world);
            row.putLong("At",at);
            row.putString("Recipe",id);
            row.putUUID("Ticket",ticket);
            row.putLong("Time",now);
            // Give a recent controlled success the same weight as the old estimate.
            row.putDouble("Mean",row.contains("Mean")?(row.getDouble("Mean")+delay)*.5:delay);
            while (rows.size()>=24) rows.remove(0);
            if (row.getDouble("Mean")>=1) rows.add(row);
        }
        if (rows.isEmpty()) book.remove(LOG); else book.put(LOG,rows);
    }

    static int risk(CompoundTag book,String world,long at,String recipe,long now) {
        if (!book.contains(LOG)) return 0;
        for (var raw:book.getList(LOG,10)) {
            var row=(CompoundTag)raw;
            if (!matches(row,world,at,recipe)) continue;
            long age=now-row.getLong("Time");
            if (age<0 || age>=48000) return 0;
            return (int)Math.round(Math.min(600,Math.max(0,row.getDouble("Mean")))*(1-age/48000.0));
        }
        return 0;
    }
}
