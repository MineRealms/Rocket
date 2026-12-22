package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;

/** Short, bounded memory for unanswered work. Stored on the order or the consenting
 * responder, never on the world. A different task at the same port can still succeed. */
final class WorkFault {
    enum Cause {
        ROUTE("无安全通道",80), UNLOADED("区块未加载",40), LOCK("容器上锁",80),
        ACCESS("未获授权",80), CHANGED("容器变更",40), BUSY("正在占用",20),
        PORT("接口未接收",40), MISSING("可用库存不足",40);

        final String label;
        final int delay;
        Cause(String label,int delay) { this.label=label; this.delay=delay; }
    }

    private static final String KEY="Decisions";
    private static final int LIMIT=8;

    private static boolean same(CompoundTag row,ServerLevel world,String action,BlockPos pos) {
        return row.getLong("At")==pos.asLong() && action.equals(row.getString("Action"))
                && world.dimension().location().toString().equals(row.getString("World"));
    }

    static boolean waiting(CompoundTag book,ServerLevel world,String action,BlockPos pos) {
        if (!book.contains(KEY)) return false;
        long now=world.getGameTime();
        for (var value:book.getList(KEY,Tag.TAG_COMPOUND)) {
            var row=(CompoundTag)value;
            if (row.getLong("Until")>now && row.getLong("Time")<=now && same(row,world,action,pos)) return true;
        }
        return false;
    }

    static void clear(CompoundTag book,ServerLevel world,String action,BlockPos pos) {
        if (!book.contains(KEY)) return;
        var rows=book.getList(KEY,Tag.TAG_COMPOUND);
        rows.removeIf(row->same((CompoundTag)row,world,action,pos));
        if (rows.isEmpty()) book.remove(KEY);
    }

    static long record(CompoundTag book,ServerLevel world,String action,BlockPos pos,Cause why) {
        long now=world.getGameTime();
        var rows=book.getList(KEY,Tag.TAG_COMPOUND);
        int attempts=1;
        for (int i=rows.size()-1;i>=0;i--) {
            var old=rows.getCompound(i);
            long age=now-old.getLong("Time");
            if (age<0 || age>600) { rows.remove(i); continue; }
            if (!same(old,world,action,pos)) continue;
            if (why.name().equals(old.getString("Cause"))) {
                if (old.getLong("Until")>now) return old.getLong("Until");
                attempts=Math.min(4,old.getInt("Attempts")+1);
            }
            rows.remove(i);
        }
        while (rows.size()>=LIMIT) rows.remove(0);
        var row=new CompoundTag();
        row.putString("World",world.dimension().location().toString());
        row.putString("Action",action);
        row.putLong("At",pos.asLong());
        row.putString("Cause",why.name());
        row.putInt("Attempts",attempts);
        row.putLong("Time",now);
        long until=now+Math.min(240,why.delay<<(attempts-1));
        row.putLong("Until",until);
        rows.add(row);
        book.put(KEY,rows);
        return until;
    }
    private WorkFault() {}
}
