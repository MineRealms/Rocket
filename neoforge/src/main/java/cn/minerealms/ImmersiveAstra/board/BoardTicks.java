package cn.minerealms.ImmersiveAstra.board;

import cn.minerealms.ImmersiveAstra.board.shared.BoardClient;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid="immersiveastra",value=Dist.CLIENT)
public final class BoardTicks {
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) { BoardClient.tick(); }
}
