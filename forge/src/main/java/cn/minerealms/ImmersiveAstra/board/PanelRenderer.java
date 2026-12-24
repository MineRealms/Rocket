package cn.minerealms.ImmersiveAstra.board;

import cn.minerealms.ImmersiveAstra.board.shared.BoardClient;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="immersiveastra",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class PanelRenderer implements BlockEntityRenderer<Panel.Tile> {
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(Boards.TYPE.get(), context -> new PanelRenderer());
        Boards.client=BoardClient::receive;
    }

    @Override public void render(Panel.Tile tile,float partial,PoseStack stack,MultiBufferSource buffers,int light,int overlay) {
        var s=BoardClient.tile(tile.getBlockPos());
        if (s==null) return;
        var face=tile.getBlockState().getValue(Panel.FACE);
        float x=s.index()%s.columns(),y=s.index()/s.columns();
        float u=x/s.columns(),v=y/s.rows(),r=(x+1)/s.columns(),b=(y+1)/s.rows();
        var vertices=buffers.getBuffer(RenderType.entitySolid(s.canvas().image));
        var brightness=PanelLight.sample(tile,s,face,light);
        stack.pushPose();
        stack.translate(.5,.5,.5);
        stack.mulPose(Axis.YP.rotationDegrees(-face.toYRot()));
        stack.translate(-.5,-.5,-.372);
        vertex(vertices,stack.last(),0,0,u,b,brightness.bottomLeft());
        vertex(vertices,stack.last(),1,0,r,b,brightness.bottomRight());
        vertex(vertices,stack.last(),1,1,r,v,brightness.topRight());
        vertex(vertices,stack.last(),0,1,u,v,brightness.topLeft());
        stack.popPose();
    }

    private static void vertex(VertexConsumer v,PoseStack.Pose pose,float x,float y,float u,float t,int light) {
        v.vertex(pose.pose(),x,y,0).color(255,255,255,255).uv(u,t)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(pose.normal(),0,0,1).endVertex();
    }
}
