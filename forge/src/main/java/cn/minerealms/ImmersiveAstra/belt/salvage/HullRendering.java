package cn.minerealms.ImmersiveAstra.belt.salvage;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="immersiveastra",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HullRendering {
    static void emit(com.mojang.blaze3d.vertex.VertexConsumer out,com.mojang.blaze3d.vertex.PoseStack.Pose pose,
            net.minecraft.client.renderer.block.model.BakedQuad q,float v,int light){
        out.putBulkData(pose,q,v,v,v,light,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
    }
    @SubscribeEvent public static void bind(EntityRenderersEvent.RegisterRenderers event){
        event.registerEntityRenderer(SalvagePlatform.TYPE.get(),HullRenderer::new);
    }
}
