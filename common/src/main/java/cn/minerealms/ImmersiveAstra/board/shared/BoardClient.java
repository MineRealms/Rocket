package cn.minerealms.ImmersiveAstra.board.shared;

import cn.minerealms.ImmersiveAstra.board.Boards;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import java.util.*;

/** Cache by document, never by chunk. Only visible tiles request updates. */
public final class BoardClient {
    public record Slice(BoardCanvas canvas,int index,int columns,int rows) {}
    private static final Map<UUID,Entry> cache = new LinkedHashMap<>();
    private static final Map<Long,Entry> byPosition = new HashMap<>();
    private static final Map<Long,Long> retryAfter = new HashMap<>();
    private static Level world;
    private static long now,nextRequest;
    private static final class Entry {
        final BoardCanvas canvas = new BoardCanvas();
        final Map<Long,Integer> indices = new HashMap<>();
        CompoundTag data;
        long visible,received,poll;
        int cap=512;
    }

    public static void tick() {
        now++;
        var mc=Minecraft.getInstance();
        if (world!=mc.level) {
            for (var entry:cache.values()) entry.canvas.close();
            byPosition.clear();
            cache.clear();
            retryAfter.clear();
            world=mc.level;
        }
        if (now%20==0) retryAfter.values().removeIf(t -> t<=now);
        // Divide a 16 MP world-texture budget across visible boards.
        int share=16777216/Math.max(1,cache.size());
        for (var it=cache.values().iterator();it.hasNext();) {
            var e=it.next();
            int area=e.data.getInt("width")*e.data.getInt("height");
            if (now%20==0 || e.visible==e.received) {
                e.cap=512;
                while (e.cap>8 && area*e.cap*e.cap>share) e.cap/=2;
            }
            if (now-e.visible>120 || now-e.received>200) {
                discard(e);
                it.remove();
            } else if (now-e.received==60 && e.data.getBoolean("digital")) e.canvas.update(new CompoundTag());
        }
    }

    private static void discard(Entry entry) {
        entry.indices.keySet().forEach(p -> byPosition.remove(p,entry));
        entry.canvas.close();
    }

    static CompoundTag request(long pos,String action,CompoundTag b) {
        var packet=new CompoundTag();
        packet.putString("action",action);
        packet.putLong("pos",pos);
        packet.putString("world",Minecraft.getInstance().level.dimension().location().toString());
        if (b!=null) {
            packet.putUUID("id",b.getUUID("id"));
            packet.putInt("rev",b.getInt("rev"));
        }
        return packet;
    }

    public static Slice tile(BlockPos pos) {
        var e=byPosition.get(pos.asLong());
        if (now>=nextRequest && (e==null ? retryAfter.getOrDefault(pos.asLong(),0L)<=now : now>=e.poll)) {
            retryAfter.put(pos.asLong(),now+20);
            Boards.send(request(pos.asLong(),"poll",e==null ? null : e.data));
            nextRequest=now+1;
            if (e!=null) e.poll=now+(e.data.getBoolean("digital") ? 20 : 30);
        }
        if (e==null) return null;
        e.visible=now;
        int w=e.data.getInt("width"),h=e.data.getInt("height");
        e.canvas.render(e.data.getCompound("doc"),w,h,e.cap);
        return new Slice(e.canvas,e.indices.get(pos.asLong()),w,h);
    }

    public static void receive(CompoundTag data) {
        var mc=Minecraft.getInstance();
        if (mc.level==null) return;
        if (data.contains("error")) {
            if (mc.screen instanceof BoardEditor editor) editor.error(data.getString("error"));
            return;
        }
        if (!mc.level.dimension().location().toString().equals(data.getString("world"))) return;
        String action=data.getString("action");
        UUID id=data.getUUID("id");
        if (action.equals("denied")) {
            var stale=cache.remove(id);
            if (stale!=null) discard(stale);
            if (mc.screen instanceof BoardEditor editor) editor.refresh(data);
            return;
        }
        if (action.equals("preview")) {
            if (mc.screen instanceof BoardEditor editor) editor.refresh(data);
            return;
        }
        retryAfter.remove(data.getLong("pos"));
        var entry=cache.get(id);
        if (data.contains("doc")) {
            if (entry!=null) discard(entry);
            entry=new Entry();
            entry.data=data;
            entry.visible=now;
            entry.poll=now+20;
            cache.put(id,entry);
            var gaps=BitSet.valueOf(data.getLongArray("holes"));
            for (int i=0;i<data.getInt("width")*data.getInt("height");i++) if (!gaps.get(i)) {
                long p=BoardStore.cell(data,i).asLong();
                entry.indices.put(p,i);
                byPosition.put(p,entry);
            }
        }
        if (entry==null) return;
        entry.received=now;
        entry.canvas.update(data.getCompound("live"));
        if (action.equals("open")) mc.setScreen(new BoardEditor(data));
        else if (mc.screen instanceof BoardEditor editor) editor.refresh(data);
    }
}
