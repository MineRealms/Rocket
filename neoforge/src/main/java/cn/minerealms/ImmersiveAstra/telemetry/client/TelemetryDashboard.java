package cn.minerealms.ImmersiveAstra.telemetry.client;

import cn.minerealms.ImmersiveAstra.telemetry.TelemetryMenu;
import cn.minerealms.ImmersiveAstra.telemetry.FlightProcedure;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

final class TelemetryDashboard extends AbstractContainerScreen<TelemetryMenu> {
    private static final int CYAN = 0xff76e1e9, LIGHT = 0xffd9eef0, MUTED = 0xff8daab8, AMBER = 0xffefba69;
    private static final String[] KEYS = {"previous","next","prev_flight","next_flight","signals","workflow","sharing"};

    TelemetryDashboard(TelemetryMenu menu, Inventory inventory, Component title) {
        super(menu,inventory,title);
    }

    @Override protected void init() {
        imageWidth = Math.min(width-10,444);
        imageHeight = Math.min(height-6,232);
        super.init();
    }

    private Component text(String key,Object... args) { return Component.translatable("astra.telemetry."+key,args); }

    private void fitted(GuiGraphics g,Component line,int x,int y,int max,int color) {
        if (line == null) return;
        var label = line.getString();
        if (font.width(label) > max) label = font.plainSubstrByWidth(label,max-8)+"…";
        g.drawString(font,label,x,y,color,false);
    }

    @Override protected void renderBg(GuiGraphics g,float partialTick,int mx,int my) {
        int x=leftPos,y=topPos,w=imageWidth,h=imageHeight;
        var tag=menu.display;
        g.fill(x,y,x+w,y+h,0xff0c1520);
        g.renderOutline(x,y,w,h,0xff365569);
        g.fill(x+1,y+1,x+w-1,y+24,0xff172a39);
        g.fill(x+1,y+1,x+4,y+24,CYAN);
        fitted(g,Component.literal("ASTRA   /   "+tag.getString("tier")+"    ").append(title),x+10,y+9,w-104,CYAN);
        g.fill(x+w-78,y+5,x+w-6,y+21,0xff235166);
        fitted(g,Component.translatable("immersiveastra.cabin.open"),x+w-68,y+9,62,CYAN);
        var rows=tag.getList("rows",Tag.TAG_STRING);
        var flight=tag.getList("flight",Tag.TAG_STRING);
        int step=Math.max(9,Math.min(13,(h-70)/12));
        g.fill(x+7,y+29,x+w-7,y+33+6*step,0xff102430);
        if (flight.isEmpty()) fitted(g,text("no_flights"),x+13,y+33,w-24,MUTED);
        for (int i=0;i<flight.size();i++) fitted(g,TelemetryDisplay.decode(flight,i),x+13,y+33+i*step,w-26,i==0?AMBER:LIGHT);
        if (tag.contains("procedure")) {
            var flow = FlightProcedure.read(tag.getCompound("procedure"));
            int size = flow.steps().size();
            int segment = (w-24) / Math.max(1,size);
            int bar = y+31+6*step;
            for(int i=0;i<size;i++) {
                int xx=x+12+segment*i;
                g.fill(xx,bar,xx+segment-2,bar+3,flow.at(i).color);
            }
        }
        int body=y+38+6*step;
        for (int i=0;i<rows.size();i++) {
            int line=body+step*i;
            if (i%2==0) g.fill(x+7,line-1,x+w-7,line+step-1,0xff162533);
            fitted(g,TelemetryDisplay.decode(rows,i),x+12,line,w-24,i%2==0?LIGHT:MUTED);
        }
        if (rows.isEmpty()) fitted(g,text("empty"),x+12,body,w-24,MUTED);
        fitted(g,text("page",tag.getInt("page"),tag.getInt("pages"),tag.getInt("total")),x+9,y+h-38,w/2,MUTED);
        fitted(g,text(tag.getBoolean("shared")?"shared":"private"),x+w/2,y+h-38,w/2-10,AMBER);
        for (int id=0;id<KEYS.length;id++) {
            int bx=buttonX(id),by=buttonY(id),bw=buttonWidth(id);
            boolean active=enabled(id), hover=inside(id,mx,my);
            g.fill(bx,by,bx+bw,by+16,active && hover?0xff205365:0xff132b38);
            g.renderOutline(bx,by,bw,16,active?0xff4f8a9b:0xff243844);
            fitted(g,text(id==4 && tag.getBoolean("signals")?"assets":KEYS[id]),bx+4,by+4,bw-7,active?CYAN:0xff536874);
        }
    }

    private int buttonWidth(int id){return id==6?84:(imageWidth-14)/6-2;}
    private int buttonX(int id){return leftPos+(id==6?imageWidth-91:8+id*(buttonWidth(id)+2));}
    private int buttonY(int id){return topPos+(id==6?4:imageHeight-22);}
    private boolean enabled(int id) {
        var tag=menu.display;
        return switch(id) {
            case 0 -> tag.getInt("page")>1;
            case 1 -> tag.getInt("page")<tag.getInt("pages");
            case 2,3 -> !tag.getList("flight",Tag.TAG_STRING).isEmpty();
            case 4 -> tag.getBoolean("inspect");
            case 5 -> tag.getBoolean("workflow");
            case 6 -> tag.getBoolean("owner");
            default -> false;
        };
    }
    private boolean inside(int id,double x,double y) {
        return x>=buttonX(id) && x<buttonX(id)+buttonWidth(id) && y>=buttonY(id) && y<buttonY(id)+16;
    }

    @Override protected void renderLabels(GuiGraphics g,int mx,int my) {}

    @Override public void render(GuiGraphics g,int mx,int my,float tick) {
        super.render(g,mx,my,tick);
        int step=Math.max(9,Math.min(13,(imageHeight-70)/12));
        int body=topPos+38+6*step;
        if (menu.display.contains("procedure") && my>=body-9 && my<body-3 && mx>=leftPos+12) {
            var flow = FlightProcedure.read(menu.display.getCompound("procedure"));
            int index = (mx-leftPos-12)/Math.max(1,(imageWidth-24)/Math.max(1,flow.steps().size()));
            if(index<flow.steps().size()) g.renderTooltip(font,Component.empty().append(flow.steps().get(index).label())
                    .append("  ").append(flow.at(index).label()),mx,my);
        }
        var rows=menu.display.getList("rows",Tag.TAG_STRING);
        if(mx>=leftPos && mx<leftPos+imageWidth && my>=body && my<body+rows.size()*step) {
            var c=TelemetryDisplay.decode(rows,(my-body)/step);
            if(c!=null) g.renderTooltip(font,font.split(c,Math.min(290,width-28)),mx,my);
        }
    }

    @Override public boolean mouseClicked(double x,double y,int button) {
        if(button==0 && x>=leftPos+imageWidth-78 && x<leftPos+imageWidth-6 && y>=topPos+5 && y<topPos+21){
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId,7);
            return true;
        }
        if (button==0) for (int id=0;id<KEYS.length;id++) if(enabled(id) && inside(id,x,y)) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId,id);
            return true;
        }
        return super.mouseClicked(x,y,button);
    }
}
