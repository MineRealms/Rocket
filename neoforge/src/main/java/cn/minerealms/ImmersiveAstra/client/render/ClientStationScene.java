package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.core.station.StationRegions;
import cn.minerealms.ImmersiveAstra.station.StationTrimPlan;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.joml.Vector3f;

/** Loader events and station visibility rules for the shared sky. */
@EventBusSubscriber(modid=Astra.MOD_ID,value=Dist.CLIENT)
public final class ClientStationScene {
    static BlockPos trimOrigin;
    static List<StationTrimPlan.Piece> trimPieces = List.of();
    private static ResourceLocation host;
    private static StationRegions.Area area;

    private ClientStationScene() {}

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void seated(RenderPlayerEvent.Pre event) {
        if (event.getEntity().getVehicle() instanceof cn.minerealms.ImmersiveAstra.freight.OrbitalFerry ferry
                && !ferry.freighter()) event.setCanceled(true);
    }

    public static void receive(CompoundTag packet) { StationSky.receive(packet); }
    static float partialTick() { return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false); }

    static void install(CompoundTag packet, ResourceLocation stationHost, UUID station) {
        host = stationHost;
        area = station == null || !packet.contains("CurrentX",Tag.TAG_INT) || !packet.contains("CurrentZ",Tag.TAG_INT)
                ? null : new StationRegions.Area(packet.getInt("CurrentX"),packet.getInt("CurrentZ"));
    }

    static void clearRegion() {
        host = null;
        area = null;
    }

    private static boolean inside(Entity entity) {
        return area == null || entity != null && area.contains(entity.getX(),entity.getZ());
    }

    static boolean inRegion(ResourceLocation dimension) {
        if (!dimension.equals(host)) return true;
        var client = Minecraft.getInstance();
        var camera = client.getCameraEntity();
        return inside(client.player) && (camera == null || camera == client.player || inside(camera));
    }

    static void beginFlightHandoff(ResourceKey<Level> target) { StationSky.begin(target); }
    static void finishFlightHandoff() { StationSky.finish(); }
    static void abortFlightHandoff() { StationSky.abort(); }
    static void resetContinuity() { StationSky.reset(); }
    public static void resourcesReloaded() { StationSky.resourcesReloaded(); }
    static Vector3f transitionalSun() { return StationSky.transitionalSun(); }
    static Vector3f transitionalEarth(Vector3f fallback) { return StationSky.transitionalEarth(fallback); }

    public static boolean active() { return StationSky.active(); }
    public static boolean surface() { return StationSky.surface(); }
    public static String body() { return StationSky.body(); }
    public static Vector3f sun() { return StationSky.sun(); }
    public static Vector3f earth() { return StationSky.earth(); }
    public static Vector3f moon() { return StationSky.moon(); }
    public static double sunRadius() { return StationSky.sunRadius(); }
    public static Vector3f localBody() { return StationSky.localBody(); }
    public static double localRadius() { return StationSky.localRadius(); }
    public static Vector3f localColor() { return StationSky.localColor(); }
    public static Vector3f surfaceAir() { return StationSky.surfaceAir(); }
    public static float groundLight() { return StationSky.groundLight(); }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        StationSky.tick();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        StationSky.logout();
        cn.minerealms.ImmersiveAstra.platform.neo.IntegrationService.clearClient();
    }
}
