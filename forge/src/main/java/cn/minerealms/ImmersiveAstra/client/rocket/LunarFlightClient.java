package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity;
import cn.minerealms.ImmersiveAstra.network.RocketNetwork;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.client.event.InputEvent;
import java.util.UUID;
import java.util.function.IntSupplier;

public final class LunarFlightClient {
    private static UUID previousShip;
    private static double zoom;
    private static int pendingAction;
    private LunarFlightClient() {}

    public static boolean active(Entity ship) {
        return ship instanceof LunarCraftEntity || ship instanceof HvRocketEntity rocket && rocket.vehicle()==HvVehicle.C20;
    }
    static CompoundTag state(Entity ship) {
        return ship instanceof HvRocketEntity rocket ? rocket.state() : ((LunarCraftEntity)ship).state();
    }
    static boolean free(Entity ship) { return state(ship).getBoolean("Free"); }
    static boolean exitPhase(Entity ship) {
        var t=state(ship); String phase=t.getString("Phase");
        return ship instanceof HvRocketEntity ? t.getInt("Docking")==3 || phase.equals("PAD") || phase.equals("LANDED") || phase.equals("FAILED") : phase.equals("DOCKED") || phase.equals("LANDED");
    }
    static boolean nearHatch(Entity ship) {
        var t=state(ship);
        if (ship instanceof LunarCraftEntity && t.getString("Phase").equals("DOCKED")) {
            return Math.hypot(t.getDouble("CabinX"), t.getDouble("CabinZ")) < .85;
        }
        if (ship instanceof HvRocketEntity && t.getInt("Docking")==3 && t.getInt("ExitTicks")>=40) return true;
        double x=t.getDouble("CabinX")-(ship instanceof HvRocketEntity?(t.getBoolean("AxialBerth")?0:1.7):1.55);
        double y=t.getDouble("CabinY")-(ship instanceof HvRocketEntity?.33:0);
        double z=t.getDouble("CabinZ");
        return x*x+y*y+z*z<2.25;
    }
    static Component exitMessage(Entity ship) {
        if(!free(ship))return Component.translatable("immersiveastra.egress.seated");
        if(!exitPhase(ship))return Component.translatable("immersiveastra.egress.locked");
        if(!nearHatch(ship))return Component.translatable("immersiveastra.egress.hatch");
        if (ship instanceof LunarCraftEntity && state(ship).getInt("PressureTicks") > 0)
            return Component.translatable("immersiveastra.lunar.egress.equalizing");
        return Component.translatable("immersiveastra.lunar.flight.exit",Math.min(3,state(ship).getInt("ExitTicks")/20d));
    }
    private static void select(Entity ship) {
        if(!ship.getUUID().equals(previousShip)){previousShip=ship.getUUID();zoom=0;pendingAction=0;}
    }
    public static boolean tick(Minecraft mc,IntSupplier sequences) {
        Entity ship=mc.player==null?null:mc.player.getVehicle();
        if(!active(ship)){previousShip=null;zoom=0;pendingAction=0;return false;}
        select(ship);
        var craft = state(ship);
        if (ship instanceof HvRocketEntity && craft.hasUUID("Owner") && !craft.getUUID("Owner").equals(mc.player.getUUID())) {
            mc.player.input.shiftKeyDown = false;
            if (RocketClient.PANEL.consumeClick())
                mc.player.displayClientMessage(Component.translatable("immersiveastra.station.permissions.passenger"), true);
            if (mc.screen == null && RocketClient.EXIT.consumeClick())
                RocketNetwork.send(new RocketNetwork.Control(sequences.getAsInt(), 0, 0, 0, 0, 0, 0, 0, true));
            return true;
        }
        boolean panelClicked=false;
        while(RocketClient.PANEL.consumeClick())panelClicked=true;
        if(panelClicked)mc.setScreen(mc.screen instanceof LunarFlightScreen?null:new LunarFlightScreen(ship));
        mc.player.input.shiftKeyDown=false;
        boolean blocked=mc.screen!=null;
        float x=0,z=0;
        if(!blocked&&free(ship)){
            float right=(mc.options.keyRight.isDown()?1:0)-(mc.options.keyLeft.isDown()?1:0);
            float back=(mc.options.keyDown.isDown()?1:0)-(mc.options.keyUp.isDown()?1:0);
            var look=mc.player.getLookAngle();
            var local=new org.joml.Vector3f((float)look.x,(float)look.y,(float)look.z);
            var rotation=ship instanceof HvRocketEntity rocket?rocket.visualRotation():((LunarCraftEntity)ship).attitude();
            rotation.conjugate().transform(local);
            float planarLength=(float)Math.hypot(local.x,local.z);
            if(planarLength<.05f){local.x=0;local.z=1;planarLength=1;}
            float forwardX=local.x/planarLength,forwardZ=local.z/planarLength;
            x=-right*forwardZ-back*forwardX;
            z=right*forwardX-back*forwardZ;
        }
        boolean held=!blocked&&RocketClient.EXIT.isDown();
        boolean exit=held&&free(ship)&&exitPhase(ship)&&nearHatch(ship);
        RocketNetwork.send(new RocketNetwork.Control(sequences.getAsInt(),pendingAction,x,0,z,0,0,0,exit));
        pendingAction=0;
        if(held)mc.player.displayClientMessage(exitMessage(ship),true);
        return true;
    }
    public static void action(int id) { if(id>=1&&id<=7)pendingAction=id; }
    private static double defaultDistance(Entity ship) { return ship instanceof HvRocketEntity rocket?(rocket.parts()&1)!=0?110:28:24; }
    public static double distance(Entity ship) {
        if(!active(ship)||Minecraft.getInstance().options.getCameraType().isFirstPerson())return 0;
        return zoom>0&&ship.getUUID().equals(previousShip)?zoom:defaultDistance(ship);
    }
    public static boolean scroll(InputEvent.MouseScrollingEvent event) {
        var mc=Minecraft.getInstance(); Entity ship=mc.player==null?null:mc.player.getVehicle();
        if(mc.screen!=null||!active(ship))return false;
        select(ship);event.setCanceled(true);
        double delta=event.getScrollDelta();
        if(!Double.isFinite(delta)||delta==0)return true;
        if(mc.options.getCameraType().isFirstPerson()){
            if(delta<0){zoom=defaultDistance(ship);mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);}
        }else{
            zoom=distance(ship)*Math.pow(1.25,-Math.max(-4,Math.min(4,delta)));
            if(zoom<6){zoom=0;mc.options.setCameraType(CameraType.FIRST_PERSON);}
            else zoom=Math.min(4096,zoom);
        }
        return true;
    }
}
