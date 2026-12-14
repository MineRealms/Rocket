package cn.minerealms.ImmersiveAstra.board.shared;

import cn.minerealms.ImmersiveAstra.board.*;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public abstract class BoardStore extends SavedData {
    private final Map<Long,CompoundTag> cells = new HashMap<>();
    private final Map<Long,CompoundTag> holes = new HashMap<>();
    private record Corner(long pos, long expires) {}
    private final Map<ServerPlayer,Corner> corners = new WeakHashMap<>();
    private final Map<ServerPlayer,Map<UUID,Long>> samples = new WeakHashMap<>();
    private final Map<ServerPlayer,Long> lastPreview = new WeakHashMap<>();
    private final Map<ServerPlayer,Long> lastRead = new WeakHashMap<>();

    public static BlockPos cell(CompoundTag board, int i) {
        return BlockPos.of(board.getLong("origin")).relative(Direction.from3DDataValue(board.getInt("face"))
                .getCounterClockWise(), i % board.getInt("width")).below(i / board.getInt("width"));
    }

    private void index(CompoundTag board, boolean add) {
        var gaps = BitSet.valueOf(board.getLongArray("holes"));
        for (int i=0;i<board.getInt("width")*board.getInt("height");i++) {
            long p = cell(board,i).asLong();
            var map = gaps.get(i) ? holes : cells;
            if (add) map.put(p,board);
            else map.remove(p,board);
        }
    }

    protected void loadBoards(CompoundTag root) {
        for (Tag board : root.getList("boards",10)) index((CompoundTag)board,true);
    }

    protected CompoundTag saveBoards(CompoundTag root) {
        var list = new ListTag();
        Set<CompoundTag> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var b : cells.values()) if (seen.add(b)) list.add(b.copy());
        root.put("boards",list);
        return root;
    }

    private void create(ServerPlayer player, BlockPos pos, Direction face, boolean digital, int w, int h, CompoundTag doc) {
        var b = new CompoundTag();
        b.putUUID("id",UUID.randomUUID());
        b.putUUID("owner",player.getUUID());
        b.putLong("origin",pos.asLong());
        b.putInt("face",face.get3DDataValue());
        b.putInt("width",w);
        b.putInt("height",h);
        b.putBoolean("digital",digital);
        b.put("doc",doc);
        index(b,true);
        setDirty();
    }

    public void place(ServerPlayer player, BlockPos pos, Direction face, boolean digital) {
        if (cells.containsKey(pos.asLong())) return;
        var b = holes.get(pos.asLong());
        if (b != null && matches(b,player,face,digital)) change(b,pos,false);
        else create(player,pos,face,digital,1,1,Drawing.empty());
    }

    private static boolean matches(CompoundTag b, ServerPlayer p, Direction face, boolean digital) {
        return b != null && b.getUUID("owner").equals(p.getUUID()) && b.getInt("face")==face.get3DDataValue()
                && b.getBoolean("digital")==digital;
    }

    public void remove(BlockPos pos) {
        var b = cells.get(pos.asLong());
        if (b != null) change(b,pos,true);
    }

    private void change(CompoundTag b, BlockPos pos, boolean missing) {
        var gaps = BitSet.valueOf(b.getLongArray("holes"));
        int count = b.getInt("width")*b.getInt("height");
        index(b,false);
        for (int i=0;i<count;i++) if (cell(b,i).equals(pos)) gaps.set(i,missing);
        b.putLongArray("holes",gaps.toLongArray());
        b.putInt("rev",b.getInt("rev")+1);
        if (gaps.cardinality()<count) index(b,true);
        setDirty();
    }

    private static void note(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("ia.board."+key),true);
    }

    public void open(ServerPlayer p, BlockPos pos, Direction face, boolean digital) {
        if (!Boards.access(p,pos,false)) return;
        boolean write = Boards.access(p,pos,true);
        if (write && !cells.containsKey(pos.asLong()) && p.mayBuild() && !p.isSpectator()) place(p,pos,face,digital);
        var b = cells.get(pos.asLong());
        if (b == null) return;
        var first = corners.remove(p);
        if (write && p.isShiftKeyDown() && p.mayBuild() && !p.isSpectator() && matches(b,p,face,digital)) {
            long now = p.serverLevel().getGameTime();
            if (first == null || first.expires < now) {
                corners.put(p,new Corner(pos.asLong(),now+1200));
                note(p,"first");
                return;
            }
            if (!assemble(p,BlockPos.of(first.pos),pos,face,digital)) { note(p,"invalid"); return; }
            b = cells.get(pos.asLong());
        }
        reply(p,pos,b,"open",true);
    }

    private boolean assemble(ServerPlayer p, BlockPos start, BlockPos end, Direction face, boolean digital) {
        var delta = end.subtract(start);
        if (delta.getX()*face.getStepX()+delta.getZ()*face.getStepZ()!=0) return false;
        var right = face.getCounterClockWise();
        int dx = delta.getX()*right.getStepX()+delta.getZ()*right.getStepZ();
        int w = Math.abs(dx)+1, h = Math.abs(delta.getY())+1;
        if (w>32 || h>32 || w*h>256) return false;
        var top = start.relative(right,Math.min(0,dx)).above(Math.max(0,delta.getY()));
        Set<CompoundTag> old = Collections.newSetFromMap(new IdentityHashMap<>());
        CompoundTag drawing = null;
        for (int i=0;i<w*h;i++) {
            var pos = top.relative(right,i%w).below(i/w);
            var b = cells.get(pos.asLong());
            if (!matches(b,p,face,digital) || !p.serverLevel().hasChunkAt(pos) || !Boards.access(p,pos,true)
                    || !(p.serverLevel().getBlockState(pos).getBlock() instanceof Panel)) return false;
            if (old.add(b)) {
                if (b.getLongArray("holes").length>0) return false;
                var doc = b.getCompound("doc");
                if (!Drawing.items(doc).isEmpty() || doc.hasUUID("center")) {
                    if (drawing != null) return false;
                    drawing = doc;
                }
            }
        }
        if (old.stream().mapToInt(b -> b.getInt("width")*b.getInt("height")).sum()!=w*h) return false;
        old.forEach(b -> index(b,false));
        create(p,top,face,digital,w,h,drawing==null ? Drawing.empty() : drawing);
        return true;
    }

    private static boolean editable(ServerPlayer p, CompoundTag b) {
        return !p.isSpectator() && p.mayBuild() && p.getUUID().equals(b.getUUID("owner"));
    }

    public static void handle(ServerPlayer p, CompoundTag request) {
        var level = p.serverLevel();
        if (!level.dimension().location().toString().equals(request.getString("world"))) return;
        var pos = BlockPos.of(request.getLong("pos"));
        String action = request.getString("action");
        boolean poll = action.equals("poll");
        if (p.distanceToSqr(Vec3.atCenterOf(pos)) > (poll ? 4096 : 64) || !level.hasChunkAt(pos)
                || !(level.getBlockState(pos).getBlock() instanceof Panel)) return;
        BoardStore store = Boards.get(level);
        var board = store.cells.get(pos.asLong());
        if (board == null) return;
        if (!Boards.access(p,pos,!poll)) {
            Boards.show(p,header(p,pos,board,"denied"));
            return;
        }
        boolean same = request.hasUUID("id") && request.getUUID("id").equals(board.getUUID("id"))
                && request.getInt("rev")==board.getInt("rev");
        if (poll || action.equals("preview")) {
            long tick = level.getGameTime();
            if (poll && Objects.equals(store.lastRead.get(p),tick)) return;
            if (!poll) {
                if (tick-store.lastPreview.getOrDefault(p,-20L)<5) return;
                store.lastPreview.put(p,tick);
            }
            store.lastRead.put(p,tick);
            if (poll) {
                var recent=store.samples.computeIfAbsent(p,k -> new HashMap<>());
                if (recent.size()>=256) recent.values().removeIf(t -> tick-t>=10);
                UUID id=board.getUUID("id");
                if (tick-recent.getOrDefault(id,-20L)<10) return;
                recent.put(id,tick);
                reply(p,pos,board,"poll",!same);
                return;
            }
        }
        if (!same || !editable(p,board)) { fail(p,"conflict"); return; }
        if (action.equals("preview") && Boards.telemetry() && board.getBoolean("digital")) {
            var data = header(p,pos,board,"preview");
            if (request.hasUUID("center")) data.putUUID("center",request.getUUID("center"));
            data.put("live",Readings.sample(p,p.getUUID(),data,true));
            Boards.show(p,data);
            return;
        }
        if (!action.equals("save")) return;
        var raw = request.getCompound("doc");
        if (raw.sizeInBytes()>100000 || !Drawing.fits(raw)) { fail(p,"large"); return; }
        var doc = Drawing.validate(raw,board.getBoolean("digital"));
        if (doc == null || doc.hasUUID("center") &&
                (!Boards.telemetry() || !TelemetryAssets.get(p.server).canView(doc.getUUID("center"),p.getUUID()))) { fail(p,"invalid"); return; }
        board.put("doc",doc);
        board.putInt("rev",board.getInt("rev")+1);
        store.setDirty();
        reply(p,pos,board,"saved",true);
    }

    private static void fail(ServerPlayer p, String reason) {
        var t = new CompoundTag();
        t.putString("error",reason);
        Boards.show(p,t);
    }

    private static CompoundTag header(ServerPlayer p, BlockPos pos, CompoundTag b, String action) {
        var t = new CompoundTag();
        t.putString("action",action);
        t.putString("world",p.serverLevel().dimension().location().toString());
        t.putLong("pos",pos.asLong());
        t.putUUID("id",b.getUUID("id"));
        t.putInt("rev",b.getInt("rev"));
        return t;
    }

    private static void reply(ServerPlayer p, BlockPos pos, CompoundTag b, String action, boolean full) {
        var t = header(p,pos,b,action);
        boolean edit = action.equals("open") && editable(p,b) && Boards.access(p,pos,true);
        t.putBoolean("edit",edit);
        if (full) {
            for (String key : List.of("origin","width","height","face","digital","holes"))
                if (b.contains(key)) t.put(key,b.get(key).copy());
            var doc = b.getCompound("doc").copy();
            if (!edit) doc.remove("center");
            t.put("doc",doc);
        }
        if (b.getBoolean("digital") && Boards.telemetry()) {
            if (edit) t.put("choices",Readings.choices(p));
            t.put("live",Readings.sample(p,b.getUUID("owner"),b.getCompound("doc"),edit));
        }
        Boards.show(p,t);
    }
}
