package cn.minerealms.ImmersiveAstra.terrain;

import cn.minerealms.ImmersiveAstra.network.TerrainNetwork;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A view of the Overworld. Sampling must never load, generate or retain a chunk. */
final class OrbitalTerrainAtlas {
    private static final int SIZE = 128, CELL = 256, HALF = SIZE / 2;
    private static final int MAX_CACHE = 65_536;
    private static final List<Sample> ORDER = sampleOrder();
    private static final Map<UUID, Session> SESSIONS = new LinkedHashMap<>();
    private static int roundRobin;

    private OrbitalTerrainAtlas() {}

    static void tick(MinecraftServer server) {
        SESSIONS.entrySet().removeIf(entry -> {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            return player == null || !WorldTerrainAtlasService.eligible(player);
        });
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!WorldTerrainAtlasService.eligible(player)) continue;
            ServerLevel level = server.overworld();
            Session session = SESSIONS.get(player.getUUID());
            if (session == null || session.level != level || Math.abs(player.getX() - session.centerX) > 4096
                    || Math.abs(player.getZ() - session.centerZ) > 4096) {
                session = new Session((int) Math.floor(player.getX() / CELL) * CELL,
                        (int) Math.floor(player.getZ() / CELL) * CELL, level);
                SESSIONS.put(player.getUUID(), session);
                sendTile(player, session, 0, 0, 1, 0);
            }
        }
        // Share one cold query per four ticks across all players. Replays are cheap but still bounded.
        if (server.getTickCount() % 4 != 0 || SESSIONS.isEmpty()) return;
        var sessions = new ArrayList<>(SESSIONS.entrySet());
        int tileBudget = 16;
        for (int attempt = 0; attempt < sessions.size() && tileBudget > 0; attempt++) {
            var entry = sessions.get(Math.floorMod(roundRobin++, sessions.size()));
            Session session = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) continue;
            while (tileBudget > 0) {
                Sample sample = session.next();
                if (sample == null) break;
                tileBudget--;
                int x = session.centerX + (sample.x - HALF) * CELL;
                int z = session.centerZ + (sample.z - HALF) * CELL;
                Reading reading;
                try {
                    reading = session.cache.sample(session.level, x, z);
                } catch (RuntimeException failure) {
                    // A third-party generator may not implement column queries. Leave the cell
                    // unknown rather than falling back to a FULL request or aborting the server tick.
                    if (session.failed++ == 0)
                        LogUtils.getLogger().warn("Orbital terrain unavailable at {}, {}", x, z, failure);
                    return;
                }
                int index = sample.z * SIZE + sample.x;
                session.received.set(index);
                session.estimated.set(index, !reading.measured);
                sendTile(player, session, sample.x, sample.z, sample.span, reading.color);
                if (reading.cold) return;
            }
        }
    }

    // Only pass the height bounds, seed-derived RandomState and coordinates to worldgen.
    // WORLD_SURFACE_WG includes water. At sea level, use the biome to distinguish shore and ocean.
    private static int estimate(ServerLevel level, int x, int z) {
        var source = level.getChunkSource();
        var generator = source.getGenerator();
        var random = source.randomState();
        var bounds = LevelHeightAccessor.create(level.getMinBuildHeight(), level.getHeight());
        int y = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, bounds, random) - 1;
        var holder = generator.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y),
                QuartPos.fromBlock(z), random.sampler());
        var biome = holder.value();
        int rgb;
        if (y < bounds.getMinBuildHeight()) rgb = 0x303840;
        else if (y < generator.getSeaLevel() && (holder.is(BiomeTags.IS_OCEAN) || holder.is(BiomeTags.IS_RIVER)
                || y == generator.getSeaLevel() - 1)) rgb = biome.getWaterColor();
        else if (biome.getBaseTemperature() < 0.15f) rgb = 0xdce5eb;
        else if (holder.is(BiomeTags.IS_BADLANDS)) rgb = 0xaf6947;
        else if (holder.is(Biomes.DESERT) || holder.is(BiomeTags.IS_BEACH)) rgb = 0xd9c890;
        else if (holder.is(BiomeTags.IS_FOREST)) rgb = 0x457239;
        else rgb = 0x799848;
        return pack(y, rgb);
    }

    private static int pack(int y, int rgb) {
        int alpha = Math.max(1, Math.min(255, 1 + (y + 64) * 254 / 384));
        return alpha << 24 | (rgb & 0xffffff);
    }

    private static int measure(int x, int z, LevelChunk chunk) {
        int red = 0, green = 0, blue = 0, elevation = 0;
        for (int dz = 0; dz < 16; dz++) for (int dx = 0; dx < 16; dx++) {
            int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, dx, dz);
            BlockPos pos = new BlockPos(x + dx, y, z + dz);
            BlockState state = chunk.getBlockState(pos);
            int color = state.getMapColor(chunk, pos).col;
            var biome = chunk.getNoiseBiome(QuartPos.fromBlock(pos.getX()), QuartPos.fromBlock(y),
                    QuartPos.fromBlock(pos.getZ())).value();
            if (state.is(Blocks.GRASS_BLOCK)) color = biome.getGrassColor(pos.getX(), pos.getZ());
            else if (state.is(BlockTags.LEAVES)) color = biome.getFoliageColor();
            else if (!state.getFluidState().isEmpty()) color = biome.getWaterColor();
            red += color >> 16 & 255; green += color >> 8 & 255; blue += color & 255; elevation += y;
        }
        return pack(elevation / 256, red / 256 << 16 | green / 256 << 8 | blue / 256);
    }

    private static void sendTile(ServerPlayer player, Session session, int x, int z, int span, int argb) {
        byte[] rgba = new byte[span * span * 4];
        for (int i = 0; i < rgba.length; i += 4) {
            rgba[i] = (byte) (argb >> 16); rgba[i + 1] = (byte) (argb >> 8);
            rgba[i + 2] = (byte) argb; rgba[i + 3] = (byte) (argb >>> 24);
        }
        TerrainNetwork.send(player, new TerrainNetwork.Tile(session.centerX, session.centerZ, SIZE, CELL,
                x, z, span, span, rgba, session.status(), argb == 0));
    }

    static Component report(ServerPlayer player) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null) return Component.translatable("ia.outreach.terrain.inactive");
        int count = session.received.cardinality(), approx = session.estimated.cardinality();
        return Component.translatable("ia.outreach.terrain.status", count, ORDER.size(), count - approx, approx, session.failed);
    }

    // The tile protocol and terrain probes use this stable diagnostic format.
    public static String status(ServerPlayer player) {
        Session session = SESSIONS.get(player.getUUID());
        return session == null ? "inactive (Overworld Y>=300 or Earth orbit required)" : session.status();
    }

    static void invalidate(ServerLevel level, BlockPos pos) {
        int x = Math.floorDiv(pos.getX(), CELL) * CELL;
        int z = Math.floorDiv(pos.getZ(), CELL) * CELL;
        // Only the leading 16x16 chunk of each cell contributes a measured sample.
        if (pos.getX() - x >= 16 || pos.getZ() - z >= 16) return;
        WorldTerrainAtlasService.data(level).remove(x, z);
        revisit(level, x, z);
    }

    static void revisit(ServerLevel level, int x, int z) {
        if (x % CELL != 0 || z % CELL != 0) return;
        for (Session session : SESSIONS.values()) {
            int px = (x - session.centerX) / CELL + HALF, pz = (z - session.centerZ) / CELL + HALF;
            if (session.level == level && px >= 0 && pz >= 0 && px < SIZE && pz < SIZE
                    && session.received.get(pz * SIZE + px) && session.updates.size() < 64)
                session.updates.add(new Sample(px, pz, 1));
        }
    }

    static void logout(UUID player) { SESSIONS.remove(player); }
    static void reset() { SESSIONS.clear(); roundRobin = 0; }

    private static List<Sample> sampleOrder() {
        List<Sample> order = new ArrayList<>();
        for (int span = 8; span >= 1; span /= 2) {
            List<Sample> stage = new ArrayList<>();
            for (int z = 0; z < SIZE; z += span) for (int x = 0; x < SIZE; x += span) {
                // Keep parent sample points; the refinement samples only newly exposed cells.
                if (span < 8 && x % (span * 2) == 0 && z % (span * 2) == 0) continue;
                stage.add(new Sample(x, z, span));
            }
            stage.sort(Comparator.comparingInt(sample -> (sample.x - HALF) * (sample.x - HALF) + (sample.z - HALF) * (sample.z - HALF)));
            order.addAll(stage);
        }
        return List.copyOf(order);
    }

    private record Sample(int x, int z, int span) {}
    private static final class Session {
        final int centerX, centerZ;
        final ServerLevel level;
        final Cache cache;
        final LinkedHashSet<Sample> updates = new LinkedHashSet<>();
        final BitSet received = new BitSet(SIZE * SIZE), estimated = new BitSet(SIZE * SIZE);
        int cursor, failed;
        Session(int x, int z, ServerLevel level) {
            centerX = x; centerZ = z; this.level = level;
            cache = WorldTerrainAtlasService.data(level);
        }
        Sample next() {
            if (updates.isEmpty()) return cursor < ORDER.size() ? ORDER.get(cursor++) : null;
            var it = updates.iterator();
            var sample = it.next();
            it.remove();
            return sample;
        }
        String status() {
            int count = received.cardinality(), approx = estimated.cardinality();
            return "terrain samples " + count + "/" + ORDER.size() + "; measured=" + (count - approx)
                    + "; estimated=" + approx + "; failed=" + failed;
        }
    }

    record Reading(int color, boolean measured, boolean cold) {}

    static abstract class Cache extends SavedData {
        private final Map<Long, Cached> samples = new LinkedHashMap<>(256, 0.75f, true);
        // Per-save, memory-only. Predictions never replace real v2 data or dirty the save.
        private final Map<Long, Integer> estimates = new LinkedHashMap<>(256, 0.75f, true);

        final Reading sample(ServerLevel level, int x, int z) {
            long key = key(x, z);
            LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            Cached cached = samples.get(key);
            if (chunk != null) {
                int color = measure(x, z, chunk);
                estimates.remove(key);
                if (cached == null || cached.color != color) {
                    if (cached == null && samples.size() >= MAX_CACHE) samples.remove(samples.keySet().iterator().next());
                    samples.put(key, new Cached(color, System.currentTimeMillis()));
                    setDirty();
                }
                return new Reading(color, true, false);
            }
            if (cached != null) return new Reading(cached.color, true, false);
            Integer prior = estimates.get(key);
            if (prior != null) return new Reading(prior, false, false);
            int color = estimate(level, x + 8, z + 8);
            if (estimates.size() >= MAX_CACHE) estimates.remove(estimates.keySet().iterator().next());
            estimates.put(key, color);
            return new Reading(color, false, true);
        }

        void remove(int x, int z) {
            estimates.remove(key(x, z));
            if (samples.remove(key(x, z)) != null) setDirty();
        }
        void clear() {
            estimates.clear();
            if (!samples.isEmpty()) { samples.clear(); setDirty(); }
        }
        final CompoundTag write(CompoundTag tag) {
            ListTag list = new ListTag();
            samples.forEach((key, value) -> {
                CompoundTag item = new CompoundTag(); item.putLong("p", key); item.putInt("v", value.color);
                item.putLong("t", value.time); list.add(item);
            });
            tag.putInt("format", 2); tag.put("samples", list); return tag;
        }
        final void read(CompoundTag tag) {
            if (tag.getInt("format") != 2) return;
            ListTag list = tag.getList("samples", Tag.TAG_COMPOUND);
            for (int i = 0; i < Math.min(MAX_CACHE, list.size()); i++) {
                CompoundTag item = list.getCompound(i);
                if (item.getInt("v") >>> 24 != 0)
                    samples.put(item.getLong("p"), new Cached(item.getInt("v"), item.getLong("t")));
            }
        }
        private static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }
        private record Cached(int color, long time) {}
    }
}
