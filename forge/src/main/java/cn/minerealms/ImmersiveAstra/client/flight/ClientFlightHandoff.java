package cn.minerealms.ImmersiveAstra.client.flight;

import cn.minerealms.ImmersiveAstra.dimension.FlightRoute;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.dimension.SpaceDimension;
import cn.minerealms.ImmersiveAstra.flight.FlightMath;
import cn.minerealms.ImmersiveAstra.network.FlightNetwork;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import cn.minerealms.ImmersiveAstra.rocket.RocketEvents;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity;
import cn.minerealms.ImmersiveAstra.lunar.SpaceTransit;
import cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/** A prepared destination is adopted through vanilla's normal dimension lifecycle. */
public final class ClientFlightHandoff {
    private static final Map<Long, ClientboundLevelChunkWithLightPacket> chunks = new LinkedHashMap<>();
    private static FlightNetwork.TransferCommit commit;
    private static boolean respawning, awaitingPosition;
    private static int committedAt;
    private static long completedTransfers;
    private static double lastInstallMillis;
    private static double lastRespawnMillis;
    private static long respawnStarted;
    private static long preparedAdoptions;
    private static boolean adoptedPreparedScene;

    private ClientFlightHandoff() {}

    public static long completedTransfers() { return completedTransfers; }
    public static double lastInstallMillis() { return lastInstallMillis; }
    public static double lastRespawnMillis() { return lastRespawnMillis; }
    public static long preparedAdoptions() { return preparedAdoptions; }
    public static boolean hasActiveCommit() {
        return commit != null && ClientFlightState.ticks() - committedAt <= 100;
    }

    static boolean validEnvelope(FlightNetwork.ServerMessage message) {
        return message.radius() == (message.kind()==FlightNetwork.Kind.CARRIER ? 1 : 2) && Double.isFinite(message.sourceY())&&Double.isFinite(message.targetY());
    }

    static boolean sameEnvelope(FlightNetwork.ServerMessage a, FlightNetwork.ServerMessage b) {
        return a.id().equals(b.id()) && a.source().equals(b.source()) && a.target().equals(b.target())
                && a.chunkX() == b.chunkX() && a.chunkZ() == b.chunkZ() && a.radius() == b.radius()
                && a.sourceY()==b.sourceY()&&a.ascending()==b.ascending()&&a.targetY() == b.targetY();
    }

    private static boolean matches(java.util.UUID id, long revision) {
        var prepared = ClientFlightState.preparation();
        return prepared != null && prepared.id().equals(id) && revision == ClientFlightState.revision();
    }

    static void receiveChunk(FlightNetwork.ArrivalChunk message) {
        var prepared = ClientFlightState.preparation();
        if (!matches(message.id(), message.revision()) || commit != null || !validEnvelope(prepared)) return;
        var packet = message.packet();
        if (Math.abs((long) packet.getX() - prepared.chunkX()) > prepared.radius() || Math.abs((long) packet.getZ() - prepared.chunkZ()) > prepared.radius()) return;
        chunks.put(ChunkPos.asLong(packet.getX(), packet.getZ()), packet);
        PreparedFlightScene.enqueue(message);
    }

    static boolean hasAllChunks() { return chunks.size() == 25 && PreparedFlightScene.ready(); }

    static void receiveCommit(FlightNetwork.TransferCommit message) {
        var prepared = ClientFlightState.preparation();
        Player player = Minecraft.getInstance().player;
        if (!matches(message.id(), message.revision()) || player == null
                || (ClientFlightState.carrierView() ? chunks.size()!=9 || message.vehicleEntityId()!=-1 : !ClientFlightState.isArmed() || !hasAllChunks())
                || !prepared.source().equals(player.level().dimension()) || !prepared.target().equals(message.target())
                || !finite(message.playerPosition()) || !finite(message.velocity()) || !Float.isFinite(message.yaw()) || !Float.isFinite(message.pitch())
                || message.vehicleData() == null
                || Math.abs(message.playerPosition().y - prepared.targetY()) > 16 + Math.abs(message.velocity().y) * 2
                || Math.abs((long) Mth.floor(message.playerPosition().x / 16) - prepared.chunkX()) > 1
                || Math.abs((long) Mth.floor(message.playerPosition().z / 16) - prepared.chunkZ()) > 1) return;
        if (message.vehicleEntityId() >= 0 && (!message.vehicleData().hasUUID("UUID")
                || !supportedVehicle(player.getVehicle())
                || !message.vehicleData().getUUID("UUID").equals(player.getVehicle().getUUID()))) return;
        if (message.vehicleEntityId() < 0 && supportedVehicle(player.getVehicle())) return;
        commit = message;
        committedAt = ClientFlightState.ticks();
        ClientFlightState.releaseForTransfer();
    }

    private static boolean finite(Vec3 value) { return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z); }

    public static boolean canDeferRespawn(ClientboundRespawnPacket packet) {
        var prepared = ClientFlightState.preparation();
        Player player = Minecraft.getInstance().player;
        return commit != null && prepared != null && ClientFlightState.ticks() - committedAt <= 100
                && packet.getDimension().equals(commit.target()) && player != null
                && player.level().dimension().equals(prepared.source()) && player.isAlive()
                && (ClientFlightState.carrierView() ? chunks.size()==9 && ClientFlightState.ticks()-committedAt<=40
                    : ClientFlightState.isArmed() && hasAllChunks() && PreparedFlightScene.matchesRespawn(packet));
    }

    public static void adoptedPreparedScene() {
        adoptedPreparedScene = true;
        preparedAdoptions++;
    }

    /** Invoked only after vanilla's packet thread check. */
    public static void beginRespawn(ClientboundRespawnPacket packet) {
        respawnStarted = System.nanoTime();
        respawning = canDeferRespawn(packet);
        adoptedPreparedScene = false;
        if (!respawning) {
            clear();
            ShaderpackBridge.resetContinuity();
        } else {
            var prepared=ClientFlightState.preparation();
            var player = Minecraft.getInstance().player;
            Vec3 offset = player != null && player.getVehicle() instanceof ElevatorCabinEntity cabin
                    ? cabin.handoffTranslation() : new Vec3(0, prepared.targetY()-prepared.sourceY(), 0);
            if (ClientFlightState.carrierView() && player!=null) offset=commit.playerPosition().subtract(player.position());
            ShaderpackBridge.beginFlightHandoff(packet.getDimension(), offset);
        }
    }

    public static boolean suppressReceivingScreen() { return respawning; }

    public static void finishRespawn(ClientPacketListener listener) {
        if (!respawning) return;
        long started = System.nanoTime();
        respawning = false;
        Minecraft client = Minecraft.getInstance();
        var prepared = ClientFlightState.preparation();
        if (client.level == null || client.player == null || commit == null || prepared == null || !client.level.dimension().equals(commit.target())) {
            clear();
            return;
        }
        client.level.getChunkSource().updateViewCenter(prepared.chunkX(), prepared.chunkZ());
        if (!adoptedPreparedScene) {
            for (var packet : chunks.values()) listener.handleLevelChunkWithLight(packet);
        }
        chunks.clear();
        Player player = client.player;
        player.moveTo(commit.playerPosition().x, commit.playerPosition().y, commit.playerPosition().z, commit.yaw(), commit.pitch());
        player.setOldPosAndRot();
        player.setDeltaMovement(commit.velocity());
        if (commit.fallFlying()) player.startFallFlying();
        if (commit.vehicleEntityId() >= 0) {
            Entity loaded = EntityType.loadEntityRecursive(commit.vehicleData().copy(), client.level, entity -> entity);
            if (supportedVehicle(loaded)) {
                loaded.setId(commit.vehicleEntityId());
                loaded.setOldPosAndRot();
                client.level.putNonPlayerEntity(loaded.getId(), loaded);
                reattachVehicle();
            }
        }
        client.setCameraEntity(player);
        ShaderpackBridge.finishFlightHandoff();
        awaitingPosition = true;
        if (ClientFlightState.carrierView()) {
            com.mojang.logging.LogUtils.getLogger().info("ASTRA_CARRIER_HANDOFF installed=9 target={} barrier={} adopted={}",
                    commit.target().location(),FlightPacketBarrier.isRenderFlush(),adoptedPreparedScene);
            if (!adoptedPreparedScene) PreparedFlightScene.dispose();
            ClientFlightState.finishCarrier();
        }
        completedTransfers++;
        lastInstallMillis = (System.nanoTime() - started) / 1_000_000.0;
        lastRespawnMillis = (System.nanoTime() - respawnStarted) / 1_000_000.0;
    }

    public static void afterPositionPacket() {
        Minecraft client = Minecraft.getInstance();
        if (!awaitingPosition || commit == null || client.player == null || client.level == null || !client.level.dimension().equals(commit.target())) return;
        awaitingPosition = false;
        client.player.setDeltaMovement(commit.velocity());
        if (commit.fallFlying()) client.player.startFallFlying();
        client.player.setOldPosAndRot();
        reattachVehicle();
    }

    /** Tracker spawn may replace the provisional rocket before the next rendered frame. */
    public static void reattachVehicle() {
        Minecraft client = Minecraft.getInstance();
        if (commit == null || commit.vehicleEntityId() < 0 || client.level == null || client.player == null
                || !client.level.dimension().equals(commit.target())) return;
        Entity entity = client.level.getEntity(commit.vehicleEntityId());
        if (!supportedVehicle(entity) || !entity.getUUID().equals(commit.vehicleData().getUUID("UUID"))) return;
        if (client.player.getVehicle() == entity) return;
        if (entity instanceof RocketEntity rocket) rocket.initializeClientHandoff(commit.vehicleData().getCompound("Mission"));
        Runnable mount = () -> client.player.startRiding(entity, true);
        if (client.player.getVehicle() instanceof RocketEntity old) RocketEvents.withAuthorizedDismount(old, mount);
        else SpaceTransit.authorized(mount);
        entity.positionRider(client.player);
        client.player.setOldPosAndRot();
    }

    private static boolean supportedVehicle(Entity entity) {
        return entity instanceof RocketEntity || entity instanceof ElevatorCabinEntity;
    }

    static void tick() {
        FlightPacketBarrier.pollTimeout();
        if (commit != null && ClientFlightState.ticks() - committedAt > 100) clear();
        reattachVehicle();
    }

    static void clear() {
        FlightPacketBarrier.flushBeforeReset();
        PreparedFlightScene.dispose();
        ShaderpackBridge.abortFlightHandoff();
        chunks.clear(); commit = null; respawning = awaitingPosition = adoptedPreparedScene = false;
    }
}
