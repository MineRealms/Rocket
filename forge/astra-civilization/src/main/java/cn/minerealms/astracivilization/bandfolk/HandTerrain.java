package cn.minerealms.astracivilization.bandfolk;

import java.util.BitSet;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.event.ForgeEventFactory;

final class HandTerrain {
    enum Kind { WEED, GRADE, PLATFORM }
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
        private final BitSet finished = new BitSet();
        private boolean waiting;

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
        drafts.put(player, new Draft(band.commander, kind, null));
        tell(player, "first_corner");
    }

    static void cancel(ServerPlayer player, BandData.Band band) {
        Draft draft = drafts.get(player);
        if (draft != null && draft.commander.equals(band.commander)) drafts.remove(player);
        band.project = null;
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
        if (!pos.closerToCenterThan(player.position(), 8) || !editable(level, pos)
                || level.isOutsideBuildHeight(pos.above(4)) || level.isOutsideBuildHeight(pos.below(3))
                || !level.mayInteract(player, pos) || level.getBlockEntity(pos) != null
                || !level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP)) {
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

    static boolean validSize(BlockPos first, BlockPos end) {
        return Math.abs((long)end.getX() - first.getX()) < MAX_SIZE && Math.abs((long)end.getZ() - first.getZ()) < MAX_SIZE
                && Math.abs((long)end.getY() - first.getY()) <= 3;
    }

    static boolean work(ServerLevel level, HandEntity hand, BandData.Band band) {
        var project = band.project;
        if (project == null || !project.start.dimension().equals(level.dimension())
                || !project.start.pos().closerToCenterThan(hand.position(), 48)) return false;
        if (level.getGameTime() < project.nextWork) return !project.waiting;
        if (!ForgeEventFactory.getMobGriefingEvent(level, hand)) return false;
        var ground = project.position();
        if (!level.hasChunkAt(ground)) return defer(level, project, true);
        if (!editable(level, ground)) {
            advance(level, band, project);
            return true;
        }
        if (!ground.closerToCenterThan(hand.position(), 5)) {
            return approach(level, hand, ground) || defer(level, project, true);
        }
        Cell result = switch (project.kind) {
            case WEED -> weed(level, hand, ground);
            case GRADE -> grade(level, hand, band, ground);
            case PLATFORM -> level.getBlockState(ground).isAir()
                    ? place(level, hand, band, ground, Blocks.COBBLESTONE, Items.COBBLESTONE) : Cell.DONE;
        };
        if (result == Cell.NO_MATERIAL) return defer(level, project, project.kind == Kind.GRADE);
        if (result == Cell.BLOCKED) return defer(level, project, true);
        // One mutation per crew, even if several workers arrive on the same tick.
        project.waiting = false;
        project.nextWork = level.getGameTime() + 5;
        if (result == Cell.DONE) advance(level, band, project);
        else hand.swing(InteractionHand.MAIN_HAND);
        return true;
    }

    private static boolean defer(ServerLevel level, Project project, boolean tryAnotherCell) {
        if (tryAnotherCell) project.nextCell();
        project.waiting = true;
        project.nextWork = level.getGameTime() + 20;
        return false;
    }

    private static void advance(ServerLevel level, BandData.Band band, Project project) {
        project.finished.set(project.cursor);
        if (project.completed() == project.size()) band.project = null;
        else project.nextCell();
        project.waiting = false;
        project.nextWork = level.getGameTime() + 5;
        BandData.get(level).setDirty();
    }

    private static boolean approach(ServerLevel level, HandEntity hand, BlockPos ground) {
        BlockPos best = canStand(level, hand, ground) ? ground.above() : null;
        for (Direction face : Direction.Plane.HORIZONTAL) {
            BlockPos neighbor = ground.relative(face);
            if (canStand(level, hand, neighbor)
                    && (best == null || neighbor.above().distToCenterSqr(hand.position()) < best.distToCenterSqr(hand.position())))
                best = neighbor.above();
        }
        return best != null && hand.walkTo(best, 0.95);
    }

    private static boolean canStand(ServerLevel level, HandEntity hand, BlockPos ground) {
        return !hand.blockPosition().equals(ground.above()) && solidTop(level, ground)
                && level.getBlockState(ground.above()).isAir() && level.getBlockState(ground.above(2)).isAir();
    }

    private static boolean canTouch(ServerLevel level, HandEntity hand, BlockPos pos) {
        return canTouch(level, hand, pos, pos.getCenter());
    }

    private static boolean canTouch(ServerLevel level, HandEntity hand, BlockPos pos, Vec3 point) {
        var hit = level.clip(new ClipContext(hand.getEyePosition(), point,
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
            } else if (state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.COARSE_DIRT) || state.is(Blocks.ROOTED_DIRT)) {
                return canTouch(level, hand, pos) && level.destroyBlock(pos, true, hand) ? Cell.ALTERED : Cell.BLOCKED;
            } else if (!state.isAir()) return Cell.DONE;
        }
        if (!level.getBlockState(ground).isAir()) return Cell.DONE;
        BlockPos fill = ground;
        while (fill.getY() > ground.getY() - 2 && level.getBlockState(fill.below()).isAir()) fill = fill.below();
        return solidTop(level, fill.below()) ? place(level, hand, band, fill, Blocks.DIRT, Items.DIRT) : Cell.DONE;
    }

    private static Cell place(ServerLevel level, HandEntity hand, BandData.Band band, BlockPos pos, Block block, Item material) {
        var shape = block.defaultBlockState();
        if ((!canTouch(level, hand, pos) && !canTouch(level, hand, pos, pos.getCenter().add(0, 0.49, 0)))
                || !level.isUnobstructed(shape, pos, CollisionContext.empty())) return Cell.BLOCKED;
        var box = BandService.container(level, band.strongbox);
        if (box == null) return Cell.NO_MATERIAL;
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            if (!box.getItem(slot).is(material)) continue;
            if (!level.setBlockAndUpdate(pos, shape)) return Cell.BLOCKED;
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
        return level.hasChunkAt(pos) && level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP);
    }

    private static boolean editable(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos) && VillageTerritories.at(level, pos) == null;
    }

    private static void tell(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("bandfolk.terrain." + key), true);
    }

    private HandTerrain() {}
}
