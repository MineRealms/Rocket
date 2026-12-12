package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.Astra;

import java.util.Set;
import java.util.HashSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.world.level.Level;

/** Immutable fields, indexed only in intersecting sections. No block scans on the entity tick path. */
@EventBusSubscriber(modid = Astra.MOD_ID)
public final class SpaceFields {
    enum Kind { HEAT, GRAVITY }
    record Field(BlockPos origin, int width, int strength, Set<BlockPos> cells) {
        Field(BlockPos origin, int width, int strength) {
            this(origin, width, strength, Set.of());
        }

        void writeCells(CompoundTag tag) {
            if (!cells.isEmpty()) tag.putLongArray("SealedCells", cells.stream().mapToLong(BlockPos::asLong).toArray());
        }

        static Set<BlockPos> readCells(CompoundTag tag) {
            if (!tag.contains("SealedCells", Tag.TAG_LONG_ARRAY)) return Set.of();
            var cells = new HashSet<BlockPos>();
            for (long cell : tag.getLongArray("SealedCells")) cells.add(BlockPos.of(cell));
            return Set.copyOf(cells);
        }

        BlockPos min() { int d = 1 - width / 2; return origin.offset(d, d, d); }
        BlockPos max() { int d = width / 2; return origin.offset(d, d, d); }
        int volume() { return width == 0 ? cells.size() : width * width * width; }

        boolean contains(BlockPos pos) {
            int x = pos.getX() - origin.getX(), y = pos.getY() - origin.getY(), z = pos.getZ() - origin.getZ();
            if (width == 0) {
                return !cells.isEmpty() && cells.contains(new BlockPos(x, y, z));
            }
            int r = width / 2;
            return x > -r && x <= r && y > -r && y <= r && z > -r && z <= r;
        }

        void sections(LongConsumer consumer) {
            if (width > 0) visit(min(), max(), consumer);
            else {
                if (!cells.isEmpty()) {
                    var keys = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
                    for (var cell : cells) {
                        long key = SectionPos.asLong(origin.offset(cell));
                        if (keys.add(key)) consumer.accept(key);
                    }
                }
            }
        }

        private static void visit(BlockPos min, BlockPos max, LongConsumer consumer) {
            for (int x = min.getX() >> 4; x <= max.getX() >> 4; x++)
                for (int y = min.getY() >> 4; y <= max.getY() >> 4; y++)
                    for (int z = min.getZ() >> 4; z <= max.getZ() >> 4; z++)
                        consumer.accept(SectionPos.asLong(x, y, z));
        }
    }

    private static final Map<Level, Index> LEVELS = new ConcurrentHashMap<>();
    private static final class Index {
        final Map<Long, Map<BlockPos, Field>> heat = new ConcurrentHashMap<>();
        final Map<Long, Map<BlockPos, Field>> gravity = new ConcurrentHashMap<>();
        Map<Long, Map<BlockPos, Field>> sections(Kind kind) { return kind == Kind.HEAT ? heat : gravity; }
    }

    private SpaceFields() {}

    public static boolean heated(Level level, BlockPos pos) { return strength(level, Kind.HEAT, pos) > 0; }
    public static boolean gravity(Level level, BlockPos pos) { return gravityPercent(level, pos) > 0; }
    public static int gravityPercent(Level level, BlockPos pos) { return strength(level, Kind.GRAVITY, pos); }

    private static int strength(Level level, Kind kind, BlockPos pos) {
        var index = LEVELS.get(level);
        if (index == null) return 0;
        var sources = index.sections(kind).get(SectionPos.asLong(pos));
        int max = 0;
        if (sources != null) for (var field : sources.values()) {
            if (field.strength > max && field.contains(pos)) max = field.strength;
            if (max == 100) break;
        }
        return max;
    }

    static void replace(Level level, Kind kind, BlockPos source, Field old, Field next) {
        if (next == null && !LEVELS.containsKey(level)) return;
        var index = LEVELS.computeIfAbsent(level, key -> new Index());
        var sections = index.sections(kind);
        if (old != null) old.sections(key -> sections.computeIfPresent(key, (k, fields) -> {
            fields.remove(source);
            return fields.isEmpty() ? null : fields;
        }));
        if (next != null) next.sections(key ->
                sections.computeIfAbsent(key, k -> new ConcurrentHashMap<>()).put(source, next));
        if (kind == Kind.HEAT && old != null) SpaceEnvironment.exposeField(level, old);
    }

    @SubscribeEvent public static void levelUnloaded(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) LEVELS.remove(level);
    }
}
