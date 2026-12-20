package cn.minerealms.ImmersiveAstra.client.elevator;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(modid="immersiveastra", value=Dist.CLIENT)
public final class ElevatorRideEvents {
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if(event.phase==TickEvent.Phase.END) ElevatorRide.tick();
    }

    @SubscribeEvent public static void handoff(net.minecraftforge.client.event.ScreenEvent.Render.Pre event) {
        if(event.getScreen() instanceof net.minecraft.client.gui.screens.ReceivingLevelScreen
                && ElevatorRide.transition(event.getGuiGraphics())) event.setCanceled(true);
    }

    @SubscribeEvent public static void draw(RenderGuiEvent.Post event) {
        ElevatorRide.render(event.getGuiGraphics());
    }
}
