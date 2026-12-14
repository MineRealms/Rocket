package cn.minerealms.ImmersiveAstra.client.elevator;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

final class LiftGlow {
    static void panel(PoseStack pose,VertexConsumer v,float x,float y,float z,float w,float h,int color) {
        var m=pose.last();
        corner(m,v,x-w/2,y,z,0,0,color);
        corner(m,v,x+w/2,y,z,1,0,color);
        corner(m,v,x+w/2,y+h,z,1,1,color);
        corner(m,v,x-w/2,y+h,z,0,1,color);
    }
    private static void corner(PoseStack.Pose m,VertexConsumer v,float x,float y,float z,float u,float t,int color) {
        v.vertex(m.pose(),x,y,z).color(color).uv(u,t).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(m.normal(),0,0,z>0?1:-1).endVertex();
    }
}
