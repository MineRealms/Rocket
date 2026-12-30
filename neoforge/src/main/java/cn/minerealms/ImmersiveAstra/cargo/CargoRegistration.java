package cn.minerealms.ImmersiveAstra.cargo;

import cn.minerealms.ImmersiveAstra.cargo.client.CargoScreen;
import net.minecraft.core.registries.Registries;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = "immersiveastra")
public final class CargoRegistration {
    private CargoRegistration() {}

    @SubscribeEvent public static void menus(RegisterEvent event) {
        event.register(Registries.MENU, registry -> CargoMenu.register(registry::register));
    }

    @EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT)
    public static final class Client {
        @SubscribeEvent public static void screens(RegisterMenuScreensEvent event) {
            CargoMenu.register((id, type) -> event.register(type, CargoScreen::new));
        }
    }
}
