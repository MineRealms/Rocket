package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.storage.NpcSupplyLesson;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid="immersiveastra")
public final class ResidentStockLesson {
    private ResidentStockLesson() {}

    @SubscribeEvent
    public static void opened(PlayerContainerEvent.Open e) { observe(e,true); }
    @SubscribeEvent
    public static void closed(PlayerContainerEvent.Close e) { observe(e,false); }
    private static void observe(PlayerContainerEvent e,boolean open) {
        if (e.getEntity() instanceof ServerPlayer p) NpcSupplyLesson.menu(p,e.getContainer(),open,
                m->ResidentBehavior.social(m)!=null,
                stack->stack.isEdible());
    }
}
