package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;

@Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT)
public final class MicrogravityControls {
    private static LocalPlayer previousPlayer;
    private static Level previousLevel;
    private static boolean held;

    private MicrogravityControls() {}

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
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
