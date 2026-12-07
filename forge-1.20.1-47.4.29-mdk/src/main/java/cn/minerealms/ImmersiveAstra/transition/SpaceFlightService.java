package cn.minerealms.ImmersiveAstra.transition;

import cn.minerealms.ImmersiveAstra.Config;
import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.dimension.SpaceDimension;
import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class SpaceFlightService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<UUID, Long> RETURN_LANDINGS = new HashMap<>();

    private SpaceFlightService() {}

    @SubscribeEvent public static void started(ServerStartedEvent event) {
        FlightTransferCoordinator.reset("server started");
        RETURN_LANDINGS.clear();
        if (event.getServer().getLevel(SpaceDimension.SPACE_DIMENSION) == null) {
            LOGGER.warn("ROCKET space dimension is unavailable; altitude transfer is disabled");
        }
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var server = event.getServer();
        boolean available = server.getLevel(SpaceDimension.SPACE_DIMENSION) != null;
        FlightTransferCoordinator.configure(server, available, Config.flightTransitionAltitude);
        FlightTransferCoordinator.tick(server);
        if (server.getTickCount() % 20 == 0) {
            RETURN_LANDINGS.entrySet().removeIf(entry -> {
                ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
                return player == null || !player.isAlive() || !player.level().dimension().equals(Level.OVERWORLD)
                        || server.getTickCount() > entry.getValue();
            });
        }
    }

    @SubscribeEvent public static void voidProtection(LivingAttackEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.level().dimension().equals(SpaceDimension.SPACE_DIMENSION)
                && event.getSource().is(DamageTypes.FELL_OUT_OF_WORLD)) event.setCanceled(true);
    }

    @SubscribeEvent public static void returnLanding(LivingFallEvent event) {
        if (event.getDistance() > 0 && event.getEntity() instanceof ServerPlayer player
                && player.level().dimension().equals(Level.OVERWORLD)
                && RETURN_LANDINGS.remove(player.getUUID()) != null) {
            event.setDistance(0);
            event.setDamageMultiplier(0);
        }
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) FlightTransferCoordinator.sendConfig(player);
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            FlightTransferCoordinator.logout(player);
            RETURN_LANDINGS.remove(player.getUUID());
        }
    }

    @SubscribeEvent public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!event.getFrom().equals(SpaceDimension.SPACE_DIMENSION)
                && !event.getTo().equals(SpaceDimension.SPACE_DIMENSION)) return;
        player.fallDistance = 0;
        if (event.getFrom().equals(SpaceDimension.SPACE_DIMENSION) && event.getTo().equals(Level.OVERWORLD)
                && !player.isFallFlying() && !player.isPassenger()) {
            RETURN_LANDINGS.put(player.getUUID(), (long) player.getServer().getTickCount() + 1200);
            player.setOnGround(false);
        }
    }

    @SubscribeEvent public static void stopping(ServerStoppingEvent event) {
        FlightTransferCoordinator.reset("server stopping");
        RETURN_LANDINGS.clear();
    }
}
