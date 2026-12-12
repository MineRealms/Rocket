package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure.Shape;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraft.world.level.Level;

/** Immutable fields, indexed only in intersecting sections. No block scans on the entity tick path. */
@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class SpaceFields {
    enum Kind { HEAT, GRAVITY }
    record Field(BlockPos origin, int width, List<Shape> rooms, int strength, Set<BlockPos> cells) {
        Field(BlockPos origin, int width, List<Shape> rooms, int strength) {
            this(origin, width, rooms, strength, Set.of());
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

        int mask() {
            int result = 0;
            for (var room : rooms) result |= 1 << room.ordinal();
            return result;
        }
        static List<Shape> rooms(int mask) {
            return java.util.Arrays.stream(Shape.values()).filter(s -> (mask & (1 << s.ordinal())) != 0).toList();
        }
        BlockPos min() { int d = 1 - width / 2; return origin.offset(d, d, d); }
        BlockPos max() { int d = width / 2; return origin.offset(d, d, d); }
        int volume() { return width == 0 ? cells.size() + rooms.stream().mapToInt(Shape::volume).sum() : width * width * width; }

        boolean contains(BlockPos pos) {
            int x = pos.getX() - origin.getX(), y = pos.getY() - origin.getY(), z = pos.getZ() - origin.getZ();
            if (width == 0) {
                for (Shape room : rooms) if (room.contains(x, y, z)) return true;
                return !cells.isEmpty() && cells.contains(new BlockPos(x, y, z));
            }
            int r = width / 2;
            return x > -r && x <= r && y > -r && y <= r && z > -r && z <= r;
        }

        void sections(LongConsumer consumer) {
            if (width > 0) visit(min(), max(), consumer);
            else {
                for (Shape room : rooms) visit(room.min(origin), room.max(origin), consumer);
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
    private record Remote(BlockPos source, Kind kind, Field field) {}
    private static final class Index {
        final Map<BlockPos, Remote> central = new ConcurrentHashMap<>();
        volatile List<Remote> distant = List.of();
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
        // The far side of the elevator can be watched without the core's chunk being in view.
        for (var remote : index.distant) {
            if (remote.kind == kind && remote.field.strength > max && remote.field.contains(pos)
                    && !level.hasChunkAt(remote.source)) max = remote.field.strength;
        }
        return max;
    }

    public static void writeStation(Level level, BlockPos anchor, CompoundTag packet) {
        var index = LEVELS.get(level);
        if (index == null || index.central.isEmpty()) return;
        var list = new ListTag();
        for (var entry : index.central.values()) {
            if (!entry.field.origin.equals(anchor)) continue;
            var tag = new CompoundTag();
            tag.putLong("Source", entry.source.asLong());
            tag.putBoolean("Heat", entry.kind == Kind.HEAT);
            tag.putInt("Strength", entry.field.strength);
            tag.putInt("Mask", entry.field.mask());
            entry.field.writeCells(tag);
            list.add(tag);
        }
        packet.putLong("FieldAnchor", anchor.asLong());
        packet.put("CentralFields", list);
    }

    public static void readStation(Level level, CompoundTag packet) {
        if (level == null || !level.isClientSide || !level.dimension().location().toString().equals(packet.getString("Dimension"))) return;
        var list = packet.getList("CentralFields", Tag.TAG_COMPOUND);
        if (list.isEmpty() && !LEVELS.containsKey(level)) return;
        var distant = new ArrayList<Remote>();
        var anchor = BlockPos.of(packet.getLong("FieldAnchor"));
        for (int i = 0; i < list.size(); i++) {
            var tag = list.getCompound(i);
            var field = new Field(anchor, 0, Field.rooms(tag.getInt("Mask")), tag.getInt("Strength"), Field.readCells(tag));
            distant.add(new Remote(BlockPos.of(tag.getLong("Source")), tag.getBoolean("Heat") ? Kind.HEAT : Kind.GRAVITY, field));
        }
        LEVELS.computeIfAbsent(level, k -> new Index()).distant = List.copyOf(distant);
    }

    static void replace(Level level, Kind kind, BlockPos source, Field old, Field next) {
        if (next == null && !LEVELS.containsKey(level)) return;
        var index = LEVELS.computeIfAbsent(level, key -> new Index());
        if (!level.isClientSide && old != null && old.width == 0) index.central.remove(source);
        if (!level.isClientSide && next != null && next.width == 0) index.central.put(source, new Remote(source, kind, next));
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
