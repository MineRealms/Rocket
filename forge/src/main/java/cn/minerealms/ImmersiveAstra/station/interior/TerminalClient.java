package cn.minerealms.ImmersiveAstra.station.interior;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TerminalClient {
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(StationInteriors.TERMINAL_ENTITY.get(), TerminalRenderer::new);
        event.registerEntityRenderer(HabitatFurnitureRegistration.SEAT.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
    }
}
