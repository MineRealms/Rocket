package cn.minerealms.ImmersiveAstra.belt.salvage;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid="immersiveastra",value=Dist.CLIENT)
public final class HullRendering {
    static void emit(com.mojang.blaze3d.vertex.VertexConsumer out,com.mojang.blaze3d.vertex.PoseStack.Pose pose,
            net.minecraft.client.renderer.block.model.BakedQuad q,float v,int light){
        out.putBulkData(pose,q,v,v,v,1f,light,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
    }
    @SubscribeEvent public static void bind(EntityRenderersEvent.RegisterRenderers event){
        event.registerEntityRenderer(SalvagePlatform.TYPE.get(),HullRenderer::new);
    }
}
