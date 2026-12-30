package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.environment.industry.EcoGrid;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The level owns each gas inventory once. Regulators only supply and read it. */
public final class HabitatRooms {
    private static final int MAX_CHECKS = 32;
    private static final int PUMP_COST = 200;
    private static final int TRANSFER_LIMIT = 8;
    private final Runnable dirty;
    private final Long2ObjectOpenHashMap<Room> index = new Long2ObjectOpenHashMap<>();
    private final Set<Room> rooms = new LinkedHashSet<>();
    private final Map<HabitatController, HabitatSeal.Result> controls = new LinkedHashMap<>();

    HabitatRooms(Runnable dirty) {
        this.dirty = dirty;
    }

    private static final class Room {
        final LongSet cells;
        final List<HabitatController> machines = new ArrayList<>();
        UUID id = UUID.randomUUID();
        HabitatSeal.Result seal;
        // Gas and oxygen in kPa-blocks, warmth in degree-blocks relative to absolute zero.
        int gas, oxygen, warmth, humidity, dust, acid, heat;
        boolean active;

        Room(LongSet cells) { this.cells = cells; }
        int size() { return cells.size(); }
        int pressure() { return gas / size(); }
        int partial() { return oxygen / size(); }
        int moisture() { return humidity / size(); }
        int temperature() { return (warmth + heat * 4) / size() - 273; }
        int capacity() {
            // A powered greenhouse can replace up to four degrees of electric heating.
            return Math.max(0, (298 * size() - warmth - heat * 4) / 4);
        }
        boolean ready() { return seal != null && seal.sealed(); }
        boolean breathable() {
            return ready() && pressure() >= 65 && partial() >= 13 && dust < 60 && acid < 40;
        }

        Habitats.Snapshot snapshot() {
            return new Habitats.Snapshot(id, breathable(), temperature(), moisture() >= 40, pressure(), active);
        }

        void migrate(HabitatController machine) {
            gas = machine.pressure * size();
            oxygen = gas / 5;
            warmth = (machine.temperature + 273) * size();
            humidity = machine.moisture * size();
        }

        CompoundTag save() {
            var tag = new CompoundTag();
            tag.putUUID("id", id);
            tag.putLongArray("cells", cells.toLongArray());
            tag.putIntArray("stock", new int[] {gas, oxygen, warmth, humidity, dust, acid, heat});
            return tag;
        }

        static Room read(CompoundTag tag) {
            var cells = tag.getLongArray("cells");
            int[] stock = tag.getIntArray("stock");
            if (!tag.hasUUID("id") || cells.length < 1 || cells.length > 1024 || stock.length != 7) return null;
            var room = new Room(new LongOpenHashSet(cells));
            room.id = tag.getUUID("id");
            room.gas = net.minecraft.util.Mth.clamp(stock[0], 0, 95 * room.size());
            room.oxygen = net.minecraft.util.Mth.clamp(stock[1], 0, room.gas);
            room.warmth = net.minecraft.util.Mth.clamp(stock[2], 0, 3273 * room.size());
            room.humidity = net.minecraft.util.Mth.clamp(stock[3], 0, 100 * room.size());
            room.dust = Math.max(0, stock[4]);
            room.acid = Math.max(0, stock[5]);
            room.heat = Math.max(0, stock[6]);
            return room;
        }
    }

    void load(CompoundTag tag) {
        var list = tag.getList("rooms", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var room = Room.read(list.getCompound(i));
            if (room != null && room.cells.stream().noneMatch(index::containsKey)) add(room);
        }
    }

    CompoundTag save(CompoundTag tag) {
        var list = new ListTag();
        for (var room : rooms) list.add(room.save());
        tag.put("rooms", list);
        return tag;
    }

    private void add(Room room) {
        rooms.add(room);
        for (var it = room.cells.iterator(); it.hasNext();) index.put(it.nextLong(), room);
    }

    private void remove(Room room) {
        rooms.remove(room);
        for (var it = room.cells.iterator(); it.hasNext();) index.remove(it.nextLong());
    }

    static void attach(ServerLevel level, HabitatController machine) {
        if (machine.kind().needsSeal() && machine.owner() != null) RoomData.of(level).controls.put(machine, null);
    }

    static void detach(ServerLevel level, HabitatController machine) {
        if (!machine.kind().needsSeal()) return;
        var state = RoomData.of(level);
        state.controls.remove(machine);
        var room = state.at(machine.interior());
        if (room != null) {
            room.machines.remove(machine);
            room.seal = null;
        }
    }

    private Room at(BlockPos pos) { return index.get(pos.asLong()); }

    static LongSet cells(ServerLevel level, HabitatController machine) {
        var room = RoomData.of(level).at(machine.interior());
        return room == null || !room.ready() || !room.machines.contains(machine) ? LongSet.of() : room.cells;
    }

    public static Habitats.Snapshot local(ServerLevel level, BlockPos pos) {
        var room = RoomData.of(level).at(pos);
        return room == null ? null : room.snapshot();
    }

    public static void tick(ServerLevel level) {
        var state = RoomData.of(level);
        state.check(level);
        for (var room : state.rooms) {
            if (room.ready()) state.supply(level, room);
        }
        for (var room : state.rooms) {
            if (!room.ready()) continue;
            for (var machine : room.machines) state.pumps(level, machine, room);
        }
        for (var room : state.rooms) {
            if (!room.ready()) continue;
            for (var machine : room.machines) machine.publish(level, room.snapshot(), room.moisture());
        }
    }

    private void check(ServerLevel level) {
        int budget = MAX_CHECKS;
        var checked = new HashSet<Room>();
        for (var machine : List.copyOf(controls.keySet())) {
            if (machine.isRemoved() || !level.hasChunkAt(machine.getBlockPos())) {
                detach(level, machine);
                continue;
            }
            var room = at(machine.interior());
            if (room != null && room.machines.contains(machine) && !checked.add(room)) continue;
            var seal = controls.get(machine);
            if (seal != null && seal.unchanged(level) && (room == null || room.ready())) continue;
            if (budget-- <= 0) {
                if (room != null) room.seal = null;
                machine.pause(level, null);
                continue;
            }
            rebuild(level, machine);
            // Rotate failed and changed rooms behind the rest of the queue.
            var result = controls.remove(machine);
            controls.put(machine, result);
            var now = at(machine.interior());
            if (now != null) checked.add(now);
        }
        for (var room : List.copyOf(rooms)) {
            if (!room.machines.isEmpty() || checked.contains(room)) continue;
            var pos = BlockPos.of(room.cells.iterator().nextLong());
            if (!level.hasChunkAt(pos)) continue;
            if (room.ready() && room.seal.unchanged(level)) continue;
            if (budget-- > 0) rebuild(level, null, room);
            else room.seal = null;
        }
    }

    private void rebuild(ServerLevel level, HabitatController first) {
        rebuild(level, first, at(first.interior()));
    }

    /** Resolve all overlapping old rooms before replacing any of them, including an unpowered split. */
    private void rebuild(ServerLevel level, HabitatController first, Room old) {
        var previous = new LinkedHashSet<Room>();
        var pending = new ArrayDeque<Room>();
        var next = new Long2ObjectOpenHashMap<Room>();
        var visited = new LongOpenHashSet();
        var scans = new LinkedHashMap<HabitatController, HabitatSeal.Result>();
        if (old != null && previous.add(old)) pending.add(old);
        if (first != null) {
            var seal = HabitatSeal.find(level, first.interior(), first.facing().getOpposite());
            scans.put(first, seal);
            if (!collect(seal, pending, previous, next, visited)) {
                pause(level, previous, first, seal.breach());
                return;
            }
        }
        while (!pending.isEmpty()) {
            var source = pending.removeFirst();
            for (var it = source.cells.iterator(); it.hasNext();) {
                long cell = it.nextLong();
                if (visited.contains(cell)) continue;
                var pos = BlockPos.of(cell);
                if (!level.hasChunkAt(pos)) {
                    pause(level, previous, first, pos);
                    return;
                }
                var block = level.getBlockState(pos);
                if (block.isCollisionShapeFullBlock(level, pos)
                        || block.getBlock() instanceof DoorBlock && !block.getValue(DoorBlock.OPEN)) continue;
                var seal = HabitatSeal.find(level, pos, null);
                if (!collect(seal, pending, previous, next, visited)) {
                    pause(level, previous, first, seal.breach());
                    return;
                }
            }
        }
        var fresh = new LinkedHashSet<>(next.values());
        for (var machine : controls.keySet()) {
            var seed = machine.interior();
            var found = next.get(seed.asLong());
            if (found == null && !previous.contains(at(seed))) continue;
            if (found != null && HabitatSeal.outOfRange(machine, found.cells) == null) {
                found.machines.add(machine);
                scans.put(machine, found.seal);
            } else {
                var failed = scans.get(machine);
                if (found != null) {
                    failed = new HabitatSeal.Result(LongSet.of(), HabitatSeal.outOfRange(machine, found.cells),
                            false, found.seal.states());
                }
                if (failed == null) failed = HabitatSeal.find(level, seed, machine.facing().getOpposite());
                scans.put(machine, failed);
                machine.pause(level, failed.breach());
            }
        }
        for (var room : previous) {
            remove(room);
            redistribute(level, room, next);
        }
        for (var room : fresh) {
            room.machines.sort(Comparator.comparing(HabitatController::getBlockPos));
            if (room.warmth == 0 && !room.machines.isEmpty()) {
                var machine = room.machines.get(0);
                if (machine.legacy) room.migrate(machine);
                else room.warmth = (machine.temperature + 273) * room.size();
            }
            for (var machine : room.machines) machine.legacy = false;
            add(room);
        }
        controls.putAll(scans);
        dirty.run();
    }

    private boolean collect(HabitatSeal.Result seal, ArrayDeque<Room> pending, Set<Room> previous,
                            Long2ObjectOpenHashMap<Room> next, LongSet visited) {
        var room = new Room(seal.volume());
        room.seal = seal;
        for (var it = seal.volume().iterator(); it.hasNext();) {
            long cell = it.nextLong();
            visited.add(cell);
            var old = index.get(cell);
            if (old != null && previous.add(old)) pending.add(old);
            if (seal.sealed()) next.put(cell, room);
        }
        return !seal.pending();
    }

    private void pause(ServerLevel level, Set<Room> previous, HabitatController first, BlockPos breach) {
        for (var room : previous) {
            room.seal = null;
            room.active = false;
            for (var machine : room.machines) machine.pause(level, breach);
        }
        if (first != null) first.pause(level, breach);
    }

    // Cumulative integer shares give every last unit to exactly one successor.
    private static int share(int units, int start, int end, int total) {
        return (int) ((long) units * end / total - (long) units * start / total);
    }

    private void redistribute(ServerLevel level, Room source, Long2ObjectOpenHashMap<Room> next) {
        var shares = new LinkedHashMap<Room, Integer>();
        int total = 0;
        for (var it = source.cells.iterator(); it.hasNext();) {
            var room = next.get(it.nextLong());
            if (room != null) {
                shares.merge(room, 1, Integer::sum);
                total++;
            }
        }
        if (total == 0) {
            var pos = BlockPos.of(source.cells.iterator().nextLong());
            var owner = source.machines.isEmpty() ? source.id : source.machines.get(0).owner();
            if (source.dust > 0) EcoGrid.emit(level, pos, owner, "dust", source.dust);
            if (source.acid > 0) EcoGrid.emit(level, pos, owner, "acid", source.acid);
            if (source.heat > 0) EcoGrid.emit(level, pos, owner, "heat", source.heat);
            return;
        }
        int offset = 0;
        for (var entry : shares.entrySet()) {
            var room = entry.getKey();
            int end = offset + entry.getValue();
            if (room.warmth == 0 && offset == 0) room.id = source.id;
            room.gas += share(source.gas, offset, end, total);
            room.oxygen += share(source.oxygen, offset, end, total);
            room.warmth += share(source.warmth, offset, end, total);
            room.humidity += share(source.humidity, offset, end, total);
            room.dust += share(source.dust, offset, end, total);
            room.acid += share(source.acid, offset, end, total);
            room.heat += share(source.heat, offset, end, total);
            offset = end;
        }
    }

    private void supply(ServerLevel level, Room room) {
        int size = room.size();
        int air = 0;
        boolean wet = false;
        var origin = BlockPos.of(room.cells.iterator().nextLong());
        var outside = Habitats.ambient(level, origin, false);
        for (var machine : room.machines) {
            machine.flow = machine.transfer = 0;
            machine.ventStatus = machine.exchangeStatus = "off";
            if (machine.supply(room.heat > 0 && room.temperature() <= 25)) {
                air += machine.kind().air;
                wet |= machine.humidifying;
            }
        }
        room.active = air > 0;
        if (room.active) {
            int injection = Math.min(12 * size, air * 256);
            room.gas = Math.min(95 * size, room.gas + injection);
            room.oxygen = Math.min(room.gas / 5, room.oxygen + injection / 5);
            room.warmth = approach(room.warmth, Math.max(0, 294 * size - 4 * room.heat), 4 * size);
        } else {
            room.gas = Math.max(0, room.gas - 5 * size);
            room.oxygen = Math.max(0, room.oxygen - 2 * size);
            room.warmth = approach(room.warmth, Math.max(0, outside.temperature() + 273) * size, 3 * size);
        }
        room.humidity = approach(room.humidity, wet ? size * 100 : 0, (wet ? 16 : 5) * size);
        dirty.run();
    }

    private static int approach(int current, int target, int step) {
        return current + net.minecraft.util.Mth.clamp(target - current, -step, step);
    }

    public static boolean intercept(ServerLevel level, BlockPos pos, String channel, int units) {
        var state = RoomData.of(level);
        var room = state.at(pos);
        if (room == null || !room.ready() || units <= 0) return false;
        switch (channel) {
            case "dust" -> room.dust += units;
            case "acid" -> room.acid += units;
            case "heat" -> room.heat += units;
            default -> { return false; }
        }
        state.dirty.run();
        return true;
    }

    public static BlockPos outlet(ServerLevel level, BlockPos pos) {
        for (int height = 1; height <= 65; height++) {
            var next = pos.above(height);
            if (!level.isInWorldBounds(next) || !level.hasChunkAt(next)) return null;
            var state = level.getBlockState(next);
            if (height > 1 && state.is(HabitatBlocks.PYLON.get())) {
                return level.getHeight(Heightmap.Types.MOTION_BLOCKING, next.getX(), next.getZ()) <= next.getY() + 1
                        && level.getBlockState(next.above()).isAir() ? next : null;
            }
            if (!state.is(Blocks.COPPER_BLOCK)) break;
        }
        return null;
    }

    private static HabitatController receiver(ServerLevel level, BlockPos pos, Direction direction, UUID owner) {
        for (int length = 1; length <= 17; length++) {
            var next = pos.relative(direction, length);
            if (!level.hasChunkAt(next)) return null;
            if (length > 1 && level.getBlockEntity(next) instanceof HabitatController machine
                    && machine.kind() == HabitatController.Kind.GREENHOUSE && owner.equals(machine.owner())) return machine;
            if (!level.getBlockState(next).is(Blocks.COPPER_BLOCK)) break;
        }
        return null;
    }

    public static int recover(ServerLevel level, BlockPos pos, UUID owner, int units, boolean simulate) {
        if (owner == null || units <= 0) return 0;
        var state = RoomData.of(level);
        for (var side : Direction.Plane.HORIZONTAL) {
            var target = receiver(level, pos, side, owner);
            if (target == null) continue;
            int transferred = state.receive(target, units, simulate);
            if (transferred > 0) return transferred;
        }
        return 0;
    }

    private int receive(HabitatController target, int units, boolean simulate) {
        var room = at(target.interior());
        if (room == null || !room.ready() || !target.exchange || !target.active || !target.enabled()) return 0;
        int accepted = Math.min(Math.min(TRANSFER_LIMIT, units), room.capacity());
        if (accepted > 0 && !simulate) {
            room.heat += accepted;
            dirty.run();
        }
        return accepted;
    }

    private void pumps(ServerLevel level, HabitatController machine, Room room) {
        if (machine.exchange) {
            var target = receiver(level, machine.getBlockPos(), machine.facing().getOpposite(), machine.owner());
            machine.target = target == null ? null : target.getBlockPos();
            machine.exchangeStatus = target == null ? "pipe" : "idle";
            if (target != null && room.heat > 0 && at(target.interior()) != room) {
                int accepted = receive(target, room.heat, true);
                machine.exchangeStatus = accepted == 0 ? "full" : "power";
                if (accepted > 0 && machine.active && machine.pump(PUMP_COST)) {
                    room.heat -= accepted;
                    receive(target, accepted, false);
                    machine.transfer = accepted;
                    machine.exchangeStatus = "running";
                }
            }
        }
        if (!machine.vent) return;
        machine.outlet = outlet(level, machine.getBlockPos());
        machine.ventStatus = machine.outlet == null ? "shaft" : "idle";
        if (machine.outlet == null || room.dust + room.acid + room.heat == 0) return;
        if (!machine.active || !machine.pump(PUMP_COST)) {
            machine.ventStatus = "power";
            return;
        }
        int dust = Math.min(TRANSFER_LIMIT, room.dust);
        int acid = Math.min(TRANSFER_LIMIT, room.acid);
        int heat = Math.min(TRANSFER_LIMIT, room.heat);
        room.dust -= dust;
        room.acid -= acid;
        room.heat -= heat;
        if (dust > 0) EcoGrid.emitSurface(level, machine.outlet, machine.owner(), "dust", dust);
        if (acid > 0) EcoGrid.emitSurface(level, machine.outlet, machine.owner(), "acid", acid);
        if (heat > 0) EcoGrid.emitSurface(level, machine.outlet, machine.owner(), "heat", heat);
        machine.flow = dust + acid + heat;
        machine.ventStatus = "running";
    }

    private HabitatController nearest(ServerPlayer player, Room room) {
        var level = player.serverLevel();
        var own = player.getUUID();
        var pool = room == null ? controls.keySet() : room.machines;
        return pool.stream().filter(m -> own.equals(m.owner()) && !m.isRemoved()
                && level.hasChunkAt(m.getBlockPos()) && level.getBlockEntity(m.getBlockPos()) == m)
                .min(Comparator.comparingDouble(m -> m.getBlockPos().distSqr(player.blockPosition())))
                .filter(m -> room != null || m.canConfigure(player)).orElse(null);
    }

    private static String position(BlockPos pos) {
        return pos == null ? "" : pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    public static CompoundTag describe(ServerPlayer player) {
        var state = RoomData.of(player.serverLevel());
        var room = state.at(player.blockPosition());
        var machine = state.nearest(player, room);
        if (room == null && machine != null) room = state.at(machine.interior());
        var tag = new CompoundTag();
        tag.putBoolean("present", machine != null || room != null);
        tag.putBoolean("sealed", room != null && room.ready());
        tag.putBoolean("owner", machine != null && machine.canConfigure(player));
        tag.putString("status", "ia.room." + (room == null ? "leak" : room.ready() ? "shared" : "pending"));
        tag.putString("ventStatus", "ia.room.off");
        tag.putString("exchangeStatus", "ia.room.off");
        if (room != null) {
            tag.putUUID("id", room.id);
            tag.putInt("volume", room.size());
            tag.putInt("pressure", room.pressure());
            tag.putInt("oxygen", room.partial());
            tag.putInt("temperature", room.temperature());
            tag.putInt("moisture", room.moisture());
            tag.putInt("dust", room.dust);
            tag.putInt("acid", room.acid);
            tag.putInt("heat", room.heat);
            tag.putBoolean("breathable", room.breathable());
            tag.putInt("seconds", room.breathable() ? Math.min((room.pressure() - 65) / 5,
                    (room.partial() - 13) / 2) + 1 : 0);
        }
        if (machine != null) {
            tag.putString("pos", position(machine.getBlockPos()));
            tag.putString("breach", position(machine.breach()));
            tag.putString("outlet", position(machine.outlet));
            tag.putString("target", position(machine.target));
            tag.putInt("power", machine.storedPower());
            tag.putInt("air", machine.storedOxygen());
            tag.putInt("water", machine.storedWater());
            tag.putInt("flow", machine.flow);
            tag.putInt("transfer", machine.transfer);
            tag.putBoolean("enabled", machine.enabled());
            tag.putBoolean("vent", machine.vent);
            tag.putBoolean("exchange", machine.exchange);
            tag.putString("status", "ia.room." + machine.status);
            tag.putString("ventStatus", "ia.room." + machine.ventStatus);
            tag.putString("exchangeStatus", "ia.room." + machine.exchangeStatus);
        }
        return tag;
    }

    public static Component action(ServerPlayer player, String action) {
        var state = RoomData.of(player.serverLevel());
        var machine = state.nearest(player, state.at(player.blockPosition()));
        if (machine == null || !machine.canConfigure(player) || player.isSpectator())
            return Component.translatable("ia.room.denied");
        boolean enabled;
        switch (action) {
            case "room_enable" -> {
                machine.toggleEnabled();
                enabled = machine.enabled();
            }
            case "room_vent" -> enabled = machine.vent = !machine.vent;
            case "room_exchange" -> enabled = machine.exchange = !machine.exchange;
            default -> { return Component.translatable("ia.room.denied"); }
        }
        machine.setChanged();
        return Component.translatable(enabled ? "ia.room.on" : "ia.room.off");
    }
}
