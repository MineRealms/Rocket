package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.client.render.FlightLighting;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import cn.minerealms.ImmersiveAstra.rocket.RocketParts;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;


public class RocketRenderer extends EntityRenderer<RocketEntity> {
    static final ResourceLocation WHITE=ResourceLocation.fromNamespaceAndPath("minecraft","textures/block/white_concrete.png");
    public RocketRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
    @Override public ResourceLocation getTextureLocation(RocketEntity entity){return WHITE;}
    @Override public void render(RocketEntity rocket,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        light = FlightLighting.vehicleLight(rocket, light);
        double distanceSquared = CrewDeck.distanceSquared(pose);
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
        if(rocket.isPrimaryCraft())CrewDeck.large(rocket,pose,buffers,light,partial,distanceSquared);
        pose.popPose();super.render(rocket,yaw,partial,pose,buffers,light);
    }
    private static void animate(RocketEntity rocket,String part,PoseStack pose,float partial){
        if (part.equals("hatch")) {
            pose.translate(0, 0, rocket.pressureHatchRetraction());
            return;
        }
        if(part.length()!=8 || !part.startsWith("adapter") || part.charAt(7)<'1' || part.charAt(7)>'4')return;
        float opening=rocket.adapterOpening(partial);
        var hinge=SpacecraftMesh.hinge(part);
        if(hinge==null)return;
        var p=hinge.pivot();var a=hinge.axis();
        pose.translate(p.x,p.y,p.z);
        pose.mulPose(new org.joml.Quaternionf().rotationAxis((float)Math.toRadians(hinge.degrees()*opening),(float)a.x,(float)a.y,(float)a.z));
        pose.translate(-p.x,-p.y,-p.z);
    }
}
