package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class RocketDebrisCleanup {
    private static final long DESPAWN_TICKS = 600L;
    private static final long NO_TIMER = -1L;
    private static final String TIMER_KEY = "immersiveastra:debris_unobserved_since";
    private static final Map<UUID, Fragment> FRAGMENTS = new HashMap<>();

    private RocketDebrisCleanup() {}

    private static final class Fragment {
        private final WeakReference<RocketEntity> entity;
        private final Set<UUID> observers = new HashSet<>();
        private long unobservedSince;

        private Fragment(RocketEntity rocket, long tick) {
            this.entity = new WeakReference<>(rocket);
            var data = rocket.getPersistentData();
            this.unobservedSince = data.contains(TIMER_KEY) ? data.getLong(TIMER_KEY) : tick;
            if (unobservedSince < 0 || unobservedSince > tick) unobservedSince = tick;
            data.putLong(TIMER_KEY, unobservedSince);
        }
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        if (!(event.getEntity() instanceof RocketEntity rocket) || rocket.phase() != MissionPhase.DEBRIS) return;
        long tick = event.getLevel().getGameTime();
        Fragment fragment = new Fragment(rocket, tick);
        // Unloaded fragments need no chunk tickets; expire before tracking when loaded again.
        if (rocket.getPassengers().isEmpty() && tick - fragment.unobservedSince >= DESPAWN_TICKS) {
            event.setCanceled(true);
            rocket.discard();
            return;
        }
        FRAGMENTS.put(rocket.getUUID(), fragment);
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        FRAGMENTS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity().level().isClientSide) return;
        Fragment fragment = FRAGMENTS.get(event.getTarget().getUUID());
        if (fragment == null) return;
        fragment.observers.add(event.getEntity().getUUID());
        fragment.unobservedSince = NO_TIMER;
        event.getTarget().getPersistentData().remove(TIMER_KEY);
    }

    @SubscribeEvent
    public static void onStopTracking(PlayerEvent.StopTracking event) {
        if (event.getEntity().level().isClientSide) return;
        Fragment fragment = FRAGMENTS.get(event.getTarget().getUUID());
        if (fragment == null) return;
        if (fragment.observers.remove(event.getEntity().getUUID()) && fragment.observers.isEmpty()) {
            fragment.unobservedSince = event.getTarget().level().getGameTime();
            event.getTarget().getPersistentData().putLong(TIMER_KEY, fragment.unobservedSince);
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (event.getServer().getTickCount() % 20 != 0) return;
        List<RocketEntity> expired = new ArrayList<>();
        Iterator<Map.Entry<UUID, Fragment>> it = FRAGMENTS.entrySet().iterator();
        while (it.hasNext()) {
            Fragment fragment = it.next().getValue();
            RocketEntity rocket = fragment.entity.get();
            if (rocket == null || rocket.isRemoved()) { it.remove(); continue; }
            if (rocket.phase() != MissionPhase.DEBRIS || !rocket.getPassengers().isEmpty()) continue;
            if (fragment.unobservedSince != NO_TIMER && rocket.level().getGameTime() - fragment.unobservedSince >= DESPAWN_TICKS) {
                expired.add(rocket);
                it.remove();
            }
        }
        for (RocketEntity rocket : expired) rocket.discard();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        FRAGMENTS.clear();
    }
}
