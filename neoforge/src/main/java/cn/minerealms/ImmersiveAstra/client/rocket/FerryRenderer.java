package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.client.render.FlightLighting;
import cn.minerealms.ImmersiveAstra.freight.OrbitalFerry;
import cn.minerealms.ImmersiveAstra.freight.FerryFlight;
import cn.minerealms.ImmersiveAstra.shipyard.shared.YardScene;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

public final class FerryRenderer extends EntityRenderer<OrbitalFerry> {
    public FerryRenderer(EntityRendererProvider.Context context) { super(context); }
    @Override public ResourceLocation getTextureLocation(OrbitalFerry ship) { return YardScene.PALETTE; }

    @Override public void render(OrbitalFerry ship,float yaw,float partial,PoseStack p,MultiBufferSource buffers,int light) {
        var mc=Minecraft.getInstance();
        if(mc.player!=null && mc.player.getVehicle()==ship) {
            if(mc.options.getCameraType().isFirstPerson())return;
        }
        light = FlightLighting.vehicleLight(ship, light);
        p.pushPose();
        p.translate(0,1,0);
        p.mulPose(Axis.YP.rotationDegrees(-yaw));
        double throttle=ship.helmThrottle();
        if (throttle>=0) {
            p.mulPose(Axis.XP.rotationDegrees(net.minecraft.util.Mth.lerp(partial,ship.xRotO,ship.getXRot())));
        } else if (!ship.freighter()) {
            double age=ship.elapsed()+partial;
            p.mulPose(Axis.XP.rotationDegrees(FerryFlight.pitch(age,ship.duration())));
            double cruise=Math.sin(Math.PI*FerryFlight.progress(age,ship.duration()));
            p.mulPose(Axis.ZP.rotationDegrees((float)(4*cruise*Math.sin(2*Math.PI*age/ship.duration()))));
        }
        float size=ship.freighter()?.95f:.62f;
        p.scale(size,size,size);
        YardScene.drive(ship.freighter(),ship.engine(),p,(id,pose,l)->cn.minerealms.ImmersiveAstra.elevator.InfrastructureRenderer.drawYard(id,pose,buffers,l),light);
        YardScene.vessel(ship.freighter()?"freighter":"shuttle",p,(id,pose,l)->
                cn.minerealms.ImmersiveAstra.elevator.InfrastructureRenderer.drawYard(id,pose,buffers,l),
                LightTexture.pack(Math.max(8,LightTexture.block(light)),LightTexture.sky(light)),1,
                ship.freighter()?.61:throttle>=0?throttle:FerryFlight.throttle(ship.elapsed()+partial,ship.duration()),ship.tickCount+partial);
        p.popPose();
    }
}
