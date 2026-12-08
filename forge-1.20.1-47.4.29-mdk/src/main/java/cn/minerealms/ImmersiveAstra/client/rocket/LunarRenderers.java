package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import cn.minerealms.ImmersiveAstra.lunar.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=ExampleMod.MODID,bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class LunarRenderers {
    private LunarRenderers(){}
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event){
        event.registerEntityRenderer(LunarEntities.LANDER.get(),context->new Renderer<LunarCraftEntity>(context));
        event.registerEntityRenderer(LunarEntities.DESCENT_STAGE.get(),context->new Renderer<LunarDescentStage>(context));
    }
    private static final class Renderer<T extends Entity> extends EntityRenderer<T> {
        Renderer(EntityRendererProvider.Context context){super(context);shadowRadius=0;}
        @Override public ResourceLocation getTextureLocation(T entity){return RocketRenderer.WHITE;}
        @Override public void render(T entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
            LunarCraftEntity craft=entity instanceof LunarCraftEntity c?c:null;
            boolean detached=craft!=null&&craft.detached(),hatch=craft!=null&&craft.isCabinFree();
            pose.pushPose();pose.translate(0,-5,0);
            for(var part:LunarMeshData.parts())if(LunarMeshData.enabled(part,detached,craft==null)){
                pose.pushPose();pose.translate(part.origin().x,part.origin().y,part.origin().z);pose.mulPose(LunarMeshData.rotation(part,hatch));
                String path="lunar/"+part.id();
                if(!LaunchMeshes.available()||!NativeLaunchRenderer.drawResource(path,pose,buffers,light,partial))for(var batch:SpacecraftMesh.batches(path))batch.draw(pose.last(),buffers,light);
                pose.popPose();
            }
            if(craft!=null&&switch(craft.phase()){case DESCENT_BURN,DESCENDING,ASCENT_BURN,ASCENDING->true;default->false;}){
                pose.pushPose();pose.translate(0,detached?3.32:.2,0);RocketEffects.renderHv(pose,buffers,.65f,.7f,true,entity.tickCount+partial);pose.popPose();
            }
            pose.popPose();
        }
    }
}
