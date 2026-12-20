package cn.minerealms.ImmersiveAstra.expedition.client;

import cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT)
public final class ExpeditionClient {
    private ExpeditionClient() {}
    @SubscribeEvent public static void setup(RegisterMenuScreensEvent event) {
        event.register(ExpeditionPlatform.MENU.get(), ExpeditionScreen::new);
    }
}
