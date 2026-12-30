package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/** Station panel with a server-checked physical link, no inventory slots. */
final class TerminalScreen extends Screen {
    private static final int INK=0xff0a1621, WHITE=0xffedf5f7, FAINT=0xff96b8c8, AQUA=0xff65edca, GOLD=0xffffbf73;
    private static final Component[] NAMES={Component.translatable("ia.ui.terminal.power"),Component.translatable("ia.ui.terminal.life"),Component.translatable("ia.ui.terminal.science"),Component.translatable("ia.ui.terminal.dock"),Component.translatable("ia.ui.terminal.freight"),Component.translatable("ia.ui.terminal.industry")};
    private CompoundTag data;
    private int age,wait;
    private String message="";
    private TerminalScreen(CompoundTag t) {super(Component.translatable("ia.ui.terminal.title"));data=t;}
    static void receive(CompoundTag tag) {
        var mc=Minecraft.getInstance();
        if(!tag.getBoolean("Poll"))mc.setScreen(new TerminalScreen(tag));
        else if(mc.screen instanceof TerminalScreen screen && screen.data.getLong("Terminal")==tag.getLong("Terminal")
                && screen.data.getUUID("Site").equals(tag.getUUID("Site"))) {
            screen.data=tag;
            screen.wait=0;
            if(!tag.getString("Result").isEmpty())screen.message=TerminalPlatform.decode(tag.getString("Result"),mc.level);
        }
    }
    private void request(int key) {
        var tag=new CompoundTag();
        tag.putLong("Terminal",data.getLong("Terminal"));
        tag.putUUID("Site",data.getUUID("Site"));
        tag.putInt("Kind",data.getInt("Kind"));
        tag.putInt("Command",key);
        CabinPlatform.request(tag);
        age=0;
    }
    @Override public void tick() {
        if(minecraft.player==null || minecraft.player.isPassenger() || ++wait>60 ||
                minecraft.player.distanceToSqr(Vec3.atCenterOf(BlockPos.of(data.getLong("Terminal"))))>36){onClose();return;}
        if(++age>=20)request(0);
    }
    @Override public boolean isPauseScreen(){return false;}
    private void label(GuiGraphics g,String s,int x,int y,int c) {g.drawString(font,s,x,y,c,false);}
    @Override public void render(GuiGraphics g,int mx,int my,float t) {
        int x=width/2-148,y=height/2-95;
        int kind=data.getInt("Kind");
        boolean ok=data.getBoolean("Active");
        g.fill(0,0,width,height,0x99020810);
        g.fill(x,y,x+296,y+190,INK);
        g.renderOutline(x,y,296,190,0xff385766);
        g.fill(x+1,y+1,x+295,y+29,0xff163142);
        g.fill(x+1,y+1,x+4,y+29,ok?AQUA:GOLD);
        label(g,NAMES[kind].getString()+"   /   "+font.plainSubstrByWidth(data.getString("Name"),145),x+12,y+11,WHITE);
        label(g,ok?Component.translatable("ia.ui.terminal.online").getString():Component.translatable("ia.ui.terminal.offline").getString(),x+257,y+11,ok?AQUA:GOLD);
        int eu=data.getInt("EU"), cap=Math.max(1,data.getInt("Cap"));
        label(g,Component.translatable("ia.ui.terminal.energy").getString(),x+13,y+41,FAINT);
        label(g,String.format(java.util.Locale.ROOT,"%,d  /  %,d EU",eu,cap),x+65,y+41,WHITE);
        g.fill(x+13,y+55,x+283,y+59,0xff243c4c);
        g.fill(x+13,y+55,x+13+(int)Math.min(270,270L*eu/cap),y+59,AQUA);
        String[] rows={Component.translatable("ia.ui.terminal.oxygen").getString(),Component.translatable("ia.ui.terminal.heat").getString(),Component.translatable("ia.ui.terminal.wings").getString(),Component.translatable("ia.ui.terminal.ships").getString(),Component.translatable("ia.ui.terminal.sun").getString(),Component.translatable("ia.ui.terminal.pv").getString()};
        String[] keys={"O2","Heat","Wings","Ships","Sun","PV"};
        boolean meter=kind==0 && data.getInt("Budget")>0;
        if(meter)rows=new String[]{Component.translatable("ia.ui.terminal.wall").getString(),Component.translatable("ia.ui.terminal.avg").getString(),Component.translatable("ia.ui.terminal.spare").getString(),Component.translatable("ia.ui.terminal.load").getString(),Component.translatable("ia.ui.terminal.sun").getString(),Component.translatable("ia.ui.terminal.pv").getString()};
        for(int i=0;i<rows.length;i++){
            int a=x+13+i%2*141,b=y+71+i/2*18;
            label(g,rows[i],a,b,FAINT);
            String value=data.getInt(keys[i])+(i==4?"%":i==5?Component.translatable("ia.ui.terminal.panels").getString():"");
            if(meter && i<4) {
                int load=data.getInt("Load"), max=data.getInt("Budget");
                value=switch(i) {
                    case 0 -> load+" EU/t";
                    case 1 -> String.format(java.util.Locale.ROOT,"%.1f EU/t",data.getInt("Sum20")/20.0);
                    case 2 -> (max-load)+" EU/t";
                    default -> (100*load/max)+"%";
                };
            }
            label(g,value,a+68,b,WHITE);
        }
        label(g,font.plainSubstrByWidth(message.isEmpty()?Component.translatable("ia.ui.terminal.orbit", data.getString("Body").toUpperCase(java.util.Locale.ROOT)).getString():message,268),x+13,y+130,GOLD);
        for(int i=0;i<2;i++) {
            int a=x+12+140*i;
            boolean hot=mx>=a && mx<a+132 && my>=y+151 && my<y+178;
            g.fill(a,y+151,a+132,y+178,hot&&ok?0xff235363:0xff162f40);
            String label=i==0?TerminalPlatform.decode(data.getString("Action"),minecraft.level):Component.translatable("ia.ui.terminal.build").getString();
            label(g,label,a+66-font.width(label)/2,y+161,ok?AQUA:FAINT);
        }
    }
    @Override public boolean mouseClicked(double mx,double my,int button) {
        if(button==0 && data.getBoolean("Active") && my>=height/2+56 && my<height/2+83) {
            for(int i=0;i<2;i++) {
                int a=width/2-136+140*i;
                if(mx>=a && mx<a+132){request(i+1);return true;}
            }
        }
        return super.mouseClicked(mx,my,button);
    }
}
