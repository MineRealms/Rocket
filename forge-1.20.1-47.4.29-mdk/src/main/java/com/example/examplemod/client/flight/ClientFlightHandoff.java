package com.example.examplemod.client.flight;

import com.example.examplemod.dimension.SpaceDimension;
import com.example.examplemod.flight.FlightMath;
import com.example.examplemod.network.FlightNetwork;
import com.example.examplemod.rocket.RocketEntity;
import com.example.examplemod.rocket.RocketEvents;
import com.example.examplemod.client.render.ShaderpackBridge;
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
    private static long preparedAdoptions;
    private static boolean adoptedPreparedScene;

    private ClientFlightHandoff() {}

    public static long completedTransfers() { return completedTransfers; }
    public static double lastInstallMillis() { return lastInstallMillis; }
    public static long preparedAdoptions() { return preparedAdoptions; }
    public static boolean hasActiveCommit() {
        return commit != null && ClientFlightState.ticks() - committedAt <= 100;
    }

    static boolean validEnvelope(FlightNetwork.ServerMessage message) {
        return message.radius() == 2 && Double.isFinite(message.targetY())
                && ((message.source().equals(Level.OVERWORLD) && message.target().equals(SpaceDimension.SPACE_DIMENSION)
                    && Math.abs(message.targetY() - FlightMath.SPACE_ENTRY_HEIGHT) < 4)
                || (message.source().equals(SpaceDimension.SPACE_DIMENSION) && message.target().equals(Level.OVERWORLD)
                    && Math.abs(message.targetY() - ClientFlightState.transitionAltitude()) < 4));
    }

    static boolean sameEnvelope(FlightNetwork.ServerMessage a, FlightNetwork.ServerMessage b) {
        return a.id().equals(b.id()) && a.source().equals(b.source()) && a.target().equals(b.target())
                && a.chunkX() == b.chunkX() && a.chunkZ() == b.chunkZ() && a.radius() == b.radius() && a.targetY() == b.targetY();
    }

    private static boolean matches(java.util.UUID id, long revision) {
        var prepared = ClientFlightState.preparation();
        return prepared != null && prepared.id().equals(id) && revision == ClientFlightState.revision();
    }

    static void receiveChunk(FlightNetwork.ArrivalChunk message) {
        var prepared = ClientFlightState.preparation();
        if (!matches(message.id(), message.revision()) || commit != null || !validEnvelope(prepared)) return;
        var packet = message.packet();
        if (Math.abs((long) packet.getX() - prepared.chunkX()) > 2 || Math.abs((long) packet.getZ() - prepared.chunkZ()) > 2) return;
        chunks.put(ChunkPos.asLong(packet.getX(), packet.getZ()), packet);
        PreparedFlightScene.enqueue(message);
    }

    static boolean hasAllChunks() { return chunks.size() == 25 && PreparedFlightScene.ready(); }

    static void receiveCommit(FlightNetwork.TransferCommit message) {
        var prepared = ClientFlightState.preparation();
        Player player = Minecraft.getInstance().player;
        if (!matches(message.id(), message.revision()) || !ClientFlightState.isArmed() || !hasAllChunks() || player == null
                || !prepared.source().equals(player.level().dimension()) || !prepared.target().equals(message.target())
                || !finite(message.playerPosition()) || !finite(message.velocity()) || !Float.isFinite(message.yaw()) || !Float.isFinite(message.pitch())
                || message.vehicleData() == null
                || Math.abs(message.playerPosition().y - prepared.targetY()) > 16 + Math.abs(message.velocity().y) * 2
                || Math.abs((long) Mth.floor(message.playerPosition().x / 16) - prepared.chunkX()) > 1
                || Math.abs((long) Mth.floor(message.playerPosition().z / 16) - prepared.chunkZ()) > 1) return;
        if (message.vehicleEntityId() >= 0 && (!message.vehicleData().hasUUID("UUID")
                || !(player.getVehicle() instanceof RocketEntity rocket)
                || !message.vehicleData().getUUID("UUID").equals(rocket.getUUID()))) return;
        if (message.vehicleEntityId() < 0 && player.getVehicle() instanceof RocketEntity) return;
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
                && player.level().dimension().equals(prepared.source()) && ClientFlightState.isArmed()
                && hasAllChunks() && PreparedFlightScene.matchesRespawn(packet);
    }

    public static void adoptedPreparedScene() {
        adoptedPreparedScene = true;
        preparedAdoptions++;
    }

    /** Invoked only after vanilla's packet thread check. */
    public static void beginRespawn(ClientboundRespawnPacket packet) {
        respawning = canDeferRespawn(packet);
        adoptedPreparedScene = false;
        if (!respawning) {
            clear();
            ShaderpackBridge.resetContinuity();
        } else {
            double offset = packet.getDimension().equals(SpaceDimension.SPACE_DIMENSION)
                    ? FlightMath.SPACE_ENTRY_HEIGHT - ClientFlightState.transitionAltitude()
                    : ClientFlightState.transitionAltitude() - FlightMath.SPACE_ENTRY_HEIGHT;
            ShaderpackBridge.beginFlightHandoff(packet.getDimension(), new Vec3(0, offset, 0));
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
            if (loaded instanceof RocketEntity rocket) {
                rocket.setId(commit.vehicleEntityId());
                rocket.setOldPosAndRot();
                client.level.putNonPlayerEntity(rocket.getId(), rocket);
                reattachVehicle();
            }
        }
        client.setCameraEntity(player);
        ShaderpackBridge.finishFlightHandoff();
        awaitingPosition = true;
        completedTransfers++;
        lastInstallMillis = (System.nanoTime() - started) / 1_000_000.0;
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
        if (!(entity instanceof RocketEntity rocket) || !rocket.getUUID().equals(commit.vehicleData().getUUID("UUID"))) return;
        if (client.player.getVehicle() == rocket) return;
        rocket.initializeClientHandoff(commit.vehicleData().getCompound("Mission"));
        Runnable mount = () -> client.player.startRiding(rocket, true);
        if (client.player.getVehicle() instanceof RocketEntity old) RocketEvents.withAuthorizedDismount(old, mount);
        else mount.run();
        rocket.positionRider(client.player);
        client.player.setOldPosAndRot();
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
