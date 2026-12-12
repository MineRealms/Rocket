package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.launch.LaunchMeshes;
import cn.minerealms.ImmersiveAstra.lunar.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Quaternionf;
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
            boolean detached=craft!=null&&craft.detached(),hatch=craft!=null&&craft.surfaceDoorOpen();
            pose.pushPose();
            if (craft != null) pose.mulPose(craft.renderAttitude(partial));
            pose.translate(0,-5,0);
            for(var part:LunarMeshData.parts())if(LunarMeshData.enabled(part,detached,craft==null)){
                var origin = LunarMeshData.partOrigin(part, craft != null && craft.tunnelOpen());
                pose.pushPose();pose.translate(origin.x,origin.y,origin.z);pose.mulPose(LunarMeshData.rotation(part,hatch));
                String path="lunar/"+part.id();
                if(!LaunchMeshes.available()||!NativeLaunchRenderer.drawResource(path,pose,buffers,light,partial))for(var batch:SpacecraftMesh.batches(path))batch.draw(pose.last(),buffers,light);
                pose.popPose();
            }
            if(craft!=null&&switch(craft.phase()){case DESCENT_BURN -> craft.state().getBoolean("DescentEngine"); case DESCENDING,ASCENT_BURN,ASCENDING -> true;default->false;}){
                pose.pushPose();pose.translate(0,detached?3.32:.2,0);RocketEffects.renderHv(pose,buffers,.65f,.7f,true,entity.tickCount+partial);pose.popPose();
            }
            if (craft != null) renderRcs(craft, pose, buffers, partial);
            pose.popPose();
        }

        private void renderRcs(LunarCraftEntity craft, PoseStack pose, MultiBufferSource buffers, float partial) {
            int mask = craft.state().getInt("Jets");
            var jets = LunarRcs.jets();
            for (int i = 0; i < jets.size(); i++) {
                if ((mask & 1 << i) == 0) continue;
                var jet = jets.get(i);
                var nozzle = jet.nozzle();
                var exhaust = jet.thrust().scale(-1);
                pose.pushPose();
                pose.translate(nozzle.x, nozzle.y + 5, nozzle.z);
                pose.mulPose(new Quaternionf().rotationTo(0, -1, 0, (float) exhaust.x, (float) exhaust.y, (float) exhaust.z));
                RocketEffects.renderDockingJet(pose, buffers, .46f, craft.tickCount + partial);
                pose.popPose();
            }
        }
    }
}
