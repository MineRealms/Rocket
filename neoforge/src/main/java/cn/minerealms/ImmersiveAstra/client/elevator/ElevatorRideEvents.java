package cn.minerealms.ImmersiveAstra.client.elevator;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

@EventBusSubscriber(modid="immersiveastra", value=Dist.CLIENT)
public final class ElevatorRideEvents {
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        ElevatorRide.tick();
    }

    @SubscribeEvent public static void handoff(net.neoforged.neoforge.client.event.ScreenEvent.Render.Pre event) {
        if(event.getScreen() instanceof net.minecraft.client.gui.screens.ReceivingLevelScreen
                && ElevatorRide.transition(event.getGuiGraphics())) event.setCanceled(true);
    }

    @SubscribeEvent public static void draw(RenderGuiEvent.Post event) {
        ElevatorRide.render(event.getGuiGraphics());
    }
}
