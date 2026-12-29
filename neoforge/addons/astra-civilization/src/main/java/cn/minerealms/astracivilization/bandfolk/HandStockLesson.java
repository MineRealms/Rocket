package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcSupplyLesson;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.bus.api.SubscribeEvent;

@net.neoforged.fml.common.EventBusSubscriber(modid="bandfolk")
public final class HandStockLesson {
    private HandStockLesson() {}

    @SubscribeEvent
    public static void opened(PlayerContainerEvent.Open e) { observe(e,true); }
    @SubscribeEvent
    public static void closed(PlayerContainerEvent.Close e) { observe(e,false); }
    private static void observe(PlayerContainerEvent e,boolean open) {
        if (e.getEntity() instanceof ServerPlayer p) NpcSupplyLesson.menu(p,e.getContainer(),open,
                m->m instanceof HandEntity,
                stack->stack.has(net.minecraft.core.component.DataComponents.FOOD));
    }
}
