package cn.minerealms.ImmersiveAstra.station.interior;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT)
public final class TerminalClient {
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(StationInteriors.TERMINAL_ENTITY.get(), TerminalRenderer::new);
        event.registerEntityRenderer(HabitatFurnitureRegistration.SEAT.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
    }
}
