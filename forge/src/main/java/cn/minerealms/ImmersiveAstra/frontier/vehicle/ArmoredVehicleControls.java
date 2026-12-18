package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.client.rocket.RocketClient;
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
    private static final KeyMapping RECOVER = new KeyMapping("key.immersiveastra.recover",
            GLFW.GLFW_KEY_K, "key.categories.immersiveastra");
    private static boolean climbHeld, triggerPressed;
    private static int previousPlane = -1, previousFlags = -1;

    @SubscribeEvent public static void fire(net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
        var player = Minecraft.getInstance().player;
        if (player != null && MountControls.occupied(player) && (event.isAttack() || event.isUseItem())) {
            if (event.isAttack()) triggerPressed = true;
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent public static void hands(net.minecraftforge.client.event.RenderHandEvent event) {
        var player = Minecraft.getInstance().player;
        if (player != null && MountControls.occupied(player)) event.setCanceled(true);
    }

    @SubscribeEvent public static void camera(net.minecraftforge.client.event.ViewportEvent.ComputeCameraAngles event) {
        var mc = Minecraft.getInstance();
        if (mc.player != null && mc.getCameraEntity() == mc.player && mc.options.getCameraType().isFirstPerson()
                && mc.player.getVehicle() instanceof Aircraft plane)
            event.setRoll(event.getRoll() + plane.roll((float)event.getPartialTick()));
    }

    // Aircraft draw their own pilot. The tank driver is completely enclosed by the armor.
    @SubscribeEvent public static void seated(net.minecraftforge.client.event.RenderPlayerEvent.Pre event) {
        var mount = event.getEntity().getVehicle();
        if (mount instanceof Aircraft || mount instanceof ArmoredVehicle) event.setCanceled(true);
    }

    @SubscribeEvent public static void seatedPilot(net.minecraftforge.client.event.RenderLivingEvent.Pre<?, ?> event) {
        if (event.getEntity() instanceof StarPilot pilot && pilot.getVehicle() instanceof Aircraft)
            event.setCanceled(true);
    }

    private ArmoredVehicleControls() {}

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var client = Minecraft.getInstance();
        boolean recall = false;
        while (RECOVER.consumeClick()) recall = true;
        if (recall && client.player != null && client.screen == null && client.isWindowActive()) {
            var target = client.player.isPassenger() ? client.player.getVehicle() : client.crosshairPickEntity;
            if (target instanceof Aircraft || target instanceof ArmoredVehicle) ArmoredVehicleNetwork.recover(target.getId());
        }
        boolean left = false, right = false;
        while (RocketClient.ROLL_LEFT.consumeClick()) left = true;
        while (RocketClient.ROLL_RIGHT.consumeClick()) right = true;
        if (client.player != null && MountControls.occupied(client.player)) {
            var plane = client.player.getVehicle();
            var options = client.options;
            int flags = client.screen != null || !client.isWindowActive() ? 0
                    : (options.keyJump.isDown() ? Aircraft.ASCEND : 0)
                    | (options.keySprint.isDown() ? Aircraft.DESCEND : 0)
                    | (triggerPressed || options.keyAttack.isDown() ? Aircraft.FIRE : 0)
                    | (left ? Aircraft.ROLL_LEFT : 0) | (right ? Aircraft.ROLL_RIGHT : 0);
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
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent event) { event.register(CLIMB); event.register(RECOVER); }
    }
}
