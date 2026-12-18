package cn.minerealms.ImmersiveAstra.client.flight;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.network.FlightNetwork;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.slf4j.Logger;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Method;
import java.util.BitSet;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/** One short-lived destination, with no independent renderer or world ticking. */
@Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PreparedFlightScene {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int RADIUS = 2;
    private final int radius,chunkCount;
    private static final long FRAME_BUDGET_NANOS = 2_000_000;
    private static PreparedFlightScene current;
    private static volatile long resourceGeneration;

    private final UUID id;
    private final long revision;
    private final ClientPacketListener connection;
    private final ClientLevel source;
    private final ClientboundRespawnPacket description;
    private final long generation = resourceGeneration;
    private final int centerX;
    private final int centerZ;
    private final int viewDistance;
    private final Map<Long, ClientboundLevelChunkWithLightPacket> pending = new LinkedHashMap<>();
    private final Set<Long> installed = new HashSet<>();
    private final DestinationLevel level;
    private boolean failed;
    private double lastFrameMillis;

    private PreparedFlightScene(UUID id, long revision, ClientboundRespawnPacket description,
                                FlightNetwork.ServerMessage preparation, Minecraft client) {
        this.id = id;
        this.revision = revision;
        this.connection = client.getConnection();
        this.source = client.level;
        this.description = description;
        this.radius = preparation.radius();
        this.chunkCount = (2*radius+1)*(2*radius+1);
        this.centerX = preparation.chunkX();
        this.centerZ = preparation.chunkZ();
        this.viewDistance = Math.max(RADIUS, ((PreparedFlightConnection) connection).rocket$serverViewDistance());
        Holder<DimensionType> dimensionType = connection.registryAccess().registryOrThrow(Registries.DIMENSION_TYPE)
                .getHolderOrThrow(description.getDimensionType());
        var data = new ClientLevel.ClientLevelData(source.getLevelData().getDifficulty(),
                source.getLevelData().isHardcore(), description.isFlat());
        level = new DestinationLevel(connection, data, description.getDimension(), dimensionType,
                viewDistance, source.getServerSimulationDistance(), client::getProfiler, client.levelRenderer,
                description.isDebug(), description.getSeed());
        level.getChunkSource().updateViewCenter(centerX, centerZ);
    }

    /** Called on the client thread after PREPARE and before arrival chunk messages. */
    public static void receiveDescription(FlightNetwork.SceneDescription message) {
        UUID id = message.id();
        long revision = message.revision();
        ClientboundRespawnPacket packet = message.packet();
        Minecraft client = Minecraft.getInstance();
        var preparation = ClientFlightState.preparation();
        if (client.level == null || client.getConnection() == null || preparation == null
                || !preparation.id().equals(id) || revision != ClientFlightState.revision()
                || !ClientFlightHandoff.validEnvelope(preparation)
                || !client.level.dimension().equals(preparation.source())
                || !packet.getDimension().equals(preparation.target())) return;
        if (current != null && current.id.equals(id) && current.revision == revision
                && current.matchesDescription(packet) && current.validSession()) return;
        dispose();
        try {
            current = new PreparedFlightScene(id, revision, packet, preparation, client);
        } catch (RuntimeException exception) {
            LOGGER.warn("Could not prepare flight destination {}", packet.getDimension().location(), exception);
        }
    }

    public static void enqueue(FlightNetwork.ArrivalChunk message) {
        PreparedFlightScene scene = current;
        if (scene == null || scene.failed || !scene.validSession() || !scene.id.equals(message.id())
                || scene.revision != message.revision()) return;
        var packet = message.packet();
        if (Math.abs((long) packet.getX() - scene.centerX) > scene.radius
                || Math.abs((long) packet.getZ() - scene.centerZ) > scene.radius) return;
        long key = ChunkPos.asLong(packet.getX(), packet.getZ());
        if (!scene.installed.contains(key)) scene.pending.put(key, packet);
    }

    /** A soft time budget and a hard per-frame limit keep packet work off the transfer frame. */
    public static void prepareFrame() {
        PreparedFlightScene scene = current;
        if (scene == null) return;
        if (!scene.validSession()) {
            dispose();
            return;
        }
        if (scene.failed) return;
        long started = System.nanoTime();
        try {
            Iterator<Map.Entry<Long, ClientboundLevelChunkWithLightPacket>> iterator = scene.pending.entrySet().iterator();
            var rider = Minecraft.getInstance().player;
            int limit = rider != null && rider.getVehicle() instanceof cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity ? 3 : 1;
            while (limit-- > 0 && iterator.hasNext() && System.nanoTime() - started < FRAME_BUDGET_NANOS) {
                var entry = iterator.next();
                scene.install(entry.getValue());
                scene.installed.add(entry.getKey());
                iterator.remove();
            }
            // Feed the lighting engine in bounded batches and drain it once per frame.
            if (scene.level.getLightEngine().hasLightWork()) scene.level.getLightEngine().runLightUpdates();
        } catch (RuntimeException exception) {
            scene.failed = true;
            scene.pending.clear();
            LOGGER.warn("Flight destination preparation failed", exception);
        }
        scene.lastFrameMillis = (System.nanoTime() - started) / 1_000_000.0;
    }

    public static boolean ready() {
        PreparedFlightScene scene = current;
        return scene != null && !scene.failed && scene.validSession() && scene.installed.size() == scene.chunkCount
                && scene.pending.isEmpty() && !scene.level.getLightEngine().hasLightWork();
    }

    public static String status() {
        PreparedFlightScene scene = current;
        if (scene == null) return "awaiting destination description";
        if (scene.failed) return "destination preparation failed";
        return "destination chunks=" + scene.installed.size() + "/" + scene.chunkCount;
    }

    public static double lastFrameMillis() { return current == null ? 0 : current.lastFrameMillis; }

    public static boolean matchesRespawn(ClientboundRespawnPacket packet) {
        return ready() && current.matchesDescription(packet);
    }

    /** Used only by the NEW redirect inside vanilla handleRespawn; null means vanilla construction. */
    public static ClientLevel claimForRespawn(ClientPacketListener listener, ClientLevel.ClientLevelData data,
                                            ResourceKey<Level> dimension, Holder<DimensionType> type,
                                            int viewDistance, int simulationDistance, Supplier<ProfilerFiller> profiler,
                                            LevelRenderer renderer, boolean debug, long seed) {
        PreparedFlightScene scene = current;
        if (!ClientFlightHandoff.suppressReceivingScreen() || !ready() || scene.connection != listener
                || !scene.description.getDimension().equals(dimension)
                || !scene.level.dimensionTypeRegistration().equals(type)
                || scene.description.isDebug() != debug || scene.description.getSeed() != seed
                || scene.level.getLevelData().isHardcore() != data.isHardcore()
                || scene.level.getLevelData().getDifficulty() != data.getDifficulty()) return null;
        if (viewDistance != scene.viewDistance) scene.level.getChunkSource().updateViewRadius(viewDistance);
        scene.level.setServerSimulationDistance(simulationDistance);
        ((PreparedFlightConnection) listener).rocket$usePreparedLevelData(scene.level.getLevelData());
        scene.level.preparing = false;
        current = null;
        scene.pending.clear();
        scene.installed.clear();
        return scene.level;
    }

    /** Suppresses ClientChunkCache's hard-coded callback into the active global renderer. */
    public static boolean isInactive(Level level) {
        return level instanceof DestinationLevel destination && destination.preparing;
    }

    public static void dispose() {
        PreparedFlightScene scene = current;
        current = null;
        if (scene == null) return;
        scene.pending.clear();
        for (int x = -scene.radius; x <= scene.radius; x++) {
            for (int z = -scene.radius; z <= scene.radius; z++) scene.level.getChunkSource().drop(scene.centerX + x, scene.centerZ + z);
        }
        scene.installed.clear();
        scene.level.clearTintCaches();
        MinecraftForge.EVENT_BUS.post(new LevelEvent.Unload(scene.level));
        scene.level.invalidateCaps();
    }

    private boolean validSession() {
        Minecraft client = Minecraft.getInstance();
        var preparation = ClientFlightState.preparation();
        return generation == resourceGeneration && client.getConnection() == connection && client.level == source && preparation != null
                && preparation.id().equals(id) && ClientFlightState.revision() == revision
                && preparation.chunkX() == centerX && preparation.chunkZ() == centerZ
                && preparation.radius() == radius && preparation.source().equals(source.dimension())
                && preparation.target().equals(description.getDimension());
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) { dispose(); }

    @Mod.EventBusSubscriber(modid = IA.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent
        public static void registerReloadListener(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) manager -> {
                resourceGeneration++;
                Minecraft.getInstance().execute(PreparedFlightScene::dispose);
            });
        }
    }

    private boolean matchesDescription(ClientboundRespawnPacket packet) {
        return packet.getDimension().equals(description.getDimension())
                && packet.getDimensionType().equals(description.getDimensionType())
                && packet.getSeed() == description.getSeed() && packet.isFlat() == description.isFlat()
                && packet.isDebug() == description.isDebug();
    }

    private void install(ClientboundLevelChunkWithLightPacket packet) {
        int x = packet.getX();
        int z = packet.getZ();
        var data = packet.getChunkData();
        LevelChunk chunk = level.getChunkSource().replaceWithPacketData(x, z, data.getReadBuffer(),
                data.getHeightmaps(), data.getBlockEntitiesTagsConsumer(x, z));
        if (chunk == null) throw new IllegalStateException("Arrival chunk outside prepared cache");
        LevelLightEngine light = level.getLightEngine();
        ClientboundLightUpdatePacketData lightData = packet.getLightData();
        installLight(light, LightLayer.SKY, x, z, lightData.getSkyYMask(), lightData.getEmptySkyYMask(), lightData.getSkyUpdates().iterator());
        installLight(light, LightLayer.BLOCK, x, z, lightData.getBlockYMask(), lightData.getEmptyBlockYMask(), lightData.getBlockUpdates().iterator());
        light.setLightEnabled(new ChunkPos(x, z), true);
        for (int section = 0; section < chunk.getSections().length; section++) {
            light.updateSectionStatus(SectionPos.of(chunk.getPos(), level.getSectionYFromSectionIndex(section)),
                    chunk.getSections()[section].hasOnlyAir());
        }
        markEmbeddiumLight(level, x, z);
    }

    private static void installLight(LevelLightEngine light, LightLayer layer, int x, int z,
                                     BitSet populated, BitSet empty, Iterator<byte[]> updates) {
        for (int index = 0; index < light.getLightSectionCount(); index++) {
            if (populated.get(index) || empty.get(index)) {
                light.queueSectionData(layer, SectionPos.of(x, light.getMinLightSection() + index, z),
                        populated.get(index) ? new DataLayer(updates.next().clone()) : new DataLayer());
            }
        }
    }

    /** Embeddium stores readiness in each ClientLevel; direct packet installation bypasses its listener hook. */
    private static void markEmbeddiumLight(ClientLevel level, int x, int z) {
        try {
            Method accessor = level.getClass().getMethod("sodium$getTracker");
            Object tracker = accessor.invoke(level);
            tracker.getClass().getMethod("onChunkStatusAdded", int.class, int.class, int.class).invoke(tracker, x, z, 2);
        } catch (NoSuchMethodException ignored) {
            // Vanilla has no chunk tracker.
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Could not mark prepared Embeddium lighting", exception);
        }
    }

    private static final class DestinationLevel extends ClientLevel {
        private boolean preparing = true;

        DestinationLevel(ClientPacketListener listener, ClientLevelData data, ResourceKey<Level> dimension,
                         Holder<DimensionType> type, int viewDistance, int simulationDistance,
                         Supplier<ProfilerFiller> profiler, LevelRenderer renderer, boolean debug, long seed) {
            super(listener, data, dimension, type, viewDistance, simulationDistance, profiler, renderer, debug, seed);
        }

        @Override
        public void setSectionDirtyWithNeighbors(int x, int y, int z) {
            if (!preparing) super.setSectionDirtyWithNeighbors(x, y, z);
        }

        @Override
        public void sendBlockUpdated(BlockPos pos, BlockState oldState, BlockState newState, int flags) {
            if (!preparing) super.sendBlockUpdated(pos, oldState, newState, flags);
        }

        @Override
        public void setBlocksDirty(BlockPos pos, BlockState oldState, BlockState newState) {
            if (!preparing) super.setBlocksDirty(pos, oldState, newState);
        }
    }
}
