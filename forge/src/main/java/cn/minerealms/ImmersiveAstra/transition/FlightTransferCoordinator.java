package cn.minerealms.ImmersiveAstra.transition;

import cn.minerealms.ImmersiveAstra.dimension.EntityGravityState;
import cn.minerealms.ImmersiveAstra.Config;
import cn.minerealms.ImmersiveAstra.dimension.FlightRoute;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.dimension.SpaceDimension;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity;
import cn.minerealms.ImmersiveAstra.lunar.SpaceTransit;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import cn.minerealms.ImmersiveAstra.rocket.RocketEvents;
import cn.minerealms.ImmersiveAstra.flight.FlightMath;
import cn.minerealms.ImmersiveAstra.flight.AscentProfile;
import cn.minerealms.ImmersiveAstra.flight.FlightPhase;
import cn.minerealms.ImmersiveAstra.network.FlightNetwork;
import cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.nbt.CompoundTag;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class FlightTransferCoordinator {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int RADIUS = 2;
    private static final int MAX_SESSIONS = 8;
    private static final int PREPARE_TIMEOUT = 1200;
    private static final int CONFIRM_TIMEOUT = 100;
    private static final int CHUNKS_PER_TICK = 4;
    private static final double PREPARE_DISTANCE = 512;
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final Map<UUID, Long> RETRY_AFTER = new HashMap<>();
    private static final Map<UUID, Long> ARRIVAL_GRACE = new HashMap<>();
    private static long revision;
    private static long nextSequence;
    private static long configLoadRevision = -1;
    private static boolean configurationDirty = true;
    private static boolean enabled;
    private static double threshold = AscentProfile.DEFAULT_TRANSITION_ALTITUDE;

    private FlightTransferCoordinator() {}

    public static void configure(MinecraftServer server, boolean newEnabled, double newThreshold) {
        if (!configurationDirty && configLoadRevision == Config.loadRevision
                && revision != 0 && enabled == newEnabled && threshold == newThreshold) return;
        reset("configuration changed");
        enabled = newEnabled;
        threshold = newThreshold;
        revision++;
        configLoadRevision = Config.loadRevision;
        configurationDirty = false;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) sendConfig(player);
    }

    /** SpaceTransit moves the real craft after its riders. Queue the already ticketed
     * arrival neighbourhood first, followed by a one-shot commit, then vanilla respawn.
     * Do not send a provisional vehicle with a stale entity ID. */
    private record Preview(UUID id, ResourceKey<Level> source, ResourceKey<Level> target,
                           ChunkPos center, double y, long config, long expires) {}
    private static final Map<UUID, Preview> VIEWS = new HashMap<>();

    public static boolean prepareCarrierView(ServerPlayer player, ServerLevel destination, Vec3 arrival) {
        if (player instanceof net.minecraftforge.common.util.FakePlayer || player.level()==destination
                || !player.isAlive() || player.connection==null || SESSIONS.containsKey(player.getUUID())) return false;
        var center = new ChunkPos(BlockPos.containing(arrival));
        var existing=VIEWS.get(player.getUUID());
        if (existing!=null && existing.source.equals(player.level().dimension()) && existing.target.equals(destination.dimension())
                && existing.config==revision && existing.center.equals(center) && Math.abs(existing.y-arrival.y)<12
                && existing.expires > player.server.getTickCount()) return true;
        var window = new java.util.ArrayList<net.minecraft.world.level.chunk.LevelChunk>(9);
        for (int dx=-1;dx<=1;dx++) for (int dz=-1;dz<=1;dz++) {
            var chunk = destination.getChunkSource().getChunkNow(center.x+dx, center.z+dz);
            if (chunk==null || !chunk.isLightCorrect()) return false;
            window.add(chunk);
        }
        UUID id=UUID.randomUUID();
        FlightNetwork.send(player,new FlightNetwork.ServerMessage(FlightNetwork.Kind.CARRIER,id,
                ++nextSequence,revision,enabled,threshold,player.level().dimension(),destination.dimension(),
                center.x,center.z,1,player.getY(),player.getY()>arrival.y,arrival.y,altitude(player),-1,"carrier"));
        FlightNetwork.sendScene(player, new FlightNetwork.SceneDescription(id, revision,
                new ClientboundRespawnPacket(destination.dimensionTypeId(), destination.dimension(),
                        BiomeManager.obfuscateSeed(destination.getSeed()), player.gameMode.getGameModeForPlayer(),
                        player.gameMode.getPreviousGameModeForPlayer(), destination.isDebug(), destination.isFlat(),
                        ClientboundRespawnPacket.KEEP_ALL_DATA, player.getLastDeathLocation(), player.getPortalCooldown())));
        for (var chunk:window) FlightNetwork.sendArrival(player,new FlightNetwork.ArrivalChunk(id,revision,
                new net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket(chunk,destination.getLightEngine(),null,null)));
        VIEWS.put(player.getUUID(),new Preview(id,player.level().dimension(),destination.dimension(),center,
                arrival.y,revision,player.server.getTickCount()+300));
        return true;
    }

    public static boolean stageCarrierView(ServerPlayer player, ServerLevel destination, Vec3 arrival) {
        if (!prepareCarrierView(player,destination,arrival)) return false;
        UUID id=VIEWS.remove(player.getUUID()).id;
        FlightNetwork.sendCommit(player,new FlightNetwork.TransferCommit(id,revision,destination.dimension(),
                arrival,Vec3.ZERO,player.getYRot(),player.getXRot(),false,-1,new CompoundTag()));
        return true;
    }

    public static void sendConfig(ServerPlayer player) {
        send(player, FlightNetwork.Kind.CONFIG, null, "server configuration");
    }

    public static void tick(MinecraftServer server) {
        if (!VIEWS.isEmpty()) VIEWS.entrySet().removeIf(entry -> entry.getValue().expires<=server.getTickCount()
                || server.getPlayerList().getPlayer(entry.getKey())==null);
        configure(server, enabled, threshold);
        long now = server.getTickCount();
        int chunkBudget = CHUNKS_PER_TICK;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Session session = SESSIONS.get(player.getUUID());
            if (session != null) {
                if (!enabled || !player.isAlive() || player.isRemoved()) {
                    abort(player.getUUID(), "flight cancelled", now);
                } else if (player.level().dimension().equals(session.target)) {
                    restoreGravity(session);
                    if (!session.crossed) {
                        session.crossed = true;
                        session.crossedTick = now;
                        ARRIVAL_GRACE.put(player.getUUID(), now + 20);
                        LOGGER.info("Flight transfer crossed id={} player={} H={} velocity={}", session.id,
                                player.getGameProfile().getName(), altitude(player), flightEntity(player).getDeltaMovement());
                    }
                    if (session.confirmed || now - session.crossedTick > CONFIRM_TIMEOUT) {
                        complete(session, session.confirmed ? "confirmed" : "recovered at authoritative destination");
                    } else if (now % 10 == 0) {
                        send(player, FlightNetwork.Kind.CONFIRM, session, "confirm destination");
                    }
                } else if (!eligible(player, true)) {
                    abort(player.getUUID(), "flight cancelled", now);
                } else if (!player.level().dimension().equals(session.source)) {
                    abort(player.getUUID(), "dimension changed externally", now);
                } else if (now - session.started > PREPARE_TIMEOUT) {
                    abort(player.getUUID(), "preparation timeout", now);
                } else if (!insideEnvelope(player, session)) {
                    abort(player.getUUID(), "arrival region changed", now - 35);
                } else if (distanceToBoundary(player) > Math.max(session.prepareDistance, preparationDistance(player)) + 64) {
                    abort(player.getUUID(), "left flight boundary", now);
                } else {
                    chunkBudget -= session.loader.sendAvailable(player, revision, Math.min(2, chunkBudget));
                    boolean ready = session.clientReady && session.loader.sentAll() && destinationLoaded(server, session);
                    if (ready != session.armed) {
                        session.armed = ready;
                        send(player, ready ? FlightNetwork.Kind.ARMED : FlightNetwork.Kind.PREPARE, session,
                                ready ? "server and client ready" : "waiting for destination");
                    }
                    if (session.armed) {
                        if (session.holding) {
                            Vec3 velocity = session.heldVelocity;
                            restoreGravity(session);
                            Entity subject = flightEntity(player);
                            subject.setDeltaMovement(velocity);
                            subject.hurtMarked = true;
                            player.connection.send(new ClientboundSetEntityMotionPacket(subject));
                        }
                        // Crew members prepare independent client views. Only ElevatorTrips moves the shared cabin.
                        if (!groupCabin(player) && (distanceToBoundary(player) <= 0 || session.emergency)) transfer(session, now);
                    } else holdBeforeBoundary(player, session);
                }
            } else if (enabled && eligible(player, true) && (approachingBoundary(player) || belowReturnBoundary(player))
                    && (distanceToBoundary(player) >= -8 || belowReturnBoundary(player))
                    && distanceToBoundary(player) <= preparationDistance(player)
                    && now >= RETRY_AFTER.getOrDefault(player.getUUID(), 0L)
                    && now >= ARRIVAL_GRACE.getOrDefault(player.getUUID(), 0L)) {
                if (SESSIONS.size() < MAX_SESSIONS) begin(player, now);
                else preventUnpreparedCrossing(player);
            }
            if (enabled && eligible(player) && (approachingBoundary(player) || belowReturnBoundary(player))
                    && now >= ARRIVAL_GRACE.getOrDefault(player.getUUID(), 0L)
                    && SESSIONS.get(player.getUUID()) == null) {
                preventUnpreparedCrossing(player);
            }
            if (now % 5 == 0) send(player, FlightNetwork.Kind.SNAPSHOT, SESSIONS.get(player.getUUID()), status(player));
        }
    }

    private static void begin(ServerPlayer player, long now) {
        if (!IntegrationService.ready(player)) return;
        ResourceKey<Level> source = player.level().dimension();
        FlightRoute route = route(player);
        if (route == null || !route.source().equals(source)) return;
        ResourceKey<Level> target = route.target();
        ServerLevel destination = player.getServer().getLevel(target);
        if (destination == null) return;
        Session session = new Session(player, route, destination, now, ++nextSequence);
        SESSIONS.put(player.getUUID(), session);
        if (player.getVehicle() instanceof ElevatorCabinEntity car)
            LOGGER.info("Elevator context started at y={} remaining={} countdown={}", player.getY(), distanceToBoundary(player),car.countdown());
        send(player, FlightNetwork.Kind.PREPARE, session, "waiting for destination");
        FlightNetwork.sendScene(player, new FlightNetwork.SceneDescription(session.id, revision,
                new ClientboundRespawnPacket(destination.dimensionTypeId(), destination.dimension(),
                        BiomeManager.obfuscateSeed(destination.getSeed()), player.gameMode.getGameModeForPlayer(),
                        player.gameMode.getPreviousGameModeForPlayer(), destination.isDebug(), destination.isFlat(),
                        ClientboundRespawnPacket.KEEP_ALL_DATA, player.getLastDeathLocation(), player.getPortalCooldown())));
        LOGGER.info("Flight transfer preparing id={} seq={} player={} target={} chunks={}", session.id,
                session.sequence, player.getGameProfile().getName(), target.location(), session.loader.chunkCount());
        holdBeforeBoundary(player, session);
    }

    public static void onReply(ServerPlayer player, FlightNetwork.ClientReply reply) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null || !session.id.equals(reply.id()) || reply.revision() != revision
                || reply.sequence() < 1 || reply.sequence() > FlightNetwork.MAX_REPLY_SEQUENCE
                || reply.sequence() <= session.lastReplySequence
                || reply.sequence() - session.lastReplySequence > 64 || !enabled) return;
        long now = player.getServer().getTickCount();
        if (session.replyTick != now) {
            session.replyTick = now;
            session.repliesThisTick = 0;
        }
        // Consume ordered replies even when throttled so a network burst cannot stall the next reply.
        session.lastReplySequence = reply.sequence();
        if (session.repliesThisTick >= 2) return;
        session.repliesThisTick++;
        session.clientDetail = reply.detail();
        if (reply.confirmed()) {
            if (player.level().dimension().equals(session.target)) session.confirmed = true;
            return;
        }
        if (!player.level().dimension().equals(session.source) || !eligible(player, true) || !insideEnvelope(player, session)) return;
        session.clientReady = reply.ready() && session.loader.sentAll();
        LOGGER.info("Flight transfer readiness id={} ready={} detail={}", session.id, reply.ready(), reply.detail());
    }

    public static boolean canCross(ServerPlayer player, ResourceKey<Level> destination) {
        Session session = SESSIONS.get(player.getUUID());
        return enabled && IntegrationService.ready(player) && eligible(player) && session != null
                && session.armed && session.clientReady && session.source.equals(player.level().dimension())
                && session.target.equals(destination) && insideEnvelope(player, session)
                && destinationLoaded(player.getServer(), session);
    }

    private static void transfer(Session session, long now) {
        ServerPlayer player = session.player;
        ServerLevel destination = player.getServer().getLevel(session.target);
        if (destination == null || !canCross(player, session.target)) return;
        restoreGravity(session);
        Entity subject = flightEntity(player);
        if (subject != player && !(subject instanceof RocketEntity) && !(subject instanceof ElevatorCabinEntity)) {
            abort(player.getUUID(), "unsupported flight vehicle", now);
            return;
        }
        ServerLevel sourceLevel = player.serverLevel();
        Vec3 velocity = subject.getDeltaMovement();
        Vec3 sourcePosition = subject.position();
        var cabin = subject instanceof ElevatorCabinEntity elevator ? elevator : null;
        Vec3 offset = cabin != null ? cabin.handoffTranslation()
                : new Vec3(0, session.route.offset(), 0);
        float rotation = cabin == null ? 0 : cabin.handoffRotation();
        Vec3 arrival = sourcePosition.add(offset).add(player.position().subtract(sourcePosition)
                .yRot((float) Math.toRadians(rotation)));
        float arrivalYaw = player.getYRot() - rotation;
        Entity original = subject == player ? null : subject;
        var guests = original instanceof RocketEntity ? original.getPassengers().stream()
                .filter(rider -> rider != player && rider instanceof ServerPlayer)
                .map(ServerPlayer.class::cast).toList() : java.util.List.<ServerPlayer>of();
        Entity staged = null;
        CompoundTag vehicleData = new CompoundTag();
        if (original != null) {
            staged = original.getType().create(destination);
            if (staged == null) {
                abort(player.getUUID(), "vehicle creation failed", now);
                return;
            }
            staged.restoreFrom(original);
            var pose = sourcePosition.add(offset);
            staged.moveTo(pose.x, pose.y, pose.z, original.getYRot() + rotation, original.getXRot());
            staged.setDeltaMovement(velocity);
            staged.setOldPosAndRot();
            if (staged instanceof RocketEntity rocket) rocket.afterTransfer();
            staged.save(vehicleData);
        }
        FlightNetwork.sendCommit(player, new FlightNetwork.TransferCommit(session.id, revision, session.target,
                arrival, velocity, arrivalYaw, player.getXRot(), session.wasGliding,
                staged == null ? -1 : staged.getId(), vehicleData));
        try {
            if (original != null) {
                if (original instanceof RocketEntity rocket) RocketEvents.withAuthorizedDismount(rocket, rocket::ejectPassengers);
                else SpaceTransit.authorized(player::stopRiding);
                Entity moved = original.changeDimension(destination, new FlightTeleporter(staged.position(), velocity,
                        staged.getYRot(), staged.getXRot(), staged));
                if (moved != staged) {
                    player.startRiding(original, true);
                    for (var guest : guests) guest.startRiding(original, true);
                    abort(player.getUUID(), "vehicle travel denied", now);
                    return;
                }
            }
            player.changeDimension(destination, new FlightTeleporter(arrival, velocity,
                    arrivalYaw, player.getXRot(), null));
        } catch (RuntimeException exception) {
            LOGGER.error("Flight transfer failed id={} source={} target={}", session.id,
                    session.source.location(), session.target.location(), exception);
        }
        if (!player.level().dimension().equals(session.target)) {
            // Compensate a player travel veto without losing the spacecraft or firing another travel event.
            if (original != null && original.isRemoved() && staged != null) {
                Entity restored = original.getType().create(sourceLevel);
                if (restored != null) {
                    restored.restoreFrom(original);
                    restored.moveTo(sourcePosition.x, sourcePosition.y, sourcePosition.z, original.getYRot(), original.getXRot());
                    restored.setDeltaMovement(velocity);
                    if (restored instanceof RocketEntity rocket) rocket.afterTransfer();
                    staged.discard();
                    if (sourceLevel.addFreshEntity(restored)) {
                        player.startRiding(restored, true);
                        for (var guest : guests) guest.startRiding(restored, true);
                    }
                    else LOGGER.error("Could not restore spacecraft {} after rejected flight transfer", session.vehicleId);
                }
            }
            abort(player.getUUID(), "player travel denied", now);
            return;
        }
        if (staged != null) {
            if (!player.startRiding(staged, true)) {
                LOGGER.error("Could not remount pilot {} on spacecraft {}", player.getUUID(), staged.getUUID());
            }
            if (staged instanceof RocketEntity rocket) {
                rocket.afterTransfer();
                for (var guest : guests) {
                    guest.teleportTo(destination, rocket.getX(), rocket.getY(), rocket.getZ(), guest.getYRot() - rotation, guest.getXRot());
                    guest.startRiding(rocket, true);
                    guest.fallDistance = 0;
                    ARRIVAL_GRACE.put(guest.getUUID(), now + 20);
                }
            }
            staged.setDeltaMovement(velocity);
            player.connection.send(staged.getAddEntityPacket());
            var values = staged.getEntityData().getNonDefaultValues();
            if (values != null) player.connection.send(new ClientboundSetEntityDataPacket(staged.getId(), values));
            player.connection.send(new ClientboundSetEntityMotionPacket(staged));
            player.connection.send(new ClientboundSetPassengersPacket(staged));
        }
        player.setDeltaMovement(velocity);
        player.fallDistance = 0;
        player.setOnGround(false);
        if (session.wasGliding) player.startFallFlying();
        player.connection.send(new ClientboundSetEntityMotionPacket(player));
        session.crossed = true;
        session.crossedTick = now;
        ARRIVAL_GRACE.put(player.getUUID(), now + 20);
        send(player, FlightNetwork.Kind.CONFIRM, session, "confirm destination");
        LOGGER.info("Independent flight crossed id={} player={} target={} vehicle={} H={} velocity={}", session.id,
                player.getGameProfile().getName(), session.target.location(), session.vehicleId, altitude(player), velocity);
    }

    private static boolean eligible(ServerPlayer player) {
        return eligible(player, false);
    }

    private static boolean eligible(ServerPlayer player, boolean preparing) {
        if (!player.isAlive() || player.isRemoved() || player.isSpectator()) return false;
        FlightRoute route = route(player);
        if (route == null) return false;
        // Each leg has its own directed route. The return leg starts, not ends, in orbit.
        boolean returning = !route.ascending() && player.level().dimension().equals(route.source());
        if (player.getVehicle() instanceof FlightVehicle vehicle) {
            return (vehicle instanceof ElevatorCabinEntity || Config.rocketSpaceFlight || returning)
                    && vehicle.isPrimaryCraft() && (preparing ? vehicle.canPrepareBoundary() : vehicle.canCrossBoundary())
                    && (vehicle instanceof RocketEntity ship ? player.getUUID().equals(ship.driverId())
                        : vehicle instanceof ElevatorCabinEntity || player.getVehicle().getFirstPassenger() == player);
        }
        return !player.isPassenger() && (route.legacy() && returning
                || Config.debugElytraSpaceFlight && player.isFallFlying()
                && player.level().dimension().equals(route.source()));
    }

    private static FlightRoute route(ServerPlayer player) {
        Session active=SESSIONS.get(player.getUUID());
        if(active!=null)return active.route;
        if (player.getVehicle() instanceof ElevatorCabinEntity cabin) return cabin.handoffRoute();
        return PlanetRegistry.route(player.level().dimension(),requestedTarget(player));
    }

    private static ResourceKey<Level> requestedTarget(ServerPlayer player) {
        Entity subject = flightEntity(player);
        return subject instanceof RocketEntity rocket ? rocket.destinationOverride() : null;
    }

    private static Entity flightEntity(ServerPlayer player) {
        return player.getVehicle() instanceof FlightVehicle ? player.getVehicle() : player;
    }

    private static Entity sessionEntity(Session session) {
        if (session.vehicleId == null) return session.player;
        Entity subject = flightEntity(session.player);
        if (subject.getUUID().equals(session.vehicleId)) return subject;
        for (ServerLevel level : session.player.getServer().getAllLevels()) {
            Entity candidate = level.getEntity(session.vehicleId);
            if (candidate instanceof FlightVehicle vehicle && vehicle.flightId().equals(session.flightId)) return candidate;
        }
        return null;
    }

    private static boolean insideEnvelope(ServerPlayer player, Session session) {
        ChunkPos expected = arrivalChunk(player);
        return Math.abs(expected.x - session.loader.center.x) < RADIUS
                && Math.abs(expected.z - session.loader.center.z) < RADIUS
                && (session.vehicleId == null ? !player.isPassenger()
                : player.getVehicle() instanceof FlightVehicle vehicle && vehicle.flightId().equals(session.flightId)
                    && player.getVehicle().getUUID().equals(session.vehicleId));
    }

    private static ChunkPos arrivalChunk(ServerPlayer player) {
        return player.getVehicle() instanceof ElevatorCabinEntity cabin
                ? new ChunkPos(BlockPos.containing(player.position().add(cabin.handoffTranslation())))
                : player.chunkPosition();
    }

    private static boolean destinationLoaded(MinecraftServer server, Session session) {
        return server.getLevel(session.target) != null && session.loader.loaded();
    }

    private static double distanceToBoundary(ServerPlayer player) {
        FlightRoute route = route(player);
        if (route == null) return Double.POSITIVE_INFINITY;
        ResourceKey<Level> dimension = player.level().dimension();
        double eye = player.getEyeY();
        if (dimension.equals(route.source())) {
            return route.ascending()
                    ? route.sourceBoundaryY() - eye
                    : eye - route.sourceBoundaryY();
        }
        if (dimension.equals(route.target())) return eye - route.targetBoundaryY();
        return Double.POSITIVE_INFINITY;
    }

    private static boolean belowReturnBoundary(ServerPlayer player) {
        FlightRoute route = route(player);
        return route != null && player.level().dimension().equals(route.source())
                && !route.ascending() && player.getEyeY() < route.sourceBoundaryY();
    }

    private static boolean approachingBoundary(ServerPlayer player) {
        if (player.getVehicle() instanceof ElevatorCabinEntity car && car.preparingDescent()) return true;
        FlightRoute route = route(player);
        if (route == null) return false;
        double sign = route.ascending() ? 1 : -1;
        return flightEntity(player).getDeltaMovement().y * sign > 0.05;
    }

    private static double preparationDistance(ServerPlayer player) {
        if (player.getVehicle() instanceof ElevatorCabinEntity) return ElevatorCabinEntity.PREPARE_BLOCKS;
        FlightRoute route = route(player);
        double speed = Math.max(0, flightEntity(player).getDeltaMovement().y * (route != null && !route.ascending() ? -1 : 1));
        return Math.min(2048, Math.max(PREPARE_DISTANCE, speed * speed / .3 + speed * 46));
    }

    private static boolean groupCabin(ServerPlayer player) {
        return player.getVehicle() instanceof ElevatorCabinEntity cabin && cabin.getPassengers().size()>1;
    }

    public static boolean crewReady(java.util.List<ServerPlayer> crew, ElevatorCabinEntity car, ServerLevel target) {
        if (target==null || crew.size()<2 || crew.size()!=car.getPassengers().size())return false;
        for(var player:crew){
            Session session=SESSIONS.get(player.getUUID());
            if(player.getVehicle()!=car || session==null || !car.getUUID().equals(session.vehicleId)
                    || !canCross(player,target.dimension()))return false;
        }
        return true;
    }

    /** Called only after all seats passed collision checks and the destination accepted the new car. */
    public static void commitCabinSeat(ServerPlayer player, ElevatorCabinEntity next, Vec3 seat, float yaw) {
        Session session=SESSIONS.get(player.getUUID());
        var vehicle=new CompoundTag();
        next.save(vehicle);
        FlightNetwork.sendCommit(player,new FlightNetwork.TransferCommit(session.id, revision, session.target,
                seat, next.getDeltaMovement(), yaw, player.getXRot(), false, next.getId(), vehicle));
    }

    private static void holdBeforeBoundary(ServerPlayer player, Session session) {
        if(groupCabin(player))return;
        double sign = session.route.ascending() ? 1 : -1;
        Entity subject = flightEntity(player);
        double towardSpeed = Math.max(0, subject.getDeltaMovement().y * sign);
        if (!session.holding && towardSpeed > 0.05) session.heldVelocity = subject.getDeltaMovement();
        // Cable cars follow their own eased path. Applying free-flight braking here freezes
        // the car hundreds of blocks before the seam, consuming the handoff timeout.
        double brakingDistance = subject instanceof ElevatorCabinEntity ? Math.max(12, towardSpeed * 2)
                : Math.max(12, towardSpeed * towardSpeed / 0.3 + towardSpeed * 6);
        if (session.holding || distanceToBoundary(player) <= brakingDistance) {
            if (!session.holding) {
                session.oldNoGravity = EntityGravityState.explicitNoGravity(subject);
                session.holding = true;
                double boundary = session.route.sourceBoundaryY();
                double safeY = boundary - sign * 12 - player.getEyeHeight();
                if (subject instanceof FlightVehicle vehicle) {
                    if (!(vehicle instanceof ElevatorCabinEntity))
                        subject.setPos(subject.getX(), subject.getY() + safeY - player.getY(), subject.getZ());
                    vehicle.setTransferHeld(true);
                } else player.connection.teleport(player.getX(), safeY, player.getZ(), player.getYRot(), player.getXRot());
                if (session.wasGliding) player.startFallFlying();
            }
            subject.setNoGravity(true);
            subject.setDeltaMovement(Vec3.ZERO);
            subject.hurtMarked = true;
            player.connection.send(new ClientboundSetEntityMotionPacket(subject));
            player.fallDistance = 0;
        }
    }

    private static void preventUnpreparedCrossing(ServerPlayer player) {
        if(groupCabin(player))return;
        if (distanceToBoundary(player) > 12) return;
        FlightRoute route = route(player);
        if (route == null) return;
        boolean ascending = route.ascending();
        double boundary = route.sourceBoundaryY();
        double safeY = (ascending ? boundary - 16 : boundary + 16) - player.getEyeHeight();
        Entity subject = flightEntity(player);
        if (subject instanceof ElevatorCabinEntity cabin) cabin.setTransferHeld(true);
        else if (subject instanceof FlightVehicle) subject.setPos(subject.getX(), subject.getY() + safeY - player.getY(), subject.getZ());
        else player.connection.teleport(player.getX(), safeY, player.getZ(), player.getYRot(), player.getXRot());
        if (!(subject instanceof ElevatorCabinEntity)) subject.setDeltaMovement(new Vec3(0, ascending ? -0.1 : 0.1, 0));
        subject.hurtMarked = true;
    }

    private static void restoreGravity(Session session) {
        if (session.holding) {
            Entity subject = sessionEntity(session);
            if (subject != null) {
                subject.setNoGravity(session.oldNoGravity);
                if (subject instanceof FlightVehicle vehicle) vehicle.setTransferHeld(false);
            }
            session.holding = false;
        }
    }

    public static void abort(UUID playerId, String reason, long now) {
        Session session = SESSIONS.remove(playerId);
        if (session == null) return;
        restoreGravity(session);
        session.loader.close();
        RETRY_AFTER.put(playerId, now + 40);
        if (!session.player.hasDisconnected()) send(session.player, FlightNetwork.Kind.ABORT, session, reason);
        LOGGER.info("Flight transfer aborted id={} reason={}", session.id, reason);
    }

    public static void logout(ServerPlayer player) {
        abort(player.getUUID(), "logout", 0);
        RETRY_AFTER.remove(player.getUUID());
        ARRIVAL_GRACE.remove(player.getUUID());
    }

    private static void complete(Session session, String reason) {
        SESSIONS.remove(session.player.getUUID());
        restoreGravity(session);
        session.loader.close();
        send(session.player, FlightNetwork.Kind.CONFIRM, session, reason);
        LOGGER.info("Flight transfer complete id={} result={}", session.id, reason);
    }

    public static void reset(String reason) {
        for (UUID playerId : java.util.Set.copyOf(SESSIONS.keySet())) abort(playerId, reason, 0);
        RETRY_AFTER.clear();
        ARRIVAL_GRACE.clear();
        configurationDirty = true;
    }

    public static int leaseCount() { return SESSIONS.size(); }

    public static String status(ServerPlayer player) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null) return "IDLE; sessions=" + SESSIONS.size();
        return (session.crossed ? "CROSSING" : session.armed ? "READY" : session.holding ? "HOLDING" : "PREPARING")
                + "; id=" + session.id + "; client=" + session.clientDetail;
    }

    public static double altitude(ServerPlayer player) {
        FlightRoute route = route(player);
        if (route != null && route.legacy()) {
            return FlightMath.altitude(player.getY(),
                    player.level().dimension().equals(SpaceDimension.SPACE_DIMENSION), threshold);
        }
        if (route == null) return player.getY();
        ResourceKey<Level> dimension = player.level().dimension();
        if (dimension.equals(route.source())) return player.getY();
        if (dimension.equals(route.target())) {
            return player.getY() - route.targetBoundaryY() + route.sourceBoundaryY();
        }
        return player.getY();
    }

    private static void send(ServerPlayer player, FlightNetwork.Kind kind, Session session, String detail) {
        FlightRoute route = route(player);
        boolean space = route == null || route.legacy()
                ? player.level().dimension().equals(SpaceDimension.SPACE_DIMENSION)
                : player.level().dimension().equals(route.target());
        FlightPhase phase = FlightMath.phase(altitude(player), flightEntity(player).getDeltaMovement().y,
                space, player.isFallFlying() || player.getVehicle() instanceof FlightVehicle, threshold);
        FlightNetwork.send(player, new FlightNetwork.ServerMessage(kind,
                session == null ? FlightNetwork.NONE : session.id, session == null ? ++nextSequence : session.sequence,
                revision, enabled, threshold, session == null ? player.level().dimension() : session.source,
                session == null ? player.level().dimension() : session.target,
                session == null ? player.chunkPosition().x : session.loader.center.x,
                session == null ? player.chunkPosition().z : session.loader.center.z, RADIUS,
                session == null ? player.getY() : session.route.sourceBoundaryY(),
                session == null || session.route.ascending(),
                session == null ? player.getY() : session.route.targetBoundaryY(),
                altitude(player), phase.ordinal(), detail.length() > 256 ? detail.substring(0, 256) : detail));
    }

    private static final class Session {
        final UUID id = UUID.randomUUID();
        final ServerPlayer player;
        final FlightRoute route;
        final ResourceKey<Level> source;
        final ResourceKey<Level> target;
        final ArrivalChunkLease loader;
        final long started;
        final double prepareDistance;
        final long sequence;
        final boolean wasGliding;
        final UUID vehicleId;
        final UUID flightId;
        final boolean emergency;
        long lastReplySequence;
        long replyTick = -1;
        int repliesThisTick;
        long crossedTick;
        boolean clientReady;
        boolean armed;
        boolean crossed;
        boolean confirmed;
        boolean holding;
        boolean oldNoGravity;
        Vec3 heldVelocity = Vec3.ZERO;
        String clientDetail = "awaiting client";

        Session(ServerPlayer player, FlightRoute route, ServerLevel destination, long started, long sequence) {
            this.player = player;
            this.route = route;
            this.source = route.source();
            this.target = route.target();
            this.loader = new ArrivalChunkLease(destination, arrivalChunk(player), RADIUS, id);
            this.started = started;
            this.prepareDistance = preparationDistance(player);
            this.sequence = sequence;
            this.wasGliding = player.isFallFlying();
            this.emergency = belowReturnBoundary(player) && distanceToBoundary(player) < -8;
            Entity subject = flightEntity(player);
            this.vehicleId = subject == player ? null : subject.getUUID();
            this.flightId = subject instanceof FlightVehicle vehicle ? vehicle.flightId() : null;
        }
    }
}
