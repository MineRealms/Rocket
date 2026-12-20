package audit;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.Heightmap;

/** Compare two disposable worlds with identical seeds and different biome modifiers. */
public final class LunarAudit {
    private static final int SIDE = 8;
    private static final int SIZE = SIDE * 16;
    private static final int[] height = new int[SIZE * SIZE];
    private static final TreeMap<String, Integer> biomes = new TreeMap<>();
    private static int count;
    private static int startX = 317, startZ = -539;
    private static boolean plains;

    public static void tick(MinecraftServer server, boolean local) {
        if (server.getTickCount() < 24 || count == SIDE * SIDE) return;
        try {
            var moon = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("gcyr:luna")));
            if (moon == null) throw new AssertionError("missing lunar dimension");
            if (count == 0) {
                for (String name : new String[]{"lunar_plains", "lunar_mare"}) {
                    var features = server.registryAccess().registryOrThrow(Registries.BIOME)
                            .get(ResourceLocation.parse("gcyr:" + name)).getGenerationSettings().features();
                    boolean replacement = features.stream().flatMap(set -> set.stream())
                            .anyMatch(f -> f.is(ResourceLocation.parse("immersiveastra:lunar_craters")));
                    boolean geode = features.stream().flatMap(set -> set.stream())
                            .anyMatch(f -> f.is(ResourceLocation.parse("gcyr:" + name + "_crater")));
                    if (replacement != local || geode == local)
                        throw new AssertionError(name + " replacement=" + replacement + " geode=" + geode);
                }
            }
            if (count == 0 && plains) {
                var source = moon.getChunkSource().getGenerator().getBiomeSource();
                var sampler = moon.getChunkSource().randomState().sampler();
                boolean found = false;
                for (int i = 0; i < 512 && !found; i++) {
                    startX = 600 + (i % 32) * 32;
                    startZ = 600 + (i / 32) * 32;
                    found = source.getNoiseBiome(startX * 4 + 16, 0, startZ * 4 + 16, sampler)
                            .is(ResourceKey.create(Registries.BIOME, ResourceLocation.parse("gcyr:lunar_plains")));
                }
                if (!found) throw new AssertionError("could not find lunar plains");
            }
            int cx = count % SIDE, cz = count / SIDE;
            var chunk = moon.getChunk(startX + cx, startZ + cz);
            for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                height[(cz * 16 + z) * SIZE + cx * 16 + x] = y;
                BlockPos p = chunk.getPos().getBlockAt(x, y, z);
                biomes.merge(moon.getBiome(p).unwrapKey().orElseThrow().location().toString(), 1, Integer::sum);
            }
            if (++count < SIDE * SIDE) return;
            if (!biomes.containsKey(plains ? "gcyr:lunar_plains" : "gcyr:lunar_mare"))
                throw new AssertionError("no target biomes " + biomes);
            var rows = new StringBuilder();
            for (int i = 0; i < height.length; i++) rows.append(height[i]).append((i + 1) % SIZE == 0 ? "\n" : ",");
            Files.writeString(Path.of(plains ? "plains-heights.csv" : "lunar-heights.csv"), rows);
            System.out.println("LUNAR_AUDIT PASS local=" + local + " seed=" + moon.getSeed()
                    + " startChunk=(" + startX + "," + startZ + ") biomes=" + biomes);
            if (!plains) {
                plains = true;
                count = 0;
                biomes.clear();
                return;
            }
        } catch (Throwable e) {
            System.err.println("LUNAR_AUDIT FAIL " + e);
            e.printStackTrace();
        }
        server.halt(false);
    }
}
