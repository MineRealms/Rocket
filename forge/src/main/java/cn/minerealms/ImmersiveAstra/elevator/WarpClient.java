package cn.minerealms.ImmersiveAstra.elevator;

import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.api.distmarker.Dist;

@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid="immersiveastra",value=Dist.CLIENT)
public final class WarpClient {
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES
                || !net.minecraftforge.fml.ModList.get().isLoaded("gtceu"))return;
        WarpRenderer.draw(event.getPoseStack(),event.getCamera().getPosition(),event.getFrustum(),
                event.getPartialTick());
    }
    @net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid="immersiveastra",value=Dist.CLIENT,
            bus=net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.MOD)
    public static class Resources {
        @SubscribeEvent public static void register(net.minecraftforge.client.event.RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager -> WarpRenderer.reload());
        }
    }
    private WarpClient(){}
}
