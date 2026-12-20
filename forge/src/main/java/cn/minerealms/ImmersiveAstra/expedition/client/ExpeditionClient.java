package cn.minerealms.ImmersiveAstra.expedition.client;

import cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ExpeditionClient {
    private ExpeditionClient() {}
    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MenuScreens.register(ExpeditionPlatform.MENU.get(), ExpeditionScreen::new));
    }
}
