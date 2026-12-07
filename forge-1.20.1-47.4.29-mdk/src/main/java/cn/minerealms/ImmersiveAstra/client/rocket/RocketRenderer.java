package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.rocket.MissionPhase;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import cn.minerealms.ImmersiveAstra.rocket.RocketParts;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;

public class RocketRenderer extends EntityRenderer<RocketEntity> {
    static final ResourceLocation WHITE=ResourceLocation.fromNamespaceAndPath("minecraft","textures/block/white_concrete.png");
    public RocketRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
    @Override public ResourceLocation getTextureLocation(RocketEntity entity){return WHITE;}
    @Override public void render(RocketEntity rocket,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        pose.pushPose();pose.mulPose(rocket.renderAttitude(partial));
        var offset=rocket.renderOffset();pose.translate(-offset.x,-offset.y,-offset.z);
        java.util.Set<String> nativeDrawn=new java.util.HashSet<>();
        for(boolean translucent:new boolean[]{false,true})for(SpacecraftMesh.Batch batch:SpacecraftMesh.batches(SpacecraftMesh.CRAFT)){
            if(batch.translucent()!=translucent||(rocket.parts()&RocketParts.bit(batch.part()))==0)continue;
            pose.pushPose();animate(rocket,batch.part(),pose,partial);
            int partLight=batch.part().equals("cabin")&&rocket.telemetry().getBoolean("Lights")?15728880:light;
            if(!cn.minerealms.ImmersiveAstra.launch.LaunchMeshes.available())batch.draw(pose.last(),buffers,partLight);
            else if(nativeDrawn.add(batch.part()))NativeLaunchRenderer.draw("rocket_"+batch.part(),pose,buffers,partLight,partial);
            pose.popPose();
        }
        RocketEffects.render(rocket,pose,buffers,partial);
        RocketEffects.flush(buffers);
        if(rocket.isPrimaryCraft())instruments(rocket,pose,buffers);
        pose.popPose();super.render(rocket,yaw,partial,pose,buffers,light);
    }
    private static void animate(RocketEntity rocket,String part,PoseStack pose,float partial){
        boolean hatch=part.equals("hatch");
        if(!hatch&&(part.length()!=8 || !part.startsWith("adapter") || part.charAt(7)<'1' || part.charAt(7)>'4'))return;
        float opening=hatch?(rocket.isCabinFree() && (rocket.phase()==MissionPhase.PAD||rocket.phase()==MissionPhase.LANDED)?1:0):rocket.adapterOpening(partial);
        var hinge=SpacecraftMesh.hinge(part);
        if(hinge==null)return;
        var p=hinge.pivot();var a=hinge.axis();
        pose.translate(p.x,p.y,p.z);
        pose.mulPose(new org.joml.Quaternionf().rotationAxis((float)Math.toRadians(hinge.degrees()*opening),(float)a.x,(float)a.y,(float)a.z));
        pose.translate(-p.x,-p.y,-p.z);
    }
    private void instruments(RocketEntity rocket,PoseStack pose,MultiBufferSource buffers){
        var t=rocket.telemetry();
        boolean nav=t.getBoolean("NavigationValid"),orbit=t.getBoolean("OrbitAvailable"),radar=t.getBoolean("RadarValid");
        String[][] panels={
            {"FLIGHT / "+rocket.phase().name(),nav?String.format(Locale.ROOT,"ALT %.1f km",t.getDouble("Altitude")/1000):radar?String.format(Locale.ROOT,"RADAR %.1f m",t.getDouble("RadarAltitude")):"RADAR --",
                    String.format(Locale.ROOT,nav?"V %.0f m/s":"BODY V %.1f m/s",t.getDouble(nav?"Speed":"WorldSpeed")),
                    String.format(Locale.ROOT,"VERT %.1f m/s",t.getDouble(nav?"VerticalSpeed":"WorldVerticalSpeed")),String.format(Locale.ROOT,"MET %d s",t.getInt("MissionTicks")/20)},
            {"NAVIGATION",orbit?String.format(Locale.ROOT,"PE %.1f km",t.getDouble("Periapsis")/1000):"PE --",orbit?String.format(Locale.ROOT,"AP %.1f km",t.getDouble("Apoapsis")/1000):"AP --",
                    t.getString("TelemetryMode").equals("RETURN")?"RETURN / RADAR":t.getString("TelemetryMode").equals("SURFACE")?"ON SURFACE":t.getBoolean("SafeOrbit")?"SAFE ORBIT":nav?"ORBIT PENDING":"NAV UNAVAILABLE",String.format(Locale.ROOT,"SPS DV %.1f m/s",t.getDouble("DeltaV"))},
            {"SYSTEMS",String.format(Locale.ROOT,"FUEL %.0f%% RCS %.0f%%",t.getDouble("Fuel")*100,t.getDouble("Rcs")*100),String.format(Locale.ROOT,"PWR %.0f%% O2 %.0f%%",t.getDouble("Power")*100,t.getDouble("Oxygen")*100),String.format(Locale.ROOT,"CABIN %.1f kPa",t.getDouble("Pressure")),rocket.isCabinFree()?"CABIN FREE":"RESTRAINTS SECURED"}
        };
        for(int panel=0;panel<3;panel++){
            pose.pushPose();pose.translate((panel-1)*1.55-.56,-.07,-1.07);pose.scale(.006f,-.006f,.006f);
            for(int i=0;i<panels[panel].length;i++)getFont().drawInBatch(panels[panel][i],0,i*14,i==0?0xFFE1B76E:0xFF92E7C0,false,pose.last().pose(),buffers,Font.DisplayMode.NORMAL,0,15728880);
            pose.popPose();
        }
    }
}
