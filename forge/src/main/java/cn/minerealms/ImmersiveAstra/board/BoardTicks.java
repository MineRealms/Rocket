package cn.minerealms.ImmersiveAstra.board;

import cn.minerealms.ImmersiveAstra.board.shared.BoardClient;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.TickEvent;

@Mod.EventBusSubscriber(modid="immersiveastra",value=Dist.CLIENT)
public final class BoardTicks {
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase==TickEvent.Phase.END) BoardClient.tick();
    }
}
