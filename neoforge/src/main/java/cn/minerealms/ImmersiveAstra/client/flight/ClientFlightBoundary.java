package cn.minerealms.ImmersiveAstra.client.flight;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge;
import cn.minerealms.ImmersiveAstra.network.FlightBoundary;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** The marker, respawn and position are ordered on one client connection. Never skip vanilla terrain readiness. */
@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class ClientFlightBoundary {
    private static ClientPacketListener connection;
    private static FlightBoundary marker;
    private static boolean installing;
    private static int remaining;
    private static FlightFrame frame;

    private ClientFlightBoundary() {}

    public static void receive(FlightBoundary event) {
        var mc = Minecraft.getInstance();
        if (event.cancelled()) {
            if (marker != null && marker.from().equals(event.from()) && marker.to().equals(event.to())) discard();
            return;
        }
        discard();
        if (mc.level == null || mc.getConnection() == null || mc.player == null || !mc.player.isAlive()
                || !event.from().equals(mc.level.dimension().location()) || event.to().equals(event.from())
                || !Double.isFinite(event.dx()) || !Double.isFinite(event.dy()) || !Double.isFinite(event.dz())) return;
        connection = mc.getConnection();
        marker = event;
        remaining = 100;
    }

    public static void beforeRespawn(ClientPacketListener listener, ResourceKey<Level> target) {
        var mc = Minecraft.getInstance();
        if (listener != mc.getConnection()) return;
        if (marker == null || installing || connection != listener || mc.player == null || !mc.player.isAlive()
                || mc.level == null || !mc.level.dimension().location().equals(marker.from())
                || !target.location().equals(marker.to())) {
            discard();
            ShaderpackBridge.resetContinuity();
            return;
        }
        ShaderpackBridge.beginFlightHandoff(target, new Vec3(marker.dx(), marker.dy(), marker.dz()));
        installing = true;
        frame = new FlightFrame(marker.to());
    }

    public static void positioned(ClientPacketListener listener) {
        if (!installing || listener != connection) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.player.level() != mc.level
                || mc.getConnection() != connection || !mc.level.dimension().location().equals(marker.to())) {
            discard();
            return;
        }
        ShaderpackBridge.finishFlightHandoff();
        if (frame != null) frame.positioned();
        installing = false;
        marker = null;
        connection = null;
        remaining = 0;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (frame != null && frame.expired()) releaseFrame();
        if (marker != null && (connection != Minecraft.getInstance().getConnection() || --remaining <= 0)) discard();
    }

    @SubscribeEvent public static void disconnected(ClientPlayerNetworkEvent.LoggingOut event) { discard(); }

    @SubscribeEvent public static void beginFrame(net.neoforged.neoforge.client.event.RenderFrameEvent.Pre event) {
        if (frame != null) frame.beginFrame();
    }

    @SubscribeEvent public static void rendered(net.neoforged.neoforge.client.event.RenderLevelStageEvent event) {
        if (frame != null) frame.rendered(event);
    }

    @SubscribeEvent public static void present(net.neoforged.neoforge.client.event.ScreenEvent.Render.Pre event) {
        if (frame != null) frame.present(event);
    }

    private static void releaseFrame() {
        if (frame != null) frame.close();
        frame = null;
    }

    private static void discard() {
        releaseFrame();
        if (installing) ShaderpackBridge.abortFlightHandoff();
        marker = null;
        installing = false;
        connection = null;
        remaining = 0;
    }
}
