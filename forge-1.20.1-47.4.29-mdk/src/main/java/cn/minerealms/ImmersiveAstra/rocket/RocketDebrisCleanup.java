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
    private static final Map<UUID, Fragment> FRAGMENTS = new HashMap<>();

    private RocketDebrisCleanup() {}

    private static final class Fragment {
        private final WeakReference<RocketEntity> entity;
        private final Set<UUID> observers = new HashSet<>();
        private long unobservedSince;

        private Fragment(RocketEntity rocket, long tick) {
            this.entity = new WeakReference<>(rocket);
            this.unobservedSince = tick;
        }
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        if (!(event.getEntity() instanceof RocketEntity rocket) || rocket.phase() != MissionPhase.DEBRIS) return;
        FRAGMENTS.put(rocket.getUUID(), new Fragment(rocket, event.getLevel().getServer().getTickCount()));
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
    }

    @SubscribeEvent
    public static void onStopTracking(PlayerEvent.StopTracking event) {
        if (event.getEntity().level().isClientSide) return;
        Fragment fragment = FRAGMENTS.get(event.getTarget().getUUID());
        if (fragment == null) return;
        if (fragment.observers.remove(event.getEntity().getUUID()) && fragment.observers.isEmpty())
            fragment.unobservedSince = event.getEntity().level().getServer().getTickCount();
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        long tick = event.getServer().getTickCount();
        if (tick % 20L != 0L) return;
        List<RocketEntity> expired = new ArrayList<>();
        Iterator<Map.Entry<UUID, Fragment>> it = FRAGMENTS.entrySet().iterator();
        while (it.hasNext()) {
            Fragment fragment = it.next().getValue();
            RocketEntity rocket = fragment.entity.get();
            if (rocket == null || rocket.isRemoved()) { it.remove(); continue; }
            if (rocket.phase() != MissionPhase.DEBRIS || !rocket.getPassengers().isEmpty()) continue;
            if (fragment.unobservedSince != NO_TIMER && tick - fragment.unobservedSince >= DESPAWN_TICKS) {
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
