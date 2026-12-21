package cn.minerealms.ImmersiveAstra.elevator;

import com.google.gson.JsonParser;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.Int2ByteOpenHashMap;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Shared physical plan. The geometry exporter clips against these exact cells. */
final class KeplerPlan {
    private KeplerPlan() {}

    interface ChunkFactory<T> {
        T build(int x, int z, int[] placements);
    }

    private static final String[] TYPES = {"", "steel", "glass", "lamp", "north", "south", "east", "west",
            "deck", "robust", "zpm", "uvh", "zb", "assembly", "coil", "cold", "control", "cpu",
            "frame", "power", "vent"};

    private static final Int2ByteOpenHashMap GRID = load();

    private static Int2ByteOpenHashMap load() {
        var cells = new Int2ByteOpenHashMap(265000);
        try (var stream = KeplerPlan.class.getResourceAsStream("/data/immersiveastra/heavy_kepler.json")) {
            if (stream == null) throw new IOException("Missing Kepler station grid");
            var types = java.util.Arrays.asList(TYPES);
            for (var line : JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonArray()) {
                var row = line.getAsJsonArray();
                int start = row.get(0).getAsInt(), end = row.get(1).getAsInt();
                int y = row.get(2).getAsInt(), z = row.get(3).getAsInt();
                int type = types.indexOf(row.get(4).getAsString());
                if (start < -128 || end > 128 || end <= start || y < -13 || y > 69 || z < -128 || z >= 128 || type < 1)
                    throw new IOException("Invalid Kepler row " + row);
                for (int x = start; x < end; x++)
                    if (cells.put(pack(x, y, z), (byte) type) != 0) throw new IOException("Duplicate Kepler cell");
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return cells;
    }

    private static int pack(int x, int y, int z) {
        return (x & 255) | ((y & 255) << 8) | ((z & 255) << 16);
    }

    static String type(int x, int y, int z) {
        if (x < -128 || x > 127 || z < -128 || z > 127 || y < -13 || y > 69) return "";
        return TYPES[GRID.get(pack(x, y, z))];
    }

    static <T> List<T> sections(java.util.function.ToIntFunction<String> material, ChunkFactory<T> factory) {
        var batches = new java.util.TreeMap<Integer,IntArrayList>();
        var codes = new int[TYPES.length];
        for (int i = 1; i < TYPES.length; i++) codes[i] = material.applyAsInt(TYPES[i]);
        for (var it = GRID.int2ByteEntrySet().fastIterator(); it.hasNext();) {
            var e = it.next();
            int key = e.getIntKey();
            int cx = (byte)key >> 4, cz = (byte)(key >> 16) >> 4;
            int order = (Math.abs(cx) + Math.abs(cz + 6)) * 256 + (cz + 8) * 16 + cx + 8;
            batches.computeIfAbsent(order, k -> new IntArrayList()).add(key | (codes[e.getByteValue()] << 24));
        }
        var out = new ArrayList<T>();
        batches.forEach((order, batch) -> {
            int[] sorted = batch.toIntArray();
            java.util.Arrays.sort(sorted);
            out.add(factory.build((order & 15) - 8, ((order >> 4) & 15) - 8, sorted));
        });
        return List.copyOf(out);
    }
}
