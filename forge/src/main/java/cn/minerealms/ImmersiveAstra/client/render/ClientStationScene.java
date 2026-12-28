package cn.minerealms.ImmersiveAstra.client.render;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.core.station.StationRegions;
import cn.minerealms.ImmersiveAstra.station.StationNetwork;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

/** Loader events and station visibility rules for the shared sky. */
@Mod.EventBusSubscriber(modid=IA.MODID,value=Dist.CLIENT)
public final class ClientStationScene {
    static BlockPos trimOrigin;
    static List<StationTrimPlan.Piece> trimPieces = List.of();
    private static ResourceLocation host;
    private static int stationSlot = -1;
    static BlockPos arrayOrigin;
    static int arrayStart;
    static boolean arrayDrives;

    private ClientStationScene() {}

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void seated(RenderPlayerEvent.Pre event) {
        if (event.getEntity().getVehicle() instanceof cn.minerealms.ImmersiveAstra.freight.OrbitalFerry ferry
                && !ferry.freighter()) event.setCanceled(true);
    }

    public static void init() { StationNetwork.receiver(StationSky::receive); }
    static float partialTick() { return Minecraft.getInstance().getFrameTime(); }

    static void install(CompoundTag packet, ResourceLocation stationHost, UUID station) {
        host = stationHost;
        stationSlot = stationSlot(packet, station);
        arrayOrigin = station != null && packet.contains("ArrayOrigin",Tag.TAG_LONG)
                ? BlockPos.of(packet.getLong("ArrayOrigin")) : null;
        arrayStart = packet.getInt("ArrayStart");
        arrayDrives = packet.getBoolean("ArrayDrives");
        cn.minerealms.ImmersiveAstra.space.SpaceFields.readStation(Minecraft.getInstance().level,packet);
        cn.minerealms.ImmersiveAstra.client.rocket.ElevatorClientMeshes.receive(packet);
    }

    static void clearRegion() {
        host = null;
        stationSlot = -1;
        arrayOrigin = null;
    }

    private static int stationSlot(CompoundTag packet, UUID station) {
        if (station == null) return -1;
        if (packet.contains("CurrentSlot",Tag.TAG_INT)) return packet.getInt("CurrentSlot");
        for (Tag tag : packet.getList("Stations",Tag.TAG_COMPOUND)) {
            CompoundTag summary = (CompoundTag)tag;
            if (summary.hasUUID("Id") && station.equals(summary.getUUID("Id"))) return summary.getInt("Slot");
        }
        return -1;
    }

    public static boolean canRender(Entity entity) {
        var client = Minecraft.getInstance();
        if (entity == client.player || client.level == null || !client.level.dimension().location().equals(host)) return true;
        return inside(client.player) && inside(entity);
    }

    private static boolean inside(Entity entity) {
        return entity != null && (stationSlot < 0
                ? StationRegions.legacySlotAt(entity.getX(),entity.getZ()) < 0
                : StationRegions.slotAt(entity.getX(),entity.getZ()) == stationSlot);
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
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) StationSky.tick();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        StationSky.logout();
    }
}
