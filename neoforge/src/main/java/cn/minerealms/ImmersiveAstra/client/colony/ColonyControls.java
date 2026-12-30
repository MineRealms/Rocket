package cn.minerealms.ImmersiveAstra.client.colony;

import cn.minerealms.ImmersiveAstra.station.DirectoryBridge;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT)
public final class ColonyControls {
    private static final KeyMapping OPEN = new KeyMapping("key.immersiveastra.colony",
            GLFW.GLFW_KEY_RIGHT_BRACKET, "key.categories.immersiveastra");

    private static final KeyMapping ACTIONS = new KeyMapping("key.immersiveastra.actions",
            GLFW.GLFW_KEY_LEFT_BRACKET, "key.categories.immersiveastra");

    private ColonyControls() {}

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        boolean open = OPEN.consumeClick(), actions = ACTIONS.consumeClick();
        if (!open && !actions) return;
        var mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || !mc.isWindowActive() || mc.getConnection() == null) return;
        if (actions) cn.minerealms.ImmersiveAstra.client.command.ActionScreen.reopen();
        else DirectoryBridge.colony("open", 0);
    }

    @SubscribeEvent public static void keys(RegisterKeyMappingsEvent event) { event.register(OPEN); event.register(ACTIONS); }
}
