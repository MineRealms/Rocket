package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcSpatial;
import cn.minerealms.astracivilization.storage.NpcGroundNavigation;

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
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.fml.ModList;

final class HandTerrain {
    enum Kind {
        WEED, GRADE, PLATFORM, PAVE, INSPECT, MINE, FELL;
        boolean gathering() { return this == MINE || this == FELL; }
    }
    private enum Cell { DONE, ALTERED, BLOCKED, NO_MATERIAL }
    private record Draft(UUID commander, Kind kind, GlobalPos start) {}
    private static final Map<ServerPlayer, Draft> drafts = new WeakHashMap<>();
    private static final int MAX_SIZE = 9;

    static final class Project {
        final Kind kind;
        final GlobalPos start;
        final BlockPos end;
        final GatherPlan gather;
        int cursor;
        long nextWork;
        UUID requester, id;
        boolean fetching;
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
            this(kind, start, end, cursor, null);
        }

        Project(Kind kind, GlobalPos start, BlockPos end, int cursor, GatherPlan gather) {
            this.gather = gather;
            this.id = gather == null ? UUID.randomUUID() : gather.id;
            this.kind = kind;
            this.start = start;
            this.end = end;
            this.cursor = cursor;
            finished.set(0, Math.min(cursor, size()));
        }

        private int width() { return Math.abs(end.getX() - start.pos().getX()) + 1; }
        int size() { return gather != null ? gather.targets.size() : width() * (Math.abs(end.getZ() - start.pos().getZ()) + 1); }
        int completed() { return finished.cardinality(); }
        long[] finishedCells() { return finished.toLongArray(); }

        void restoreFinishedCells(long[] cells) {
            finished.clear();
            finished.or(BitSet.valueOf(cells));
            if (finished.length() > size()) finished.clear(size(), finished.length());
            if (finished.get(cursor)) nextCell();
        }

        // Compare a small window once per new commitment, never every game tick.
        void chooseTarget(HandEntity hand) {
            if (gather == null || gather.committed) return;
            boolean mining = kind == Kind.MINE;
            int best = cursor;
            double score = Double.POSITIVE_INFINITY;
            int candidate = cursor;
            var tool = hand.jobs.freight.getItem(0);
            int count = Math.min(12, size() - completed());
            for (int i = 0; i < count; i++) {
                var target = gather.targets.get(candidate);
                double cost = hand.mind.cost(target, mining);
                if (!tool.isEmpty() && !target.accepts(tool, mining)) cost += 12;
                if (cost < score) {
                    best = candidate;
                    score = cost;
                }
                candidate = finished.nextClearBit(candidate + 1);
                if (candidate >= size()) candidate = finished.nextClearBit(0);
            }
            if (cursor != best) {
                gather.partial[cursor] = gather.worked;
                gather.worked = gather.partial[best];
                gather.partial[best] = 0;
            }
            cursor = best;
            hand.mind.chose(gather.targets.get(best), mining, count);
            gather.committed = true;
        }

        private void nextCell() {
            if (gather != null) {
                gather.partial[cursor] = finished.get(cursor) ? 0 : gather.worked;
                gather.worked = 0;
                gather.duration = 0;
                gather.committed = false;
                gather.status = "";
                gather.lastSwing = -1;
            }
            int next = finished.nextClearBit(cursor + 1);
            cursor = next < size() ? next : finished.nextClearBit(0);
            if (gather != null && cursor < size()) {
                gather.worked = gather.partial[cursor];
                gather.partial[cursor] = 0;
            }
        }

        private BlockPos position() {
            if (gather != null) return gather.targets.get(cursor).pos();
            return start.pos().offset(cursor % width() * Integer.signum(end.getX() - start.pos().getX()), 0,
                    cursor / width() * Integer.signum(end.getZ() - start.pos().getZ()));
        }
    }

    static void forgetSelection(ServerPlayer player) {
        drafts.remove(player);
    }

    static void select(ServerPlayer player, BandData.Band band, Kind kind) {
        LineOrders.hide(player);
        if (kind == Kind.INSPECT && !ModList.get().isLoaded("gtceu")) {
            drafts.remove(player);
            tell(player, "inspect_unavailable");
            return;
        }
        drafts.put(player, new Draft(band.commander, kind, null));
        tell(player, switch (kind) {
            case MINE -> "mine_target";
            case FELL -> "fell_target";
            case INSPECT -> "inspect_target";
            default -> "first_corner";
        });
    }

    static void pause(HandEntity hand, boolean playerOrder) {
        var d = hand.getPersistentData().getCompound(NpcTask.KEY);
        if (!d.getBoolean("Active") || !"PLAYER".equals(d.getString("Origin"))) return;
        var band = BandData.get((ServerLevel) hand.level()).forHand(hand.getUUID());
        if (band != null && band.project != null && hand.getUUID().equals(band.project.worker)) {
            if (band.project.gather != null) band.project.gather.lastSwing = -1;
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
                || draft.kind != Kind.MINE && (level.isOutsideBuildHeight(pos.above(4)) || level.isOutsideBuildHeight(pos.below(3)))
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
        if (!validSize(draft.kind, first, pos)) {
            tell(player, "too_large");
            return true;
        }
        if (draft.kind.gathering()) {
            if (band.strongbox == null || !band.strongbox.dimension().equals(level.dimension())
                    || !band.strongbox.pos().closerThan(first, 32)) {
                tell(player, "gather_box");
                return true;
            }
            boolean mine = draft.kind == Kind.MINE;
            var plan = GatherPlan.survey(player, first, pos, mine);
            if (plan == null || plan.targets.isEmpty()) {
                tell(player, plan == null ? "protected" : mine ? "no_ores" : "no_trees");
                return true;
            }
            var job = new Project(draft.kind, draft.start, pos.immutable(), 0, plan);
            job.requester = player.getUUID();
            band.project = job;
            drafts.remove(player);
            data.setDirty();
            player.sendSystemMessage(Component.translatable("bandfolk.terrain.gather_assigned",
                    Component.translatable(mine ? "terrain.bandfolk.mine" : "terrain.bandfolk.fell"), job.size()));
            return true;
        }
        for (BlockPos cell : BlockPos.betweenClosed(first, new BlockPos(pos.getX(), first.getY(), pos.getZ()))) {
            if (!editable(level, cell) || !level.mayInteract(player, cell)) {
                tell(player, "protected");
                return true;
            }
        }
        band.project = new Project(draft.kind, draft.start, pos.immutable(), 0);
        band.project.requester = player.getUUID();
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
        return validSize(Kind.WEED, first, end);
    }

    static boolean validSize(Kind kind, BlockPos first, BlockPos end) {
        return Math.abs((long)end.getX() - first.getX()) < MAX_SIZE && Math.abs((long)end.getZ() - first.getZ()) < MAX_SIZE
                && Math.abs((long)end.getY() - first.getY()) <= (kind == Kind.MINE ? 8 : 3);
    }

    static boolean committed(BandData.Band band, HandEntity hand) {
        return band.project!=null && hand.getUUID().equals(band.project.worker)
                && band.project.reservedUntil>hand.level().getGameTime();
    }

    static boolean work(ServerLevel level, HandEntity hand, BandData.Band band) {
        var project = band.project;
        if (hand.jobs.gatherId != null && (project == null
                || !hand.jobs.gatherId.equals(project.id) || !project.start.dimension().equals(level.dimension())
                || !project.start.pos().closerToCenterThan(hand.position(), 48)
                || project.requester == null || !band.canManage(project.requester)
                || project.waiting && !hand.jobs.freight.getItem(1).isEmpty()
                || project.reservedUntil > level.getGameTime() && !hand.getUUID().equals(project.worker)))
            return HandGather.returnGoods(level, hand, band);
        if (project == null || !project.start.dimension().equals(level.dimension())
                || !project.start.pos().closerToCenterThan(hand.position(), 48)) return false;
        long now = level.getGameTime();
        if (project.reservedUntil > now && !hand.getUUID().equals(project.worker)) return false;
        if (now < project.nextWork) return !project.waiting && (project.gather == null || hand.getUUID().equals(project.worker));
        if (!hand.jobs.freight.isEmpty() && hand.jobs.gatherId == null) return false;
        if (project.requester != null && !band.canManage(project.requester)) return false;
        project.chooseTarget(hand);
        var task = new NpcTask(hand);
        long started = System.nanoTime();
        task.begin(project.kind.name(), project.position(), "PLAYER");
        try {
            if (project.gather != null) {
                reserve(project, hand, now);
                project.waiting = false;
                return HandGather.work(level, hand, band, project, task);
            }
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
        if (!inspecting && (!EventHooks.canEntityGrief(level, hand) || !editable(level, ground)))
            return defer(level, hand, project, true, Reason.DENIED);
        if (project.fetching && project.requester != null && needsBuildingStock(project.kind)) {
            if (hand.jobs.freight.isEmpty()) return fetchMaterial(level,hand,band,project,task);
            project.fetching = false;
        }
        if (!ground.closerToCenterThan(hand.position(), 4.5)) return travel(level, hand, project, ground);
        if (inspecting) return inspect(level, hand, band, project, ground);
        // A jump, fall or knockback must not turn into an airborne build or a lost material.
        if (ground.getY() > hand.getBlockY() + 1 && (!hand.onGround() || hand.isPassenger()
                || !NpcSpatial.footing(level, NpcSpatial.feet(hand)))) return travel(level, hand, project, ground);
        hand.getLookControl().setLookAt(ground.getX() + .5, ground.getY() + .5, ground.getZ() + .5, 30, 30);
        Cell result = switch (project.kind) {
            case WEED -> weed(level, hand, ground);
            case GRADE -> grade(level, hand, band, ground);
            case PLATFORM -> level.getBlockState(ground).isAir()
                    ? place(level, hand, band, ground, Blocks.COBBLESTONE) : Cell.DONE;
            case PAVE -> pave(level, hand, band, ground);
            case INSPECT, MINE, FELL -> throw new IllegalStateException("Dedicated work routine");
        };
        if (result == Cell.NO_MATERIAL) {
            var block = project.kind == Kind.PLATFORM ? Blocks.COBBLESTONE :
                    project.kind == Kind.PAVE ? Blocks.STONE_BRICKS : Blocks.DIRT;
            if (project.requester != null && band.strongbox != null && hand.jobs.freight.isEmpty()) {
                project.fetching = true;
                return fetchMaterial(level,hand,band,project,task);
            }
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

    private static boolean needsBuildingStock(Kind kind) {
        return kind == Kind.PLATFORM || kind == Kind.PAVE || kind == Kind.GRADE;
    }

    private static boolean fetchMaterial(ServerLevel level,HandEntity hand,BandData.Band band,Project project,NpcTask task) {
        var item = (project.kind == Kind.PLATFORM ? Blocks.COBBLESTONE :
                project.kind == Kind.PAVE ? Blocks.STONE_BRICKS : Blocks.DIRT).asItem();
        task.action(NpcTask.Action.FETCH);
        reserve(project,hand,level.getGameTime());
        project.waiting = false;
        var result = FieldSupply.fetch(level,hand,band,project,project.position(),null,item);
        if (result == FieldSupply.Result.TRAVELLING) return true;
        if (result == FieldSupply.Result.TAKEN) {
            project.fetching = false;
            BandData.get(level).setDirty();
            return true;
        }
        task.missing(item,1);
        return defer(level,hand,project,false,result==FieldSupply.Result.BLOCKED ? Reason.UNREACHABLE : Reason.MISSING);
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

    static boolean travel(ServerLevel level, HandEntity hand, Project project, BlockPos ground) {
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
        if (now >= project.approachDeadline || !followingRoute && !approach(level, hand, ground, project.gather != null)) {
            stopApproach(project, hand);
            return defer(level, hand, project, true, Reason.UNREACHABLE);
        }
        project.approachPath = navigation.getPath();
        reserve(project, hand, now);
        project.waiting = false;
        project.nextWork = now + 6;
        return true;
    }

    static void stopApproach(Project project, HandEntity hand) {
        if (project.approachPath != null && hand.getNavigation().getPath() == project.approachPath)
            hand.getNavigation().stop();
        project.approachTarget = null;
        project.approachPath = null;
    }

    private static void reserve(Project project, HandEntity hand, long now) {
        project.worker = hand.getUUID();
        project.reservedUntil = now + (project.gather == null ? 30 : Math.max(60, BandConfig.get().brainInterval * 3L));
    }

    static boolean defer(ServerLevel level, HandEntity hand, Project project, boolean tryAnotherCell, Reason reason) {
        new NpcTask(hand).end(Outcome.FAILED, reason);
        stopApproach(project, hand);
        project.repeats = project.lastFailedCell == project.cursor && project.lastFailure == reason
                ? Math.min(4, project.repeats + 1) : 0;
        project.lastFailedCell = project.cursor;
        project.lastFailure = reason;
        project.reservedUntil = 0;
        if (tryAnotherCell && project.completed() + 1 < project.size()) {
            project.nextCell();
            // A failed target must yield to the next cell even if it still scores highest.
            if (project.gather != null) project.gather.committed = true;
        }
        if (project.gather != null) {
            project.gather.lastSwing = -1;
            BandData.get(level).setDirty();
        }
        project.waiting = true;
        project.nextWork = level.getGameTime() + (20L << project.repeats);
        return false;
    }

    static void advance(ServerLevel level, HandEntity hand, BandData.Band band, Project project) {
        new NpcTask(hand).end(Outcome.SUCCESS, Reason.NONE);
        project.lastFailedCell = -1;
        project.finished.set(project.cursor);
        if (project.completed() == project.size()) band.project = null;
        else project.nextCell();
        project.waiting = false;
        project.nextWork = level.getGameTime() + 5;
        BandData.get(level).setDirty();
    }

    private static boolean approach(ServerLevel level, HandEntity hand, BlockPos ground, boolean gathering) {
        var sites = new LinkedHashSet<BlockPos>();
        for (var offset : BlockPos.betweenClosed(ground.offset(-2, -3, -2), ground.offset(2, 1, 2))) {
            if (gathering && offset.equals(ground) || !canStand(level, hand, offset)) continue;
            var feet = offset.above();
            Vec3 eyes = Vec3.atBottomCenterOf(feet).add(0, hand.getEyeHeight(), 0);
            if (ground.closerToCenterThan(eyes, 4.5)
                    && (canTouch(level, hand, ground, eyes, ground.getCenter())
                        || canTouch(level, hand, ground, eyes, ground.getCenter().add(0, .49, 0)))) sites.add(feet);
        }
        // One path search across viable working positions. Trying each position
        // independently lets the first failure throttle every other approach.
        if (sites.isEmpty()) return false;
        var navigation = hand.getNavigation();
        var route = navigation instanceof NpcGroundNavigation groundNav
                ? groundNav.workPath(sites) : navigation.createPath(sites,0);
        return route != null && route.canReach() && navigation.moveTo(route,.95);
    }

    private static boolean canStand(ServerLevel level, HandEntity hand, BlockPos ground) {
        return !hand.blockPosition().equals(ground.above()) && solidTop(level, ground) && NpcSpatial.footing(level,ground.above())
                && level.getBlockState(ground.above()).isAir() && level.getBlockState(ground.above(2)).isAir();
    }

    static boolean canTouch(ServerLevel level, HandEntity hand, BlockPos pos) {
        return canTouch(level, hand, pos, pos.getCenter());
    }

    static boolean canTouch(ServerLevel level, HandEntity hand, BlockPos pos, Vec3 point) {
        return canTouch(level, hand, pos, hand.getEyePosition(), point);
    }

    private static boolean canTouch(ServerLevel level, HandEntity hand, BlockPos pos, Vec3 eyes, Vec3 point) {
        if (!NpcSpatial.loaded(level, BlockPos.containing(eyes),pos)) return false;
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
        var cargo = hand.jobs.freight.getItem(0);
        if (band.project.id.equals(hand.jobs.gatherId) && cargo.is(block.asItem())) {
            if (!level.setBlockAndUpdate(pos,shape) || !level.getBlockState(pos).equals(shape)) return Cell.BLOCKED;
            cargo.shrink(1);
            hand.jobs.gatherId = null;
            hand.jobs.loanHome = null;
            return Cell.ALTERED;
        }
        // A worker within arm's reach may take and place in a single step.
        var home = band.strongbox;
        if (home == null || home.dimension() != level.dimension() || !level.hasChunkAt(home.pos())
                || !FieldSupply.atBuildingStock(level,hand,home.pos())) return Cell.NO_MATERIAL;
        var box = FieldSupply.stock(level,hand,band,home.pos(),false);
        if (box == null) return Cell.NO_MATERIAL;
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            var stack = box.getItem(slot);
            if (!stack.is(block.asItem()) || NeoCivilCompat.hasData(stack)
                    || CrewOrder.count(box,stack) <= CrewOrder.reserve(band.workOrder,FieldSupply.PRIMARY,stack)) continue;
            if (!level.setBlockAndUpdate(pos, shape) || !level.getBlockState(pos).equals(shape)) return Cell.BLOCKED;
            box.removeItem(slot, 1);
            box.setChanged();
            return Cell.ALTERED;
        }
        return Cell.NO_MATERIAL;
    }

    private static boolean isWeed(BlockState state) {
        return state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS) || state.is(Blocks.FERN) || state.is(Blocks.LARGE_FERN);
    }

    private static boolean solidTop(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        var state = level.getBlockState(pos);
        return state.is(Blocks.DIRT_PATH) || state.isFaceSturdy(level, pos, Direction.UP);
    }

    static boolean editable(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos) && !VillageTerritories.protectsTerrain(level, pos);
    }

    private static void tell(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("bandfolk.terrain." + key), true);
    }

    private HandTerrain() {}
}
