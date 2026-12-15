package cn.minerealms.armory;

import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

@EventBusSubscriber(modid="mrarmory")
public final class CheckServer {
    @SubscribeEvent public static void check(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount()==20)
            ArmoryCheck.run(FakePlayerFactory.getMinecraft(event.getServer().overworld()));
    }
}
