package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcTactics;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=Bandfolk.ID)
public final class HandTactics {
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void hit(LivingDamageEvent event) {
        var source=event.getSource().getEntity();
        if (source instanceof ServerPlayer player) {
            NpcTactics.observe(event,HandEntity.class,hand->{
                if (hand.commander()==null) return false;
                var band=BandData.get(player.serverLevel()).forHand(hand.getUUID());
                return band!=null && band.commander.equals(hand.commander()) && band.canManage(player.getUUID())
                        && hand.mind.bond(player.getUUID())>=0;
            });
        } else if (source instanceof HandEntity ally && !ally.isNoAi()) {
            NpcTactics.observe(event,HandEntity.class,hand->hand.mind.sameCommunity(ally)
                    && hand.mind.social.friend(ally.getUUID()));
        }
    }
}
