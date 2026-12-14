package cn.minerealms.ImmersiveAstra.elevator;

import com.lowdragmc.lowdraglib.gui.widget.Widget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/** One snapshot for all eight lanes. The client only requests an action, never supplies a manifest. */
abstract class LiftConsole extends Widget {
    record Row(int lane, boolean up, int remaining, int duration, int countdown, int seats,
               int occupied, int reserved, boolean automatic, int tier, long energy, String names) {}
    private static final int SKY=0xff85dcff, MINT=0xff82ebbe, AMBER=0xffffc67b, TEXT=0xffedf7ff, FAINT=0xff96afc2;
    private static final String[] ACTIONS={"reserve","cancel","auto","ride"};
    private final Player viewer;
    private final ElevatorTerminalMachine terminal;
    private final boolean heavy;
    private List<Row> rows=List.of();
    private int selected, timer;

    LiftConsole(Player viewer, ElevatorTerminalMachine terminal, boolean heavy) {
        super(7,30,360,210);
        this.viewer=viewer;
        this.terminal=terminal;
        this.heavy=heavy;
    }

    abstract List<Row> snapshot(ServerPlayer player, ElevatorTerminalMachine machine);
    abstract void act(ServerPlayer player, ElevatorTerminalMachine machine, int lane, int action);

    private boolean near(ServerPlayer server) {
        return server.isAlive() && !server.isSpectator() && terminal.getLevel()==server.level()
                && server.blockPosition().closerThan(terminal.getPos(),8)
                && com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(server.level(), terminal.getPos())==terminal;
    }

    @Override public void detectAndSendChanges() {
        super.detectAndSendChanges();
        if (!(viewer instanceof ServerPlayer server) || timer++ % 5 != 0) return;
        List<Row> next=near(server) && terminal.isFormed() ? snapshot(server,terminal) : List.of();
        if(rows.equals(next)) return;
        rows=List.copyOf(next);
        writeUpdateInfo(67, b -> {
            b.writeVarInt(rows.size());
            for(Row r:rows) {
                b.writeByte(r.lane); b.writeBoolean(r.up);
                b.writeVarInt(r.remaining); b.writeVarInt(r.duration); b.writeVarInt(r.countdown);
                b.writeVarInt(r.seats); b.writeVarInt(r.occupied); b.writeVarInt(r.reserved);
                b.writeBoolean(r.automatic); b.writeVarInt(r.tier); b.writeLong(r.energy);
                b.writeUtf(r.names,512);
            }
        });
    }

    final void update(FriendlyByteBuf b) {
        List<Row> next=new ArrayList<>();
        int n=b.readVarInt();
        if(n<0 || n>8) return;
        for(int i=0;i<n;i++) next.add(new Row(b.readUnsignedByte(),b.readBoolean(),b.readVarInt(),b.readVarInt(),
                b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readVarInt(),b.readLong(),b.readUtf(512)));
        rows=List.copyOf(next);
    }

    final void command(FriendlyByteBuf b) {
        int lane=b.readUnsignedByte(),action=b.readUnsignedByte();
        if(lane>=8 || (lane&1)!=0 || action>=4 || !(viewer instanceof ServerPlayer p) || !near(p) || !terminal.isFormed()) return;
        act(p,terminal,lane,action);
        timer=0;
    }

    @Override public boolean mouseClicked(double x,double y,int button) {
        int mx=(int)x-getPosition().x, my=(int)y-getPosition().y;
        if(button!=0 || mx<0 || mx>=360 || my<0 || my>=210) return false;
        if(my>=17 && my<153) selected=(my-17)/17;
        else if(my>=189 && (selected&1)==0 && rows.size()==8) {
            int action=mx/90;
            writeClientAction(68,b->{ b.writeByte(selected); b.writeByte(action); });
        }
        return true;
    }

    private static String label(String key) { return Component.translatable("ia.lift.board."+key).getString(); }
    private static String power(long eu) {
        if(eu<1_000) return eu+" EU";
        long divisor=eu>=1_000_000_000?1_000_000_000:eu>=1_000_000?1_000_000:1000;
        return eu/divisor+"."+eu%divisor/(divisor/10)+(divisor==1000?" kEU":divisor==1_000_000?" MEU":" GEU");
    }
    private static void text(GuiGraphics g,String txt,int x,int y,int width,int color) {
        var font=Minecraft.getInstance().font;
        g.drawString(font,font.plainSubstrByWidth(txt,width),x,y,color,false);
    }

    @Override public void drawInBackground(GuiGraphics g,int mx,int my,float partial) {
        int x=getPosition().x,y=getPosition().y;
        g.fill(x,y,x+360,y+210,0xff101c28);
        String[] headers={"lane","mode","state","seats","drive","stored"};
        int[] starts={6,44,103,190,244,287,360};
        for(int i=0;i<6;i++) text(g,label(headers[i]),x+starts[i],y+4,starts[i+1]-starts[i]-2,FAINT);
        if(rows.size()!=8) {
            text(g,label("offline"),x+14,y+88,332,AMBER);
            return;
        }
        for(int i=0;i<8;i++) {
            Row r=rows.get(i);
            int top=y+17+17*i;
            boolean cargo=r.seats==0, transit=r.remaining>0;
            int color=cargo?AMBER:SKY;
            boolean hover=mx>=x && mx<x+360 && my>=top && my<top+16;
            g.fill(x,top,x+360,top+16,i==selected?0xff26465b:hover?0xff223949:i%2==0?0xff192d3f:0xff142534);
            if(i==selected) g.fill(x,top,x+2,top+16,color);
            text(g,"0"+(r.lane+1)+(r.automatic?" A":""),x+6,top+4,37,color);
            text(g,label(cargo?"cargo":"crew"),x+44,top+4,58,TEXT);
            String phase=r.countdown>0?"T−"+((r.countdown+19)/20)+" s":transit?
                label(r.up?"up":"down")+" "+((r.remaining+19)/20)+" s":label(r.up?"ground":"orbit");
            text(g,phase,x+103,top+4,85,r.countdown>0?AMBER:transit?SKY:MINT);
            if(transit && r.duration>0) {
                int pct=Math.max(0,Math.min(80,80*(r.duration-r.remaining)/r.duration));
                g.fill(x+103,top+14,x+183,top+15,0xff344c62);
                g.fill(x+103,top+14,x+103+pct,top+15,color);
            }
            text(g,cargo?"—":r.occupied+"/"+r.seats+"  +"+r.reserved,x+190,top+4,50,TEXT);
            text(g,heavy?(r.tier>0?"Mk."+r.tier:"—"):"UV",x+244,top+4,41,FAINT);
            text(g,heavy?power(r.energy):"—",x+287,top+4,72,heavy && r.energy<16_777_216?AMBER:TEXT);
        }
        var r=rows.get(selected);
        g.fill(x,y+156,x+360,y+185,0xff192c3a);
        text(g,"0"+(r.lane+1)+"   /   "+(r.seats==0?label("freight"):label("manifest")+"  "+(r.names.isBlank()?"—":r.names)),x+7,y+160,344,TEXT);
        text(g,r.seats==0?label("bus"):label(r.automatic?"autoOn":"autoOff")+"    ·    "+label("queue")+" "+r.reserved,x+7,y+173,344,FAINT);
        for(int i=0;i<4;i++) {
            int left=x+90*i;
            boolean hover=mx>=left && mx<left+88 && my>=y+189 && my<y+210;
            g.fill(left,y+189,left+88,y+210,r.seats==0?0xff182635:hover?0xff3a6176:i==3?0xff166259:0xff254258);
            g.drawCenteredString(Minecraft.getInstance().font,label(ACTIONS[i]),left+44,y+195,r.seats==0?0xff546b7c:TEXT);
        }
    }
}
