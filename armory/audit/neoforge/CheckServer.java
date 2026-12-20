package cn.minerealms.armory;

import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

@EventBusSubscriber(modid="mrarmory")
public final class CheckServer {
    @SubscribeEvent public static void check(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount()==20)
            ArmoryCheck.run(FakePlayerFactory.getMinecraft(event.getServer().overworld()),
                    FakePlayerFactory.get(event.getServer().overworld(), new com.mojang.authlib.GameProfile(
                            java.util.UUID.fromString("2940301e-db3f-42ed-8ff9-4dae8b251809"), "EchoTest")));
    }
}
