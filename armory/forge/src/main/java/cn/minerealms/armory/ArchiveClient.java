package cn.minerealms.armory;

@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = Armory.ID, value = net.minecraftforge.api.distmarker.Dist.CLIENT,
        bus = net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus.MOD)
public final class ArchiveClient {
    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void setup(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event) {
        event.enqueueWork(() -> net.minecraft.client.gui.screens.MenuScreens.register(Platform.AURORA_MENU.get(), AuroraScreen::new));
        event.enqueueWork(() -> net.minecraft.client.gui.screens.MenuScreens.register(Platform.LASER_MENU.get(), LaserScreen::new));
    }

    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void register(net.minecraftforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(Platform.LASER_TILE.get(), DeckDisplay::new);
        event.registerBlockEntityRenderer(Platform.SOLAR.get(), SolarRenderer::new);
        event.registerEntityRenderer(Platform.AURORA.get(), AuroraRenderer::new);
        event.registerEntityRenderer(Platform.COLOSSUS.get(), ColossusRenderer::new);
    }
}
