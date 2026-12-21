package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.station.StationData;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import it.unimi.dsi.fastutil.ints.Int2IntLinkedOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Places the permanent GT portions of the ground station from the Blender construction plan. */
final class HeavyElevatorGroundStructure extends SavedData {
    private static final int PER_TICK = 704;
    private static final TicketType<UUID> WORK = TicketType.create(
            "astra_heavy_ground_structure", Comparator.<UUID>naturalOrder(), 40);
    private final Map<UUID, Integer> progress = new LinkedHashMap<>();

    private enum Material {
        STEEL, REINFORCED, DECK;

        BlockState state() {
            return switch (this) {
                case STEEL -> GTBlocks.CASING_STEEL_SOLID.get().defaultBlockState();
                case REINFORCED -> GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get().defaultBlockState();
                case DECK -> GTBlocks.CASING_STAINLESS_CLEAN.get().defaultBlockState();
            };
        }
    }

    private static final class Plan {
        static final int[] CELLS = read();
        static final Material[] MATERIALS = Material.values();
    }

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(HeavyElevatorGroundStructure::tick);
    }

    private static int[] read() {
        try (var resource = HeavyElevatorGroundStructure.class.getResourceAsStream(
                "/data/immersiveastra/heavy_ground_structure.json")) {
            if (resource == null) throw new IllegalStateException("Missing heavy elevator ground structure");
            var cells = new Int2IntLinkedOpenHashMap();
            for (var entry : JsonParser.parseReader(new InputStreamReader(resource, StandardCharsets.UTF_8)).getAsJsonArray()) {
                var volume = entry.getAsJsonObject();
                JsonArray min = volume.getAsJsonArray("min"), max = volume.getAsJsonArray("max");
                int material = Material.valueOf(volume.get("material").getAsString().toUpperCase(Locale.ROOT)).ordinal();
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

    private static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var ground = event.getServer().overworld();
        if (ground.players().isEmpty()) return;
        var data = ground.getDataStorage().computeIfAbsent(HeavyElevatorGroundStructure::load,
                HeavyElevatorGroundStructure::new, "immersiveastra_heavy_ground_structure");
        for (var station : StationData.get(event.getServer()).elevators()) {
            var controller = station.elevatorGround();
            if (!station.isHeavyElevator() || controller == null || !ground.hasChunkAt(controller)
                    || data.progress.getOrDefault(station.id, 0) >= Plan.CELLS.length
                    || ground.players().stream().noneMatch(player -> player.blockPosition().closerThan(controller, 192))
                    || !(MetaMachine.getMachine(ground, controller) instanceof ElevatorTerminalMachine machine)
                    || !machine.isFormed()) continue;
            data.build(ground, station.id, ElevatorTerminalLayout.heavyGroundDatum(controller));
            return;
        }
    }

    private void build(ServerLevel level, UUID id, BlockPos origin) {
        var position = new BlockPos.MutableBlockPos();
        int start = progress.getOrDefault(id, 0), cursor = start;
        int end = Math.min(start + PER_TICK, Plan.CELLS.length);
        while (cursor < end) {
            int cell = Plan.CELLS[cursor];
            position.set(origin.getX() + ((cell >>> 16) & 255) - 128,
                    origin.getY() + (cell & 255) - 128, origin.getZ() + ((cell >>> 8) & 255) - 128);
            if (!level.hasChunkAt(position)) {
                level.getChunkSource().addRegionTicket(WORK, new ChunkPos(position), 1, id);
                break;
            }
            if (!level.isOutsideBuildHeight(position) && level.isEmptyBlock(position)) {
                AABB block = new AABB(position);
                if (level.players().stream().anyMatch(player -> player.getBoundingBox().intersects(block))) break;
                level.setBlock(position, (cell >>> 24) < Plan.MATERIALS.length
                        ? Plan.MATERIALS[cell >>> 24].state() : TitanFitout.state(cell >>> 24),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            cursor++;
        }
        if (cursor != start) {
            progress.put(id, cursor);
            setDirty();
        }
    }

    private static HeavyElevatorGroundStructure load(CompoundTag tag) {
        var structure = new HeavyElevatorGroundStructure();
        for (var entry : tag.getList("Routes", Tag.TAG_COMPOUND)) {
            var route = (CompoundTag) entry;
            structure.progress.put(route.getUUID("Station"), Math.max(0, route.getInt("Cursor")));
        }
        return structure;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        var routes = new ListTag();
        progress.forEach((id, cursor) -> {
            var route = new CompoundTag();
            route.putUUID("Station", id);
            route.putInt("Cursor", cursor);
            routes.add(route);
        });
        tag.put("Routes", routes);
        return tag;
    }
}
