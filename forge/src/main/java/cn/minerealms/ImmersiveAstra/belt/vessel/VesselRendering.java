package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.asteroid.AsteroidRenderer;
import cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids;
import net.minecraftforge.client.model.data.ModelData;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.RandomSource;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraftforge.client.model.pipeline.VertexConsumerWrapper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="immersiveastra",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class VesselRendering {
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        cn.minerealms.ImmersiveAstra.belt.asteroid.AsteroidClient.bind();
        ConsoleLink.client=VesselConsole::receive;
        event.registerEntityRenderer(VesselViews.TYPE.get(),VesselRenderer::new);
        event.registerEntityRenderer(Asteroids.type(),context -> new AsteroidRenderer(context,VesselRendering::vertex));
    }

    @Mod.EventBusSubscriber(modid="immersiveastra",value=Dist.CLIENT)
    public static final class ClientTicks {
        @SubscribeEvent public static void transition(net.minecraftforge.client.event.ScreenEvent.Render.Pre e){
            if(PassageView.screen(e.getScreen()))e.setCanceled(true);
        }
        @SubscribeEvent public static void frame(net.minecraftforge.client.event.RenderGuiEvent.Post e){PassageView.render();}
        @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase == TickEvent.Phase.END) {AsteroidRenderer.tick();PassageView.tick();}
        }
    }
    static boolean ready(BlockPos pos){
        return net.minecraft.client.Minecraft.getInstance().levelRenderer.isChunkCompiled(pos);
    }
    static List<VesselRenderer.Layer> faces(BakedModel model,BlockAndTintGetter scene,BlockPos pos,BlockState state) {
        var data=model.getModelData(scene,pos,state,ModelData.EMPTY);
        var layers=new ArrayList<VesselRenderer.Layer>();
        for (var type:model.getRenderTypes(state,RandomSource.create(pos.asLong()),data)) {
            layers.add(new VesselRenderer.Layer(type==RenderType.translucent(),
                    (side,random)->model.getQuads(state,side,random,data,type)));
        }
        if (layers.isEmpty()) layers.add(new VesselRenderer.Layer(false,
                (side,random)->model.getQuads(state,side,random,data,null)));
        return layers;
    }
    static VertexConsumer window(VertexConsumer target) {
        return new VertexConsumerWrapper(target) {
            @Override public VertexConsumer vertex(double x,double y,double z) {
                float k=WindowDepth.vertexScale(x,y,z);
                return super.vertex(x*k,y*k,z*k);
            }
        };
    }
    static void vertex(VertexConsumer out,PoseStack.Pose pose,float x,float y,float z,float u,float v,int light,float nx,float ny,float nz) {
        vertex(out,pose,x,y,z,u,v,light,nx,ny,nz,255);
    }
    private static void vertex(VertexConsumer out,PoseStack.Pose pose,float x,float y,float z,float u,float v,int light,float nx,float ny,float nz,int shade) {
        out.vertex(pose.pose(),x,y,z).color(shade,shade,shade,255).uv(u,v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(pose.normal(),nx,ny,nz).endVertex();
    }
    static void emit(VertexConsumer out,PoseStack.Pose pose,BakedQuad q,float red,float green,float blue,int light) {
        out.putBulkData(pose,q,red,green,blue,light,OverlayTexture.NO_OVERLAY);
    }
}
