package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.asteroid.AsteroidRenderer;
import cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids;
import net.neoforged.neoforge.client.model.data.ModelData;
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
import net.neoforged.neoforge.client.model.pipeline.VertexConsumerWrapper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid="immersiveastra",value=Dist.CLIENT)
public final class VesselRendering {
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        cn.minerealms.ImmersiveAstra.belt.asteroid.AsteroidClient.bind();
        ConsoleLink.client=VesselConsole::receive;
        event.registerEntityRenderer(VesselViews.TYPE.get(),VesselRenderer::new);
        event.registerEntityRenderer(Asteroids.type(),context -> new AsteroidRenderer(context,VesselRendering::vertex));
    }

    @SubscribeEvent public static void transition(net.neoforged.neoforge.client.event.ScreenEvent.Render.Pre e){
        if(PassageView.screen(e.getScreen()))e.setCanceled(true);
    }
    @SubscribeEvent public static void frame(net.neoforged.neoforge.client.event.RenderGuiEvent.Post e){PassageView.render();}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) { AsteroidRenderer.tick();PassageView.tick(); }
    static boolean ready(BlockPos pos){
        return net.minecraft.client.Minecraft.getInstance().levelRenderer.isSectionCompiled(pos);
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
            @Override public VertexConsumer addVertex(float x,float y,float z) {
                float k=WindowDepth.vertexScale(x,y,z);
                return super.addVertex(x*k,y*k,z*k);
            }
        };
    }
    static void vertex(VertexConsumer out,PoseStack.Pose pose,float x,float y,float z,float u,float v,int light,float nx,float ny,float nz) {
        vertex(out,pose,x,y,z,u,v,light,nx,ny,nz,255);
    }
    private static void vertex(VertexConsumer out,PoseStack.Pose pose,float x,float y,float z,float u,float v,int light,float nx,float ny,float nz,int shade) {
        out.addVertex(pose,x,y,z).setColor(shade,shade,shade,255).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,nx,ny,nz);
    }
    static void emit(VertexConsumer out,PoseStack.Pose pose,BakedQuad q,float red,float green,float blue,int light) {
        out.putBulkData(pose,q,red,green,blue,1f,light,OverlayTexture.NO_OVERLAY);
    }
}
