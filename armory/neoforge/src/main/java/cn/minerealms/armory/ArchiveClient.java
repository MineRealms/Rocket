package cn.minerealms.armory;

@net.neoforged.fml.common.EventBusSubscriber(modid = Armory.ID, value = net.neoforged.api.distmarker.Dist.CLIENT)
public final class ArchiveClient {
    @net.neoforged.bus.api.SubscribeEvent
    public static void setup(net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event) {
        event.register(Platform.AURORA_MENU.get(), AuroraScreen::new);
        event.register(Platform.LASER_MENU.get(), LaserScreen::new);
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void register(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(Platform.LASER_TILE.get(), DeckDisplay::new);
        event.registerBlockEntityRenderer(Platform.SOLAR.get(), SolarRenderer::new);
        event.registerEntityRenderer(Platform.AURORA.get(), AuroraRenderer::new);
        event.registerEntityRenderer(Platform.COLOSSUS.get(), ColossusRenderer::new);
    }
}
