package cn.minerealms.astracivilization.bandfolk;

import java.util.StringJoiner;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** Separate the original physical fault from its eventual replacement
 * machine. A receipt at one station cannot erase the risks at another. */
final class FactoryRecovery {
    private FactoryRecovery() {}

    static void low(CompoundTag trace,String site,String recipe,long now) {
        var history=trace.getList("Affected",10);
        CompoundTag row=null;
        for (var raw:history) {
            var old=(CompoundTag)raw;
            if (site.equals(old.getString("Site")) && recipe.equals(old.getString("Recipe"))) {row=old;break;}
        }
        if (row==null) {
            row=new CompoundTag();
            while (history.size()>=10) history.remove(0);
            history.add(row);
            trace.put("Affected",history);
        }
        row.putString("Site",site);
        row.putString("Recipe",recipe);
        row.putLong("Seen",now);
    }

    static boolean recent(CompoundTag trace,String site,String recipe,long now) {
        for (var raw:trace.getList("Affected",10)) {
            var row=(CompoundTag)raw;
            long age=now-row.getLong("Seen");
            if (age>=0 && age<=600 && !row.contains("Actual") && site.equals(row.getString("Site"))
                    && recipe.equals(row.getString("Recipe"))) return true;
        }
        return false;
    }

    static void armed(CompoundTag trace,CompoundTag lot,UUID ticket) {
        String name=lot.getString("Key")+" "+BlockPos.of(lot.getLong("At")).toShortString();
        CompoundTag chosen=null;
        for (var raw:trace.getList("Affected",10)) {
            var row=(CompoundTag)raw;
            if (row.hasUUID("Ticket") && ticket.equals(row.getUUID("Ticket"))) return;
            if (row.hasUUID("Ticket") || !lot.getString("Recipe").equals(row.getString("Recipe"))) continue;
            if (chosen==null) chosen=row;
            if (name.equals(row.getString("Site"))) {chosen=row;break;}
        }
        if (chosen==null) return;
        chosen.putString("Machine",name);
        chosen.putLong("At",lot.getLong("At"));
        chosen.putUUID("Ticket",ticket);
    }

    static void received(CompoundTag trace,CompoundTag lot,UUID ticket,int actual) {
        for (var raw:trace.getList("Affected",10)) {
            var row=(CompoundTag)raw;
            if (row.hasUUID("Ticket") && ticket.equals(row.getUUID("Ticket")) && !row.contains("Actual")
                    && lot.getLong("At")==row.getLong("At") && lot.getString("Recipe").equals(row.getString("Recipe"))) {
                row.putInt("Actual",actual);
                return;
            }
        }
    }

    static String describe(CompoundTag trace) {
        var text=new StringJoiner("；");
        for (var raw:trace.getList("Affected",10)) {
            var row=(CompoundTag)raw;
            String step=row.getString("Site")+" "+row.getString("Recipe");
            if (row.contains("Machine") && !row.getString("Machine").equals(row.getString("Site")))
                step+=" → "+row.getString("Machine")+"（改道）";
            text.add(step+(row.contains("Actual")?" 同票实收 "+row.getInt("Actual"):" 尚无匹配实收"));
        }
        return text.toString();
    }
}
