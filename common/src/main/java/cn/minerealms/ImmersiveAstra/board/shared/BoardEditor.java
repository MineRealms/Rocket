package cn.minerealms.ImmersiveAstra.board.shared;

import cn.minerealms.ImmersiveAstra.board.Boards;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import static cn.minerealms.ImmersiveAstra.board.shared.Drawing.*;

public final class BoardEditor extends Screen {
    private static final int[] COLORS={0x203950,0x008776,0x256ed1,0xb33243,0xda7911,0x7e4bc1,0x549136};
    private record Hit(int x,int y,int w,int h,Runnable run) {
        boolean contains(double a,double b) { return a>=x && a<x+w && b>=y && b<y+h; }
    }
    private record Option(String name,String value,ItemStack icon) {}
    private final List<Hit> hits=new ArrayList<>();
    private final List<Option> options=new ArrayList<>(),filtered=new ArrayList<>();
    private final Deque<CompoundTag> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
    private final BoardCanvas canvas=new BoardCanvas();
    private final CompoundTag board;
    private final boolean edit,digital;
    private final int columns,rows;
    private final List<Integer> points=new ArrayList<>();
    private CompoundTag doc,live,original;
    private EditBox input;
    private int tool,color=COLORS[0],selection,source,scroll,age,lastPreview,changedAt,saveAt;
    private String pick="",asset="",status="";
    private int x,y,w,h,panX,panY,startX,startY;
    private double zoom=1;
    private boolean dragging,resize,panning,updating,saving;

    BoardEditor(CompoundTag data) {
        super(Component.translatable("block.immersiveastra."+(data.getBoolean("digital")?"digital_":"")+"whiteboard"));
        board=data;
        doc=data.getCompound("doc").copy();
        columns=data.getInt("width");
        rows=data.getInt("height");
        edit=data.getBoolean("edit");
        digital=data.getBoolean("digital");
        live=data.getCompound("live");
        canvas.update(live);
    }

    private static String tr(String key) { return Component.translatable("ia.board."+key).getString(); }

    @Override protected void init() {
        input=new EditBox(font,58,height-21,width-64,16,Component.literal(tr("text")));
        input.setMaxLength(256);
        input.setHint(Component.literal(tr("hint")));
        input.setResponder(value -> {
            if (updating) return;
            if (!pick.isEmpty()) { filter(); return; }
            var e=find(doc,selection);
            if (e!=null && e.getString("type").matches("text|formula")) {
                if (age-changedAt>12 || undo.isEmpty()) remember();
                changedAt=age;
                e.putString("value",value);
                canvas.dirty();
            }
        });
        addRenderableWidget(input);
        select(selection);
    }

    private void setText(String value) {
        updating=true;
        input.setValue(value);
        updating=false;
    }

    private void select(int id) {
        selection=id;
        var e=find(doc,id);
        if (e!=null && e.getString("type").matches("text|formula")) {
            setText(e.getString("value"));
            changedAt=-100;
        }
    }

    private CompoundTag packet(String action) { return BoardClient.request(board.getLong("pos"),action,board); }

    @Override public void tick() {
        age++;
        if (saving && age-saveAt>100) error("timeout");
        if (minecraft.level==null || !minecraft.level.dimension().location().toString().equals(board.getString("world"))) {
            onClose();
            return;
        }
        if (age-lastPreview>60) { live=new CompoundTag(); canvas.update(live); }
        if (age%20==0 && !saving) {
            if (digital && edit && doc.hasUUID("center")) preview();
            else Boards.send(packet("poll"));
        }
    }

    private void preview() {
        var data=packet("preview");
        if (doc.hasUUID("center")) data.putUUID("center",doc.getUUID("center"));
        Boards.send(data);
    }

    void error(String reason) { saving=false; status=tr(reason); }

    void refresh(CompoundTag data) {
        if (!board.getUUID("id").equals(data.getUUID("id"))) return;
        String action=data.getString("action");
        if (action.equals("denied") || action.equals("saved")) { onClose(); return; }
        if (action.equals("preview")) {
            if (!Objects.equals(data.get("center"),doc.get("center"))) return;
        } else if (edit) return;
        if (!edit && data.contains("doc")) {
            doc=data.getCompound("doc").copy();
            board.putInt("rev",data.getInt("rev"));
            canvas.dirty();
        }
        lastPreview=age;
        live=data.getCompound("live");
        canvas.update(live);
    }

    private void save() {
        if (!fits(doc)) { error("large"); return; }
        if (validate(doc,digital)==null) { error("invalid"); return; }
        var data=packet("save");
        data.put("doc",doc.copy());
        Boards.send(data);
        saving=true;
        saveAt=age;
        status=tr("saving");
    }

    private void remember() {
        undo.push(doc.copy());
        if (undo.size()>32) undo.removeLast();
        redo.clear();
        canvas.dirty();
        status="";
    }

    private void restore(Deque<CompoundTag> from,Deque<CompoundTag> to) {
        if (from.isEmpty()) return;
        to.push(doc);
        doc=from.pop();
        selection=source=0;
        live=new CompoundTag();
        canvas.update(live);
        canvas.dirty();
        if (digital && doc.hasUUID("center")) preview();
    }

    private void delete() {
        if (selection==0) return;
        remember();
        items(doc).removeIf(t -> {
            var e=(CompoundTag)t;
            return e.getInt("id")==selection || e.getInt("a")==selection || e.getInt("b")==selection;
        });
        selection=0;
    }

    private void chooseTool(int index) {
        tool=index;
        selection=source=0;
        status="";
        asset="";
        if (index>=10) picker(TOOLS[index]);
        if (index==1 || index==2) {
            setText("");
            setFocused(input);
            input.setFocused(true);
        }
    }

    private void picker(String mode) {
        pick=mode;
        options.clear();
        if (mode.equals("block")) {
            for (var item:BuiltInRegistries.ITEM) if (item instanceof BlockItem) {
                ItemStack stack=item.getDefaultInstance();
                String id=BuiltInRegistries.ITEM.getKey(item).toString();
                options.add(new Option(stack.getHoverName().getString()+"  "+id,id,stack));
            }
        } else if (mode.equals("bind")) {
            options.add(new Option(tr("unbind"),"",ItemStack.EMPTY));
            for (Tag t:board.getList("choices",10)) {
                var c=(CompoundTag)t;
                String mark=Objects.equals(doc.get("center"),c.get("id")) ? "●  " : "";
                options.add(new Option(mark+c.getString("name"),c.getUUID("id").toString(),ItemStack.EMPTY));
            }
        } else {
            for (String k:live.getAllKeys()) {
                var entry=live.getCompound(k);
                options.add(new Option(BoardCanvas.label(k,entry)+"  "+entry.getLong("v"),k,ItemStack.EMPTY));
            }
            options.sort(Comparator.comparing(Option::name));
        }
        setText("");
        input.setHint(Component.literal(tr("search")));
        setFocused(input);
        input.setFocused(true);
        filter();
    }

    private void filter() {
        scroll=0;
        filtered.clear();
        String s=input.getValue().toLowerCase(Locale.ROOT);
        for (var o:options) if (o.name.toLowerCase(Locale.ROOT).contains(s)) filtered.add(o);
    }

    private void finishPick(Option o) {
        if (o==null) tool=0;
        else if (pick.equals("bind")) {
            remember();
            if (o.value.isEmpty()) doc.remove("center");
            else doc.putUUID("center",UUID.fromString(o.value));
            live=new CompoundTag();
            canvas.update(live);
            preview();
            tool=0;
        } else asset=o.value;
        pick="";
        input.setHint(Component.literal(tr("hint")));
        setText("");
        input.setFocused(false);
        setFocused(null);
    }

    private void button(GuiGraphics g,int mx,int my,int a,int b,int size,String name,boolean active,Runnable run) {
        var hit=new Hit(a,b,size,13,run);
        hits.add(hit);
        g.fill(a,b,a+size,b+13,active ? 0xff077e79 : hit.contains(mx,my) ? 0xff365871 : 0xff1c3245);
        var s=font.plainSubstrByWidth(name,size-2);
        g.drawString(font,s,a+(size-font.width(s))/2,b+3,0xffe5f3fa,false);
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        hits.clear();
        g.fill(0,0,width,height,0xff0c1824);
        int left=edit?58:6,top=23,right=width-6,bottom=height-(edit?39:18);
        double scale=Math.min((right-left)/(double)columns,(bottom-top)/(double)rows)*zoom;
        w=Math.max(1,(int)(columns*scale));
        h=Math.max(1,(int)(rows*scale));
        panX=clamp(panX,-(right-left+w)/2+12,(right-left+w)/2-12);
        panY=clamp(panY,-(bottom-top+h)/2+12,(bottom-top+h)/2-12);
        x=(left+right-w)/2+panX;
        y=(top+bottom-h)/2+panY;
        g.enableScissor(left,top,right,bottom);
        canvas.render(doc,columns,rows,dragging ? 64 : 512);
        g.blit(canvas.image,x,y,w,h,0,0,canvas.width,canvas.height,canvas.width,canvas.height);
        var e=find(doc,selection);
        if (e!=null && !e.contains("a")) {
            int a=x+w*e.getInt("x")/GRID,b=y+h*e.getInt("y")/GRID;
            int r=a+w*e.getInt("w")/GRID,d=b+h*e.getInt("h")/GRID;
            g.renderOutline(a-1,b-1,r-a+3,d-b+3,0xff1388d3);
            g.fill(r-3,d-3,r+4,d+4,0xff1388d3);
        }
        g.disableScissor();
        g.drawString(font,title,6,7,0xff74e5d4,false);
        if (edit) {
            int bx=width-44;
            button(g,mx,my,bx,4,39,tr("save"),true,this::save);
            button(g,mx,my,bx-40,4,38,tr("delete"),false,this::delete);
            button(g,mx,my,bx-76,4,34,tr("redo"),false,()->restore(redo,undo));
            button(g,mx,my,bx-112,4,34,tr("undo"),false,()->restore(undo,redo));
            button(g,mx,my,bx-153,4,39,doc.getInt("dpi")+" px",false,()->{
                remember();
                doc.putInt("dpi",doc.getInt("dpi")==512 ? 64 : doc.getInt("dpi")*2);
            });
            if (digital) button(g,mx,my,bx-197,4,42,tr("bind"),doc.hasUUID("center"),()->picker("bind"));
            for (int i=0;i<(digital?13:11);i++) {
                int idx=i;
                button(g,mx,my,4,23+i*14,49,tr(TOOLS[i]),i==tool,()->chooseTool(idx));
            }
            for (int i=0;i<COLORS.length;i++) {
                int c=COLORS[i],a=5+i%4*12,b=height-28+i/4*12;
                g.fill(a,b,a+10,b+10,0xff000000|c);
                if (color==c) g.renderOutline(a-1,b-1,12,12,0xffffffff);
                hits.add(new Hit(a,b,10,10,()->{
                    color=c;
                    if (e!=null) { remember(); e.putInt("color",c); }
                }));
            }
        }
        String tip=status.isEmpty() ? (source!=0?tr("target"):tr(edit?"help":"view")) : status;
        g.drawString(font,font.plainSubstrByWidth(columns+"×"+rows+"  "+canvas.width+"×"+canvas.height+"   "+tip,width-left-5),
                left,bottom+4,status.isEmpty()?0xffa8c9d8:0xffffbd6c,false);
        if (!pick.isEmpty()) {
            hits.clear();
            g.fill(0,0,width,height-25,0xff101f2f);
            g.drawString(font,tr(pick)+"   "+(filtered.isEmpty()?tr("empty"):filtered.size()),10,9,0xff78efdb,false);
            button(g,mx,my,width-42,6,34,"×",false,()->finishPick(null));
            for (int i=0;i<page() && i+scroll<filtered.size();i++) {
                var option=filtered.get(scroll+i);
                int b=24+19*i;
                var hit=new Hit(8,b,width-16,18,()->finishPick(option));
                hits.add(hit);
                g.fill(8,b,width-8,b+18,hit.contains(mx,my)?0xff245e6c:0xff1b3448);
                if (!option.icon.isEmpty()) g.renderItem(option.icon,11,b+1);
                g.drawString(font,font.plainSubstrByWidth(option.name,width-45),32,b+5,0xffecf4f6,false);
            }
        }
        if (edit) input.render(g,mx,my,partial);
        if (!dragging && pick.isEmpty() && mx>=x && mx<x+w && my>=y && my<y+h && my<bottom && my>=top) {
            var hovered=find(doc,hit(gx(mx),gy(my),true));
            if (hovered!=null && hovered.getString("type").matches("meter|chart")) {
                String key=hovered.getString("value");
                var sample=live.getCompound(key);
                String value=live.contains(key) ? BoardCanvas.label(key,sample)+"  "+sample.getLong("v") : tr("unavailable");
                g.renderTooltip(font,Component.literal(value),mx,my);
            }
        }
    }

    private int page() { return Math.max(1,(height-50)/19); }
    private static int clamp(int v,int low,int high) { return Math.max(low,Math.min(v,high)); }
    private int gx(double mx) { return clamp((int)((mx-x)*GRID/w),0,GRID); }
    private int gy(double my) { return clamp((int)((my-y)*GRID/h),0,GRID); }

    private int hit(int a,int b,boolean nodes) {
        var list=items(doc);
        for (int i=list.size()-1;i>=0;i--) {
            var e=list.getCompound(i);
            if (e.contains("a")) {
                if (nodes) continue;
                var from=find(doc,e.getInt("a"));
                var to=find(doc,e.getInt("b"));
                if (from!=null && to!=null && java.awt.geom.Line2D.ptSegDist(
                        (from.getInt("x")+from.getInt("w")*.5)*w/GRID,(from.getInt("y")+from.getInt("h")*.5)*h/GRID,
                        (to.getInt("x")+to.getInt("w")*.5)*w/GRID,(to.getInt("y")+to.getInt("h")*.5)*h/GRID,
                        (double)a*w/GRID,(double)b*h/GRID)<3) return e.getInt("id");
                continue;
            }
            int dx=a-e.getInt("x"),dy=b-e.getInt("y");
            if (dx>=-30000/w && dy>=-30000/h && dx<=e.getInt("w")+30000/w && dy<=e.getInt("h")+30000/h)
                return e.getInt("id");
        }
        return 0;
    }

    private CompoundTag add(String type) {
        if (items(doc).size()>=LIMIT) { error("large"); return null; }
        remember();
        int id=1;
        while (find(doc,id)!=null) id++;
        var e=new CompoundTag();
        e.putString("type",type);
        e.putInt("color",color);
        e.putInt("id",id);
        items(doc).add(e);
        selection=id;
        return e;
    }

    @Override public boolean mouseClicked(double mx,double my,int button) {
        if (saving || dragging) return true;
        if (button==0 && edit) {
            if (input.mouseClicked(mx,my,button)) { setFocused(input); return true; }
            input.setFocused(false);
            setFocused(null);
            for (var hit:hits) if (hit.contains(mx,my)) { hit.run.run(); return true; }
        }
        if (!pick.isEmpty()) return true;
        if (button==2 || button==1) { panning=true; return true; }
        if (!edit || mx<x-3 || my<y-3 || mx>x+w+3 || my>y+h+3 || mx<55 || my<20 || my>height-36) return false;
        startX=gx(mx);
        startY=gy(my);
        if (tool==9) {
            int target=hit(startX,startY,true);
            if (target==0 || source==0) { source=selection=target; return true; }
            if (source!=target) {
                var e=add("link");
                if (e!=null) { e.putInt("a",source); e.putInt("b",target); }
                source=0;
            }
            return true;
        }
        if (tool==0) {
            var active=find(doc,selection);
            resize=active!=null && !active.contains("a") &&
                    Math.abs(mx-x-(active.getInt("x")+active.getInt("w"))*w/(double)GRID)<6 &&
                    Math.abs(my-y-(active.getInt("y")+active.getInt("h"))*h/(double)GRID)<6;
            if (!resize) select(hit(startX,startY,false));
            var e=find(doc,selection);
            if (e!=null && !e.contains("a")) {
                original=e.copy();
                remember();
                dragging=true;
            }
            return true;
        }
        if (tool>=10 && asset.isEmpty()) { picker(TOOLS[tool]); return true; }
        var e=add(TOOLS[tool]);
        if (e==null) return true;
        int defaultH=Math.min(3500,Math.max(600,300000/h));
        int defaultW=Math.min(5000,Math.max(400,defaultH*h/w*(tool==10?1:3)));
        e.putInt("x",Math.min(GRID-defaultW,startX));
        e.putInt("y",Math.min(GRID-defaultH,startY));
        e.putInt("w",defaultW);
        e.putInt("h",defaultH);
        e.putString("value",tool>=10 ? asset : tool<=2 ? input.getValue() : "");
        points.clear();
        if (tool==8) {
            points.add(startX);
            points.add(startY);
            e.putIntArray("path",new int[]{0,0,0,0});
        }
        dragging=true;
        return true;
    }

    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy) {
        if (panning) { panX+=Math.round(dx); panY+=Math.round(dy); return true; }
        if (!dragging) return false;
        var e=find(doc,selection);
        if (e==null) return false;
        int a=gx(mx),b=gy(my);
        if (tool==0) {
            if (resize) {
                e.putInt("w",Math.max(0,a-e.getInt("x")));
                e.putInt("h",Math.max(0,b-e.getInt("y")));
            } else {
                e.putInt("x",clamp(original.getInt("x")+a-startX,0,GRID-e.getInt("w")));
                e.putInt("y",clamp(original.getInt("y")+b-startY,0,GRID-e.getInt("h")));
            }
        } else if (tool==8) {
            if (points.size()>=1200) return true;
            points.add(a);
            points.add(b);
            int l=GRID,t=GRID,r=0,d=0;
            for (int i=0;i<points.size();i+=2) {
                l=Math.min(l,points.get(i)); t=Math.min(t,points.get(i+1));
                r=Math.max(r,points.get(i)); d=Math.max(d,points.get(i+1));
            }
            int[] path=new int[points.size()];
            for (int i=0;i<path.length;i+=2) {
                path[i]=(points.get(i)-l)*GRID/Math.max(1,r-l);
                path[i+1]=(points.get(i+1)-t)*GRID/Math.max(1,d-t);
            }
            e.putIntArray("path",path);
            e.putInt("x",l); e.putInt("y",t); e.putInt("w",r-l); e.putInt("h",d-t);
        } else {
            e.putInt("x",Math.min(a,startX)); e.putInt("y",Math.min(b,startY));
            e.putInt("w",Math.abs(a-startX)); e.putInt("h",Math.abs(b-startY));
            e.putBoolean("reverse",a<startX);
            e.putBoolean("up",b<startY);
        }
        canvas.dirty();
        return true;
    }

    @Override public boolean mouseReleased(double mx,double my,int button) {
        panning=false;
        if (dragging) {
            dragging=false;
            if (tool!=8) tool=0;
            canvas.dirty();
        }
        return true;
    }

    public boolean mouseScrolled(double mx,double my,double amount) {
        if (!pick.isEmpty()) scroll=clamp(scroll-(int)Math.signum(amount)*3,0,Math.max(0,filtered.size()-page()));
        else {
            double z=Math.max(1,Math.min(16,zoom*Math.pow(1.2,amount)));
            panX+=(int)((x+w*.5-mx)*(z/zoom-1));
            panY+=(int)((y+h*.5-my)*(z/zoom-1));
            zoom=z;
            if (zoom==1) panX=panY=0;
        }
        return true;
    }

    public boolean mouseScrolled(double mx,double my,double horizontal,double vertical) {
        return mouseScrolled(mx,my,vertical);
    }

    @Override public boolean keyPressed(int key,int scan,int mods) {
        if (key==256 && !pick.isEmpty()) { finishPick(null); return true; }
        if (saving || dragging) return true;
        if (edit && pick.isEmpty()) {
            if (hasControlDown() && key==83) { save(); return true; }
            if (!input.isFocused()) {
                if (key==261) { delete(); return true; }
                if (hasControlDown() && key==90) { restore(undo,redo); return true; }
                if (hasControlDown() && key==89) { restore(redo,undo); return true; }
            }
        }
        return super.keyPressed(key,scan,mods);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() { canvas.close(); super.removed(); }
}
