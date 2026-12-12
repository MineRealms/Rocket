package cn.minerealms.ImmersiveAstra.client.workflow;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.workflow.WorkflowNetwork;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class WorkflowClient {
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        WorkflowNetwork.client(WorkflowScreen::open, WorkflowScreen::update);
        WorkflowNetwork.inspectionClient(SignalNetworkOverlay::receive);
        WorkflowNetwork.wireClient(SignalWireRenderer::receive);
    }
}
