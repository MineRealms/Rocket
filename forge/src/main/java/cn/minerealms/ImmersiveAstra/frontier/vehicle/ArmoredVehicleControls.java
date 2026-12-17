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
    private static boolean climbHeld, triggerPressed;
    private static int previousPlane = -1, previousFlags = -1;

    @SubscribeEvent public static void fire(net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
        var player = Minecraft.getInstance().player;
        if (event.isAttack() && player != null && player.getVehicle() instanceof Aircraft) {
            triggerPressed = true; // A short click can start and end between client ticks.
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    private ArmoredVehicleControls() {}

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var client = Minecraft.getInstance();
        if (client.player != null && client.player.getVehicle() instanceof Aircraft plane) {
            var options = client.options;
            int flags = client.screen != null || !client.isWindowActive() ? 0
                    : (options.keyJump.isDown() ? Aircraft.ASCEND : 0)
                    | (options.keySprint.isDown() ? Aircraft.DESCEND : 0)
                    | (triggerPressed || options.keyAttack.isDown() ? Aircraft.FIRE : 0);
            if (previousFlags != flags || previousPlane != plane.getId() || client.player.tickCount % 5 == 0)
                ArmoredVehicleNetwork.flight(plane.getId(), flags);
            previousFlags = flags;
            previousPlane = plane.getId();
        } else previousPlane = -1;
        triggerPressed = false;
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
