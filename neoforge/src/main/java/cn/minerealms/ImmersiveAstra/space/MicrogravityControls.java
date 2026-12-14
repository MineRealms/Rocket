package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.Astra;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class MicrogravityControls {
    private static LocalPlayer previousPlayer;
    private static Level previousLevel;
    private static boolean held;

    private MicrogravityControls() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Pre event) {
        var minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        if (previousPlayer != player || previousLevel != minecraft.level) {
            held = false;
            previousPlayer = player;
            previousLevel = minecraft.level;
        }
        if (player == null || minecraft.getConnection() == null) return;
        boolean forward = minecraft.screen == null && !minecraft.isPaused()
                && MicrogravityMotion.permitted(player) && minecraft.options.keyUp.isDown();
        MicrogravityMotion.sampleLocal(player, forward);
        if (held != forward || forward && player.tickCount % 4 == 0)
            MicrogravityNetwork.send(player.level().dimension().location(), forward);
        held = forward;
    }
}
