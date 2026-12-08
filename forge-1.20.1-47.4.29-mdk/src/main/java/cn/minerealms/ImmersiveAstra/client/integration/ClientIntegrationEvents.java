package cn.minerealms.ImmersiveAstra.client.integration;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.compat.GcyrCompatibility;
import cn.minerealms.ImmersiveAstra.network.IntegrationNetwork;
import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID, value = Dist.CLIENT)
public final class ClientIntegrationEvents {
    private static Runnable skyAdapter = () -> {};

    private ClientIntegrationEvents() {}

    @Mod.EventBusSubscriber(modid = ExampleMod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
            if (ModList.get().isLoaded("gcyr") && GcyrCompatibility.skyAvailable()) {
                try {
                    skyAdapter = (Runnable) Class.forName("cn.minerealms.ImmersiveAstra.compat.gcyr.client.GcyrClientSky")
                            .getConstructor().newInstance();
                } catch (ReflectiveOperationException | LinkageError error) {
                    throw new IllegalStateException("Cannot initialize GCYR sky adapter", error);
                }
            }
            IntegrationNetwork.setReceiver(snapshot -> {
                if (IntegrationService.acceptClient(snapshot)) {
                    skyAdapter.run();
                    IntegrationNetwork.acknowledge(snapshot);
                }
            });
        }
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) skyAdapter.run();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        IntegrationService.clearClient();
        skyAdapter.run();
    }
}
