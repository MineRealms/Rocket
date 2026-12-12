package cn.minerealms.ImmersiveAstra.hv;

import com.mojang.logging.LogUtils;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@EventBusSubscriber(modid = "immersiveastra")
public final class AlfheimTravel {
    private static final ResourceKey<Level> ALFHEIM = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.parse("pollution:alfheim"));
    private static final TicketType<UUID> ARRIVAL =
            TicketType.create("immersiveastra_alfheim_arrival", Comparator.<UUID>naturalOrder(), 440);
    private static final Set<UUID> PENDING = new HashSet<>();

    private AlfheimTravel() {}

    public static boolean enabled() {
        var mods = ModList.get();
        return mods.isLoaded("gtceu") && mods.isLoaded("thaumcraft") && mods.isLoaded("astralsorcery")
                && mods.isLoaded("pollution") && mods.isLoaded("botania");
    }

    /** Call only from server-side successful uncrewed L-10 recovery, after the two orbital transfers. */
    public static void recordFlight(ServerPlayer owner, String engineId) {
        int engine = AlfheimFlightData.engine(engineId);
        if (engine == 0 || !owner.server.isSameThread() || !owner.serverLevel().dimension().equals(Level.OVERWORLD)) return;
        AlfheimFlightData.get(owner.server).record(owner.getUUID(), engine);
    }

    public static boolean qualified(ServerPlayer player) {
        return AlfheimFlightData.get(player.server).qualified(player.getUUID());
    }

    private static boolean available(ServerPlayer player) {
        return player.isAlive() && !player.isPassenger() && !player.isSleeping() && !player.isRemoved();
    }

    public static boolean travel(ServerPlayer player) {
        return request(player, false);
    }

    public static boolean request(ServerPlayer player, boolean returnOnly) {
        var source = player.serverLevel();
        var server = player.server;
        boolean returning = source.dimension().equals(ALFHEIM);
        if (!server.isSameThread() || (returnOnly && !returning)) return false;
        if (!available(player)) return message(player, "dismount");
        if (!returning) {
            if (!enabled() || !source.dimension().equals(Level.OVERWORLD)) return message(player, "unavailable");
            if (!qualified(player)) return message(player, "qualify");
        }
        var target = server.getLevel(returning ? Level.OVERWORLD : ALFHEIM);
        if (target == null) return message(player, "unavailable");
        UUID id = player.getUUID();
        var data = AlfheimFlightData.get(server);
        var saved = data.origin(id);
        var anchor = returning ? (saved == null ? target.getSharedSpawnPos() : saved) : BlockPos.ZERO;
        var origin = player.blockPosition();
        var departure = player.position();
        var center = new ChunkPos(anchor);
        if (!PENDING.add(id)) return message(player, "preparing");

        try {
            var chunks = new ArrayList<CompletableFuture<?>>(25);
            target.getChunkSource().addRegionTicket(ARRIVAL, center, 3, id);
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    chunks.add(target.getChunkSource().getChunkFuture(center.x + x, center.z + z, ChunkStatus.FULL, true)
                            .thenAccept(result -> result.orElseThrow(() -> new IllegalStateException("Route chunk unavailable"))));
                }
            }
            message(player, "preparing");
            CompletableFuture.allOf(chunks.toArray(CompletableFuture[]::new)).orTimeout(20, TimeUnit.SECONDS)
                    .whenCompleteAsync((ignored, failure) -> {
                        try {
                            if (server.getPlayerList().getPlayer(id) != player || !available(player)
                                    || player.serverLevel() != source) return;
                            if (player.distanceToSqr(departure) > 64) {
                                message(player, "moved");
                                return;
                            }
                            if (failure != null || server.getLevel(target.dimension()) != target) {
                                message(player, "unavailable");
                                return;
                            }
                            var destination = findLanding(target, player, anchor, returning);
                            if (destination == null) {
                                message(player, "unsafe");
                                return;
                            }
                            player.teleportTo(target, destination.x, destination.y, destination.z, player.getYRot(), player.getXRot());
                            if (player.serverLevel() != target) return;
                            player.setDeltaMovement(Vec3.ZERO);
                            player.fallDistance = 0;
                            data.origin(id, returning ? null : origin);
                        } catch (RuntimeException ex) {
                            LogUtils.getLogger().warn("Alfheim arrival failed for {}", id, ex);
                            message(player, "unavailable");
                        } finally {
                            release(target, center, id);
                        }
                    }, server);
            return true;
        } catch (RuntimeException ex) {
            release(target, center, id);
            LogUtils.getLogger().warn("Cannot request Alfheim arrival chunks for {}", id, ex);
            return message(player, "unavailable");
        }
    }

    private static void release(ServerLevel target, ChunkPos center, UUID id) {
        PENDING.remove(id);
        target.getChunkSource().removeRegionTicket(ARRIVAL, center, 3, id);
    }

    private static Vec3 findLanding(ServerLevel level, ServerPlayer player, BlockPos anchor, boolean trySaved) {
        Vec3 saved = Vec3.atBottomCenterOf(anchor);
        if (trySaved && AlfheimLanding.safe(level, player, saved)) return saved;
        for (var column : BlockPos.spiralAround(anchor, 24, Direction.EAST, Direction.SOUTH)) {
            if (level.getChunkSource().getChunkNow(column.getX() >> 4, column.getZ() >> 4) == null) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
            var feet = Vec3.atBottomCenterOf(column.atY(y));
            if (AlfheimLanding.safe(level, player, feet)) return feet;
        }
        return null;
    }

    private static boolean message(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("immersiveastra.alfheim." + key), true);
        return false;
    }

    @SubscribeEvent
    public static void gate(EntityTravelToDimensionEvent event) {
        if (ALFHEIM.equals(event.getDimension()) && event.getEntity() instanceof ServerPlayer player
                && enabled() && !qualified(player)) {
            event.setCanceled(true);
            message(player, "qualify");
        }
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        if (enabled()) event.getDispatcher().register(Commands.literal("astra").then(Commands.literal("alfheim")
                .then(Commands.literal("return").executes(c -> request(c.getSource().getPlayerOrException(), true) ? 1 : 0))));
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        PENDING.clear();
    }
}
