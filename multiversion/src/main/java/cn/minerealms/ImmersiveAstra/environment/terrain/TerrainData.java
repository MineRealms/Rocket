package cn.minerealms.ImmersiveAstra.environment.terrain;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Persists unfinished projects, excavated stock, and manually placed terrain blocks. */
final class TerrainData extends SavedData {
    static final int WRITES_PER_CELL = 64;
    private static final int MAX_JOBS = 16;
    private static final int WORK_BUDGET = 24;
    private static final int OPERATIONS_PER_JOB = 3;
    private static final int STAGED_FLAGS = Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_INVISIBLE;

    private final Map<UUID, Work> jobs = new LinkedHashMap<>();
    private final Map<UUID, List<ItemStack>> excavated = new HashMap<>();
    private final Map<ResourceLocation, Set<Long>> placed = new HashMap<>();
    private final Map<UUID, Preview> previews = new HashMap<>();
    private boolean applying;
    private int turn;

    private record Preview(TerrainPlan plan, long until) {}

    static TerrainData of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(TerrainData::new, TerrainData::load), "astra_terrain_works");
    }

    boolean wasPlaced(ServerLevel level, BlockPos pos) {
        return placed.getOrDefault(level.dimension().location(), Set.of()).contains(pos.asLong());
    }

    void trackPlacement(ServerLevel level, BlockPos pos, BlockState state) {
        if (applying || !TerrainPlan.trackPlaced(state)) return;
        if (placed.computeIfAbsent(level.dimension().location(), key -> new HashSet<>()).add(pos.asLong())) setDirty();
    }

    void removePlacement(ServerLevel level, BlockPos pos) {
        if (applying) return;
        var positions = placed.get(level.dimension().location());
        if (positions != null && positions.remove(pos.asLong())) setDirty();
    }

    void resetPreview(UUID owner) {
        previews.remove(owner);
    }

    void inspectOrStart(ServerPlayer player, TerrainPlan plan) {
        UUID owner = player.getUUID();
        long now = player.server.overworld().getGameTime();
        var previous = previews.get(owner);
        if (plan.changes().isEmpty()) {
            if (plan.climateColumns() > 0) say(player, "waiting_climate");
            else say(player, "no_work", plan.obstacleColumns());
            resetPreview(owner);
            return;
        }
        if (previous == null || previous.until < now || !previous.plan.equals(plan)) {
            previews.put(owner, new Preview(plan, now + 240));
            int cells = (plan.changes().size() + WRITES_PER_CELL - 1) / WRITES_PER_CELL;
            say(player, "preview", Component.translatable(plan.mode().key()), plan.changes().size(),
                    plan.obstacleColumns(), plan.required(), plan.mode().material().getDescription(), cells);
            return;
        }
        previews.remove(owner);
        if (jobs.size() >= MAX_JOBS || jobs.containsKey(owner) || jobs.values().stream().anyMatch(job -> job.area.overlaps(plan.area()))) {
            say(player, "busy");
            return;
        }
        jobs.put(owner, new Work(plan.area(), plan.mode(), plan.changes()));
        setDirty();
        say(player, "started", plan.changes().size());
    }

    boolean hasJob(UUID owner) {
        return jobs.containsKey(owner);
    }

    void status(ServerPlayer player) {
        var job = jobs.get(player.getUUID());
        if (job != null) say(player, "progress", job.index, job.changes.size(), job.successful, job.skipped);
    }

    void cancel(ServerPlayer player) {
        var work = jobs.remove(player.getUUID());
        if (work != null) {
            setDirty();
            say(player, "cancelled", work.successful);
        }
    }

    void tick(MinecraftServer server) {
        if (server.getTickCount() % 200 == 0) {
            long now = server.overworld().getGameTime();
            previews.values().removeIf(preview -> preview.until < now);
        }
        if (server.getTickCount() % 10 == 0) {
            for (var player : server.getPlayerList().getPlayers()) collect(player);
        }
        if (jobs.isEmpty()) return;
        var owners = new ArrayList<>(jobs.keySet());
        int start = Math.floorMod(turn++, owners.size());
        int budget = WORK_BUDGET;
        for (int i = 0; i < owners.size() && budget > 0; i++) {
            UUID owner = owners.get((start + i) % owners.size());
            var player = server.getPlayerList().getPlayer(owner);
            var job = jobs.get(owner);
            if (player == null || player.isSpectator() || !player.mayBuild()
                    || !player.level().dimension().equals(job.area.dimension())) continue;
            for (int n = 0; n < OPERATIONS_PER_JOB && budget > 0 && job.index < job.changes.size(); n++, budget--) {
                if (!advance(player, job)) break;
            }
            if (job.index >= job.changes.size()) {
                jobs.remove(owner);
                setDirty();
                say(player, "done", job.successful, job.skipped);
            }
        }
    }

    /** Package-visible for the commissioning test to run one normal queue step. */
    boolean advance(ServerPlayer player, Work job) {
        if (job.index >= job.changes.size()) return false;
        var level = player.serverLevel();
        var work = job.changes.get(job.index);
        var pos = work.pos();
        if (!level.hasChunkAt(pos)) {
            job.notice(player, "waiting_chunk");
            return false;
        }
        if (!level.getBlockState(pos).equals(work.before()) || wasPlaced(level, pos)
                || !TerrainPlan.permitted(level, player, pos)
                || work.before().hasBlockEntity()
                || !work.before().isAir() && !level.getBlockState(pos.above()).isAir()
                || work.before().isAir() && !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                || !work.after().isAir() && !level.getEntities(player, new AABB(pos)).isEmpty()) {
            job.index++;
            job.skipped++;
            setDirty();
            return true;
        }
        if (!TerrainPlan.climateReady(level, pos, job.mode)) {
            job.notice(player, "waiting_climate");
            return false;
        }
        var inv = player.getInventory();
        Item ingredient = work.after().isAir() ? Items.AIR : job.mode.material();
        boolean cell = job.successful % WRITES_PER_CELL == 0;
        Item charge = TerrainEngineering.POWER_CELL.get();
        if (!player.isCreative() && !has(inv, ingredient, cell ? charge : Items.AIR)) {
            job.notice(player, "no_supplies");
            return false;
        }
        applying = true;
        try {
            if (!work.before().isAir() && NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, work.before(), player)).isCanceled()) {
                job.skipped++;
            } else if (!level.getBlockState(pos).equals(work.before())) {
                job.skipped++;
            } else {
                // A protection callback may consume or replace inventory. Recheck before staging the work.
                if (!player.isCreative() && !has(inv, ingredient, cell ? charge : Items.AIR)) {
                    job.notice(player, "no_supplies");
                    return false;
                }
                ItemStack building = player.isCreative() ? ItemStack.EMPTY : take(inv, ingredient);
                ItemStack power = player.isCreative() || !cell ? ItemStack.EMPTY : take(inv, charge);
                inv.setChanged();
                if (replace(level, player, work)) {
                    if (!player.isCreative() && work.after().isAir()) {
                        var drops = Block.getDrops(work.before(), level, pos, null, player, new ItemStack(Items.IRON_PICKAXE));
                        for (var drop : drops) hold(player.getUUID(), drop);
                    }
                    job.successful++;
                    job.waiting = "";
                } else {
                    hold(player.getUUID(), building);
                    hold(player.getUUID(), power);
                    job.skipped++;
                }
            }
            job.index++;
            setDirty();
            return true;
        } finally {
            applying = false;
        }
    }

    private static boolean replace(ServerLevel level, ServerPlayer player, TerrainPlan.Change work) {
        var pos = work.pos();
        var before = work.before();
        var after = work.after();
        if (!after.isAir() && !level.isUnobstructed(after, pos, net.minecraft.world.phys.shapes.CollisionContext.empty())) return false;
        var snapshot = BlockSnapshot.create(level.dimension(), level, pos, STAGED_FLAGS);
        if (!level.setBlock(pos, after, STAGED_FLAGS)) return false;
        if (!after.isAir() && EventHooks.onBlockPlace(player, snapshot, Direction.UP)) {
            if (level.getBlockState(pos).equals(after)) snapshot.restore(3);
            return false;
        }
        if (!level.getBlockState(pos).equals(after)) return false;
        level.sendBlockUpdated(pos, before, after, Block.UPDATE_ALL);
        level.updateNeighborsAt(pos, after.getBlock());
        before.updateIndirectNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
        after.updateNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
        after.updateIndirectNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
        return true;
    }

    private static boolean has(Inventory inventory, Item material, Item charge) {
        return (material == Items.AIR || inventory.countItem(material) > 0)
                && (charge == Items.AIR || inventory.countItem(charge) > 0);
    }

    private static ItemStack take(Inventory inventory, Item item) {
        if (item == Items.AIR) return ItemStack.EMPTY;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot).is(item)) return inventory.removeItem(slot, 1);
        }
        throw new IllegalStateException("Terrain material disappeared during a server-thread transaction");
    }

    private void hold(UUID owner, ItemStack stack) {
        if (stack.isEmpty()) return;
        var cache = excavated.computeIfAbsent(owner, key -> new ArrayList<>());
        for (var stored : cache) {
            if (!ItemStack.isSameItemSameComponents(stored, stack)) continue;
            int move = Math.min(stack.getCount(), stored.getMaxStackSize() - stored.getCount());
            stored.grow(move);
            stack.shrink(move);
            if (stack.isEmpty()) return;
        }
        cache.add(stack.copy());
    }

    private void collect(ServerPlayer player) {
        var owner = player.getUUID();
        var items = excavated.get(owner);
        if (items == null || items.isEmpty() || player.isSpectator() || player.isCreative()) return;
        var iter = items.iterator();
        int budget = 4;
        while (iter.hasNext() && budget-- > 0) {
            var stack = iter.next();
            int count = stack.getCount();
            player.getInventory().add(stack);
            if (count != stack.getCount()) setDirty();
            if (stack.isEmpty()) iter.remove();
        }
        if (items.isEmpty()) excavated.remove(owner);
    }

    private static void say(ServerPlayer player, String status, Object... data) {
        if (player.connection != null) player.displayClientMessage(Component.translatable("immersiveastra.terrain." + status, data), true);
    }

    @Override
    public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        var projects = new ListTag();
        jobs.forEach((owner, job) -> {
            var row = job.save();
            row.putUUID("Owner", owner);
            projects.add(row);
        });
        tag.put("Projects", projects);

        var material = new ListTag();
        excavated.forEach((owner, items) -> {
            var row = new CompoundTag();
            row.putUUID("Owner", owner);
            var stacks = new ListTag();
            for (var item : items) stacks.add(item.save(registries));
            row.put("Items", stacks);
            material.add(row);
        });
        tag.put("Material", material);

        var occupied = new CompoundTag();
        placed.forEach((dimension, blocks) -> occupied.putLongArray(dimension.toString(), blocks.stream().mapToLong(Long::longValue).toArray()));
        tag.put("Placed", occupied);
        return tag;
    }

    static TerrainData load(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        var data = new TerrainData();
        for (Tag entry : tag.getList("Projects", Tag.TAG_COMPOUND)) {
            var record = (CompoundTag) entry;
            var work = Work.load(record);
            if (work != null && record.hasUUID("Owner")) data.jobs.put(record.getUUID("Owner"), work);
        }
        for (Tag entry : tag.getList("Material", Tag.TAG_COMPOUND)) {
            var record = (CompoundTag) entry;
            if (!record.hasUUID("Owner")) continue;
            UUID owner = record.getUUID("Owner");
            for (Tag item : record.getList("Items", Tag.TAG_COMPOUND)) data.hold(owner, ItemStack.parseOptional(registries,(CompoundTag) item));
        }
        var occupied = tag.getCompound("Placed");
        for (String key : occupied.getAllKeys()) {
            var dimension = ResourceLocation.tryParse(key);
            if (dimension == null) continue;
            var blocks = new HashSet<Long>();
            for (long pos : occupied.getLongArray(key)) blocks.add(pos);
            data.placed.put(dimension, blocks);
        }
        return data;
    }

    static final class Work {
        final TerrainSelection area;
        final TerrainPlan.Mode mode;
        final List<TerrainPlan.Change> changes;
        int index;
        int successful;
        int skipped;
        private String waiting = "";

        Work(TerrainSelection area, TerrainPlan.Mode mode, List<TerrainPlan.Change> changes) {
            this.area = area;
            this.mode = mode;
            this.changes = changes;
        }

        void notice(ServerPlayer player, String state) {
            if (!waiting.equals(state)) say(player, state);
            waiting = state;
        }

        CompoundTag save() {
            var row = area.save();
            row.putString("Mode", mode.name());
            row.putInt("Index", index);
            row.putInt("Wrote", successful);
            row.putInt("Skipped", skipped);
            var operations = new ListTag();
            for (var change : changes) {
                var state = new CompoundTag();
                state.putLong("Pos", change.pos().asLong());
                state.put("Before", NbtUtils.writeBlockState(change.before()));
                state.put("After", NbtUtils.writeBlockState(change.after()));
                operations.add(state);
            }
            row.put("Changes", operations);
            return row;
        }

        static Work load(CompoundTag row) {
            var area = TerrainSelection.read(row);
            if (area == null) return null;
            TerrainPlan.Mode mode;
            try { mode = TerrainPlan.Mode.valueOf(row.getString("Mode")); }
            catch (IllegalArgumentException invalid) { return null; }
            var changes = new ArrayList<TerrainPlan.Change>();
            var blocks = BuiltInRegistries.BLOCK.asLookup();
            for (Tag entry : row.getList("Changes", Tag.TAG_COMPOUND)) {
                var op = (CompoundTag) entry;
                changes.add(new TerrainPlan.Change(BlockPos.of(op.getLong("Pos")),
                        NbtUtils.readBlockState(blocks, op.getCompound("Before")), NbtUtils.readBlockState(blocks, op.getCompound("After"))));
            }
            var work = new Work(area, mode, List.copyOf(changes));
            work.index = Math.min(changes.size(), Math.max(0, row.getInt("Index")));
            work.successful = row.getInt("Wrote");
            work.skipped = row.getInt("Skipped");
            return work;
        }
    }
}
