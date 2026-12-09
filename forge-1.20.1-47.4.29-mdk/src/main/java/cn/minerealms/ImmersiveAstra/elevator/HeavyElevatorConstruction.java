package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.station.StationBlocks;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import com.gregtechceu.gtceu.common.data.GTBlocks;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Builds the heavy station's real pressure decks without replacing player blocks. */
public final class HeavyElevatorConstruction extends SavedData {
    private static final int SCHEMA = 1;
    private static final int PRICE = 128;
    private static final int PLACEMENTS_PER_TICK = 640;
    private static final int DECK_MIN_Y = -13;
    private static final int DECK_MAX_Y = 67;
    private static final int UPDATE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final ResourceLocation GTCA_CASING =
            ResourceLocation.fromNamespaceAndPath("gtca", "space_elevator_base_casing");
    private static final TicketType<UUID> BUILD_TICKET = TicketType.create(
            "astra_heavy_elevator_build", Comparator.<UUID>naturalOrder(), 40);
    private static final ThreadLocal<BlockPos.MutableBlockPos> WORK_POSITION =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    private enum Material {
        FLOOR, CASING, GLASS, LAMP, LADDER_NORTH, LADDER_SOUTH, LADDER_EAST, LADDER_WEST, WALKWAY;

        BlockState state() {
            return switch (this) {
                case FLOOR -> StationBlocks.FLOOR.get().defaultBlockState();
                case WALKWAY -> GTBlocks.CASING_STAINLESS_CLEAN.get().defaultBlockState();
                case CASING -> StationBlocks.CASING.get().defaultBlockState();
                case GLASS -> StationBlocks.WINDOW.get().defaultBlockState();
                case LAMP -> Blocks.SEA_LANTERN.defaultBlockState();
                case LADDER_NORTH -> ladder(Direction.NORTH);
                case LADDER_SOUTH -> ladder(Direction.SOUTH);
                case LADDER_EAST -> ladder(Direction.EAST);
                case LADDER_WEST -> ladder(Direction.WEST);
            };
        }

        private static BlockState ladder(Direction direction) {
            return Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, direction);
        }
    }

    private record BuildChunk(int x, int z, int[] placements) {}

    private static final class Ticket {
        int chunk;
        int block;
        int walkwayChunk;
    }

    // Deferred until the first request. No GT or Forge registry references are
    // consulted while the immutable relative plan is being assembled.
    private static final class Plans {
        static final List<BuildChunk> ORBITAL = createPlan();
        static final Material[] MATERIALS = Material.values();
        static final List<BuildChunk> WALKWAYS = ORBITAL.stream()
                .map(chunk -> new BuildChunk(chunk.x, chunk.z, Arrays.stream(chunk.placements)
                        .filter(cell -> MATERIALS[cell >>> 24] == Material.WALKWAY).toArray()))
                .filter(chunk -> chunk.placements.length > 0)
                .toList();
    }

    private final Map<UUID, Ticket> tickets = new LinkedHashMap<>();
    private int turn;

    private static HeavyElevatorConstruction storage(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                HeavyElevatorConstruction::load, HeavyElevatorConstruction::new,
                "immersiveastra_heavy_station_construction");
    }

    public static void init() {
        MinecraftForge.EVENT_BUS.addListener(HeavyElevatorConstruction::tick);
        HeavyElevatorGroundStructure.init();
    }

    public static boolean request(ServerLevel level, StationData.Station route, ServerPlayer actor) {
        if (route == null || !route.isHeavyElevator() || route.elevatorGround() == null
                || !route.owns(actor.getUUID()) || !level.dimension().equals(StationService.host(level.getServer()))) {
            return false;
        }
        var data = storage(level);
        if (data.tickets.containsKey(route.id)) return true;
        BlockPos anchor = route.anchor();
        if (anchor.getY() + DECK_MIN_Y < level.getMinBuildHeight()
                || anchor.getY() + DECK_MAX_Y >= level.getMaxBuildHeight()) {
            actor.displayClientMessage(Component.literal("轨道站的建造高度不足。"), false);
            return false;
        }
        Item casing = ForgeRegistries.ITEMS.containsKey(GTCA_CASING)
                ? ForgeRegistries.ITEMS.getValue(GTCA_CASING) : StationBlocks.CASING_ITEM.get();
        if (!actor.isCreative() && !consumeMaterial(actor.getInventory(), casing)) {
            actor.displayClientMessage(Component.literal("需要 " + PRICE + " 个 ").append(casing.getDescription()), false);
            return false;
        }
        Ticket ticket = new Ticket();
        ticket.walkwayChunk = Plans.WALKWAYS.size();
        data.tickets.put(route.id, ticket);
        data.setDirty();
        actor.displayClientMessage(Component.literal("轨道站施工已登记，施工会保留现有方块。"), false);
        return true;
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

    public static boolean complete(ServerLevel level, StationData.Station route) {
        return progress(level, route) >= 1.0;
    }

    public static double progress(ServerLevel level, StationData.Station route) {
        Ticket ticket = storage(level).tickets.get(route.id);
        if (ticket == null) return 0.0;
        if (ticket.chunk >= Plans.ORBITAL.size()) return 1.0;
        return (ticket.chunk + (double) ticket.block / Plans.ORBITAL.get(ticket.chunk).placements.length)
                / Plans.ORBITAL.size();
    }

    private static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var server = event.getServer();
        ServerLevel level = server.getLevel(StationService.host(server));
        if (level == null) return;
        var data = storage(level);
        if (data.tickets.isEmpty()) return;
        var stations = StationData.get(server);
        var active = data.tickets.entrySet().stream()
                .filter(entry -> entry.getValue().chunk < Plans.ORBITAL.size()
                        || entry.getValue().walkwayChunk < Plans.WALKWAYS.size()).toList();
        if (active.isEmpty()) return;
        var entry = active.get(Math.floorMod(data.turn++, active.size()));
        var route = stations.station(entry.getKey());
        if (route == null || route.elevatorGround() == null || !route.isHeavyElevator()) {
            data.tickets.remove(entry.getKey());
            data.setDirty();
            return;
        }
        Ticket ticket = entry.getValue();
        if (ticket.chunk < Plans.ORBITAL.size()) {
            data.buildOneChunk(level, route, ticket);
        } else {
            data.replaceWalkwayChunk(level, route, ticket);
        }
    }

    private void replaceWalkwayChunk(ServerLevel level, StationData.Station station, Ticket ticket) {
        BuildChunk batch = Plans.WALKWAYS.get(ticket.walkwayChunk);
        BlockPos anchor = station.anchor();
        ChunkPos wanted = new ChunkPos(Math.floorDiv(anchor.getX(), 16) + batch.x,
                Math.floorDiv(anchor.getZ(), 16) + batch.z);
        level.getChunkSource().addRegionTicket(BUILD_TICKET, wanted, 1, station.id);
        if (level.getChunkSource().getChunkNow(wanted.x, wanted.z) == null) return;

        var position = WORK_POSITION.get();
        BlockState previous = Material.FLOOR.state();
        BlockState walkway = Material.WALKWAY.state();
        for (int cell : batch.placements) {
            position.set(anchor.getX() + (byte) cell,
                    anchor.getY() + (byte) (cell >>> 8), anchor.getZ() + (byte) (cell >>> 16));
            if (level.getBlockState(position) == previous) level.setBlock(position, walkway, UPDATE_FLAGS);
        }
        level.getChunkSource().removeRegionTicket(BUILD_TICKET, wanted, 1, station.id);
        ticket.walkwayChunk++;
        setDirty();
    }

    private void buildOneChunk(ServerLevel level, StationData.Station station, Ticket ticket) {
        BlockPos anchor = station.anchor();
        BuildChunk batch = Plans.ORBITAL.get(ticket.chunk);
        ChunkPos wanted = new ChunkPos(Math.floorDiv(anchor.getX(), 16) + batch.x,
                Math.floorDiv(anchor.getZ(), 16) + batch.z);
        level.getChunkSource().addRegionTicket(BUILD_TICKET, wanted, 1, station.id);
        var loaded = level.getChunkSource().getChunkNow(wanted.x, wanted.z);
        if (loaded == null) return;
        var position = WORK_POSITION.get();
        int start = ticket.block;
        int end = Math.min(start + PLACEMENTS_PER_TICK, batch.placements.length);
        while (ticket.block < end) {
            int cell = batch.placements[ticket.block];
            position.set(anchor.getX() + (byte) cell,
                    anchor.getY() + (byte) (cell >>> 8), anchor.getZ() + (byte) (cell >>> 16));
            if (level.isEmptyBlock(position)) {
                AABB block = new AABB(position);
                if (level.players().stream().anyMatch(player -> player.getBoundingBox().intersects(block))) break;
                level.setBlock(position, Plans.MATERIALS[cell >>> 24].state(), UPDATE_FLAGS);
            }
            ticket.block++;
        }
        if (ticket.block == start) return;
        if (ticket.block == batch.placements.length) {
            ticket.block = 0;
            ticket.chunk++;
            level.getChunkSource().removeRegionTicket(BUILD_TICKET, wanted, 1, station.id);
            if (ticket.chunk == Plans.ORBITAL.size()) {
                var owner = level.getServer().getPlayerList().getPlayer(station.owner);
                if (owner != null) owner.displayClientMessage(Component.literal("巨型轨道站施工完成。"), false);
            }
        }
        setDirty();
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

    private static HeavyElevatorConstruction load(CompoundTag root) {
        if (root.getInt("Schema") != SCHEMA) throw new IllegalStateException("Unknown heavy station construction schema");
        var saved = new HeavyElevatorConstruction();
        for (Tag tag : root.getList("Tickets", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) tag;
            Ticket ticket = new Ticket();
            ticket.chunk = entry.getInt("Chunk");
            ticket.block = entry.getInt("Block");
            ticket.walkwayChunk = entry.getInt("WalkwayChunk");
            if (ticket.chunk < 0 || ticket.chunk > Plans.ORBITAL.size() || ticket.block < 0
                    || ticket.walkwayChunk < 0 || ticket.walkwayChunk > Plans.WALKWAYS.size()
                    || ticket.chunk == Plans.ORBITAL.size() && ticket.block != 0
                    || ticket.chunk < Plans.ORBITAL.size()
                    && ticket.block >= Plans.ORBITAL.get(ticket.chunk).placements.length
                    || saved.tickets.putIfAbsent(entry.getUUID("Station"), ticket) != null) {
                throw new IllegalStateException("Invalid heavy station construction ticket");
            }
        }
        return saved;
    }

    @Override
    public CompoundTag save(CompoundTag root) {
        root.putInt("Schema", SCHEMA);
        ListTag entries = new ListTag();
        tickets.forEach((station, ticket) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Station", station);
            entry.putInt("Chunk", ticket.chunk);
            entry.putInt("Block", ticket.block);
            entry.putInt("WalkwayChunk", ticket.walkwayChunk);
            entries.add(entry);
        });
        root.put("Tickets", entries);
        return root;
    }
}
