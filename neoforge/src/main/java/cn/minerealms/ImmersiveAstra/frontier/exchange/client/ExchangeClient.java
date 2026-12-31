package cn.minerealms.ImmersiveAstra.frontier.exchange.client;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.frontier.exchange.Exchange;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class ExchangeClient {
    private ExchangeClient() {}

    @SubscribeEvent
    public static void register(RegisterMenuScreensEvent event) {
        event.register(Exchange.MENU.get(), ExchangeScreen::new);
    }
}
