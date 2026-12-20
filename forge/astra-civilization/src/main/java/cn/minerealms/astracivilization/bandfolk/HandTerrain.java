package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcTask;
import cn.minerealms.astracivilization.storage.NpcTask.Outcome;
import cn.minerealms.astracivilization.storage.NpcTask.Reason;
import java.util.BitSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.fml.ModList;

final class HandTerrain {
    enum Kind { WEED, GRADE, PLATFORM, PAVE, INSPECT }
    private enum Cell { DONE, ALTERED, BLOCKED, NO_MATERIAL }
    private record Draft(UUID commander, Kind kind, GlobalPos start) {}
    private static final Map<ServerPlayer, Draft> drafts = new WeakHashMap<>();
    private static final int MAX_SIZE = 9;

    static final class Project {
        final Kind kind;
        final GlobalPos start;
        final BlockPos end;
        int cursor;
        long nextWork;
        UUID requester;
        private UUID worker;
        private long reservedUntil;
        private BlockPos approachTarget;
        private Vec3 lastApproach;
        private long approachDeadline;
        private Path approachPath;
        private final BitSet finished = new BitSet();
        private boolean waiting;
        private int lastFailedCell = -1, repeats;
        private Reason lastFailure;

        Project(Kind kind, GlobalPos start, BlockPos end, int cursor) {
            this.kind = kind;
            this.start = start;
            this.end = end;
            this.cursor = cursor;
            finished.set(0, Math.min(cursor, size()));
        }

        private int width() { return Math.abs(end.getX() - start.pos().getX()) + 1; }
        int size() { return width() * (Math.abs(end.getZ() - start.pos().getZ()) + 1); }
        int completed() { return finished.cardinality(); }
        long[] finishedCells() { return finished.toLongArray(); }

        void restoreFinishedCells(long[] cells) {
            finished.clear();
            finished.or(BitSet.valueOf(cells));
            if (finished.length() > size()) finished.clear(size(), finished.length());
            if (finished.get(cursor)) nextCell();
        }

        private void nextCell() {
            int next = finished.nextClearBit(cursor + 1);
            cursor = next < size() ? next : finished.nextClearBit(0);
        }

        private BlockPos position() {
            return start.pos().offset(cursor % width() * Integer.signum(end.getX() - start.pos().getX()), 0,
                    cursor / width() * Integer.signum(end.getZ() - start.pos().getZ()));
        }
    }

    static void select(ServerPlayer player, BandData.Band band, Kind kind) {
        if (kind == Kind.INSPECT && !ModList.get().isLoaded("gtceu")) {
            drafts.remove(player);
            tell(player, "inspect_unavailable");
            return;
        }
        drafts.put(player, new Draft(band.commander, kind, null));
        tell(player, kind == Kind.INSPECT ? "inspect_target" : "first_corner");
    }

    static void pause(HandEntity hand, boolean playerOrder) {
        var d = hand.getPersistentData().getCompound(NpcTask.KEY);
        if (!d.getBoolean("Active") || !"PLAYER".equals(d.getString("Origin"))) return;
        var band = BandData.get((ServerLevel) hand.level()).forHand(hand.getUUID());
        if (band != null && band.project != null && hand.getUUID().equals(band.project.worker)) {
            stopApproach(band.project, hand);
            band.project.reservedUntil = 0;
        }
        new NpcTask(hand).end(playerOrder ? Outcome.INTERVENED : Outcome.INTERRUPTED,
                playerOrder ? Reason.PLAYER : Reason.INTERRUPTED);
    }

    static void cancel(ServerPlayer player, BandData.Band band) {
        Draft draft = drafts.get(player);
        if (draft != null && draft.commander.equals(band.commander)) drafts.remove(player);
        if (band.project != null && band.project.worker != null) {
            var level = player.getServer().getLevel(band.project.start.dimension());
            if (level != null && level.getEntity(band.project.worker) instanceof HandEntity hand) pause(hand, true);
        }
        band.project = null;
        BandData.get(player.serverLevel()).setDirty();
        tell(player, "cancelled");
    }

    static boolean mark(ServerPlayer player, BlockPos pos) {
        Draft draft = drafts.get(player);
        if (draft == null) return false;
        var level = player.serverLevel();
        var data = BandData.get(level);
        var band = data.managed(player.getUUID(), draft.commander);
        if (band == null || !player.isAlive() || player.isSpectator()) {
            drafts.remove(player);
            return false;
        }
        if (draft.kind == Kind.INSPECT) return markController(player, pos, level, data, band);
        if (!pos.closerToCenterThan(player.position(), 8) || !editable(level, pos)
                || level.isOutsideBuildHeight(pos.above(4)) || level.isOutsideBuildHeight(pos.below(3))
                || !level.mayInteract(player, pos) || level.getBlockEntity(pos) != null
                || !solidTop(level, pos)) {
            tell(player, "invalid_corner");
            return true;
        }
        if (draft.start == null || !draft.start.dimension().equals(level.dimension())) {
            drafts.put(player, new Draft(draft.commander, draft.kind, GlobalPos.of(level.dimension(), pos.immutable())));
            tell(player, "second_corner");
            return true;
        }
        var first = draft.start.pos();
        if (!validSize(first, pos)) {
            tell(player, "too_large");
            return true;
        }
        for (BlockPos cell : BlockPos.betweenClosed(first, new BlockPos(pos.getX(), first.getY(), pos.getZ()))) {
            if (!editable(level, cell) || !level.mayInteract(player, cell)) {
                tell(player, "protected");
                return true;
            }
        }
        band.project = new Project(draft.kind, draft.start, pos.immutable(), 0);
        drafts.remove(player);
        data.setDirty();
        tell(player, "assigned");
        return true;
    }

    private static boolean markController(ServerPlayer player, BlockPos pos, ServerLevel level, BandData data, BandData.Band band) {
        if (!pos.closerToCenterThan(player.position(), 8) || !level.hasChunkAt(pos) || !level.mayInteract(player, pos)
                || !ModList.get().isLoaded("gtceu") || !GregTechInspection.isController(level, pos)) {
            tell(player, "inspect_invalid");
            return true;
        }
        var controller = pos.immutable();
        var project = new Project(Kind.INSPECT, GlobalPos.of(level.dimension(), controller), controller, 0);
        project.requester = player.getUUID();
        band.project = project;
        drafts.remove(player);
        data.setDirty();
        tell(player, "inspect_assigned");
        return true;
    }

    static boolean validSize(BlockPos first, BlockPos end) {
        return Math.abs((long)end.getX() - first.getX()) < MAX_SIZE && Math.abs((long)end.getZ() - first.getZ()) < MAX_SIZE
                && Math.abs((long)end.getY() - first.getY()) <= 3;
    }

    static boolean work(ServerLevel level, HandEntity hand, BandData.Band band) {
        var project = band.project;
        if (project == null || !project.start.dimension().equals(level.dimension())
                || !project.start.pos().closerToCenterThan(hand.position(), 48)) return false;
        long now = level.getGameTime();
        if (project.reservedUntil > now && !hand.getUUID().equals(project.worker)) return false;
        if (now < project.nextWork) return !project.waiting;
        var task = new NpcTask(hand);
        long started = System.nanoTime();
        task.begin(project.kind.name(), project.position(), "PLAYER");
        try {
            return perform(level, hand, band, project, task);
        } finally {
            task.decision(started);
        }
    }

    private static boolean perform(ServerLevel level, HandEntity hand, BandData.Band band, Project project, NpcTask task) {
        boolean inspecting = project.kind == Kind.INSPECT;
        task.action(inspecting ? NpcTask.Action.INSPECT : NpcTask.Action.WORK_CELL);
        var ground = project.position();
        if (!level.hasChunkAt(ground)) return defer(level, hand, project, true, Reason.UNLOADED);
        if (!inspecting && (!ForgeEventFactory.getMobGriefingEvent(level, hand) || !editable(level, ground)))
            return defer(level, hand, project, true, Reason.DENIED);
        if (!ground.closerToCenterThan(hand.position(), 4.5)) return travel(level, hand, project, ground);
        if (inspecting) return inspect(level, hand, band, project, ground);
        hand.getLookControl().setLookAt(ground.getX() + .5, ground.getY() + .5, ground.getZ() + .5, 30, 30);
        Cell result = switch (project.kind) {
            case WEED -> weed(level, hand, ground);
            case GRADE -> grade(level, hand, band, ground);
            case PLATFORM -> level.getBlockState(ground).isAir()
                    ? place(level, hand, band, ground, Blocks.COBBLESTONE) : Cell.DONE;
            case PAVE -> pave(level, hand, band, ground);
            case INSPECT -> throw new IllegalStateException("Inspection uses its own work routine");
        };
        if (result == Cell.NO_MATERIAL) {
            var block = project.kind == Kind.PLATFORM ? Blocks.COBBLESTONE :
                    project.kind == Kind.PAVE ? Blocks.STONE_BRICKS : Blocks.DIRT;
            task.missing(block.asItem(), 1);
            return defer(level, hand, project, project.kind != Kind.PLATFORM, Reason.MISSING);
        }
        if (result == Cell.BLOCKED) return travel(level, hand, project, ground);
        stopApproach(project, hand);
        reserve(project, hand, level.getGameTime());
        // One mutation per crew, even if several workers arrive on the same tick.
        project.waiting = false;
        project.nextWork = level.getGameTime() + 5;
        if (result == Cell.DONE) advance(level, hand, band, project);
        else {
            task.progress();
            hand.swing(InteractionHand.MAIN_HAND);
        }
        return true;
    }

    private static boolean inspect(ServerLevel level, HandEntity hand, BandData.Band band, Project project, BlockPos controller) {
        if (!canTouch(level, hand, controller)) return travel(level, hand, project, controller);
        var players = level.getServer().getPlayerList();
        var requester = project.requester != null && band.canManage(project.requester) ? players.getPlayer(project.requester) : null;
        if (requester == null) requester = players.getPlayer(band.commander);
        if (requester == null) return defer(level, hand, project, false, Reason.OFFLINE);
        var report = ModList.get().isLoaded("gtceu") ? GregTechInspection.inspect(level, controller)
                : Component.translatable("bandfolk.terrain.inspect_unavailable");
        if (report == null) return defer(level, hand, project, false, Reason.WORLD_CHANGED);
        hand.getLookControl().setLookAt(controller.getX() + .5, controller.getY() + .5, controller.getZ() + .5, 30, 30);
        requester.sendSystemMessage(Component.translatable("bandfolk.terrain.inspect_report", hand.getDisplayName(), report));
        stopApproach(project, hand);
        advance(level, hand, band, project);
        return true;
    }

    private static boolean travel(ServerLevel level, HandEntity hand, Project project, BlockPos ground) {
        long now = level.getGameTime();
        var position = hand.position();
        if (!ground.equals(project.approachTarget) || !hand.getUUID().equals(project.worker)
                || project.lastApproach.distanceToSqr(position) >= .25) {
            project.approachTarget = ground.immutable();
            project.lastApproach = position;
            project.approachDeadline = now + 50;
        }
        var navigation = hand.getNavigation();
        boolean followingRoute = project.approachPath != null && navigation.getPath() == project.approachPath && !navigation.isDone();
        if (now >= project.approachDeadline || !followingRoute && !approach(level, hand, ground)) {
            stopApproach(project, hand);
            return defer(level, hand, project, true, Reason.UNREACHABLE);
        }
        project.approachPath = navigation.getPath();
        reserve(project, hand, now);
        project.waiting = false;
        project.nextWork = now + 6;
        return true;
    }

    private static void stopApproach(Project project, HandEntity hand) {
        if (project.approachPath != null && hand.getNavigation().getPath() == project.approachPath)
            hand.getNavigation().stop();
        project.approachTarget = null;
        project.approachPath = null;
    }

    private static void reserve(Project project, HandEntity hand, long now) {
        project.worker = hand.getUUID();
        project.reservedUntil = now + 30;
    }

    private static boolean defer(ServerLevel level, HandEntity hand, Project project, boolean tryAnotherCell, Reason reason) {
        new NpcTask(hand).end(Outcome.FAILED, reason);
        stopApproach(project, hand);
        project.repeats = project.lastFailedCell == project.cursor && project.lastFailure == reason
                ? Math.min(4, project.repeats + 1) : 0;
        project.lastFailedCell = project.cursor;
        project.lastFailure = reason;
        project.reservedUntil = 0;
        if (tryAnotherCell) project.nextCell();
        project.waiting = true;
        project.nextWork = level.getGameTime() + (20L << project.repeats);
        return false;
    }

    private static void advance(ServerLevel level, HandEntity hand, BandData.Band band, Project project) {
        new NpcTask(hand).end(Outcome.SUCCESS, Reason.NONE);
        project.lastFailedCell = -1;
        project.finished.set(project.cursor);
        if (project.completed() == project.size()) band.project = null;
        else project.nextCell();
        project.waiting = false;
        project.nextWork = level.getGameTime() + 5;
        BandData.get(level).setDirty();
    }

    private static boolean approach(ServerLevel level, HandEntity hand, BlockPos ground) {
        var sites = new LinkedHashSet<BlockPos>();
        for (var offset : BlockPos.betweenClosed(ground.offset(-2, -3, -2), ground.offset(2, 1, 2))) {
            if (!canStand(level, hand, offset)) continue;
            var feet = offset.above();
            Vec3 eyes = Vec3.atBottomCenterOf(feet).add(0, hand.getEyeHeight(), 0);
            if (ground.closerToCenterThan(eyes, 4.5)
                    && (canTouch(level, hand, ground, eyes, ground.getCenter())
                        || canTouch(level, hand, ground, eyes, ground.getCenter().add(0, .49, 0)))) sites.add(feet);
        }
        for (var feet : sites.stream().sorted(java.util.Comparator.comparingDouble(pos -> pos.distToCenterSqr(hand.position()))).toList()) {
            if (hand.walkTo(feet, .95)) return true;
        }
        return false;
    }

    private static boolean canStand(ServerLevel level, HandEntity hand, BlockPos ground) {
        return !hand.blockPosition().equals(ground.above()) && solidTop(level, ground)
                && level.getBlockState(ground.above()).isAir() && level.getBlockState(ground.above(2)).isAir();
    }

    private static boolean canTouch(ServerLevel level, HandEntity hand, BlockPos pos) {
        return canTouch(level, hand, pos, pos.getCenter());
    }

    private static boolean canTouch(ServerLevel level, HandEntity hand, BlockPos pos, Vec3 point) {
        return canTouch(level, hand, pos, hand.getEyePosition(), point);
    }

    private static boolean canTouch(ServerLevel level, HandEntity hand, BlockPos pos, Vec3 eyes, Vec3 point) {
        var hit = level.clip(new ClipContext(eyes, point,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, hand));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    private static Cell weed(ServerLevel level, HandEntity hand, BlockPos ground) {
        for (int y = 3; y >= -1; y--) {
            BlockPos pos = ground.offset(0, y, 0);
            if (!isWeed(level.getBlockState(pos))) continue;
            return canTouch(level, hand, pos) && level.destroyBlock(pos, false, hand) ? Cell.ALTERED : Cell.BLOCKED;
        }
        return Cell.DONE;
    }

    private static Cell grade(ServerLevel level, HandEntity hand, BandData.Band band, BlockPos ground) {
        var overhead = level.getBlockState(ground.above(4));
        if (!overhead.isAir() && !isWeed(overhead)) return Cell.DONE;
        for (int y = 3; y > 0; y--) {
            BlockPos pos = ground.above(y);
            var state = level.getBlockState(pos);
            if (isWeed(state)) {
                return canTouch(level, hand, pos) && level.destroyBlock(pos, false, hand) ? Cell.ALTERED : Cell.BLOCKED;
            } else if (looseGround(state)) {
                return canTouch(level, hand, pos) && level.destroyBlock(pos, true, hand) ? Cell.ALTERED : Cell.BLOCKED;
            } else if (!state.isAir()) return Cell.DONE;
        }
        if (!level.getBlockState(ground).isAir()) return Cell.DONE;
        BlockPos fill = ground;
        while (fill.getY() > ground.getY() - 2 && level.getBlockState(fill.below()).isAir()) fill = fill.below();
        return solidTop(level, fill.below()) ? place(level, hand, band, fill, Blocks.DIRT) : Cell.DONE;
    }

    private static Cell pave(ServerLevel level, HandEntity hand, BandData.Band band, BlockPos ground) {
        var state = level.getBlockState(ground);
        if (!state.isAir() && !looseGround(state) && !state.is(Blocks.DIRT_PATH)) return Cell.DONE;
        for (int height = 1; height <= 2; height++) {
            var pos = ground.above(height);
            var obstacle = level.getBlockState(pos);
            if (isWeed(obstacle))
                return canTouch(level, hand, pos) && level.destroyBlock(pos, false, hand) ? Cell.ALTERED : Cell.BLOCKED;
            if (!obstacle.isAir()) return Cell.DONE;
        }
        if (!solidTop(level, ground.below())) return Cell.DONE;
        return place(level, hand, band, ground, Blocks.STONE_BRICKS);
    }

    private static boolean looseGround(BlockState state) {
        return state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.ROOTED_DIRT) || state.is(Blocks.SAND) || state.is(Blocks.RED_SAND) || state.is(Blocks.GRAVEL);
    }

    private static Cell place(ServerLevel level, HandEntity hand, BandData.Band band, BlockPos pos, Block block) {
        var shape = block.defaultBlockState();
        if ((!canTouch(level, hand, pos) && !canTouch(level, hand, pos, pos.getCenter().add(0, 0.49, 0)))
                || !level.isUnobstructed(shape, pos, CollisionContext.empty())) return Cell.BLOCKED;
        var box = BandService.container(level, band.strongbox);
        if (box == null) return Cell.NO_MATERIAL;
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            if (!box.getItem(slot).is(block.asItem())) continue;
            if (!level.setBlockAndUpdate(pos, shape) || !level.getBlockState(pos).equals(shape)) return Cell.BLOCKED;
            box.removeItem(slot, 1);
            box.setChanged();
            return Cell.ALTERED;
        }
        return Cell.NO_MATERIAL;
    }

    private static boolean isWeed(BlockState state) {
        return state.is(Blocks.GRASS) || state.is(Blocks.TALL_GRASS) || state.is(Blocks.FERN) || state.is(Blocks.LARGE_FERN);
    }

    private static boolean solidTop(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        var state = level.getBlockState(pos);
        return state.is(Blocks.DIRT_PATH) || state.isFaceSturdy(level, pos, Direction.UP);
    }

    private static boolean editable(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos) && VillageTerritories.at(level, pos) == null;
    }

    private static void tell(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("bandfolk.terrain." + key), true);
    }

    private HandTerrain() {}
}
