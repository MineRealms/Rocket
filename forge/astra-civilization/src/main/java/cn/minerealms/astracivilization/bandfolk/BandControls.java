package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = Bandfolk.ID, value = Dist.CLIENT)
public final class BandControls {
    private static final KeyMapping FOLLOW_COMBAT = new KeyMapping("key.bandfolk.ceasefire",
            KeyConflictContext.IN_GAME, com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_P, "key.categories.bandfolk");
    static final KeyMapping INSPECT = new KeyMapping("key.bandfolk.inspect",
            KeyConflictContext.IN_GAME, com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_I, "key.categories.bandfolk");
    private static boolean held;

    private BandControls() {}

    @Mod.EventBusSubscriber(modid = Bandfolk.ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent event) {
            event.register(FOLLOW_COMBAT);
            event.register(INSPECT);
        }
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        if (INSPECT.consumeClick()) {
            while (INSPECT.consumeClick()) { }
            var mc = Minecraft.getInstance();
            if (mc.player != null && mc.screen == null) DecisionScreen.open(null, null);
        }
        boolean wasHeld = held;
        held = FOLLOW_COMBAT.isDown();
        if (!FOLLOW_COMBAT.consumeClick()) return;
        while (FOLLOW_COMBAT.consumeClick()) { }
        var client = Minecraft.getInstance();
        if (client.player == null || client.screen != null) return;
        // Minecraft also binds its social panel to P by default. It remains available when separately bound.
        if (FOLLOW_COMBAT.same(client.options.keySocialInteractions))
            while (client.options.keySocialInteractions.consumeClick()) { }
        if (wasHeld) return;
        int id = client.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof HandEntity hand ? hand.getId() : -1;
        BandNetwork.toggleFollowCombat(id);
    }
}
