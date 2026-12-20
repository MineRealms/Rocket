package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.network.RocketNetwork;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import cn.minerealms.ImmersiveAstra.rocket.RocketRegistry;
import cn.minerealms.ImmersiveAstra.rocket.RocketParts;
import net.minecraft.client.CameraType;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.lwjgl.glfw.GLFW;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.UUID;

@Mod.EventBusSubscriber(modid=IA.MODID,value=Dist.CLIENT)
public final class RocketClient {
    public static final KeyMapping PANEL=new KeyMapping("key.immersiveastra.panel",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_R,"key.categories.immersiveastra");
    public static final KeyMapping EXIT=new KeyMapping("key.immersiveastra.exit",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_G,"key.categories.immersiveastra");
    public static final KeyMapping ROLL_LEFT=new KeyMapping("key.immersiveastra.roll_left",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_Z,"key.categories.immersiveastra");
    public static final KeyMapping ROLL_RIGHT=new KeyMapping("key.immersiveastra.roll_right",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_X,"key.categories.immersiveastra");
    private static int sequence, action;
    private static UUID previousFlight;
    private static double zoomDistance;
    private RocketClient(){}
    public static void action(int value){action=value;}
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        Minecraft mc=Minecraft.getInstance();
        RocketAudio.tick(mc);
        if(mc.player==null){previousFlight=null;sequence=0;zoomDistance=0;return;}
        if (mc.player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity) {
            mc.player.input.shiftKeyDown = false;
            if (PANEL.consumeClick()) cn.minerealms.ImmersiveAstra.station.StationNetwork.sendCabinControl();
            return;
        }
        if(LunarFlightClient.tick(mc,()->sequence++)){previousFlight=null;return;}
        if(!(mc.player.getVehicle() instanceof RocketEntity rocket)){previousFlight=null;return;}
        if(!rocket.flightId().equals(previousFlight)){
            previousFlight=rocket.flightId();zoomDistance=0;
            mc.gui.setOverlayMessage(Component.translatable("immersiveastra.seated"),false);
        }
        boolean panelClicked=false;
        while(PANEL.consumeClick())panelClicked=true;
        if(panelClicked)mc.setScreen(mc.screen instanceof RocketScreen?null:new RocketScreen(rocket));
        // Vanilla sneak sends a dismount request before movement input reaches the vehicle.
        mc.player.input.shiftKeyDown=false;
        boolean blocked=mc.screen!=null;
        float x=blocked?0:(mc.options.keyRight.isDown()?1:0)-(mc.options.keyLeft.isDown()?1:0);
        float z=blocked?0:(mc.options.keyDown.isDown()?1:0)-(mc.options.keyUp.isDown()?1:0);
        float y=blocked?0:(mc.options.keyJump.isDown()?1:0)-(mc.options.keyShift.isDown()?1:0);
        if(rocket.isCabinFree()) {
            double angle=Math.toRadians(mc.player.getYRot());
            float right=x,back=z;
            x=(float)(-right*Math.cos(angle)+back*Math.sin(angle));
            z=(float)(-right*Math.sin(angle)-back*Math.cos(angle));
        }
        boolean exit=!blocked&&EXIT.isDown();
        float roll=blocked?0:(ROLL_RIGHT.isDown()?1:0)-(ROLL_LEFT.isDown()?1:0);
        RocketNetwork.send(new RocketNetwork.Control(sequence++,action,x,y,z,rocket.isCabinFree()?0:z,rocket.isCabinFree()?0:x,roll,exit));action=0;
        if(exit){
            String status=rocket.telemetry().getString("ExitStatus");
            Component message=status.equals("ready")?Component.translatable("immersiveastra.egress",Math.min(100,rocket.telemetry().getInt("ExitTicks")*100/60)):
                    Component.translatable("immersiveastra.egress."+switch(status){case "seated","moving","pressure","hatch","blocked"->status;default->"locked";});
            mc.player.displayClientMessage(message,true);
        }
    }
    public static double cameraDistance(RocketEntity rocket){
        if(Minecraft.getInstance().options.getCameraType().isFirstPerson())return 0;
        return zoomDistance>0?zoomDistance:defaultDistance(rocket);
    }
    private static double defaultDistance(RocketEntity rocket){
        int parts=rocket.parts();
        return (parts&RocketParts.S1)!=0?180:(parts&RocketParts.S2)!=0?110:(parts&RocketParts.S3)!=0?70:
                (parts&RocketParts.MAIN)!=0?70:(parts&(RocketParts.DROGUE|RocketParts.PILOT))!=0?40:24;
    }
    public static double cameraCenter(RocketEntity rocket){
        int parts=rocket.parts();
        return (parts&RocketParts.S1)!=0?-49:(parts&RocketParts.S2)!=0?-30:(parts&RocketParts.S3)!=0?-15:
                (parts&RocketParts.MAIN)!=0?14:(parts&(RocketParts.DROGUE|RocketParts.PILOT))!=0?8:0;
    }
    public static double farPlane(){
        var mc=Minecraft.getInstance();
        if(mc.player!=null&&mc.getCameraEntity()==mc.player&&LunarFlightClient.active(mc.player.getVehicle()))return LunarFlightClient.distance(mc.player.getVehicle())*2+512;
        return mc.player!=null && mc.getCameraEntity()==mc.player && mc.player.getVehicle() instanceof RocketEntity rocket ? cameraDistance(rocket)*2+512 : 0;
    }
    @SubscribeEvent public static void scroll(InputEvent.MouseScrollingEvent event){
        if(LunarFlightClient.scroll(event))return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.screen!=null || mc.player==null || !(mc.player.getVehicle() instanceof RocketEntity rocket))return;
        event.setCanceled(true);
        double delta=event.getScrollDelta();
        if(!Double.isFinite(delta) || delta==0)return;
        if(mc.options.getCameraType().isFirstPerson()){
            if(delta>0)return;
            zoomDistance=defaultDistance(rocket);
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }else{
            zoomDistance=cameraDistance(rocket)*Math.pow(1.25,-Math.max(-4,Math.min(4,delta)));
            if(zoomDistance<12){zoomDistance=0;mc.options.setCameraType(CameraType.FIRST_PERSON);}
            else zoomDistance=Math.min(4096,zoomDistance);
        }
    }
    @SubscribeEvent public static void fog(ViewportEvent.RenderFog event){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player!=null&&mc.getCameraEntity()==mc.player&&LunarFlightClient.active(mc.player.getVehicle())){
            double distance=LunarFlightClient.distance(mc.player.getVehicle());
            if(distance>0){event.setNearPlaneDistance(Math.max(event.getNearPlaneDistance(),(float)(distance+128)));event.setFarPlaneDistance(Math.max(event.getFarPlaneDistance(),(float)(distance+512)));event.setCanceled(true);}return;
        }
        if(mc.player==null || mc.getCameraEntity()!=mc.player || !(mc.player.getVehicle() instanceof RocketEntity rocket))return;
        double distance=cameraDistance(rocket);
        if(distance<=0)return;
        event.setNearPlaneDistance(Math.max(event.getNearPlaneDistance(),(float)(distance+128)));
        event.setFarPlaneDistance(Math.max(event.getFarPlaneDistance(),(float)(distance+512)));
        event.setCanceled(true);
    }
    @SubscribeEvent public static void camera(ViewportEvent.ComputeCameraAngles event){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player!=null&&mc.getCameraEntity()==mc.player&&mc.player.getVehicle() instanceof RocketEntity rocket&&mc.options.getCameraType().isFirstPerson()){
            float radians=(float)(Math.PI/180);
            Quaternionf local=new Quaternionf().rotationYXZ(-event.getYaw()*radians,event.getPitch()*radians,event.getRoll()*radians);
            Vector3f angles=rocket.renderAttitude((float)event.getPartialTick()).mul(local).getEulerAnglesYXZ(new Vector3f());
            event.setYaw(-angles.y/radians);event.setPitch(angles.x/radians);event.setRoll(angles.z/radians);
        }
        if(mc.screen==null&&mc.player!=null&&mc.getCameraEntity()==mc.player&&mc.player.getVehicle() instanceof RocketEntity rocket) {
            double time=rocket.tickCount+event.getPartialTick();
            float strength=rocket.engineThrottle((float)event.getPartialTick());
            strength*=rocket.phase()==cn.minerealms.ImmersiveAstra.rocket.MissionPhase.COUNTDOWN?.22f:
                    rocket.phase()==cn.minerealms.ImmersiveAstra.rocket.MissionPhase.ASCENT1?.16f:.055f;
            if(!mc.options.getCameraType().isFirstPerson())strength*=.3f;
            event.setPitch(event.getPitch()+strength*(float)(Math.sin(time*2.17)+.35*Math.sin(time*3.73)));
            event.setYaw(event.getYaw()+strength*.45f*(float)Math.sin(time*2.63));
            event.setRoll(event.getRoll()+strength*.4f*(float)Math.sin(time*1.91));
        }
    }
    @Mod.EventBusSubscriber(modid=IA.MODID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent public static void setup(FMLClientSetupEvent event){
            cn.minerealms.ImmersiveAstra.telemetry.TelemetryScreenNetwork.receive(TelemetryCenterPresentation::receive);
            if (net.minecraftforge.fml.ModList.get().isLoaded("gtceu")) {
                cn.minerealms.ImmersiveAstra.workflow.WorkflowNetwork.client(
                        cn.minerealms.ImmersiveAstra.client.workflow.WorkflowScreen::open,
                        cn.minerealms.ImmersiveAstra.client.workflow.WorkflowScreen::update);
                cn.minerealms.ImmersiveAstra.workflow.WorkflowNetwork.inspectionClient(
                        cn.minerealms.ImmersiveAstra.client.workflow.SignalNetworkOverlay::receive);
                cn.minerealms.ImmersiveAstra.workflow.WorkflowNetwork.wireClient(
                        cn.minerealms.ImmersiveAstra.client.workflow.SignalWireRenderer::receive);
            }
            RocketNetwork.setEgressReceiver(flight->{
            var player=Minecraft.getInstance().player;
            if(player!=null&&player.getVehicle() instanceof RocketEntity rocket&&rocket.flightId().equals(flight))cn.minerealms.ImmersiveAstra.rocket.RocketEvents.withAuthorizedDismount(rocket,player::stopRiding);
        });}
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event){event.registerEntityRenderer(RocketRegistry.ROCKET.get(),RocketRenderer::new);event.registerEntityRenderer(RocketRegistry.PAD.get(),LaunchPadRenderer::new);event.registerEntityRenderer(RocketRegistry.CONTROL.get(),SiteControlRenderer::new);event.registerEntityRenderer(RocketRegistry.HATCH.get(),SiteControlRenderer::new);event.registerEntityRenderer(RocketRegistry.ORBITAL_FERRY.get(),cn.minerealms.ImmersiveAstra.client.rocket.FerryRenderer::new);
        event.registerEntityRenderer(RocketRegistry.ELEVATOR_CABIN.get(),ElevatorCabinRenderer::new);}
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent event){event.register(PANEL);event.register(EXIT);event.register(ROLL_LEFT);event.register(ROLL_RIGHT);}
        @SubscribeEvent public static void reload(RegisterClientReloadListenersEvent event){
            event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)manager->{
                SpacecraftMesh.clear();
                EquipmentRenderer.clear();
                ElevatorClientMeshes.clearResources();
                RocketAudio.reload();
                cn.minerealms.ImmersiveAstra.client.render.ClientStationScene.resourcesReloaded();
                if(cn.minerealms.ImmersiveAstra.launch.LaunchMeshes.available())NativeLaunchRenderer.clear();
                TelemetryCenterPresentation.reload();
            });
        }
    }
}
