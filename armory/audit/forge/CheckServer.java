package cn.minerealms.armory;

import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.common.util.FakePlayerFactory;

@Mod.EventBusSubscriber(modid="mrarmory")
public final class CheckServer {
    @SubscribeEvent public static void check(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.getServer().getTickCount()==20)
            ArmoryCheck.run(FakePlayerFactory.getMinecraft(event.getServer().overworld()),
                    FakePlayerFactory.get(event.getServer().overworld(), new com.mojang.authlib.GameProfile(
                            java.util.UUID.fromString("2940301e-db3f-42ed-8ff9-4dae8b251809"), "EchoTest")));
    }
}
