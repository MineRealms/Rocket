package com.example.examplemod.client.rocket;

import com.example.examplemod.rocket.RocketEntity;
import com.example.examplemod.rocket.MissionPhase;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

public final class RocketScreen extends Screen {
    private final RocketEntity rocket;
    private int left,top,panelWidth;
    private Button launch,hold,restraints,attitude,deorbit;
    public RocketScreen(RocketEntity rocket){super(Component.translatable("rocketmod.panel"));this.rocket=rocket;}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        panelWidth=Math.min(430,width-20);left=(width-panelWidth)/2;top=Math.max(4,(height-230)/2);
        int w=(panelWidth-30)/2;
        launch=addRenderableWidget(Button.builder(Component.translatable("rocketmod.launch"),b->RocketClient.action(1)).bounds(left+12,top+127,w,20).build());
        hold=addRenderableWidget(Button.builder(Component.translatable("rocketmod.hold"),b->RocketClient.action(7)).bounds(left+18+w,top+127,w,20).build());
        restraints=addRenderableWidget(Button.builder(Component.translatable("rocketmod.restraints"),b->RocketClient.action(2)).bounds(left+12,top+151,w,20).build());
        attitude=addRenderableWidget(Button.builder(Component.translatable("rocketmod.attitude"),b->RocketClient.action(4)).bounds(left+18+w,top+151,w,20).build());
        deorbit=addRenderableWidget(Button.builder(Component.translatable("rocketmod.deorbit"),b->RocketClient.action(3)).bounds(left+12,top+175,w,20).build());
        addRenderableWidget(Button.builder(Component.translatable("rocketmod.lights"),b->RocketClient.action(5)).bounds(left+18+w,top+175,w,20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose()).bounds(left+panelWidth-72,top+202,60,20).build());
        refreshControls();
    }
    @Override public void tick(){
        if(minecraft==null||minecraft.player==null||minecraft.player.getVehicle()!=rocket){onClose();return;}
        refreshControls();
    }
    private void refreshControls(){
        MissionPhase phase=rocket.phase();
        launch.active=phase==MissionPhase.PAD;hold.active=phase==MissionPhase.COUNTDOWN;
        restraints.active=phase==MissionPhase.PAD||phase==MissionPhase.LANDED||phase==MissionPhase.ORBIT;
        attitude.active=phase==MissionPhase.ORBIT;
        deorbit.active=phase==MissionPhase.ORBIT&&rocket.telemetry().getBoolean("SafeOrbit");
    }
    @Override public void render(GuiGraphics graphics,int mouseX,int mouseY,float partial){
        graphics.fill(left,top,left+panelWidth,top+230,0xEE15191D);graphics.fill(left,top,left+panelWidth,top+3,0xFF55B795);
        graphics.drawString(font,title,left+12,top+13,0xFFF1F1E8,false);
        var t=rocket.telemetry();
        boolean nav=t.getBoolean("NavigationValid"),orbit=t.getBoolean("OrbitAvailable"),radar=t.getBoolean("RadarValid");
        String mode=t.getString("TelemetryMode");
        String phase=Component.translatable("rocketmod.phase."+rocket.phase().name().toLowerCase(Locale.ROOT)).getString();
        graphics.drawString(font,phase,left+12,top+31,0xFFE7C27C,false);
        String[] values={
            text("rocketmod.time",t.getInt("MissionTicks")/20),
            nav?text("rocketmod.navigation",fixed(t.getDouble("Altitude")/1000,1),fixed(t.getDouble("Speed"),0)):
                    "ORBIT".equals(mode)?text("rocketmod.nav_unavailable"):
                    radar?text("rocketmod.radar",fixed(t.getDouble("RadarAltitude"),1),signed(t.getDouble("WorldVerticalSpeed"))):
                            text("rocketmod.radar_unavailable",signed(t.getDouble("WorldVerticalSpeed"))),
            orbit?text("rocketmod.orbit",fixed(t.getDouble("Periapsis")/1000,1),fixed(t.getDouble("Apoapsis")/1000,1)):
                    nav?text("rocketmod.orbit_unavailable"):text("rocketmod.world_motion",fixed(t.getDouble("WorldSpeed"),1)),
            text("rocketmod.resources",fixed(t.getDouble("Fuel")*100,0),fixed(t.getDouble("Rcs")*100,0),fixed(t.getDouble("Power")*100,0)),
            text("rocketmod.environment",fixed(t.getDouble("Pressure"),1),fixed(t.getDouble("Oxygen")*100,0),fixed(t.getDouble("Heat")*100,0)),
            Component.translatable(rocket.isCabinFree()?"rocketmod.free":"rocketmod.seated").getString(),
            Component.translatable("RETURN".equals(mode)?"rocketmod.return_status":"SURFACE".equals(mode)?"rocketmod.surface_status":t.getBoolean("SafeOrbit")?"rocketmod.orbit_safe":"rocketmod.orbit_pending").getString()
        };
        for(int i=0;i<values.length;i++)graphics.drawString(font,values[i],left+12,top+45+i*11,i==6?0xFF6BD6AC:0xFFD1D7DA,false);
        super.render(graphics,mouseX,mouseY,partial);
    }
    private static String text(String key,Object...values){return Component.translatable(key,values).getString();}
    private static String fixed(double value,int precision){return Double.isFinite(value)?String.format(Locale.ROOT,"%."+precision+"f",value):"--";}
    private static String signed(double value){return Double.isFinite(value)?String.format(Locale.ROOT,"%+.1f",value):"--";}
}
