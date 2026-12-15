package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class ArmoredVehicleControls {
    private static final KeyMapping CLIMB = new KeyMapping("key.immersiveastra.armored_climb",
            GLFW.GLFW_KEY_H, "key.categories.immersiveastra");
    private static boolean climbHeld;

    private ArmoredVehicleControls() {}

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        boolean clicked = false;
        while (CLIMB.consumeClick()) clicked = true;
        boolean toggle = clicked && !climbHeld;
        climbHeld = CLIMB.isDown();
        if (toggle && client.player != null && client.screen == null
                && client.player.getVehicle() instanceof ArmoredVehicle vehicle) {
            ArmoredVehicleNetwork.toggle(vehicle.getId());
        }
    }

    @SubscribeEvent public static void keys(RegisterKeyMappingsEvent event) { event.register(CLIMB); }
}
