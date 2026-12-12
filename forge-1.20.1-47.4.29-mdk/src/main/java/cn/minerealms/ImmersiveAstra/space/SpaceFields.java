package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class SpaceFields {
    // An even-width cube covers offsets -3 through +4, including the device block.
    static final int LOWER = -3;
    static final int UPPER = 4;
    private static final int SECTION_WIDTH = 16;
    private static final int LAST_LOCAL = SECTION_WIDTH - 1;
    private static final ConcurrentMap<Level, Index> LEVELS = new ConcurrentHashMap<>();

    enum Kind { HEAT, GRAVITY }

    private static final class Index {
        private final ConcurrentMap<Long, Coverage> heat = new ConcurrentHashMap<>();
        private final ConcurrentMap<Long, Coverage> gravity = new ConcurrentHashMap<>();

        private ConcurrentMap<Long, Coverage> sections(Kind kind) {
            return kind == Kind.HEAT ? heat : gravity;
        }

        private boolean isEmpty() {
            return heat.isEmpty() && gravity.isEmpty();
        }
    }

    private static final class Coverage {
        private final Set<BlockPos> sources = new HashSet<>();
        // Each entry covers one X row at a local Y and Z. Readers see only complete snapshots.
        private volatile short[] rows = new short[SECTION_WIDTH * SECTION_WIDTH];

        private boolean contains(BlockPos pos) {
            return (rows[row(pos.getY() & LAST_LOCAL, pos.getZ() & LAST_LOCAL)] & (1 << (pos.getX() & LAST_LOCAL))) != 0;
        }

        private void add(BlockPos center, int x, int y, int z) {
            if (!sources.add(center)) return;
            var next = rows.clone();
            mark(next, center, x, y, z);
            rows = next;
        }

        private Coverage remove(BlockPos center, int x, int y, int z) {
            if (!sources.remove(center)) return this;
            if (sources.isEmpty()) return null;
            var next = new short[SECTION_WIDTH * SECTION_WIDTH];
            for (var source : sources) mark(next, source, x, y, z);
            rows = next;
            return this;
        }

        private static void mark(short[] rows, BlockPos center, int sectionX, int sectionY, int sectionZ) {
            int x = center.getX() - SectionPos.sectionToBlockCoord(sectionX);
            int y = center.getY() - SectionPos.sectionToBlockCoord(sectionY);
            int z = center.getZ() - SectionPos.sectionToBlockCoord(sectionZ);
            int minX = Math.max(0, x + LOWER);
            int maxX = Math.min(LAST_LOCAL, x + UPPER);
            int mask = ((1 << (maxX - minX + 1)) - 1) << minX;
            int maxY = Math.min(LAST_LOCAL, y + UPPER);
            int minZ = Math.max(0, z + LOWER);
            int maxZ = Math.min(LAST_LOCAL, z + UPPER);
            for (int localY = Math.max(0, y + LOWER); localY <= maxY; localY++) {
                for (int localZ = minZ; localZ <= maxZ; localZ++) {
                    rows[row(localY, localZ)] |= (short) mask;
                }
            }
        }

        private static int row(int y, int z) {
            return y * SECTION_WIDTH + z;
        }
    }

    private SpaceFields() {}

    public static boolean heated(Level level, BlockPos pos) {
        return contains(level, Kind.HEAT, pos);
    }

    public static boolean gravity(Level level, BlockPos pos) {
        return contains(level, Kind.GRAVITY, pos);
    }

    private static boolean contains(Level level, Kind kind, BlockPos pos) {
        var index = LEVELS.get(level);
        if (index == null) return false;
        var coverage = index.sections(kind).get(SectionPos.asLong(pos));
        return coverage != null && coverage.contains(pos);
    }

    static void add(Level level, Kind kind, BlockPos center) {
        LEVELS.compute(level, (ignored, existing) -> {
            var index = existing == null ? new Index() : existing;
            update(index.sections(kind), center.immutable(), true);
            return index;
        });
    }

    static void remove(Level level, Kind kind, BlockPos center) {
        LEVELS.computeIfPresent(level, (ignored, index) -> {
            update(index.sections(kind), center, false);
            return index.isEmpty() ? null : index;
        });
    }

    @SubscribeEvent public static void levelUnloaded(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) LEVELS.remove(level);
    }

    private static void update(ConcurrentMap<Long, Coverage> sections, BlockPos center, boolean add) {
        int maxX = SectionPos.blockToSectionCoord(center.getX() + UPPER);
        int maxY = SectionPos.blockToSectionCoord(center.getY() + UPPER);
        int maxZ = SectionPos.blockToSectionCoord(center.getZ() + UPPER);
        for (int x = SectionPos.blockToSectionCoord(center.getX() + LOWER); x <= maxX; x++) {
            for (int y = SectionPos.blockToSectionCoord(center.getY() + LOWER); y <= maxY; y++) {
                for (int z = SectionPos.blockToSectionCoord(center.getZ() + LOWER); z <= maxZ; z++) {
                    long section = SectionPos.asLong(x, y, z);
                    if (add) {
                        sections.computeIfAbsent(section, ignored -> new Coverage()).add(center, x, y, z);
                    } else {
                        var coverage = sections.get(section);
                        if (coverage != null && coverage.remove(center, x, y, z) == null) sections.remove(section);
                    }
                }
            }
        }
    }
}
