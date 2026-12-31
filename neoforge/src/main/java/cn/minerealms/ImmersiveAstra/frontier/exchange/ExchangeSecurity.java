package cn.minerealms.ImmersiveAstra.frontier.exchange;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.frontier.banking.InterstellarBanker;
import cn.minerealms.ImmersiveAstra.storage.NpcCombat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.Comparator;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class ExchangeSecurity {
    public static boolean staff(Entity entity) {
        return entity instanceof ExchangeGuard || entity instanceof ExchangeMerchant trader && !trader.broker()
                || entity instanceof InterstellarBanker && entity.getTags().contains("astra_exchange_staff");
    }

    public static void install(PathfinderMob mob, GoalSelector goals) {
        goals.addGoal(1, new MeleeAttackGoal(mob, 1.15, false) {
            @Override public boolean canUse() { return staff(mob) && super.canUse(); }
        });
    }

    private static boolean valid(PathfinderMob mob, LivingEntity target) {
        return target != null && target.isAlive() && target.level() == mob.level() && !staff(target)
                && mob.distanceToSqr(target) <= 48 * 48
                && (!(mob instanceof ExchangeGuard guard) || guard.canRespond(target))
                && (!(target instanceof Player player) || ExchangeLaw.hostile(player));
    }

    @SubscribeEvent public static void duty(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof PathfinderMob mob) || !(mob.level() instanceof ServerLevel level)
                || !staff(mob) || mob.isNoAi()) return;
        if (mob.isSleeping()) mob.stopSleeping();
        if (!valid(mob, mob.getTarget())) {
            if (mob.getTarget() != null) {
                mob.setTarget(null);
                mob.getNavigation().stop();
            }
            if ((mob.tickCount + mob.getId()) % 10 != 0) return;
            var suspect = ExchangeLaw.nearbyWanted(mob, level);
            if (suspect != null) mob.setTarget(suspect);
            else level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(20),
                    e -> NpcCombat.isStealthyThief(e) && valid(mob, e) && mob.hasLineOfSight(e))
                    .stream().min(Comparator.comparingDouble(mob::distanceToSqr)).ifPresent(mob::setTarget);
        }
        if (mob.getTarget() != null && mob instanceof AbstractVillager clerk && clerk.isTrading())
            clerk.setTradingPlayer(null);
    }

    private static ExchangeSite post(ServerLevel level, LivingEntity victim) {
        var site = ExchangeSite.at(level, victim.blockPosition());
        if (site == null && victim instanceof Mob mob && mob.hasRestriction()) site = ExchangeSite.at(level, mob.getRestrictCenter());
        return site;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void directedAssault(LivingDamageEvent.Post event) {
        var victim = event.getEntity();
        if (event.getNewDamage() <= 0 || !staff(victim) || !(victim.level() instanceof ServerLevel level)) return;
        var issuer = NpcCombat.orderIssuer(event.getSource(), victim);
        if (issuer != null) ExchangeLaw.alarm(level, post(level, victim), issuer);
    }

    @SubscribeEvent public static void assault(LivingIncomingDamageEvent event) {
        if (!staff(event.getEntity()) || !(event.getEntity().level() instanceof ServerLevel level)
                || !(event.getSource().getEntity() instanceof LivingEntity attacker) || staff(attacker)) return;
        var victim = event.getEntity();
        var site = post(level, victim);
        if (attacker instanceof ServerPlayer player) ExchangeLaw.alarm(level, site, player);
        var bounds = site == null ? victim.getBoundingBox().inflate(24) : site.bounds;
        for (var member : level.getEntitiesOfClass(PathfinderMob.class, bounds, ExchangeSecurity::staff)) {
            if (valid(member, attacker)) member.setTarget(attacker);
        }
    }
}
