package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import java.util.Locale;

public final class LunarFlightScreen extends Screen {
    private final Entity ship;
    private int left,top,panelWidth;
    private Button restraints,primary,lunarPort;
    public LunarFlightScreen(Entity ship) { super(Component.translatable("immersiveastra.lunar.flight.title"));this.ship=ship; }
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        panelWidth=Math.min(390,width-16);left=(width-panelWidth)/2;top=Math.max(4,(height-232)/2);
        int w=(panelWidth-30)/2;
        restraints=addRenderableWidget(Button.builder(Component.translatable("immersiveastra.restraints"),b->{LunarFlightClient.action(2);onClose();}).bounds(left+12,top+158,w,20).build());
        primary=addRenderableWidget(Button.builder(Component.empty(),b->{LunarFlightClient.action(primaryAction());onClose();}).bounds(left+18+w,top+158,w,20).build());
        lunarPort=addRenderableWidget(Button.builder(Component.translatable("immersiveastra.lunar.carrier.transfer"),
                b->{LunarFlightClient.action(4);onClose();}).bounds(left+12,top+182,w,20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose()).bounds(left+18+w,top+182,w,20).build());
        refreshControls();
    }
    private int primaryAction(){
        String phase=LunarFlightClient.state(ship).getString("Phase");
        return ship instanceof HvRocketEntity?phase.equals("PAD")?1:3:phase.equals("LANDED")?3:1;
    }
    private void refreshControls(){
        var t=LunarFlightClient.state(ship);String phase=t.getString("Phase");
        boolean owner=minecraft!=null&&minecraft.player!=null&&t.hasUUID("Owner")&&t.getUUID("Owner").equals(minecraft.player.getUUID());
        restraints.active=owner&&LunarFlightClient.exitPhase(ship);
        boolean c20=ship instanceof HvRocketEntity;
        lunarPort.visible=c20&&t.getBoolean("LunarPort");
        lunarPort.active=owner&&LunarFlightClient.free(ship);
        primary.setMessage(Component.translatable(c20?phase.equals("PAD")?"immersiveastra.hv.action.launch":"immersiveastra.station.action.earth":phase.equals("LANDED")?"immersiveastra.lunar.flight.ascent":"immersiveastra.lunar.flight.descent"));
        primary.active=owner&&(c20?(phase.equals("PAD")&&t.getBoolean("Loaded")&&!t.getBoolean("Free"))||t.getInt("Docking")==3:phase.equals("DOCKED")||phase.equals("LANDED"));
        if(!c20&&phase.equals("LANDED")&&!t.getBoolean("Sampled"))primary.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("immersiveastra.lunar.surface.sample_hint")));
        else primary.setTooltip(null);
    }
    @Override public void tick(){
        if(minecraft==null||minecraft.player==null||minecraft.player.getVehicle()!=ship||ship.isRemoved()){onClose();return;}
        refreshControls();
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(RocketClient.PANEL.matches(key,scan)){onClose();return true;}
        if(RocketClient.EXIT.matches(key,scan)){onClose();RocketClient.EXIT.setDown(true);return true;}
        return super.keyPressed(key,scan,modifiers);
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
        g.fill(left,top,left+panelWidth,top+214,0xEE15191D);g.fill(left,top,left+panelWidth,top+3,0xFF55B795);
        line(g,title,12,0xFFF1F1E8);
        var t=LunarFlightClient.state(ship);String phase=t.getString("Phase").toLowerCase(Locale.ROOT);
        line(g,Component.translatable("immersiveastra.lunar.flight.phase."+phase),30,0xFFE7C27C);
        line(g,Component.translatable("immersiveastra.lunar.flight.altitude",number(t,"Altitude")),45,0xFFD1D7DA);
        line(g,Component.translatable("immersiveastra.lunar.flight.fuel",number(t,"Propellant")),59,0xFFD1D7DA);
        line(g,Component.translatable("immersiveastra.lunar.flight.energy",number(t,"Energy")),73,0xFFD1D7DA);
        line(g,Component.translatable("immersiveastra.lunar.flight.oxygen",number(t,ship instanceof HvRocketEntity?"CabinOxygen":"Oxygen")),87,0xFFD1D7DA);
        String docking=ship instanceof HvRocketEntity?switch(t.getInt("Docking")){case 1->"approach";case 2->"capture";case 3->"docked";default->"free";}:switch(t.getString("Capture")){
            case "TURN"->t.getString("Phase").equals("APPROACH")?"turn":"free";
            case "APPROACH"->"approach";
            case "CAPTURE"->"capture";
            case "LOCKED"->t.getString("Phase").equals("DOCKED")?"docked":"free";
            default->"free";
        };
        line(g,Component.translatable("immersiveastra.lunar.flight.docking."+docking),101,0xFF6BD6AC);
        line(g,Component.translatable(LunarFlightClient.free(ship)?"immersiveastra.free":"immersiveastra.seated"),115,0xFFD1D7DA);
        line(g,LunarFlightClient.exitMessage(ship),129,0xFFD1D7DA);
        String failure=t.getString("Failure");
        if(!failure.isEmpty())line(g,Component.translatable("immersiveastra.lunar.flight.failure",failure),143,0xFFFF8B85);
        super.render(g,mouseX,mouseY,partial);
    }
    private void line(GuiGraphics g,Component text,int y,int color){g.drawString(font,font.plainSubstrByWidth(text.getString(),panelWidth-24),left+12,top+y,color,false);}
    private static String number(net.minecraft.nbt.CompoundTag t,String key){double n=t.getDouble(key);return t.contains(key)&&Double.isFinite(n)?String.format(Locale.ROOT,"%,.1f",n):"--";}
}
