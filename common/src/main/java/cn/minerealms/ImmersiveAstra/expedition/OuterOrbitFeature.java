package cn.minerealms.ImmersiveAstra.expedition;

import cn.minerealms.ImmersiveAstra.planetary.PlanetContent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** Work sites and ring fragments. Writes only the current chunk, regardless of feature order. */
public final class OuterOrbitFeature extends Feature<NoneFeatureConfiguration> {
    static final int DECK = 123;

    public OuterOrbitFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        var level = context.level();
        var world = level.getLevel().dimension();
        boolean rings = world.equals(Expeditions.Route.SATURN_RINGS.world);
        if (!rings && !world.equals(Expeditions.Route.JUPITER_ORBIT.world)) return false;
        int x0 = context.origin().getX() & ~15;
        int z0 = context.origin().getZ() & ~15;
        var slice = new Slice(level);
        for (int x = x0; x < x0 + 16; x++) {
            for (int z = z0; z < z0 + 16; z++) {
                if (rings) slice.rings(x, z);
                else slice.jupiter(x, z);
            }
        }
        return slice.placed;
    }

    private static final class Slice {
        private final WorldGenLevel level;
        private final long seed;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private final BlockState deck = state("salvage_deck");
        private final BlockState rails = state("salvage_rib");
        private final BlockState lights = state("relay_strip");
        private final BlockState shield = state("geo_jupiter_orbit_02");
        private final BlockState frame = state("geo_jupiter_orbit_01");
        private final BlockState ice = state("geo_saturn_rings_01");
        private final BlockState rubble = state("geo_saturn_rings_02");
        private boolean placed;

        Slice(WorldGenLevel level) {
            this.level = level;
            seed = level.getSeed();
        }

        private static BlockState state(String id) {
            return (id.startsWith("geo_") ? PlanetContent.block(id) : ExpeditionPlatform.block(id)).defaultBlockState();
        }

        private void set(int x, int y, int z, BlockState state) {
            placed |= level.setBlock(pos.set(x, y, z), state, 2);
        }

        private void jupiter(int x, int z) {
            int a = Math.abs(x), b = Math.abs(z);
            boolean wing = a <= 26 && b <= 4;
            boolean hall = a <= 12 && b <= 10 && a + b <= 18;
            if (!hall && !wing) return;
            set(x, DECK, z, a == 0 && z % 4 == 0 || z == 0 && x % 4 == 0 ? lights : shield);
            if (x % 4 == 0 || z % 4 == 0) set(x, DECK - 1, z, frame);
            boolean hallEdge = a == 12 || b == 10 || a + b == 18;
            if (hall) {
                if (hallEdge && !wing) {
                    for (int y = DECK + 1; y <= DECK + 4; y++) {
                        if (y == DECK + 3 && (x + z) % 3 != 0) continue;
                        set(x, y, z, y == DECK + 2 && (x + z) % 4 == 0 ? lights : frame);
                    }
                }
                set(x, DECK + 5, z, b == 10 || a == 12 || a + b == 18 ? frame : shield);
            } else if (a == 26 || b == 4) {
                set(x, DECK + 1, z, a < 26 && x % 6 == 0 ? lights : frame);
            }
            if (a == 23 && b == 2) {
                for (int y = DECK + 1; y <= DECK + 4; y++) set(x, y, z, y == DECK + 4 ? lights : frame);
            }
        }

        private void rings(int x, int z) {
            int a = Math.abs(x);
            boolean landing = a <= 9 && Math.abs(z) <= 8;
            boolean pier = a <= 2 && z > 8 && z <= 48;
            boolean collector = a <= 7 && z >= 41 && z <= 48;
            if (landing || pier || collector) {
                set(x, DECK, z, (x == 0 && z % 4 == 0) ? lights : deck);
                boolean edge = landing && (a == 9 || z == -8 || z == 8 && a > 2)
                        || pier && a == 2 && z < 41 || collector && (a == 7 || z == 48);
                if (edge) set(x, DECK + 1, z, (x + z) % 6 == 0 ? lights : rails);
                if (collector && a >= 4 && a <= 5 && z >= 43 && z <= 46) {
                    set(x, DECK + 1, z, z % 2 == 0 ? ice : rubble);
                }
                return;
            }

            // Three curved bands separated by clear gaps. Each occupied cell has one irregular fragment.
            double radius = Math.hypot(x, z + 512.0);
            if (radius < 551 || radius > 649) return;
            int cellX = Math.floorDiv(x, 8), cellZ = Math.floorDiv(z, 8);
            long sample = BeltField.mix(seed ^ (long) cellX * 341873128712L ^ (long) cellZ * 132897987541L);
            int rx = cellX * 8 + 2 + (int) (sample & 3), rz = cellZ * 8 + 2 + (int) (sample >>> 2 & 3);
            double fragmentRadius = Math.hypot(rx, rz + 512.0);
            boolean inBand = fragmentRadius >= 553 && fragmentRadius <= 566
                    || fragmentRadius >= 581 && fragmentRadius <= 603
                    || fragmentRadius >= 626 && fragmentRadius <= 647;
            if (!inBand || (sample >>> 4 & 7) > (fragmentRadius < 567 ? 5 : 3)) return;
            int d = 1 + (int) (sample >>> 7 & 1);
            int distance = (x - rx) * (x - rx) + (z - rz) * (z - rz);
            if (distance > d * d) return;
            int altitude = DECK - 5 + (int) (sample >>> 8 & 7);
            set(x, altitude, z, (sample >>> 11 & 3) == 0 ? rubble : ice);
            if (distance < d * d - 1) set(x, altitude - 1, z, rubble);
        }
    }
}
