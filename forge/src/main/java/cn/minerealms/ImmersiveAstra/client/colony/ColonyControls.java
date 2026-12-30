package cn.minerealms.ImmersiveAstra.client.colony;

import cn.minerealms.ImmersiveAstra.station.DirectoryBridge;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT)
public final class ColonyControls {
    private static final KeyMapping OPEN = new KeyMapping("key.immersiveastra.colony",
            GLFW.GLFW_KEY_RIGHT_BRACKET, "key.categories.immersiveastra");

    private static final KeyMapping ACTIONS = new KeyMapping("key.immersiveastra.actions",
            GLFW.GLFW_KEY_LEFT_BRACKET, "key.categories.immersiveastra");

    private ColonyControls() {}

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        boolean open = OPEN.consumeClick(), actions = ACTIONS.consumeClick();
        if (!open && !actions) return;
        var mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || !mc.isWindowActive() || mc.getConnection() == null) return;
        if (actions) cn.minerealms.ImmersiveAstra.client.command.ActionScreen.reopen();
        else DirectoryBridge.colony("open", 0);
    }

    @Mod.EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent event) { event.register(OPEN); event.register(ACTIONS); }
    }
}
