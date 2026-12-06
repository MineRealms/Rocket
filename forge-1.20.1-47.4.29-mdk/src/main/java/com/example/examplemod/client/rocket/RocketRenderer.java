package com.example.examplemod.client.rocket;

import com.example.examplemod.rocket.MissionPhase;
import com.example.examplemod.rocket.RocketEntity;
import com.example.examplemod.rocket.RocketParts;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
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
        for(SpacecraftMesh.Box box:SpacecraftMesh.load("saturn")){
            if((rocket.parts()&RocketParts.bit(box.part()))==0)continue;
            pose.pushPose();
            animate(rocket,box.part(),pose,partial);
            SpacecraftMesh.box(pose.last(),buffers.getBuffer(box.a()<.99?RenderType.entityTranslucent(box.texture()):RenderType.entitySolid(box.texture())),box,box.part().equals("cabin")&&rocket.telemetry().getBoolean("Lights")?15728880:light);pose.popPose();
        }
        for(SpacecraftMesh.Mesh mesh:SpacecraftMesh.meshes("saturn")){
            if((rocket.parts()&RocketParts.bit(mesh.part()))==0)continue;
            pose.pushPose();
            animate(rocket,mesh.part(),pose,partial);
            SpacecraftMesh.mesh(pose.last(),buffers.getBuffer(mesh.a()<.99?RenderType.entityTranslucent(mesh.texture()):RenderType.entitySolid(mesh.texture())),mesh,mesh.part().equals("cabin")&&rocket.telemetry().getBoolean("Lights")?15728880:light);pose.popPose();
        }
        RocketEffects.render(rocket,pose,buffers,partial);
        if(rocket.isPrimaryCraft())instruments(rocket,pose,buffers);
        pose.popPose();super.render(rocket,yaw,partial,pose,buffers,light);
    }
    private static void animate(RocketEntity rocket,String part,PoseStack pose,float partial){
        if(part.equals("hatch") && rocket.isCabinFree() && (rocket.phase()==MissionPhase.PAD||rocket.phase()==MissionPhase.LANDED))pose.translate(0,0,1.8);
        if(part.length()!=8 || !part.startsWith("adapter") || part.charAt(7)<'1' || part.charAt(7)>'4')return;
        var hinge=SpacecraftMesh.hinge(part);
        if(hinge==null)return;
        var p=hinge.pivot();var a=hinge.axis();
        pose.translate(p.x,p.y,p.z);
        pose.mulPose(new org.joml.Quaternionf().rotationAxis((float)Math.toRadians(hinge.degrees()*rocket.adapterOpening(partial)),(float)a.x,(float)a.y,(float)a.z));
        pose.translate(-p.x,-p.y,-p.z);
    }
    private void instruments(RocketEntity rocket,PoseStack pose,MultiBufferSource buffers){
        var t=rocket.telemetry();
        String[][] panels={
            {"FLIGHT / "+rocket.phase().name(),String.format(Locale.ROOT,"ALT %.1f km",t.getDouble("Altitude")/1000),String.format(Locale.ROOT,"V %.0f m/s",t.getDouble("Speed")),String.format(Locale.ROOT,"VERT %.0f m/s",t.getDouble("VerticalSpeed")),String.format(Locale.ROOT,"MET %d s",t.getInt("MissionTicks")/20)},
            {"NAVIGATION",String.format(Locale.ROOT,"PE %.1f km",t.getDouble("Periapsis")/1000),String.format(Locale.ROOT,"AP %.1f km",t.getDouble("Apoapsis")/1000),t.getBoolean("SafeOrbit")?"SAFE ORBIT":"NOT IN ORBIT",String.format(Locale.ROOT,"SPS DV %.1f m/s",t.getDouble("DeltaV"))},
            {"SYSTEMS",String.format(Locale.ROOT,"FUEL %.0f%% RCS %.0f%%",t.getDouble("Fuel")*100,t.getDouble("Rcs")*100),String.format(Locale.ROOT,"PWR %.0f%% O2 %.0f%%",t.getDouble("Power")*100,t.getDouble("Oxygen")*100),String.format(Locale.ROOT,"CABIN %.1f kPa",t.getDouble("Pressure")),rocket.isCabinFree()?"CABIN FREE":"RESTRAINTS SECURED"}
        };
        for(int panel=0;panel<3;panel++){
            pose.pushPose();pose.translate((panel-1)*1.55-.56,-.07,-1.07);pose.scale(.006f,-.006f,.006f);
            for(int i=0;i<panels[panel].length;i++)getFont().drawInBatch(panels[panel][i],0,i*14,i==0?0xFFE1B76E:0xFF92E7C0,false,pose.last().pose(),buffers,Font.DisplayMode.NORMAL,0,15728880);
            pose.popPose();
        }
    }
}
