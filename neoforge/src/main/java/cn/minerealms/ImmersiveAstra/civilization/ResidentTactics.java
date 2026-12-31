package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.storage.NpcTactics;
import cn.minerealms.ImmersiveAstra.storage.ResidentMind;
import net.minecraft.world.entity.PathfinderMob;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid=Astra.MOD_ID)
public final class ResidentTactics {
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void hit(LivingDamageEvent.Post event) {
        if (!(event.getSource().getEntity() instanceof PathfinderMob ally)
                || !(ally instanceof ResidentBehavior.Resident) || ally.isNoAi()) return;
        var teacher=ResidentBehavior.of(ally);
        if (teacher==null || !teacher.active()
                || event.getEntity() instanceof PathfinderMob victim && teacher.sameGroup(ResidentBehavior.of(victim)))
            return;
        NpcTactics.observe(event,PathfinderMob.class,observer->{
            var pupil=ResidentBehavior.of(observer);
            return pupil!=null && pupil.active() && pupil.sameGroup(teacher)
                    && new ResidentMind(observer).social.friend(ally.getUUID());
        });
    }
}
