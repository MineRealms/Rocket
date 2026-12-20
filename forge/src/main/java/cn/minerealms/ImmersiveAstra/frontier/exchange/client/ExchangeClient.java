package cn.minerealms.ImmersiveAstra.frontier.exchange.client;

import cn.minerealms.ImmersiveAstra.frontier.exchange.Exchange;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ExchangeClient {
    private ExchangeClient() {}
    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MenuScreens.register(Exchange.MENU.get(), ExchangeScreen::new));
    }
}
