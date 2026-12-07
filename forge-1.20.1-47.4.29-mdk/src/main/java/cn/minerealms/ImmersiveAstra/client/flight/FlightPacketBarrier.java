package cn.minerealms.ImmersiveAstra.client.flight;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import org.slf4j.Logger;

import java.util.ArrayDeque;

/** Preserves network order while a validated world replacement waits for the next render frame. */
public final class FlightPacketBarrier {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_TASKS = 1024;
    private static final long MAX_WAIT_NANOS = 250_000_000;
    private static final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
    private static ClientPacketListener owner;
    private static long queuedAt;
    private static boolean flushing;
    private static boolean renderFlush;
    private static long frameHandoffs;
    private static long fallbackFlushes;
    private static int peakTasks;
    private static volatile boolean preparing;

    private FlightPacketBarrier() {}

    /** Executed by Minecraft's event loop, never by the network thread. */
    public static void dispatch(Packet<?> packet, PacketListener listener, Runnable task) {
        Minecraft client = Minecraft.getInstance();
        if (!flushing && listener instanceof ClientPacketListener connection && connection == client.getConnection()
                && (owner == connection || owner == null && containsHandoff(packet))) {
            if (owner == null) { owner = connection; queuedAt = System.nanoTime(); }
            enqueue(task);
        } else task.run();
    }

    private static boolean containsHandoff(Packet<?> packet) {
        if (packet instanceof ClientboundRespawnPacket respawn) return ClientFlightHandoff.canDeferRespawn(respawn);
        if (packet instanceof ClientboundBundlePacket bundle && ClientFlightHandoff.hasActiveCommit()) {
            for (var child : bundle.subPackets()) {
                if (child instanceof ClientboundRespawnPacket respawn && ClientFlightHandoff.canDeferRespawn(respawn)) return true;
            }
        }
        return false;
    }

    public static void setPreparing(boolean value) { preparing = value; }

    /** Forge recognizes custom channels before vanilla's PacketUtils thread check. */
    public static boolean deferPayload(ClientPacketListener connection, ClientboundCustomPayloadPacket packet) {
        if (!preparing) return false;
        Minecraft client = Minecraft.getInstance();
        if (!client.isSameThread()) {
            Runnable task = retainedPayload(connection, packet);
            client.executeIfPossible(() -> dispatchControl(task));
            return true;
        }
        if (owner == connection && !flushing) {
            enqueue(retainedPayload(connection, packet));
            return true;
        }
        return false;
    }

    private static Runnable retainedPayload(ClientPacketListener connection, ClientboundCustomPayloadPacket packet) {
        // Forge releases a decoded payload as soon as Packet.handle returns, even if its listener was deferred.
        var data = packet.getData();
        var copy = new ClientboundCustomPayloadPacket(packet.getIdentifier(), data);
        return () -> {
            try {
                if (connection.isAcceptingMessages() && Minecraft.getInstance().getConnection() == connection)
                    connection.handleCustomPayload(copy);
            } finally { data.release(); }
        };
    }

    public static void dispatchControl(Runnable task) {
        if (owner != null && !flushing) enqueue(task);
        else task.run();
    }

    private static void enqueue(Runnable task) {
        if (tasks.size() >= MAX_TASKS) {
            LOGGER.warn("Flight packet barrier reached its bounded capacity; applying ordered fallback");
            flush(false);
            task.run();
            return;
        }
        tasks.addLast(task);
        peakTasks = Math.max(peakTasks, tasks.size());
    }

    public static void beforeRender() { flush(true); }

    public static void pollTimeout() {
        if (owner != null && System.nanoTime() - queuedAt > MAX_WAIT_NANOS) flush(false);
    }

    public static void flushBeforeReset() { if (!flushing) flush(false); }

    private static void flush(boolean render) {
        if (owner == null || flushing) return;
        flushing = true;
        renderFlush = render;
        if (render) frameHandoffs++;
        else fallbackFlushes++;
        try {
            while (!tasks.isEmpty()) tasks.removeFirst().run();
        } finally {
            tasks.clear();
            owner = null;
            flushing = renderFlush = false;
        }
    }

    public static boolean isRenderFlush() { return renderFlush; }
    public static long frameHandoffs() { return frameHandoffs; }
    public static long fallbackFlushes() { return fallbackFlushes; }
    public static int peakTasks() { return peakTasks; }
}
