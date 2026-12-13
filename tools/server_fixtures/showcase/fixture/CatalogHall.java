package cn.minerealms.ImmersiveAstra.showcase;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class CatalogHall {
    private static final Set<String> NAMESPACES = Set.of("immersiveastra", "bandfolk", "astrathief");
    private static final String TAG = "ia_showcase_catalog";
    private static final String ID_KEY = "ia_showcase_catalog_id";
    private static final String BLOCK_PREFIX = "block:";

    private static final int GROUND_Y = 80;
    private static final int WALL_X_MIN = -48;
    private static final int WALL_COLUMNS = 48;
    private static final int WALL_SPACING = 2;
    private static final int WALL_ROWS = 3;
    private static final int WALL_Y0 = 81;
    private static final int WALL_Z0 = -40;
    private static final int WALL_Z_STEP = 12;
    private static final int ITEMS_PER_WALL = WALL_COLUMNS * WALL_ROWS;

    private static final int PED_X0 = -224;
    private static final int PED_X_COLUMNS = 24;
    private static final int PED_SPACING = 6;
    private static final int PED_Z0 = 24;

    private static final Block FLOOR = Blocks.SMOOTH_STONE;
    private static final Block BACKING = Blocks.POLISHED_ANDESITE;
    private static final Block ACCENT = Blocks.CYAN_CONCRETE;
    private static final Block PLINTH = Blocks.GRAY_CONCRETE;
    private static final Block LIGHT = Blocks.SEA_LANTERN;

    private static int builtEntries;

    private CatalogHall() {}

    public static JsonObject build(ServerLevel level) {
        List<ResourceLocation> itemIds = sortedIds(ForgeRegistries.ITEMS.getKeys());
        List<ResourceLocation> blockIds = sortedIds(ForgeRegistries.BLOCKS.getKeys());
        JsonArray entries = new JsonArray();
        JsonArray failures = new JsonArray();
        int walls = (itemIds.size() + ITEMS_PER_WALL - 1) / ITEMS_PER_WALL;
        int rows = (blockIds.size() + PED_X_COLUMNS - 1) / PED_X_COLUMNS;
        int sections = 0;

        for (int wall = 0; wall < walls; wall++) {
            buildWall(level, wall, itemIds.size());
        }
        sections += walls;
        for (int row = 0; row < rows; row++) {
            int start = row * PED_X_COLUMNS;
            int end = Math.min(blockIds.size() - 1, start + PED_X_COLUMNS - 1);
            standingSign(level, new BlockPos(PED_X0 - 1, GROUND_Y, PED_Z0 + PED_SPACING * row),
                    "BLOCKS " + start + "-" + end, "ROW " + row, "IA CATALOG");
            sections++;
        }

        for (int i = 0; i < itemIds.size(); i++) {
            ResourceLocation id = itemIds.get(i);
            Item item = ForgeRegistries.ITEMS.getValue(id);
            if (item == null || item == Items.AIR) {
                failures.add(failure(id.toString(), "item registry has no value"));
                continue;
            }
            BlockPos pos = itemFramePos(i);
            ItemStack stack = named(new ItemStack(item), new ItemStack(item).getHoverName(), id.toString());
            GlowItemFrame frame = frame(level, pos, Direction.SOUTH, stack, id.toString());
            JsonObject entry = entry("item", id, pos);
            entry.addProperty("facing", frame.getDirection().getName());
            entries.add(entry);
        }

        buildPedestalFloor(level, rows);
        for (int i = 0; i < blockIds.size(); i++) {
            ResourceLocation id = blockIds.get(i);
            Block block = ForgeRegistries.BLOCKS.getValue(id);
            if (block == null) {
                failures.add(failure(id.toString(), "block registry has no value"));
                continue;
            }
            BlockPos pos = pedestalPos(i);
            level.setBlockAndUpdate(pos.below(), PLINTH.defaultBlockState());
            level.setBlockAndUpdate(pos.north(), BACKING.defaultBlockState());
            BlockState state = block.defaultBlockState();
            boolean tall = state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF);
            placeBlock(level, pos, block, tall);
            if (id.getPath().startsWith("station_light_strip_")) {
                int length = Integer.parseInt(id.getPath().substring("station_light_strip_".length()));
                for (int part=0;part<length;part++) level.setBlock(pos.east(part).below(),PLINTH.defaultBlockState(),2);
                block.setPlacedBy(level,pos,level.getBlockState(pos),null,ItemStack.EMPTY);
            }
            if (id.getPath().equals("habitat_gear_rescue_flare")) {
                level.getBlockTicks().clearArea(new net.minecraft.world.level.levelgen.structure.BoundingBox(pos));
            }

            boolean survived = level.getBlockState(pos).getBlock() == block;
            if (!survived) {
                level.setBlockAndUpdate(pos.north(), PLINTH.defaultBlockState());
                level.setBlockAndUpdate(pos.east(), PLINTH.defaultBlockState());
                level.setBlockAndUpdate(pos.west(), PLINTH.defaultBlockState());
                placeBlock(level, pos, block, tall);
                survived = level.getBlockState(pos).getBlock() == block;
            }

            Item item = ForgeRegistries.ITEMS.getValue(id);
            boolean placeholder = item == null || item == Items.AIR;
            ItemStack display = placeholder ? new ItemStack(Items.PAPER) : new ItemStack(item);
            Component name = placeholder ? Component.translatable(block.getDescriptionId()) : display.getHoverName();
            ItemStack stack = named(display, name, id.toString());
            BlockPos framePos = new BlockPos(pos.getX(), GROUND_Y, pos.getZ() + 1);
            frame(level, framePos, Direction.SOUTH, stack, BLOCK_PREFIX + id.toString());
            standingSign(level, new BlockPos(pos.getX(), GROUND_Y, pos.getZ() + 3),
                    "BLOCK " + i, id.toString(), placeholder ? "NO ITEM FORM" : "ITEM FORM");

            JsonObject entry = entry("block", id, pos);
            entry.addProperty("frameX", framePos.getX());
            entry.addProperty("frameY", framePos.getY());
            entry.addProperty("frameZ", framePos.getZ());
            entry.addProperty("placeholder", placeholder);
            entry.addProperty("survived", survived);
            entries.add(entry);
            if (!survived) {
                failures.add(failure(id.toString(), "block did not survive at plinth " + pos));
            }
            if (placeholder) {
                failures.add(failure(id.toString(), "no registered item form; raw block placeholder displayed"));
            }
        }

        JsonObject result = new JsonObject();
        result.addProperty("mode", "build");
        JsonObject counts = new JsonObject();
        counts.addProperty("items", itemIds.size());
        counts.addProperty("blocks", blockIds.size());
        counts.addProperty("itemWalls", walls);
        counts.addProperty("itemFrames", itemIds.size());
        counts.addProperty("blockPedestals", blockIds.size());
        counts.addProperty("blockFrames", blockIds.size());
        counts.addProperty("sectionSigns", sections);
        counts.addProperty("failures", failures.size());
        result.add("counts", counts);
        result.add("entries", entries);
        result.add("failures", failures);
        builtEntries = entries.size();
        return result;
    }

    public static JsonObject verify(ServerLevel level) {
        List<ResourceLocation> itemIds = sortedIds(ForgeRegistries.ITEMS.getKeys());
        List<ResourceLocation> blockIds = sortedIds(ForgeRegistries.BLOCKS.getKeys());
        JsonArray entries = new JsonArray();
        JsonArray failures = new JsonArray();
        Map<String, List<GlowItemFrame>> byId = new HashMap<>();
        Set<String> expected = new HashSet<>();
        int scanned = 0;
        int matched = 0;
        int missingFrames = 0;
        int duplicateFrames = 0;
        int missingBlocks = 0;

        List<GlowItemFrame> frames = level.getEntities(EntityTypeTest.forClass(GlowItemFrame.class),
                bounds(itemIds.size(), blockIds.size()), entity -> entity.getTags().contains(TAG));
        for (GlowItemFrame frame : frames) {
            scanned++;
            String id = frame.getPersistentData().getString(ID_KEY);
            if (id.isEmpty()) {
                failures.add(failure("untagged", "catalog frame without a persistent stable id"));
                continue;
            }
            byId.computeIfAbsent(id, key -> new ArrayList<>()).add(frame);
        }

        for (int i = 0; i < itemIds.size(); i++) {
            ResourceLocation id = itemIds.get(i);
            String key = id.toString();
            expected.add(key);
            BlockPos pos = itemFramePos(i);
            JsonObject entry = entry("item", id, pos);
            List<GlowItemFrame> found = byId.getOrDefault(key, List.of());
            boolean ok = checkFrame(entry, found, pos, key, failures);
            if (ok) {
                matched++;
            } else if (found.isEmpty()) {
                missingFrames++;
            }
            if (found.size() > 1) {
                duplicateFrames++;
            }
            entries.add(entry);
        }

        for (int i = 0; i < blockIds.size(); i++) {
            ResourceLocation id = blockIds.get(i);
            String key = BLOCK_PREFIX + id.toString();
            expected.add(key);
            Block block = ForgeRegistries.BLOCKS.getValue(id);
            BlockPos pos = pedestalPos(i);
            boolean present = block != null && level.getBlockState(pos).getBlock() == block;
            JsonObject entry = entry("block", id, pos);
            entry.addProperty("present", present);
            if (!present) {
                missingBlocks++;
                failures.add(failure(id.toString(), "block missing or replaced at pedestal " + pos));
            }
            BlockPos framePos = new BlockPos(pos.getX(), GROUND_Y, pos.getZ() + 1);
            List<GlowItemFrame> found = byId.getOrDefault(key, List.of());
            boolean ok = checkFrame(entry, found, framePos, key, failures);
            if (ok) {
                matched++;
            } else if (found.isEmpty()) {
                missingFrames++;
            }
            if (found.size() > 1) {
                duplicateFrames++;
            }
            entries.add(entry);
        }

        int unexpected = 0;
        for (Map.Entry<String, List<GlowItemFrame>> record : byId.entrySet()) {
            if (!expected.contains(record.getKey())) {
                unexpected += record.getValue().size();
                failures.add(failure(record.getKey(), "unexpected catalog frame"));
            }
        }

        JsonObject result = new JsonObject();
        result.addProperty("mode", "verify");
        result.addProperty("trackedFromBuilder", builtEntries);
        JsonObject counts = new JsonObject();
        counts.addProperty("items", itemIds.size());
        counts.addProperty("blocks", blockIds.size());
        counts.addProperty("framesScanned", scanned);
        counts.addProperty("matchedFrames", matched);
        counts.addProperty("missingFrames", missingFrames);
        counts.addProperty("duplicateFrames", duplicateFrames);
        counts.addProperty("missingBlocks", missingBlocks);
        counts.addProperty("unexpectedFrames", unexpected);
        counts.addProperty("failures", failures.size());
        result.add("counts", counts);
        result.add("entries", entries);
        result.add("failures", failures);
        return result;
    }

    private static void buildWall(ServerLevel level, int wall, int itemCount) {
        int z = WALL_Z0 - WALL_Z_STEP * wall;
        for (int x = WALL_X_MIN - 1; x <= WALL_X_MIN + WALL_COLUMNS * WALL_SPACING; x++) {
            for (int y = GROUND_Y; y <= WALL_Y0 + WALL_ROWS + 1; y++) {
                level.setBlockAndUpdate(new BlockPos(x, y, z), BACKING.defaultBlockState());
            }
            for (int aisle = z + 1; aisle <= z + 3; aisle++) {
                level.setBlockAndUpdate(new BlockPos(x, GROUND_Y, aisle), FLOOR.defaultBlockState());
            }
        }
        for (int col = 0; col < WALL_COLUMNS; col++) {
            level.setBlockAndUpdate(new BlockPos(WALL_X_MIN + WALL_SPACING * col, WALL_Y0 + WALL_ROWS, z),
                    ACCENT.defaultBlockState());
        }
        for (int col = 0; col < WALL_COLUMNS; col += 6) {
            level.setBlockAndUpdate(new BlockPos(WALL_X_MIN + WALL_SPACING * col, WALL_Y0, z + 3),
                    LIGHT.defaultBlockState());
        }
        int start = wall * ITEMS_PER_WALL;
        int end = Math.min(itemCount - 1, start + ITEMS_PER_WALL - 1);
        int signX = WALL_X_MIN + (WALL_COLUMNS / 2) * WALL_SPACING;
        wallSign(level, new BlockPos(signX, WALL_Y0 + WALL_ROWS + 1, z + 1), Direction.SOUTH,
                "ITEMS " + start + "-" + end, "WALL " + wall, "IA CATALOG");
    }

    private static void buildPedestalFloor(ServerLevel level, int rows) {
        int xMin = PED_X0 - 2;
        int xMax = PED_X0 + PED_SPACING * (PED_X_COLUMNS - 1) + 2;
        int zMin = PED_Z0 - 2;
        int zMax = PED_Z0 + PED_SPACING * Math.max(0, rows - 1) + 4;
        for (int x = xMin; x <= xMax; x++) {
            for (int z = zMin; z <= zMax; z++) {
                level.setBlockAndUpdate(new BlockPos(x, GROUND_Y - 1, z), FLOOR.defaultBlockState());
            }
        }
        for (int row = 0; row < rows; row++) {
            int z = PED_Z0 + PED_SPACING * row + 4;
            for (int col = 0; col < PED_X_COLUMNS; col += 4) {
                level.setBlockAndUpdate(new BlockPos(PED_X0 + PED_SPACING * col + 3, GROUND_Y, z),
                        LIGHT.defaultBlockState());
            }
        }
    }

    private static void placeBlock(ServerLevel level, BlockPos pos, Block block, boolean tall) {
        if (tall) {
            level.setBlockAndUpdate(pos, block.defaultBlockState()
                    .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
            level.setBlockAndUpdate(pos.above(), block.defaultBlockState()
                    .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
        } else {
            level.setBlockAndUpdate(pos, block.defaultBlockState());
        }
    }

    private static GlowItemFrame frame(ServerLevel level, BlockPos pos, Direction facing, ItemStack stack, String id) {
        GlowItemFrame frame = new GlowItemFrame(level, pos, facing);
        frame.setItem(stack);
        frame.setInvulnerable(true);
        frame.addTag(TAG);
        frame.getPersistentData().putString(ID_KEY, id);
        level.addFreshEntity(frame);
        return frame;
    }

    private static boolean checkFrame(JsonObject entry, List<GlowItemFrame> found, BlockPos expectedPos,
                                      String expectedId, JsonArray failures) {
        entry.addProperty("frameCount", found.size());
        if (found.isEmpty()) {
            entry.addProperty("frameOk", false);
            failures.add(failure(expectedId, "missing GlowItemFrame"));
            return false;
        }
        if (found.size() > 1) {
            failures.add(failure(expectedId, "duplicate catalog frames: " + found.size()));
        }
        GlowItemFrame frame = found.get(0);
        String itemId = expectedId.startsWith(BLOCK_PREFIX) ? expectedId.substring(BLOCK_PREFIX.length()) : expectedId;
        Item expectedItem = ForgeRegistries.ITEMS.getValue(ResourceLocation.parse(itemId));
        if (expectedId.startsWith(BLOCK_PREFIX) && (expectedItem == null || expectedItem == Items.AIR)) expectedItem = Items.PAPER;
        boolean ok = frame.getDirection() == Direction.SOUTH
                && frame.blockPosition().equals(expectedPos)
                && !frame.getItem().isEmpty()
                && frame.getItem().getItem() == expectedItem
                && frame.getItem().getCount() == 1
                && frame.isInvulnerable()
                && frame.getTags().contains(TAG)
                && expectedId.equals(frame.getPersistentData().getString(ID_KEY));
        entry.addProperty("frameOk", ok);
        if (!ok) {
            failures.add(failure(expectedId, "frame state mismatch"));
        }
        return ok && found.size() == 1;
    }

    private static ItemStack named(ItemStack stack, Component original, String id) {
        stack.setCount(1);
        stack.setHoverName(original.copy().append(Component.literal("  [" + id + "]")));
        return stack;
    }

    private static void wallSign(ServerLevel level, BlockPos pos, Direction facing, String... lines) {
        level.setBlockAndUpdate(pos, Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, facing));
        signText(level, pos, lines);
    }

    private static void standingSign(ServerLevel level, BlockPos pos, String... lines) {
        level.setBlockAndUpdate(pos, Blocks.OAK_SIGN.defaultBlockState());
        signText(level, pos, lines);
    }

    private static void signText(ServerLevel level, BlockPos pos, String... lines) {
        if (!(level.getBlockEntity(pos) instanceof SignBlockEntity sign)) {
            return;
        }
        for (int row = 0; row < lines.length && row < 4; row++) {
            sign.setText(sign.getFrontText().setMessage(row, Component.literal(lines[row])), true);
        }
        sign.setChanged();
    }

    private static BlockPos itemFramePos(int index) {
        int wall = index / ITEMS_PER_WALL;
        int slot = index % ITEMS_PER_WALL;
        int row = slot / WALL_COLUMNS;
        int col = slot % WALL_COLUMNS;
        return new BlockPos(WALL_X_MIN + WALL_SPACING * col, WALL_Y0 + row, WALL_Z0 - WALL_Z_STEP * wall + 1);
    }

    private static BlockPos pedestalPos(int index) {
        int col = index % PED_X_COLUMNS;
        int row = index / PED_X_COLUMNS;
        return new BlockPos(PED_X0 + PED_SPACING * col, GROUND_Y + 1, PED_Z0 + PED_SPACING * row);
    }

    private static AABB bounds(int itemCount, int blockCount) {
        int walls = Math.max(1, (itemCount + ITEMS_PER_WALL - 1) / ITEMS_PER_WALL);
        int rows = Math.max(1, (blockCount + PED_X_COLUMNS - 1) / PED_X_COLUMNS);
        double minX = Math.min(WALL_X_MIN - 2, PED_X0 - 4);
        double maxX = Math.max(WALL_X_MIN + WALL_COLUMNS * WALL_SPACING + 2,
                PED_X0 + PED_SPACING * (PED_X_COLUMNS - 1) + 6);
        double minY = GROUND_Y - 3;
        double maxY = GROUND_Y + 8;
        double minZ = Math.min(WALL_Z0 - WALL_Z_STEP * walls - 4, PED_Z0 - 4);
        double maxZ = Math.max(WALL_Z0 + 6, PED_Z0 + PED_SPACING * rows + 6);
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static List<ResourceLocation> sortedIds(Set<ResourceLocation> keys) {
        List<ResourceLocation> ids = new ArrayList<>();
        for (ResourceLocation id : keys) {
            if (NAMESPACES.contains(id.getNamespace())) {
                ids.add(id);
            }
        }
        ids.sort(Comparator.comparing(ResourceLocation::toString));
        return ids;
    }

    private static JsonObject entry(String kind, ResourceLocation id, BlockPos pos) {
        JsonObject entry = new JsonObject();
        entry.addProperty("kind", kind);
        entry.addProperty("id", id.toString());
        entry.addProperty("x", pos.getX());
        entry.addProperty("y", pos.getY());
        entry.addProperty("z", pos.getZ());
        return entry;
    }

    private static JsonObject failure(String id, String reason) {
        JsonObject failure = new JsonObject();
        failure.addProperty("id", id);
        failure.addProperty("reason", reason);
        return failure;
    }
}
