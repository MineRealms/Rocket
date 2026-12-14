package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.core.station.StationBodies;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** The server opens a passage for one qualified pilot and their charged IV vessel. */
@EventBusSubscriber(modid = "immersiveastra")
public final class AlfheimTravel {
    private static final ResourceKey<Level> ALFHEIM = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.parse(StationBodies.ALFHEIM));
    private static final TicketType<UUID> ARRIVAL =
            TicketType.create("immersiveastra_alfheim_arrival", Comparator.<UUID>naturalOrder(), 440);
    private static final int GATE_TICKS = 36;
    private static final int WAIT_TICKS = 400;

    private static final Map<UUID, Crossing> PENDING = new HashMap<>();
    private static final Set<UUID> CROSSING = new HashSet<>();
    private static final Set<UUID> REJECTED = new HashSet<>();

    private record Crossing(ServerPlayer player, ServerLevel source, ServerLevel target, AlfheimSkiff skiff,
                            Vec3 departure, BlockPos origin, List<LandingZone> zones, List<ChunkPos> tickets,
                            long started) {}

    private record LandingZone(BlockPos anchor, CompletableFuture<Void> loaded) {}

    private AlfheimTravel() {}

    public static boolean enabled() {
        return cn.minerealms.ImmersiveAstra.propulsion.Propulsion.alfheimEnabled();
    }

    /** Call only after successful uncrewed L-10 recovery from a two-transfer flight. */
    public static void recordFlight(ServerPlayer owner, String engineId) {
        int engine = AlfheimFlightData.engine(engineId);
        if (engine == 0 || !owner.server.isSameThread() || !owner.serverLevel().dimension().equals(Level.OVERWORLD)) return;
        AlfheimFlightData.get(owner.server).record(owner.getUUID(), engine);
    }

    public static boolean qualified(ServerPlayer player) {
        return AlfheimFlightData.get(player.server).qualified(player.getUUID());
    }

    private static BlockPos origin(ServerPlayer player) {
        return AlfheimFlightData.get(player.server).origin(player.getUUID());
    }

    private static void remember(ServerPlayer player, BlockPos pos) {
        AlfheimFlightData.get(player.server).origin(player.getUUID(), pos);
    }

    static boolean availableDimension(ServerLevel level) {
        return enabled() && level.getServer().getLevel(ALFHEIM) != null
                && (Level.OVERWORLD.equals(level.dimension()) || ALFHEIM.equals(level.dimension()));
    }

    private static boolean present(ServerPlayer player) {
        return player.isAlive() && !player.isSleeping() && !player.isRemoved() && !(player instanceof FakePlayer);
    }

    public static boolean travel(ServerPlayer player) {
        return request(player, false);
    }

    public static boolean request(ServerPlayer player, boolean rescue) {
        var source = player.serverLevel();
        var server = player.server;
        var id = player.getUUID();
        boolean returning = ALFHEIM.equals(source.dimension());
        if (!server.isSameThread() || !present(player) || rescue && !returning) return false;
        if (PENDING.containsKey(id)) return message(player, "preparing");

        AlfheimSkiff skiff = null;
        if (!rescue) {
            if (!availableDimension(source) || player.isSpectator()) return message(player, "unavailable");
            if (!returning && !qualified(player)) return message(player, "qualify");
            if (!(player.getVehicle() instanceof AlfheimSkiff ship) || !ship.canPilot(player))
                return message(player, "ship");
            if (!ship.charged()) return message(player, "fuel");
            skiff = ship;
        } else if (player.isPassenger()) {
            player.stopRiding();
            if (player.isPassenger()) return message(player, "dismount");
        }

        var target = server.getLevel(returning ? Level.OVERWORLD : ALFHEIM);
        if (target == null) return message(player, "unavailable");
        BlockPos home = returning ? origin(player) : null;
        BlockPos spawn = target.getSharedSpawnPos();
        List<BlockPos> anchors = List.of(BlockPos.ZERO);
        if (returning) anchors = home == null || home.equals(spawn) ? List.of(spawn) : List.of(home, spawn);
        var tickets = new ArrayList<ChunkPos>();
        var zones = new ArrayList<LandingZone>();
        try {
            var loaded = new HashMap<ChunkPos, CompletableFuture<?>>();
            for (BlockPos anchor : anchors) {
                ChunkPos center = new ChunkPos(anchor);
                if (!tickets.contains(center)) {
                    target.getChunkSource().addRegionTicket(ARRIVAL, center, 3, id);
                    tickets.add(center);
                }
                var futures = new ArrayList<CompletableFuture<?>>(25);
                for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
                    var chunk = new ChunkPos(center.x + x, center.z + z);
                    futures.add(loaded.computeIfAbsent(chunk, pos -> target.getChunkSource()
                            .getChunkFuture(pos.x, pos.z, ChunkStatus.FULL, true)
                            .thenAccept(result -> result.orElseThrow(() -> new IllegalStateException("Route chunk unavailable")))));
                }
                zones.add(new LandingZone(anchor, CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))));
            }
            Vec3 departure = skiff == null ? player.position() : skiff.position();
            PENDING.put(id, new Crossing(player, source, target, skiff, departure, BlockPos.containing(departure),
                    zones, tickets, server.overworld().getGameTime()));
            if (skiff != null) gateSound(source, departure, SoundEvents.BEACON_ACTIVATE);
            message(player, "preparing");
            return true;
        } catch (RuntimeException ex) {
            release(target, tickets, id);
            LogUtils.getLogger().warn("Cannot prepare Alfheim gate for {}", id, ex);
            return message(player, "unavailable");
        }
    }

    private static boolean advance(Crossing crossing, long now) {
        var player = crossing.player;
        var source = crossing.source;
        var skiff = crossing.skiff;
        var server = source.getServer();
        if (server.getPlayerList().getPlayer(player.getUUID()) != player || player.serverLevel() != source || !present(player))
            return true;
        if (skiff != null && (!skiff.canPilot(player) || !skiff.charged()
                || skiff.position().distanceToSqr(crossing.departure) > 1)) {
            message(player, "moved");
            return true;
        }
        long age = now - crossing.started;
        if (server.getLevel(crossing.target.dimension()) != crossing.target
                || crossing.zones.stream().allMatch(zone -> zone.loaded.isCompletedExceptionally())) {
            message(player, "unavailable");
            return true;
        }
        if (skiff != null && age % 4 == 0)
            aperture(source, crossing.departure, skiff.getYRot(), age);
        if (age < (skiff == null ? 1 : GATE_TICKS)) return false;

        boolean timedOut = age >= WAIT_TICKS;
        // Wait for the saved origin before considering fallback. A failed area cannot invalidate the other area.
        for (var zone : crossing.zones) {
            if (!zone.loaded.isDone()) {
                if (!timedOut) return false;
                continue;
            }
            if (zone.loaded.isCompletedExceptionally()) continue;
            Vec3 arrival = landing(crossing, zone.anchor);
            if (arrival != null) {
                transfer(crossing, arrival);
                return true;
            }
        }
        message(player, "unsafe");
        return true;
    }

    private static Vec3 landing(Crossing crossing, BlockPos anchor) {
        var target = crossing.target;
        if (Level.OVERWORLD.equals(target.dimension())) {
            var exact = Vec3.atBottomCenterOf(anchor);
            if (safe(crossing, exact)) return exact;
        }
        for (var column : BlockPos.spiralAround(anchor, 24, Direction.EAST, Direction.SOUTH)) {
            if (target.getChunkSource().getChunkNow(column.getX() >> 4, column.getZ() >> 4) == null) continue;
            int y = target.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
            var feet = Vec3.atBottomCenterOf(column.atY(y));
            if (safe(crossing, feet)) return feet;
        }
        return null;
    }

    private static boolean safe(Crossing crossing, Vec3 point) {
        return crossing.skiff == null ? AlfheimLanding.safe(crossing.target, crossing.player, point)
                : AlfheimLanding.safeSkiff(crossing.target, crossing.player, point);
    }

    private static void transfer(Crossing crossing, Vec3 point) {
        var player = crossing.player;
        var sourceShip = crossing.skiff;
        var target = crossing.target;
        var id = player.getUUID();
        var targetShip = sourceShip == null ? null : sourceShip.stageArrival(target, point);
        if (sourceShip != null && targetShip == null) {
            message(player, "unavailable");
            return;
        }
        CROSSING.add(id);
        try {
            if (sourceShip != null) player.stopRiding();
            player.teleportTo(target, point.x, point.y, point.z, player.getYRot(), player.getXRot());
        } finally {
            CROSSING.remove(id);
            if (player.serverLevel() == target) {
                if (targetShip != null) {
                    sourceShip.discard();
                    player.startRiding(targetShip, true);
                    aperture(target, point, targetShip.getYRot(), GATE_TICKS);
                }
                player.setDeltaMovement(Vec3.ZERO);
                player.fallDistance = 0;
                remember(player, ALFHEIM.equals(target.dimension()) ? crossing.origin : null);
                REJECTED.remove(id);
                gateSound(target, point, SoundEvents.END_PORTAL_SPAWN);
            } else {
                if (targetShip != null) {
                    targetShip.discard();
                    if (player.serverLevel() == crossing.source) player.startRiding(sourceShip, true);
                }
                message(player, "unavailable");
            }
        }
    }

    private static void release(ServerLevel target, List<ChunkPos> tickets, UUID id) {
        tickets.forEach(pos -> target.getChunkSource().removeRegionTicket(ARRIVAL, pos, 3, id));
    }

    private static void aperture(ServerLevel level, Vec3 vessel, float yaw, long age) {
        double angle = Math.toRadians(yaw);
        double scale = Math.min(1, .2 + age / 24.0);
        Vec3 center = vessel.add(-1.35 * Math.sin(angle), 1.65, 1.35 * Math.cos(angle));
        for (int i = 0; i < 32; i++) {
            double t = i * Math.PI / 16 + age * .04;
            double across = 1.85 * scale * Math.cos(t);
            double y = center.y + 1.6 * scale * Math.sin(t);
            level.sendParticles(i % 4 == 0 ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.END_ROD,
                    center.x + across * Math.cos(angle), y, center.z + across * Math.sin(angle), 1, 0, 0, 0, 0);
        }
        level.sendParticles(ParticleTypes.PORTAL, center.x, center.y, center.z, 28, .65, .62, .2, .08);
    }

    private static void gateSound(ServerLevel level, Vec3 point, net.minecraft.sounds.SoundEvent sound) {
        level.playSound(null, point.x, point.y, point.z, sound, SoundSource.NEUTRAL, .75f, .85f);
    }

    static boolean message(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("immersiveastra.alfheim." + key, args), true);
        return false;
    }

    @SubscribeEvent public static void gate(EntityTravelToDimensionEvent event) {
        if (event.getEntity() instanceof AlfheimSkiff) {
            event.setCanceled(true);
        } else if (ALFHEIM.equals(event.getDimension()) && !CROSSING.contains(event.getEntity().getUUID())) {
            event.setCanceled(true);
            if (event.getEntity() instanceof ServerPlayer player) message(player, enabled() ? "ship" : "unavailable");
        }
    }

    @SubscribeEvent public static void changed(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || CROSSING.contains(player.getUUID())) return;
        if (ALFHEIM.equals(event.getTo())) {
            REJECTED.add(player.getUUID());
            remember(player, null);
            message(player, enabled() ? "ship" : "unavailable");
        } else if (ALFHEIM.equals(event.getFrom())) {
            REJECTED.remove(player.getUUID());
            remember(player, null);
        }
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && ALFHEIM.equals(player.level().dimension())
                && origin(player) == null) REJECTED.add(player.getUUID());
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        REJECTED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {

        var server = event.getServer();
        long now = server.overworld().getGameTime();
        var iterator = PENDING.values().iterator();
        while (iterator.hasNext()) {
            var crossing = iterator.next();
            boolean finished = true;
            try {
                finished = advance(crossing, now);
            } catch (RuntimeException ex) {
                LogUtils.getLogger().warn("Alfheim gate failed for {}", crossing.player.getUUID(), ex);
                message(crossing.player, "unavailable");
            }
            if (finished) {
                release(crossing.target, crossing.tickets, crossing.player.getUUID());
                iterator.remove();
            }
        }
        if (now % 40 == 0) for (UUID id : List.copyOf(REJECTED)) {
            var player = server.getPlayerList().getPlayer(id);
            if (player == null || !ALFHEIM.equals(player.level().dimension())) REJECTED.remove(id);
            else if (!PENDING.containsKey(id)) request(player, true);
        }
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("astra").then(Commands.literal("alfheim")
                .then(Commands.literal("return").executes(c -> request(c.getSource().getPlayerOrException(), true) ? 1 : 0))));
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        PENDING.clear();
        CROSSING.clear();
        REJECTED.clear();
    }
}
