package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** Loader boundary kept free of optional GT class descriptors. */
@EventBusSubscriber(modid="bandfolk")
public final class TeachingEvents {
    @SubscribeEvent public static void opened(PlayerContainerEvent.Open e) {
        if (e.getEntity() instanceof ServerPlayer p && CrewOrders.gt()) FieldTeaching.menu(p,e.getContainer(),true);
    }
    @SubscribeEvent public static void closed(PlayerContainerEvent.Close e) {
        if (e.getEntity() instanceof ServerPlayer p && CrewOrders.gt()) FieldTeaching.menu(p,e.getContainer(),false);
    }
    @SubscribeEvent public static void tick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post e) {
        if (e.getEntity() instanceof ServerPlayer p && CrewOrders.gt()) FieldTeaching.tick(p);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && CrewOrders.gt()) FieldTeaching.logout(p);
    }
}
