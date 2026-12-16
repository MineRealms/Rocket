package cn.minerealms.ImmersiveAstra.elevator;

import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.api.distmarker.Dist;

@net.neoforged.fml.common.EventBusSubscriber(modid="immersiveastra",value=Dist.CLIENT)
public final class WarpClient {
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES
                || !net.neoforged.fml.ModList.get().isLoaded("gtceu"))return;
        WarpRenderer.draw(event.getPoseStack(),event.getCamera().getPosition(),event.getFrustum(),
                event.getPartialTick().getGameTimeDeltaPartialTick(false));
    }
    @net.neoforged.fml.common.EventBusSubscriber(modid="immersiveastra",value=Dist.CLIENT)
    public static class Resources {
        @SubscribeEvent public static void register(net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager -> WarpRenderer.reload());
        }
    }
    private WarpClient(){}
}
