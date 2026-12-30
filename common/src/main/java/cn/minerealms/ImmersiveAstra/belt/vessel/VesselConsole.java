package cn.minerealms.ImmersiveAstra.belt.vessel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import java.util.*;
import static org.lwjgl.glfw.GLFW.*;
import static cn.minerealms.ImmersiveAstra.belt.vessel.FlightKeys.*;

/** A focus-owning cockpit. Never changes global key bindings or the inventory menu. */
final class VesselConsole extends Screen {
    private static final int W=456,H=274,INK=0xff08121c,PANEL=0xff101f2d,RIM=0xff314859,
        TEXT=0xffe4f2f8,DIM=0xff93adbf,ICE=0xff78cbfc,MINT=0xff68edd3,GOLD=0xffffbe72,RED=0xffff8377;
    private record Hit(int x,int y,int w,int h,int action){
        boolean inside(double a,double b){return a>=x&&a<x+w&&b>=y&&b<y+h;}
    }
    private final List<Hit> hits=new ArrayList<>();
    private final UUID id;
    private CompoundTag data;
    private int age,mask,last=-1,touched;
    private boolean manual,closed,leaving;
    private float scale;
    private int left,top;
    private double mouseX,mouseY;
    private VesselConsole(CompoundTag tag){
        super(Component.translatable(tag.getBoolean("port")?"ia.docking.title.port":"ia.docking.title.helm",tag.getInt("tier")));
        id=tag.getUUID("id");data=tag;
    }
    static void receive(CompoundTag tag){
        if(tag.contains("passageFrom")){PassageView.begin(tag);return;}
        var mc=Minecraft.getInstance();
        if(mc.player==null||!tag.hasUUID("id"))return;
        if(tag.getBoolean("open")){mc.setScreen(new VesselConsole(tag));return;}
        if(!(mc.screen instanceof VesselConsole screen)||!screen.id.equals(tag.getUUID("id")))return;
        if(tag.getBoolean("close")){screen.closed=true;mc.setScreen(null);return;}
        screen.data=tag;screen.touched=screen.age;
        if(!tag.getBoolean("manual"))screen.leaving=false;
        screen.manual=tag.getBoolean("manual")&&!screen.leaving;
        if(!screen.manual)screen.mask=0;
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void removed(){
        if(!closed&&minecraft.getConnection()!=null)ConsoleLink.input(id,-1,0);
        closed=true;mask=0;
    }
    private void release(){
        mask=0;manual=false;leaving=true;last=-1;ConsoleLink.input(id,2,0);
    }
    @Override public void tick(){
        age++;
        if(age-touched>70){onClose();return;}
        if(manual){
            if(!minecraft.isWindowActive()){release();return;}
            if(last!=mask||age%3==0){ConsoleLink.input(id,1,mask);last=mask;}
        }else if(age%20==0)ConsoleLink.input(id,0,0);
    }
    private static int key(int k){
        return switch(k){
            case GLFW_KEY_W->FORWARD;case GLFW_KEY_S->AFT;case GLFW_KEY_A->LEFT;case GLFW_KEY_D->RIGHT;
            case GLFW_KEY_SPACE->UP;case GLFW_KEY_C->DOWN;case GLFW_KEY_UP->PITCH_UP;case GLFW_KEY_DOWN->PITCH_DOWN;
            case GLFW_KEY_LEFT->YAW_LEFT;case GLFW_KEY_RIGHT->YAW_RIGHT;
            case GLFW_KEY_Q->ROLL_LEFT;case GLFW_KEY_E->ROLL_RIGHT;
            case GLFW_KEY_X->BRAKE;case GLFW_KEY_LEFT_SHIFT->FINE;default->0;
        };
    }
    @Override public boolean keyPressed(int k,int scan,int mods){
        if(!manual)return super.keyPressed(k,scan,mods);
        if(!minecraft.isWindowActive()){release();return true;}
        if(k==GLFW_KEY_ESCAPE){release();return true;}
        mask|=key(k);return true;
    }
    @Override public boolean keyReleased(int k,int scan,int mods){
        mask&=~key(k);return manual||super.keyReleased(k,scan,mods);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button!=0||manual||scale<=0||leaving)return false;
        for(var h:hits)if(h.inside((x-left)/scale,(y-top)/scale)){
            if(h.action==-1)onClose();else ConsoleLink.input(id,h.action,0);
            return true;
        }
        return false;
    }

    private String tr(String key,Object... args){return Component.translatable("ia.docking."+key,args).getString();}
    private String num(long value){return String.format(Locale.ROOT,"%,d",value);}
    private String decimal(String name){return String.format(Locale.ROOT,"%.1f",data.getDouble(name));}
    private int i(String k){return data.getInt(k);}
    private boolean yes(String k){return data.getBoolean(k);}
    private String str(String k){return data.getString(k);}
    private void text(GuiGraphics g,String s,int x,int y,int color,int max){
        if(font.width(s)>max)s=font.plainSubstrByWidth(s,max-7)+"…";
        g.drawString(font,s,x,y,color,false);
    }
    private void box(GuiGraphics g,int x,int y,int w,int h,int edge,int fill){
        g.fill(x,y,x+w,y+h,edge);g.fill(x+1,y+1,x+w-1,y+h-1,fill);
    }
    private void keycap(GuiGraphics g,int x,int y,int w,String label,int keys){
        boolean lit=(mask&keys)!=0;
        box(g,x,y,w,16,lit?MINT:RIM,lit?0xff25544f:0xc5091722);
        text(g,label,x+5,y+4,lit?MINT:TEXT,w-9);
    }
    private void button(GuiGraphics g,int x,int y,int w,int action,String text,int tint,boolean enabled){
        var hit=new Hit(x,y,w,22,action);
        if(enabled)hits.add(hit);
        boolean over=enabled&&hit.inside(mouseX,mouseY);
        box(g,x,y,w,22,over?tint:RIM,over?0xff233c49:enabled?0xff182c3a:INK);
        g.fill(x+1,y+1,x+3,y+21,enabled?tint:RIM);
        text(g,text,x+8,y+7,enabled?(over?tint:TEXT):DIM,w-13);
    }
    private void telemetry(GuiGraphics g,String s,int y,int color){
        g.fill(22,y+2,25,y+6,color);text(g,s,31,y,color,225);
    }
    private void laser(GuiGraphics g,boolean flight){
        var r=data.getIntArray("laser");
        if(r.length!=8)return; // Older hosts only provide the module selector.
        String modes=r[0]+", "+r[1]+", "+r[2];
        if(r[4]>=0)modes+="   "+tr("laser.modes",r[3]&1,r[3]>>1&1,r[3]>>2&1);
        int tint=r[4]<0||r[4]==3||r[4]==4||r[4]==8?GOLD:MINT;
        String info=r[4]<0?tr("laser.unavailable"):tr("laser.summary",VesselLasers.stateName(r[4]),num(r[5]));
        if(r[6]>0)info+="   "+tr("laser.last",VesselLasers.stateName(r[6]),r[7]);
        if(flight){
            g.fill(8,27,W-8,43,0xc007131e);
            text(g,info,15,31,tint,425);
        }else{
            telemetry(g,modes,220,ICE);
            text(g,info,16,240,tint,426);
        }
    }
    private void hud(GuiGraphics g){
        // Only the edge strips are painted in flight. Keep the window clear.
        g.fill(8,6,W-8,27,0xc007131e);g.fill(8,26,W-8,27,RIM);
        text(g,"IA   /   "+tr("console.flight"),15,13,MINT,119);
        text(g,decimal("speed")+" m/s   "+decimal("spin")+" °/s",141,13,TEXT,142);
        text(g,num(data.getLong("energy"))+" EU",306,13,ICE,132);
        laser(g,true);
        int cx=W/2,cy=H/2;
        for(int side:new int[]{-1,1}){
            int x=cx+side*22;
            g.fill(x,cy-7,x+1,cy+8,0xad79f1dd);
            g.fill(Math.min(x,x-side*8),cy,Math.max(x,x-side*8),cy+1,0xad79f1dd);
        }
        g.fill(cx-1,cy-1,cx+1,cy+1,MINT);
        if(new FlightKeys(mask).brake())text(g,tr("button.brake"),cx-12,cy+17,GOLD,70);
        keycap(g,9,224,117,tr("console.wasd"),FORWARD|AFT|LEFT|RIGHT);
        keycap(g,129,224,104,tr("console.lift"),UP|DOWN);
        keycap(g,236,224,112,tr("console.rcs"),PITCH_UP|PITCH_DOWN|YAW_LEFT|YAW_RIGHT);
        keycap(g,351,224,96,tr("console.roll"),ROLL_LEFT|ROLL_RIGHT);
        keycap(g,9,244,117,tr("console.fine"),FINE);
        keycap(g,129,244,104,"X   "+tr("button.brake"),BRAKE);
        keycap(g,236,244,112,tr("console.back"),0);
        keycap(g,351,244,96,"RCS    "+i("jets"),0);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        hits.clear();
        scale=Math.min((width-8f)/W,(height-8f)/H);
        if(!manual)scale=Math.min(1.55f,scale);
        if(scale<=0)return;
        left=(int)((width-W*scale)/2);top=(int)((height-H*scale)/2);
        mouseX=(mx-left)/scale;mouseY=(my-top)/scale;
        if(!manual)g.fill(0,0,width,height,0x90020a12);
        g.pose().pushPose();
        try{
            g.pose().translate(left,top,0);g.pose().scale(scale,scale,1);
            if(manual){hud(g);return;}
            box(g,0,0,W,H,RIM,INK);
            g.fill(1,1,W-1,35,PANEL);g.fill(0,0,97,2,MINT);
            for(int j=0;j<3;j++)g.fill(14+4*j,11+j*3,16+4*j,25,MINT);
            text(g,title.getString(),35,14,TEXT,225);
            text(g,Component.translatable(yes("port")?"ia.ui.deck.berth":"ia.ui.deck.flight").getString(),317,14,ICE,99);
            button(g,W-32,7,24,-1,"×",RED,true);
            if(data.contains("kit")){kit(g);return;}
            if(!str("phase").equals("live")){
                text(g,tr("button.pairing_used",tr("phase."+str("phase"))),20,58,GOLD,400);return;
            }
            String stage=tr("stage."+str("stage"));
            String reason=str("reason").isEmpty()?"":tr("reason."+str("reason"));
            text(g,str("name").isEmpty()?"IA  /  MK "+i("tier"):str("name"),15,45,TEXT,244);
            text(g,(yes("paused")?"Ⅱ   ":"")+stage,278,45,yes("paused")?GOLD:MINT,160);
            box(g,13,61,251,175,RIM,PANEL);
            long energy=data.getLong("energy"),cap=Math.max(1,data.getLong("capacity"));
            text(g,num(energy)+" / "+num(cap)+" EU",22,72,ICE,235);
            for(int j=0;j<39;j++)g.fill(22+6*j,87,27+6*j,94,j*cap<energy*39?MINT:RIM);
            telemetry(g,tr("button.return_reserve",num(data.getLong("reserve"))),102,DIM);
            telemetry(g,tr("button.position",str("pos")),119,TEXT);
            telemetry(g,tr("button.cells_mass",i("blocks"),i("limit"),data.getLong("mass"),i("budget")),136,TEXT);
            telemetry(g,tr("button.propulsion",i("jets"),i("engines"),i("grade")),153,ICE);
            telemetry(g,tr("button.pressure_and_gt",tr(yes("sealed")?"state.sealed":"state.depressurized"),
                    tr(yes("ready")?"state.gt_ready":"state.gt_unformed")),170,yes("sealed")&&yes("ready")?MINT:GOLD);
            telemetry(g,tr("button.cargo",i("cargo"),tr(yes("linked")?"state.connected":"state.disconnected")),187,TEXT);
            telemetry(g,decimal("speed")+" m/s     "+decimal("spin")+" °/s",204,ICE);
            laser(g,false);
            boolean owner=yes("owner"),locked=str("stage").equals("locked"),free=str("stage").equals("free");
            boolean auto=!locked&&!free;
            if(yes("port")){
                button(g,275,61,167,22,tr("button.board"),MINT,locked);
                button(g,275,87,167,21,tr("button.recall"),ICE,owner&&free&&!yes("home"));
                int remaining=i("confirm");
                button(g,275,214,167,34,tr(remaining>0?"console.confirm":"button.retire"),RED,owner&&locked&&remaining<=110);
            }else{
                button(g,275,61,167,22,tr("button.manual_control"),MINT,yes("canFly"));
                button(g,275,87,167,19,tr("button.launch_belt"),ICE,owner&&locked);
                button(g,275,113,81,20,tr("button.request_dock"),ICE,owner&&free&&yes("home"));
                button(g,360,113,82,21,tr("button.return_home"),ICE,owner&&free&&!yes("home"));
                button(g,275,165,167,23,tr("button.brake"),GOLD,owner&&!locked);
                int modules=i("modules");
                if(modules>0){
                    String label=net.minecraft.network.chat.Component.translatable("mrarmory.laser.helm",i("moduleIndex"),modules).getString();
                    button(g,275,190,modules>1?138:167,26,label,MINT,owner&&yes("linked"));
                    if(modules>1)button(g,417,190,25,27,">",ICE,true);
                }
                button(g,275,214,167,25,tr("button.disembark"),DIM,locked||free);
            }
            button(g,275,139,167,yes("paused")?30:29,tr(yes("paused")?"button.resume":"button.pause"),GOLD,owner&&auto);
            if(i("confirm")>110)reason=tr("console.wait");
            if(reason.isEmpty()&&!owner)reason=tr("console.crew");
            if(reason.isEmpty()&&!yes("port")&&free&&!yes("canFly"))reason=tr("error.check_helm_propulsion_docking");
            int divider=data.contains("laser")?251:244;
            g.fill(13,divider,443,divider+1,RIM);
            text(g,reason.isEmpty()?tr("console.help"):reason,16,divider+7,reason.isEmpty()?DIM:GOLD,426);
        }finally{g.pose().popPose();}
    }
    private void kit(GuiGraphics g){
        var kit=data.getCompound("kit");
        text(g,tr("console.kit"),16,46,ICE,420);
        int n=0;
        for(String k:new TreeSet<>(kit.getAllKeys())){
            int x=16+n%2*216,y=65+n/2*16;
            text(g,kit.getInt(k)+" × "+Component.translatable(k).getString(),x,y,TEXT,209);n++;
        }
        button(g,15,238,426,13,tr("button.initialize",i("tier")),GOLD,true);
    }
}
