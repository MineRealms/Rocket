package cn.minerealms.ImmersiveAstra.cargo;

import cn.minerealms.ImmersiveAstra.cargo.client.CargoScreen;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.core.registries.Registries;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.registries.RegisterEvent;

@Mod.EventBusSubscriber(modid = "immersiveastra", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CargoRegistration {
    private CargoRegistration() {}

    @SubscribeEvent public static void menus(RegisterEvent event) {
        event.register(Registries.MENU, registry -> CargoMenu.register(registry::register));
    }

    @Mod.EventBusSubscriber(modid = "immersiveastra", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Client {
        @SubscribeEvent public static void screens(FMLClientSetupEvent event) {
            event.enqueueWork(() -> CargoMenu.register((id, type) -> MenuScreens.register(type, CargoScreen::new)));
        }
    }
}
