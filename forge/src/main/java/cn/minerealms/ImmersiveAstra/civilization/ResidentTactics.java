package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.storage.NpcTactics;
import cn.minerealms.ImmersiveAstra.storage.ResidentMind;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=IA.MODID)
public final class ResidentTactics {
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void hit(LivingDamageEvent event) {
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
