package cn.minerealms.ImmersiveAstra.board.shared;

import cn.minerealms.ImmersiveAstra.telemetry.EnvironmentMetrics;
import java.awt.image.BufferedImage;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;

public final class WhiteboardAssertions {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    private static CompoundTag node(CompoundTag d,int id,String type,String text) {
        var e=new CompoundTag();
        e.putString("type",type);
        e.putString("value",text);
        e.putInt("id",id);
        e.putInt("w",2500);
        e.putInt("h",1200);
        Drawing.items(d).add(e);
        return e;
    }

    // SavedData has different save signatures on the two loaders.
    private static final class Store extends BoardStore {
        public CompoundTag save(CompoundTag root) { return saveBoards(root); }
        public CompoundTag save(CompoundTag root, HolderLookup.Provider provider) { return saveBoards(root); }
    }

    public static void main(String[] args) {
        var d=Drawing.empty();
        var title=node(d,1,"text","望舒补给站");
        title.putString("command","discard");
        node(d,2,"box","");
        var link=node(d,3,"link","");
        link.putInt("a",1);
        link.putInt("b",2);
        var validated=Drawing.validate(d,false);
        check(validated!=null && !Drawing.find(validated,1).contains("command"));
        check(Drawing.find(validated,1).getString("value").equals("望舒补给站"));
        link.putInt("b",4);
        check(Drawing.validate(d,true)==null);
        link.putInt("b",2);
        var meter=node(d,4,"meter","eu:"+UUID.randomUUID());
        check(Drawing.validate(d,false)==null && Drawing.validate(d,true)!=null);
        meter.putString("type","command");
        check(Drawing.validate(d,true)==null);
        meter.putString("type","chart");
        check(Drawing.validate(d,true)!=null && Drawing.validate(d,false)==null);
        var location = UUID.randomUUID();
        for (String channel : EnvironmentMetrics.KEYS) {
            String address = channel + ":" + location;
            meter.putString("value", address);
            var board = Drawing.validate(d, true);
            check(board != null && Drawing.find(board, 4).getString("value").equals(address));
            check(Drawing.validate(d, false) == null);
        }
        meter.putString("value", "env_net:../../" + location);
        check(Drawing.validate(d, true) == null);
        meter.putString("value", "eu:" + UUID.randomUUID());
        var blank=Drawing.empty();
        blank.putUUID("center",UUID.randomUUID());
        check(Drawing.validate(blank,false)==null && Drawing.validate(blank,true)!=null);
        var pen=node(d,5,"pen","");
        pen.putIntArray("path",new int[]{0,0,1});
        check(Drawing.validate(d,true)==null);
        pen.putIntArray("path",new int[]{0,0,10000,10000});
        check(Drawing.validate(d,true)!=null);
        pen.putInt("x",9000);
        check(Drawing.validate(d,true)==null);
        var giant=Drawing.empty();
        for (int i=1;i<=96;i++) node(giant,i,"text","站".repeat(250));
        check(!Drawing.fits(giant) && Drawing.fits(validated));
        var origin=new BlockPos(-1,130,15);
        for (var face : Direction.Plane.HORIZONTAL) {
            var board=new CompoundTag();
            board.putLong("origin",origin.asLong());
            board.putInt("width",8);
            board.putInt("height",4);
            board.putInt("face",face.get3DDataValue());
            var cells=new HashSet<BlockPos>();
            for (int i=0;i<32;i++) cells.add(BoardStore.cell(board,i));
            check(cells.size()==32 && cells.contains(origin));
            var store=new Store();
            board.put("doc",validated.copy());
            board.putUUID("id",UUID.randomUUID());
            board.putUUID("owner",UUID.randomUUID());
            var root=new CompoundTag();
            var list=new ListTag();
            list.add(board);
            root.put("boards",list);
            store.loadBoards(root);
            store.remove(origin);
            var saved=store.save(new CompoundTag());
            var persisted=saved.getList("boards",10).getCompound(0);
            check(persisted.getCompound("doc").equals(validated));
            check(BitSet.valueOf(persisted.getLongArray("holes")).get(0));
            check(persisted.getInt("rev")==1 && persisted.getUUID("id").equals(board.getUUID("id")));
            var restored=new Store();
            restored.loadBoards(saved.copy());
            for (var cell:cells) restored.remove(cell);
            check(restored.save(new CompoundTag()).getList("boards",10).isEmpty());
            check(BoardStore.cell(board,31).equals(origin.relative(face.getCounterClockWise(),7).below(3)));
        }
        d.putInt("dpi",512);
        check(BoardCanvas.density(d,16,16)==128 && BoardCanvas.density(d,32,1)==128);
        var raster=new BufferedImage(420,110,BufferedImage.TYPE_INT_ARGB);
        var g=raster.createGraphics();
        Formula.draw(g,"t=\\frac{V_{target}-V_{now}}{\\sqrt{Q^2+\\Delta^2}}",0,0,420,110,true);
        int ink=0;
        for (int x=0;x<420;x++) for (int y=0;y<110;y++) if (raster.getRGB(x,y)!=0) ink++;
        check(ink>100);
        Formula.draw(g,"{".repeat(240),0,0,420,110,true);
        Formula.draw(g,"\\frac{a}",0,0,420,110,true);
        g.dispose();
        System.out.println("Whiteboard assertions passed");
    }
}
