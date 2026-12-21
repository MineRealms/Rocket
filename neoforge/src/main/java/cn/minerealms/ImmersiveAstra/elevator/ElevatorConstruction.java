package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.station.StationSystems;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import cn.minerealms.ImmersiveAstra.station.lighting.StationLighting;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.data.block.GTBlocks;
import it.unimi.dsi.fastutil.ints.Int2IntLinkedOpenHashMap;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

/** Persistent construction cursors. Writes only to empty cells and requests at most one missing chunk per job. */
final class ElevatorConstruction extends SavedData {
    private static final int PRICE = 128;
    private static final int PLACEMENTS_PER_TICK = 640;
    private static final int DECK_MIN_Y = -13;
    private static final int DECK_MAX_Y = 67;
    private static final int UPDATE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final ResourceLocation GTCA_CASING =
            ResourceLocation.fromNamespaceAndPath("gtca", "space_elevator_base_casing");
    private static final TicketType<UUID> BUILD_TICKET = TicketType.create(
            "astra_heavy_elevator_build", Comparator.<UUID>naturalOrder(), 40);
    private enum Material {
        FLOOR, CASING, GLASS, LAMP, LADDER_NORTH, LADDER_SOUTH, LADDER_EAST, LADDER_WEST, WALKWAY,
        STEEL, DECK, ROBUST, ZPM, UVH, ZB, ASSEMBLY, COIL, COLD, CONTROL, CPU, FRAME, POWER, VENT;

        static Material kepler(String id) {
            return switch (id) {
                case "north" -> LADDER_NORTH;
                case "south" -> LADDER_SOUTH;
                case "west" -> LADDER_WEST;
                case "east" -> LADDER_EAST;
                default -> valueOf(id.toUpperCase(java.util.Locale.ROOT));
            };
        }

        private BlockState cached;

        BlockState state() {
            return switch (this) {
                case FLOOR -> block("s0_floor").defaultBlockState();
                case WALKWAY -> GTBlocks.CASING_STAINLESS_CLEAN.get().defaultBlockState();
                case CASING -> block("s0_casing").defaultBlockState();
                case GLASS -> block("s0_window").defaultBlockState();
                case LAMP -> StationLighting.DECK.get().facing(Direction.DOWN);
                case LADDER_NORTH -> ladder(Direction.NORTH);
                case LADDER_SOUTH -> ladder(Direction.SOUTH);
                case LADDER_EAST -> ladder(Direction.EAST);
                case LADDER_WEST -> ladder(Direction.WEST);
                case STEEL -> GTBlocks.CASING_STEEL_SOLID.get().defaultBlockState();
                default -> {
                    if (cached == null) cached = TitanFitout.casing(name().toLowerCase(java.util.Locale.ROOT));
                    yield cached;
                }
            };
        }

        private static BlockState ladder(Direction direction) {
            return ElevatorSystems.SERVICE_LADDER.get().defaultBlockState().setValue(LadderBlock.FACING, direction);
        }
    }

    private record BuildChunk(int x, int z, int[] placements) {}

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("immersiveastra", id));
    }

    private static final class Plans {
        static final List<BuildChunk> KEPLER = KeplerPlan.sections(id -> Material.kepler(id).ordinal(), BuildChunk::new);
        static final List<BuildChunk> ORBITAL = createPlan();
        static final Material[] MATERIALS = Material.values();
    }

    private static boolean consumeMaterial(Inventory inventory, Item material) {
        int available = 0;
        for (var stack : inventory.items) if (stack.is(material)) available += stack.getCount();
        if (available < PRICE) return false;
        int remaining = PRICE;
        for (var stack : inventory.items) {
            if (!stack.is(material)) continue;
            int amount = Math.min(remaining, stack.getCount());
            stack.shrink(amount);
            remaining -= amount;
            if (remaining == 0) break;
        }
        inventory.setChanged();
        return true;
    }

    private static List<BuildChunk> createPlan() {
        List<BuildChunk> sections = new ArrayList<>();
        for (int cz = -8; cz < 8; cz++) {
            for (int cx = -8; cx < 8; cx++) {
                List<Integer> placements = new ArrayList<>();
                for (int y = DECK_MIN_Y; y <= DECK_MAX_Y; y++) {
                    for (int z = cz * 16; z < cz * 16 + 16; z++) {
                        for (int x = cx * 16; x < cx * 16 + 16; x++) {
                            Material material = orbitalCell(x, y, z);
                            if (material != null) {
                                placements.add((x & 255) | ((y & 255) << 8) | ((z & 255) << 16)
                                        | (material.ordinal() << 24));
                            }
                        }
                    }
                }
                if (!placements.isEmpty()) sections.add(new BuildChunk(cx, cz,
                        placements.stream().mapToInt(Integer::intValue).toArray()));
            }
        }
        // Start around the south boarding bridge and work outwards.
        sections.sort(Comparator.comparingInt(chunk -> Math.abs(chunk.x) + Math.abs(chunk.z + 6)));
        return List.copyOf(sections);
    }

    private static Material orbitalCell(int x, int y, int z) {
        int ax = radius(x), az = radius(z);
        boolean zFace = az >= ax;
        int outward = zFace ? az : ax;
        int tangent = zFace ? x : z;
        boolean lift = tangent == 0 && outward == 87;
        if (lift && y >= -12 && y <= 49) {
            return zFace ? z < 0 ? Material.LADDER_NORTH : Material.LADDER_SOUTH
                    : x < 0 ? Material.LADDER_WEST : Material.LADDER_EAST;
        }
        if (tangent == 0 && outward == 86 && y >= -12 && y < 49) return Material.CASING;
        if (y == -13 && (outward >= 50 && outward < 86 && near(tangent, 17, 4)
                || outward >= 81 && outward < 89 && inside(tangent, 22))) return Material.WALKWAY;
        if (y == 25 && z >= -121 && z < -92 && x >= -5 && x < 6) return Material.FLOOR;
        if (y == 48 && outward >= 64 && outward < 95 && inside(tangent, 5)) return Material.WALKWAY;

        if (outward < 96 && Math.min(ax, az) < 78 && outward >= 56) {
            if (y >= 24 && y < 26 || y >= 44 && y < 46) {
                if (y == 45) return Material.WALKWAY;
                return y == 44 && x % 8 == 0 && z % 8 == 0 ? Material.LAMP : Material.FLOOR;
            }
            if (y >= 26 && y < 44) {
                boolean outerWall = outward >= 93 || Math.min(ax, az) >= 75 && outward >= 78;
                boolean innerWall = outward < 59;
                if (outerWall) {
                    boolean moduleDoor = outward >= 93 && y < 34
                            && (inside(tangent, 5) || near(tangent, 56, 5));
                    if (moduleDoor) return null;
                    boolean glazing = y >= 34 && y < 38 && outward >= 93
                            && (near(tangent, 13, 3) || near(tangent, 28, 3)
                            || near(tangent, 44, 3) || near(tangent, 70, 3));
                    return glazing ? Material.GLASS : Material.CASING;
                }
                if (innerWall || outward >= 67 && outward < 93
                        && (tangent == -47 || tangent == -21 || tangent == 21 || tangent == 47)) {
                    return Material.CASING;
                }
            }
        }

        if (outward < 64 && (y >= 46 && y < 49 || y >= 65 && y < 68)) {
            return y == 65 && x % 16 == 0 && z % 16 == 0 ? Material.LAMP : Material.FLOOR;
        }
        if (outward >= 64 && outward < 67 && y >= 49 && y < 65) {
            if (inside(tangent, 5) && y < 57) return null;
            return y >= 54 && y < 61 && (near(tangent, 20, 4)
                    || near(tangent, 33, 4) || near(tangent, 46, 4)) ? Material.GLASS : Material.CASING;
        }
        return null;
    }

    private static boolean near(int coordinate, int centre, int radius) {
        return inside(coordinate - centre, radius) || inside(coordinate + centre, radius);
    }

    private static boolean inside(int coordinate, int radius) {
        return coordinate >= -radius && coordinate < radius;
    }

    private static int radius(int coordinate) {
        return coordinate >= 0 ? coordinate : -coordinate - 1;
    }

    private enum GroundMaterial {
        STEEL, REINFORCED, DECK;

        BlockState state() {
            return switch (this) {
                case STEEL -> GTBlocks.CASING_STEEL_SOLID.get().defaultBlockState();
                case REINFORCED -> GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get().defaultBlockState();
                case DECK -> GTBlocks.CASING_STAINLESS_CLEAN.get().defaultBlockState();
            };
        }
    }

    private static final class Ground {
        static final int[] CELLS = read();
        static final GroundMaterial[] MATERIALS = GroundMaterial.values();
    }

    private static int[] read() {
        try (var resource = ElevatorConstruction.class.getResourceAsStream(
                "/data/immersiveastra/heavy_ground_structure.json")) {
            if (resource == null) throw new IllegalStateException("Missing heavy elevator ground structure");
            var cells = new Int2IntLinkedOpenHashMap();
            for (var entry : JsonParser.parseReader(new InputStreamReader(resource, StandardCharsets.UTF_8)).getAsJsonArray()) {
                var volume = entry.getAsJsonObject();
                JsonArray min = volume.getAsJsonArray("min"), max = volume.getAsJsonArray("max");
                int material = GroundMaterial.valueOf(volume.get("material").getAsString().toUpperCase(Locale.ROOT)).ordinal();
                for (int x = min.get(0).getAsInt(); x < max.get(0).getAsInt(); x++)
                    for (int z = min.get(2).getAsInt(); z < max.get(2).getAsInt(); z++)
                        for (int y = min.get(1).getAsInt(); y < max.get(1).getAsInt(); y++) {
                            int position = ((x + 128) << 16) | ((z + 128) << 8) | (y + 128);
                            cells.put(position, position | material << 24);
                        }
            }
            // Group nearby world writes and do each column from the foundation up.
            int[] ordered = cells.keySet().toIntArray();
            java.util.Arrays.sort(ordered);
            for (int i = 0; i < ordered.length; i++) ordered[i] = cells.get(ordered[i]);
            return TitanFitout.append(ordered);
        } catch (IOException error) {
            throw new IllegalStateException("Cannot read the heavy elevator ground structure", error);
        }
    }


    private static final class Job {
        // Keep old construction cursors attached to their original chunk order.
        boolean kepler = true;
        List<BuildChunk> sections() { return kepler ? Plans.KEPLER : Plans.ORBITAL; }

        final UUID owner;
        final BlockPos controller;
        final boolean orbit;
        final boolean heavy;
        int index;
        int step;
        boolean done;

        Job(UUID owner, BlockPos controller, boolean orbit, boolean heavy) {
            this.owner = owner;
            this.controller = controller;
            this.orbit = orbit;
            this.heavy = heavy;
        }
    }

    private final Map<BlockPos, Job> jobs = new LinkedHashMap<>();

    private static ElevatorConstruction get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(ElevatorConstruction::new, ElevatorConstruction::load),
                "immersiveastra_elevator_construction");
    }

    private static ElevatorConstruction load(CompoundTag root, HolderLookup.Provider registries) {
        var data = new ElevatorConstruction();
        for (var value : root.getList("Jobs", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) value;
            if (!row.hasUUID("Owner")) continue;
            var job = new Job(row.getUUID("Owner"), BlockPos.of(row.getLong("Controller")),
                    row.getBoolean("Orbit"), row.getBoolean("Heavy"));
            job.kepler = row.getBoolean("Kepler");
            job.index = Math.max(0, row.getInt("Index"));
            job.step = Math.max(0, row.getInt("Step"));
            job.done = row.getBoolean("Done") && (!job.heavy || job.orbit || job.index >= Ground.CELLS.length);
            data.jobs.put(job.controller, job);
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        var jobsNbt = new ListTag();
        for (var job : jobs.values()) {
            var row = new CompoundTag();
            row.putUUID("Owner", job.owner);
            row.putLong("Controller", job.controller.asLong());
            row.putBoolean("Orbit", job.orbit);
            row.putBoolean("Heavy", job.heavy);
            row.putBoolean("Kepler", job.kepler);
            row.putInt("Index", job.index);
            row.putInt("Step", job.step);
            row.putBoolean("Done", job.done);
            jobsNbt.add(row);
        }
        root.put("Jobs", jobsNbt);
        return root;
    }

    static void status(ElevatorTerminalMachine terminal, List<Component> text) {
        if (!(terminal.getLevel() instanceof ServerLevel level)) return;
        var job = get(level).jobs.get(terminal.getPos());
        if (job == null || job.heavy != terminal.layout.heavy) {
            if (terminal.layout.heavy && !terminal.layout.ground)
                text.add(Component.translatable("astra.lift.price", PRICE, casing().getDescription()));
            return;
        }
        int progress = job.done ? 100 : !job.heavy ? 0 : job.orbit
                ? 100 * job.index / Math.max(1, job.sections().size()) : 100 * job.index / Math.max(1, Ground.CELLS.length);
        text.add(Component.translatable("astra.lift.progress", progress));
    }

    static double progress(ServerLevel level, BlockPos controller) {
        var job = get(level).jobs.get(controller);
        if (job == null || !job.heavy) return 0;
        if (job.done) return 1;
        int total = job.orbit ? job.sections().size() : Ground.CELLS.length;
        return Math.clamp((double) job.index / Math.max(1, total), 0.0, 1.0);
    }

    static boolean finished(ServerLevel level, BlockPos controller) {
        var job = get(level).jobs.get(controller);
        return job != null && job.done && job.heavy;
    }

    private static Item casing() {
        return BuiltInRegistries.ITEM.getOptional(GTCA_CASING).orElse(StationSystems.CASING_ITEM.get());
    }

    static void request(ServerPlayer player, ElevatorTerminalMachine machine) {
        var level = player.serverLevel();
        if (!player.mayBuild() || !player.isAlive() || player.isSpectator() || machine.getLevel() != level
                || !machine.isFormed() || !player.blockPosition().closerThan(machine.getPos(), 8)
                || !ElevatorRoutes.owned(level, machine.getPos(), player.getUUID())) {
            player.displayClientMessage(Component.translatable("astra.lift.owner"), true);
            return;
        }
        boolean orbit = !machine.layout.ground;
        if (orbit && !machine.layout.heavy) return;
        var data = get(level);
        var pos = machine.getPos().immutable();
        var previous = data.jobs.get(pos);
        if (previous != null && previous.heavy == machine.layout.heavy) {
            player.displayClientMessage(Component.translatable(previous.done ? "astra.lift.built" : "astra.lift.building"), true);
            return;
        }
        var origin = orbit ? pos.offset(0, -26, 83) : machine.layout.groundDatum(pos, machine.getFrontFacing());
        int radius = machine.layout.heavy ? (orbit ? 121 : 114) : 17;
        int bottom = origin.getY() + (machine.layout.heavy ? -13 : 0);
        int top = origin.getY() + (machine.layout.heavy ? orbit ? 69 : 192 : 10);
        if (bottom < level.getMinBuildHeight() || top >= level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(AABB.encapsulatingFullBlocks(origin.offset(-radius, 0, -radius), origin.offset(radius, 1, radius)))
                || machine.layout.heavy && machine.getFrontFacing() != Direction.NORTH) {
            player.displayClientMessage(Component.translatable("astra.lift.bounds"), true);
            return;
        }
        if (orbit && !player.isCreative() && !consumeMaterial(player.getInventory(), casing())) {
            player.displayClientMessage(Component.translatable("astra.lift.price", PRICE, casing().getDescription()), true);
            return;
        }
        var job = new Job(player.getUUID(), pos, orbit, machine.layout.heavy);
        if (!orbit && !ElevatorGroundAccess.install(machine)) {
            player.displayClientMessage(Component.translatable("astra.lift.blocked"), true);
            return;
        }
        job.done = !job.heavy;
        data.jobs.put(pos, job);
        data.setDirty();
        player.displayClientMessage(Component.translatable(job.done ? "astra.lift.built" : "astra.lift.building"), true);
    }

    static void tick(ServerLevel level) {
        if (level == null) return;
        var data = get(level);
        for (var job : data.jobs.values()) {
            if (job.done || !job.heavy || !level.hasChunkAt(job.controller)
                    || !ElevatorRoutes.owned(level, job.controller, job.owner)
                    || !(MetaMachine.getMachine(level, job.controller) instanceof ElevatorTerminalMachine machine)
                    || !machine.isFormed() || !machine.layout.heavy || machine.getFrontFacing() != Direction.NORTH) continue;
            int before = job.index, step = job.step;
            if (job.orbit) orbit(level, job);
            else ground(level, job);
            if (before != job.index || step != job.step || job.done) {
                data.setDirty();
                if (job.done) {
                    if (job.orbit) ElevatorRoutes.readyForPassengers(machine);
                    var player = level.getServer().getPlayerList().getPlayer(job.owner);
                    if (player != null) player.displayClientMessage(Component.translatable("astra.lift.built"), false);
                }
                return;
            }
        }
    }

    private static boolean ready(ServerLevel level, Job job, BlockPos pos) {
        if (level.hasChunkAt(pos)) return true;
        level.getChunkSource().addRegionTicket(BUILD_TICKET, new ChunkPos(pos), 1, job.owner);
        return false;
    }

    private static boolean clear(ServerLevel level, BlockPos pos) {
        for (var player : level.players()) if (player.getBoundingBox().intersects(new AABB(pos))) return false;
        return true;
    }

    private static void ground(ServerLevel level, Job job) {
        var origin = ElevatorTerminalLayout.heavyGroundDatum(job.controller);
        var pos = new BlockPos.MutableBlockPos();
        int end = Math.min(Ground.CELLS.length, job.index + 704);
        for (; job.index < end; job.index++) {
            int cell = Ground.CELLS[job.index];
            pos.set(origin.getX() + ((cell >>> 16) & 255) - 128, origin.getY() + (cell & 255) - 128,
                    origin.getZ() + ((cell >>> 8) & 255) - 128);
            if (!ready(level, job, pos)) return;
            if (!level.isEmptyBlock(pos)) continue;
            if (!clear(level, pos)) return;
            level.setBlock(pos, (cell >>> 24) < Ground.MATERIALS.length
                        ? Ground.MATERIALS[cell >>> 24].state() : TitanFitout.state(cell >>> 24), UPDATE_FLAGS);
        }
        job.done = job.index >= Ground.CELLS.length;
    }

    private static void orbit(ServerLevel level, Job job) {
        var origin = job.controller.offset(0, -26, 83);
        var pos = new BlockPos.MutableBlockPos();
        if (job.index >= job.sections().size()) {
            job.done = true;
            return;
        }
        var chunk = job.sections().get(job.index);
        int end = Math.min(chunk.placements.length, job.step + PLACEMENTS_PER_TICK);
        for (; job.step < end; job.step++) {
            int cell = chunk.placements[job.step];
            pos.set(origin.getX() + (byte) cell, origin.getY() + (byte) (cell >>> 8),
                    origin.getZ() + (byte) (cell >>> 16));
            if (!ready(level, job, pos)) return;
            var target = Plans.MATERIALS[cell >>> 24].state();
            if (!level.isEmptyBlock(pos) && !ElevatorAccessPlan.oldRung(level.getBlockState(pos), target)) continue;
            if (!clear(level, pos)) return;
            level.setBlock(pos, target, UPDATE_FLAGS);
        }
        if (job.step >= chunk.placements.length) {
            job.step = 0;
            job.index++;
        }
        job.done = job.index >= job.sections().size();
    }
}
