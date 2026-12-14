package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT)
public final class ArmoredVehicleControls {
    private static final KeyMapping CLIMB = new KeyMapping("key.immersiveastra.armored_climb",
            GLFW.GLFW_KEY_H, "key.categories.immersiveastra");
    private static boolean climbHeld;

    private ArmoredVehicleControls() {}

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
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

    @Mod.EventBusSubscriber(modid = IA.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Registration {
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent event) { event.register(CLIMB); }
    }
}
