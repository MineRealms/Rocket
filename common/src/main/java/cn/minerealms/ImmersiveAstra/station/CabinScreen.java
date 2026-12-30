package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

final class CabinScreen extends Screen {
    private static final int TEAL=0xff67ebd0, INK=0xff08151f, PAPER=0xffd3eaf1, MUTED=0xff86a7bc, AMBER=0xffffc675;
    private final CabinPreview model=new CabinPreview();
    private record Hit(int x,int y,int w,int h,Runnable action){
        boolean contains(double a,double b){return a>=x&&b>=y&&a<x+w&&b<y+h;}
    }
    private final List<Hit> hits=new ArrayList<>();
    private final boolean ground;
    private CompoundTag state;
    private int r=4,d=13,tier,kind,roll,port,core,bank,arms=1,drag,age;
    private boolean box,throughTail,cut=true,dirty=true;
    private String notice="";
    private int cancelRevision=-1;
    private UUID selectedWorker;
    private int x,y,w,h,left,right,view,span,high;
    private ListTag ports,cores,wings;
    private long[] hull;
    private CabinScreen(CompoundTag data){
        super(Component.translatable("ia.ui.yard.title"));
        ground=data.contains("Center");
        accept(data);
    }
    static void receive(CompoundTag data){
        if(data.contains("Terminal",4)){TerminalScreen.receive(data);return;}
        var mc=Minecraft.getInstance();
        boolean poll=data.getBoolean("Poll");
        if(mc.screen instanceof CabinScreen screen && !screen.ground && data.hasUUID("Site")
                && screen.state.getUUID("Site").equals(data.getUUID("Site")))screen.accept(data);
        else if(!poll)mc.setScreen(new CabinScreen(data));
    }
    private void accept(CompoundTag data){
        if(!data.getBoolean("Poll"))notice=TerminalPlatform.decode(data.getString("Message"),Minecraft.getInstance().level);
        if(data.contains("Hull"))hull=data.getLongArray("Hull");
        if(state!=null && !Objects.equals(state.get("Job"),data.get("Job")))cancelRevision=-1;
        dirty|=state==null || !Objects.equals(state.get("Wings"),data.get("Wings"))
                || !Objects.equals(state.get("Ports"),data.get("Ports")) || !Objects.equals(state.get("Cores"),data.get("Cores"))
                || !Objects.equals(state.get("Job"),data.get("Job")) || data.contains("Hull");
        state=data;
        ports=data.getList("Ports",10);cores=data.getList("Cores",10);wings=data.getList("Wings",10);
        if(port>=ports.size())port=0;
        if(core>=cores.size())core=0;
        if(bank>=wings.size())bank=0;
        if(!wings.isEmpty()&&wings.getCompound(bank).getInt("Battery")==0)nextBank();
    }
    private void nextBank(){
        for(int i=1;i<=wings.size();i++){
            int index=(bank+i)%wings.size();
            if(wings.getCompound(index).getInt("Battery")>0){bank=index;return;}
        }
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void removed(){model.close();}
    @Override public void tick(){
        if(!ground && ++age%30==0)send("");
    }
    @Override protected void init(){
        w=Math.min(690,width-10);h=Math.min(358,height-10);
        x=(width-w)/2;y=(height-h)/2;
        left=x+10;right=x+w-120;view=x+117;span=right-view-8;high=h-81;dirty=true;
    }
    private CabinDesign spec(){
        if(ground)return new CabinDesign(r,d,box,tier,kind,4,throughTail);
        if(state.contains("Job"))return CabinDesign.read(state.getCompound("Work").getCompound("Spec"));
        if(cores.isEmpty())return null;
        return CabinDesign.read(cores.getCompound(core));
    }
    private void send(String action){
        CompoundTag t=new CompoundTag();
        if(ground){
            t.putLong("Center",state.getLong("Center"));t.put("Spec",spec().save());
        } else {
            t.putUUID("Site",state.getUUID("Site"));
            t.putString("Do",action);
            if(action.isEmpty())t.putBoolean("Poll",true);
            if(state.hasUUID("Job")){
                t.putUUID("Job",state.getUUID("Job"));
                t.putInt("Revision",state.getInt("Revision"));
            }
            if(action.equals("Assign") && selectedWorker!=null)t.putUUID("Worker",selectedWorker);
            if(action.equals("Upgrade"))t.putUUID("Target",wings.getCompound(bank).getUUID("Serial"));
            if(action.equals("Start")){
                if(ports.isEmpty()||cores.isEmpty())return;
                t.putLong("Port",ports.getCompound(port).getLong("Point"));
                t.putUUID("coreId",cores.getCompound(core).getUUID("coreId"));
                t.putInt("Roll",roll);t.putInt("Arms",arms);
            }
        }
        CabinPlatform.request(t);
        if(ground)onClose();
    }
    private void text(GuiGraphics g,String label,int a,int b,int limit,int color){
        if(font.width(label)>limit)label=font.plainSubstrByWidth(label,Math.max(0,limit-7))+"…";
        g.drawString(font,label,a,b,color,false);
    }
    private void button(GuiGraphics g,int a,int b,int length,String label,boolean on,Runnable click){
        var hit=new Hit(a,b,length,17,click);
        hits.add(hit);
        boolean hover=hit.contains(mx,my);
        g.fill(a,b,a+length,b+17,on?TEAL:hover?0xff235064:0xff132e40);
        g.renderOutline(a,b,length,17,on||hover?TEAL:0xff36596e);
        text(g,label,a+Math.max(4,(length-font.width(label))/2),b+5,length-6,on?INK:PAPER);
    }
    private void meter(GuiGraphics g,int a,int b,int length,double value){
        int t=a+(int)(Math.max(0,Math.min(1,value))*(length-2));
        g.fill(a,b,a+length,b+3,0xff2a4755); g.fill(a,b,t,b+3,TEAL);g.fill(t-1,b-2,t+3,b+5,PAPER);
    }
    private void rebuild(){
        var cells=new LinkedHashMap<BlockPos,Integer>();
        var spec=spec();
        if(ground){
            var shape=spec.generate(new StationTopology.Port(new BlockPos(0,0,-4),Direction.SOUTH),roll);
            shape.walls().forEach((p,role)->{
                if(p.getZ()<0 || p.getZ()==0 && cut || cut && p.getX()<0 && p.getY()>0 && p.getZ()<d-1)return;
                cells.put(p,switch(role){
                    case 'T'->0xb8cfdf; case 'Z'->0x91a4b0; case 'B','t','u','v'->0x63e4c8;
                    case 'W'->0x358eae;
                    case 'P','a','b','c'->0xffb554;
                    default->0xb5ccde;
                });
            });
        } else {
            if(hull!=null)for(long loc:hull)cells.put(BlockPos.of(loc),0x799baa);
            for(int i=0;i<wings.size();i++){
                var a=StationAnnex.load(wings.getCompound(i));
                int color=a.battery>0?0x5bd9c6:0x8196bb;
                a.paint(cells,color);
                if(a.design!=null)a.design.fittings(a.parent(),a.roll,0).forEach((p,k)->{if(k=='V')cells.put(p,0x4585df);});
            }
            if(state.contains("Job")){
                var a=StationAnnex.load(state.getCompound("Work"));
                a.cabinShape().walls().keySet().forEach(p->cells.put(p,0xfbb969));
            }else if(spec!=null && !ports.isEmpty()){
                var t=ports.getCompound(port);
                var socket=new StationTopology.Port(BlockPos.of(t.getLong("Point")),Direction.values()[t.getInt("Axis")]);
                spec.fittings(socket,roll,arms).forEach((p,k)->{if(k=='V')cells.put(p,0x4585df);});
                spec.generate(socket,roll).walls().keySet().forEach(p->cells.put(p,cells.containsKey(p)?0xe95960:0xe3ac63));
            }
            if(cells.isEmpty())cells.put(BlockPos.ZERO,0x7290ae);
        }
        model.update(cells,Math.max(10,span),high,ground); dirty=false;
    }
    private int mx,my;
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
        mx=mouseX;my=mouseY;hits.clear();
        g.fill(0,0,width,height,0xaa030b13);
        g.fill(x,y,x+w,y+h,INK);g.renderOutline(x,y,w,h,0xff385768);
        g.fill(x+1,y+1,x+w-1,y+26,0xff122b3d);g.fill(x+1,y+1,x+4,y+26,TEAL);
        text(g,ground?Component.translatable("ia.ui.yard.ground").getString():Component.translatable("ia.ui.yard.caption", state.getString("Station")).getString(),left,y+10,w-100,PAPER);
        button(g,x+w-57,y+5,47,Component.translatable("ia.ui.yard.close").getString(),false,this::onClose);
        g.fill(view,y+32,view+span,y+h-25,0xff0e2230);
        for(int a=view+6;a<view+span;a+=14)for(int b=y+38;b<y+h-25;b+=14)g.fill(a,b,a+1,b+1,0xff29404d);
        if(dirty)rebuild();
        model.draw(g,view,y+44);
        var spec=spec();
        text(g,spec==null?Component.translatable("ia.ui.yard.view").getString():spec.title().getString(),view+5,y+36,span-8,TEAL);
        text(g,ground?Component.translatable("ia.ui.yard.rotate").getString():Component.translatable("ia.ui.yard.pick").getString(),view+5,y+h-37,span-8,MUTED);
        if(ground)groundPanel(g,spec);else stationPanel(g,spec);
        if(drag==4 && spec!=null){
            g.fill(mx-3,my-15,mx+88,my-2,INK);
            text(g,spec.title().getString(),mx,my-13,86,TEAL);
        }
        g.fill(x+6,y+h-21,x+w-6,y+h-20,0xff254454);
        text(g,notice.isEmpty()?(ground?Component.translatable("ia.ui.yard.seal_guide").getString():Component.translatable("ia.ui.yard.port_guide").getString()):notice,left,y+h-14,w-18,notice.isEmpty()?MUTED:AMBER);
    }
    private void groundPanel(GuiGraphics g,CabinDesign design){
        int b=y+38;
        text(g,Component.translatable("ia.ui.yard.role").getString(),left,b,104,TEAL);
        button(g,left,b+14,99,CabinDesign.type(kind).getString()+"  ›",false,()->{kind=(kind+1)%3;throughTail=kind==CabinDesign.THROUGH;});
        button(g,left,b+36,48,Component.translatable("ia.ui.yard.round").getString(),!box,()->box=false);
        button(g,left+51,b+36,48,Component.translatable("ia.ui.yard.square").getString(),box,()->box=true);
        text(g,Component.translatable("ia.ui.yard.radius", r).getString(),left,b+61,100,PAPER);
        meter(g,left,b+75,98,(r-3)/5d);
        text(g,Component.translatable("ia.ui.yard.depth", d).getString(),left,b+86,100,PAPER);
        meter(g,left,b+100,98,(d-7)/24d);
        for(int i=0;i<=state.getInt("Limit");i++){
            int t=i;
            button(g,left+34*i,b+111,31,CabinDesign.TIERS[i],tier==i,()->tier=t);
        }
        button(g,left,b+134,99,cut?Component.translatable("ia.ui.yard.cover").getString():Component.translatable("ia.ui.yard.inside").getString(),false,()->cut=!cut);
        button(g,left,b+155,99,throughTail?Component.translatable("ia.ui.yard.through").getString():Component.translatable("ia.ui.yard.closed").getString(),throughTail,()->throughTail=!throughTail);
        var count=design.count();
        text(g,Component.translatable("ia.ui.yard.parts").getString(),right,b,110,TEAL);
        String[] rows={Component.translatable("ia.ui.yard.wall", count.wall()).getString(),Component.translatable("ia.ui.yard.rib", count.rib()).getString(),Component.translatable("ia.ui.yard.cap", count.cap()+1).getString(),Component.translatable("ia.ui.yard.total", count.total()).getString(),Component.translatable("ia.ui.yard.clear", count.clear()).getString()};
        for(int i=0;i<rows.length;i++)text(g,rows[i],right,b+17+i*14,112,i==3?AMBER:PAPER);
        text(g,Component.translatable("ia.ui.yard.other").getString(),right,b+90,111,MUTED);
        text(g,Component.translatable("ia.ui.yard.kit").getString(),right,b+109,112,PAPER);
        text(g,Component.translatable("ia.ui.yard.sensor", CabinDesign.TIERS[tier]).getString(),right,b+122,112,PAPER);
        button(g,right,y+h-45,110,Component.translatable("ia.ui.yard.seal").getString(),true,()->send("Make"));
    }
    private void stationPanel(GuiGraphics g,CabinDesign spec){
        int b=y+38;
        text(g,Component.translatable("ia.ui.yard.station").getString(),left,b,105,TEAL);
        text(g,state.getBoolean("Ready")?Component.translatable("ia.ui.yard.ready", wings.size()).getString():Component.translatable("ia.ui.yard.waiting").getString(),left,b+16,105,PAPER);
        text(g,Component.translatable("ia.ui.yard.free", ports.size()).getString(),left,b+30,105,PAPER);
        int energy=state.getInt("EU"),cap=state.getInt("Capacity");
        text(g,String.format(Locale.ROOT,"%.2f / %d MEU",energy/1e6,cap/1000000),left,b+47,105,PAPER);
        meter(g,left,b+62,98,(double)energy/Math.max(1,cap));
        if(!wings.isEmpty() && wings.getCompound(bank).getInt("Battery")>0){
            var a=wings.getCompound(bank);
            button(g,left,b+77,99,Component.translatable("ia.ui.yard.bank", bank+1).getString(),false,this::nextBank);
            int t=a.getInt("Battery");
            text(g,a.getBoolean("Live")?Component.translatable("ia.ui.yard.active", 4<<(2*(t-1))).getString():Component.translatable("ia.ui.yard.check").getString(),left,b+100,105,AMBER);
            if(t<=a.getCompound("Spec").getInt("tier")+1){
                button(g,left,b+115,99,Component.translatable("ia.ui.yard.upgrade", CabinDesign.TIERS[t-1]).getString(),false,()->send("Upgrade"));
                if(h>=280)text(g,Component.translatable("ia.ui.yard.upgrade_parts").getString(),left,b+139,104,MUTED);
            }
        }
        for(int i=0;i<ports.size();i++){
            var pos=model.pin(BlockPos.of(ports.getCompound(i).getLong("Point")));
            int a=view+pos[0],c=y+44+pos[1],j=i;
            int tint=i==port?AMBER:TEAL;
            g.fill(a-4,c-4,a+5,c+5,INK);g.renderOutline(a-4,c-4,9,9,tint);
            g.fill(a-2,c,a+3,c+1,tint);g.fill(a,c-2,a+1,c+3,tint);
            hits.add(new Hit(a-5,c-5,11,11,()->port=j));
        }
        if(state.contains("Job")){
            text(g,"02   "+TerminalPlatform.decode(state.getString("Status"),minecraft.level),right,b,112,TEAL);
            int done=state.getInt("Done"),total=state.getInt("Total");
            text(g,Component.translatable("ia.ui.yard.progress", done,total).getString(),right,b+15,110,PAPER);
            meter(g,right,b+30,104,(double)done/total);
            var bill=state.getList("Bill",10);
            for(int i=0;i<bill.size() && b+41+i*13<y+h-102;i++){
                var row=bill.getCompound(i);
                var item=BuiltInRegistries.ITEM.get(ResourceLocation.parse(row.getString("Id")));
                text(g,row.getInt("Count")+" × "+item.getDescription().getString(),right,b+41+i*13,112,AMBER);
            }
            var workers=state.getList("Workers",10);
            if(!workers.isEmpty()){
                int index=0;
                for(int i=0;i<workers.size();i++)if(workers.getCompound(i).getUUID("Id").equals(selectedWorker))index=i;
                var worker=workers.getCompound(index);
                selectedWorker=worker.getUUID("Id");
                int next=(index+1)%workers.size();
                button(g,right,y+h-87,72,worker.getString("Name")+" ›",false,
                        ()->selectedWorker=workers.getCompound(next).getUUID("Id"));
                button(g,right+75,y+h-87,35,Component.translatable("ia.ui.yard.assign").getString(),true,()->send("Assign"));
            }else button(g,right,y+h-87,110,Component.translatable("ia.ui.yard.supply").getString(),true,()->send("Supply"));
            if(state.getBoolean("Builder"))
                button(g,right,y+h-66,110,state.getBoolean("Bus")?Component.translatable("ia.ui.yard.unbind").getString():Component.translatable("ia.ui.yard.bind").getString(),false,()->send("Bus"));
            else if(state.getBoolean("Owner"))
                button(g,right,y+h-66,110,Component.translatable("ia.ui.yard.take").getString(),false,()->send("Take"));
            boolean paused=state.getBoolean("Paused");
            button(g,right,y+h-45,51,paused?Component.translatable("ia.ui.yard.resume").getString():Component.translatable("ia.ui.yard.pause_action").getString(),false,()->send("Pause"));
            if(paused && state.getBoolean("Owner")){
                int rev=state.getInt("Revision");
                button(g,right+54,y+h-45,56,cancelRevision==rev?Component.translatable("ia.ui.yard.confirm").getString():Component.translatable("ia.ui.yard.cancel").getString(),false,()->{
                    if(cancelRevision==rev){cancelRevision=-1;send("Cancel");}else cancelRevision=rev;
                });
            }
        } else {
            text(g,Component.translatable("ia.ui.yard.assembly").getString(),right,b,110,TEAL);
            if(!cores.isEmpty()){
                button(g,right,b+14,110,Component.translatable("ia.ui.yard.core", core+1,cores.size()).getString(),false,()->core=(core+1)%cores.size());
                text(g,"# "+cores.getCompound(core).getUUID("coreId").toString().substring(0,8),right,b+36,110,MUTED);
            }else text(g,Component.translatable("ia.ui.yard.no_core").getString(),right,b+19,111,AMBER);
            if(!ports.isEmpty()){
                var p=ports.getCompound(port);
                button(g,right,b+51,110,Component.translatable("ia.ui.yard.axis", port+1).getString()+new String[]{Component.translatable("ia.ui.yard.down").getString(),Component.translatable("ia.ui.yard.up").getString(),Component.translatable("ia.ui.yard.north").getString(),Component.translatable("ia.ui.yard.south").getString(),Component.translatable("ia.ui.yard.west").getString(),Component.translatable("ia.ui.yard.east").getString()}[p.getInt("Axis")]+"   ›",false,()->port=(port+1)%ports.size());
                text(g,BlockPos.of(p.getLong("Point")).toShortString(),right,b+73,110,MUTED);
                if(spec!=null){
                    button(g,right,b+87,110,Component.translatable("ia.ui.yard.roll", roll*90).getString(),false,()->roll=(roll+1)%4);
                    button(g,right,b+108,110,Component.translatable("ia.ui.yard.arms", CabinDesign.TIERS[spec.tier()],arms).getString(),false,()->arms=arms%3+1);
                    if(h>272)text(g,Component.translatable("ia.ui.yard.shell", spec.count().total()).getString(),right,b+133,110,AMBER);
                    button(g,right,y+h-45,110,Component.translatable("ia.ui.yard.start").getString(),true,()->send("Start"));
                }
            }else text(g,Component.translatable("ia.ui.yard.node").getString(),right,b+59,111,AMBER);
        }
    }
    private void slide(double x){
        double f=Math.min(1,Math.max(0,(x-left)/96));
        if(drag==1)r=3+(int)Math.round(f*5);
        if(drag==2)d=7+(int)Math.round(f*24);
        dirty=true;
    }
    @Override public boolean mouseClicked(double a,double b,int key){
        if(key!=0)return false;
        if(!ground && !cores.isEmpty() && !state.contains("Job") && a>=right && a<right+110 && b>=y+52 && b<y+69){
            drag=4;return true;
        }
        for(Hit hit:hits)if(hit.contains(a,b)){hit.action.run();dirty=true;return true;}
        if(ground && a>=left-3 && a<=left+103){
            drag=Math.abs(b-y-114)<8?1:Math.abs(b-y-139)<8?2:0;
            if(drag>0){slide(a);return true;}
        }
        if(a>=view&&a<=view+span){drag=3;return true;}
        return false;
    }
    @Override public boolean mouseDragged(double x,double y,int key,double dx,double dy){
        if(drag==3){
            model.yaw+=dx*.017;model.pitch=Math.max(-1.53,Math.min(1.53,model.pitch+dy*.016));
            dirty=true;
        }else if(drag==1||drag==2)slide(x);
        return drag>0;
    }
    @Override public boolean mouseReleased(double a,double b,int key){
        if(drag==4 && !cores.isEmpty()){
            if(a>=right && a<right+110 && b>=y+52 && b<y+69)core=(core+1)%cores.size();
            else for(int i=0;i<ports.size();i++){
                var pin=model.pin(BlockPos.of(ports.getCompound(i).getLong("Point")));
                if(Math.hypot(a-view-pin[0],b-y-44-pin[1])<12){port=i;break;}
            }
            dirty=true;
        }
        drag=0;return true;
    }
}
