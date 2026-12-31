package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcGroundNavigation;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Spatial130Tests {
    private static HandEntity worker(GameTestHelper t) {
        var actor = (HandEntity)EntityType.VILLAGER.create(t.getLevel());
        actor.setNoAi(true);
        actor.syncBand(new BandData.Band(UUID.randomUUID()),
                new BandData.Member("Courier", BandData.Profession.HAULER, BandData.TradeTheme.FIELD));
        return actor;
    }

    private static NpcGroundNavigation ground(HandEntity actor) {
        return (NpcGroundNavigation)actor.getNavigation();
    }

    private static void place(HandEntity actor, BlockPos at) {
        ground(actor).stop();
        actor.setPos(Vec3.atBottomCenterOf(at));
        actor.setDeltaMovement(Vec3.ZERO);
        actor.setOnGround(true);
    }

    // As in Spatial110Tests, actual navigator samples are deterministic.
    // A proposed path by itself never adds a completed leg.
    private static void travel(GameTestHelper t, HandEntity actor, List<BlockPos> cells, BlockPos box) {
        var nodes = new ArrayList<Node>();
        for (var p : cells) {
            t.getLevel().setBlockAndUpdate(p.below(), Blocks.STONE.defaultBlockState());
            nodes.add(new Node(p.getX(), p.getY(), p.getZ()));
        }
        if (box != null) t.getLevel().setBlockAndUpdate(box, Blocks.BARREL.defaultBlockState());
        place(actor, cells.get(0));
        var nav = ground(actor);
        t.assertTrue(nav.moveTo(new Path(nodes, cells.get(cells.size()-1), true), .9), "Cannot start the lesson");
        for (var p : cells) {
            actor.setPos(Vec3.atBottomCenterOf(p));
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setOnGround(true);
            nav.tick();
        }
        nav.stop();
        if (box != null) actor.mind.lessons.route(cells.get(0), box, true, 40);
    }

    private static HandEntity reload(GameTestHelper t, HandEntity actor, BlockPos at) {
        var copy = worker(t);
        copy.load(actor.saveWithoutId(new CompoundTag()));
        place(copy, at);
        t.assertTrue(copy.getPersistentData().getCompound("WorkLessons").contains("PreviousPassage"),
                "The two walks were not retained");
        return copy;
    }

    private static HandEntity crossing(GameTestHelper t, BlockPos a, int height) {
        var actor = worker(t);
        var east = new ArrayList<BlockPos>();
        var south = new ArrayList<BlockPos>();
        for (int i = 0; i <= 6; i++) {
            east.add(a.offset(i, Math.min(2, Math.max(0, i-1)), 0));
            south.add(a.offset(4, height + Math.min(2, Math.max(0, i-2)), i-2));
        }
        travel(t, actor, east, east.get(6).east());
        travel(t, actor, south, south.get(6).south());
        return reload(t, actor, a);
    }

    @GameTest(template="hand_meadow", batch="spatial130_lip")
    public static void landingOnTheFrontOfABlockDoesNotEraseTheStaircase(GameTestHelper t) {
        var start=t.absolutePos(new BlockPos(2,1,4)).atY(179);
        var actor=worker(t);
        var nav=ground(actor);
        var nodes=new ArrayList<Node>();
        for (int i=0;i<=6;i++) {
            var at=start.offset(i,Math.min(2,Math.max(0,i-1)),0);
            t.getLevel().setBlockAndUpdate(at.below(),Blocks.STONE.defaultBlockState());
            nodes.add(new Node(at.getX(),at.getY(),at.getZ()));
        }
        var target=start.offset(7,2,0);
        t.getLevel().setBlockAndUpdate(target,Blocks.BARREL.defaultBlockState());
        place(actor,start);
        var path=new Path(nodes,target.west(),true);
        t.assertTrue(nav.moveTo(path,.8),"Did not start stair walk");
        for (int i=0;i<=6;i++) {
            var p=path.getNodePos(i);
            if (i==2 || i==3) {
                actor.setPos(p.getX()-.16,p.getY(),p.getZ()+.5);
                actor.setOnGround(true);
                nav.tick();
            }
            actor.setPos(Vec3.atBottomCenterOf(p));
            actor.setOnGround(true);
            nav.tick();
        }
        actor.mind.lessons.route(start,target,true,48);
        var record=actor.getPersistentData().getCompound("WorkLessons").getCompound("PassageExample");
        t.assertTrue(record.getByteArray("Steps").length==6 && record.getLong("Start")==start.asLong(),
                "A transient lip contact broke the traversal");
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="spatial130_crossing")
    public static void twoRealFlightsConnectAtTheirSharedLandingAfterReload(GameTestHelper t) {
        var a = t.absolutePos(new BlockPos(2, 1, 4)).atY(189);
        var actor = crossing(t, a, 2);
        var nav = ground(actor);
        var end = a.offset(4, 4, 4);
        var join = a.offset(4, 2, 0);
        var path = nav.learnedPath(end.south(), Set.of(end));
        t.assertTrue(path != null && path.canReach() && path.getNodeCount() == 9 && path.getNodePos(4).equals(join),
                "Could not combine two separate walks at the shared stair landing");
        place(actor, end);
        var back = nav.learnedPath(null, Set.of(a));
        t.assertTrue(back != null && back.getNodeCount() == 9 && back.getNodePos(4).equals(join),
                "Could not reverse the two known legs");
        place(actor, a);
        t.getLevel().removeBlock(join.below(), false);
        t.assertTrue(nav.learnedPath(null, Set.of(end)) == null, "A missing junction was crossed");
        t.getLevel().setBlockAndUpdate(join.below(), Blocks.STONE_BRICKS.defaultBlockState());
        t.assertTrue(nav.learnedPath(null, Set.of(end)) != null, "A repaired stair could not be used");
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="spatial130_levels")
    public static void differentLevelsDoNotCreatePhantomLinks(GameTestHelper t) {
        var a = t.absolutePos(new BlockPos(2, 1, 4)).atY(208);
        var actor = crossing(t, a, 7);
        var end = a.offset(4, 9, 4);
        t.assertTrue(ground(actor).learnedPath(end.south(), Set.of(end)) == null,
                "Two roads that only share X/Z were incorrectly linked");
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="spatial130_limits")
    public static void oldOrMalformedTripsDoNotBypassThePostBoundary(GameTestHelper t) {
        var a = t.absolutePos(new BlockPos(2, 1, 4)).atY(227);
        var actor = crossing(t, a, 2);
        var nav = ground(actor);
        var sites = Set.of(a.offset(4,4,4));
        var data = actor.getPersistentData().getCompound("WorkLessons").getCompound("PreviousPassage");
        String key = data.getString("World");
        data.putString("World", "minecraft:the_nether");
        t.assertTrue(nav.learnedPath(null, sites) == null, "Combined records from different dimensions");
        data.putString("World", key);
        long tick = data.getLong("When");
        data.putLong("When", tick-6000);
        t.assertTrue(nav.learnedPath(null, sites) == null, "Used an expired first leg");
        data.putLong("When", tick);
        actor.restrictTo(a, 3);
        t.assertTrue(nav.learnedPath(null, sites) == null, "Crossed outside the assigned guard area");
        actor.clearRestriction();
        t.assertTrue(nav.learnedPath(null, sites) != null, "Did not reconsider the newly authorized landing");
        data.putByteArray("Steps", new byte[65]);
        t.assertTrue(nav.learnedPath(null, sites) == null, "Accepted a corrupt oversized trip");
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="spatial130_clearance")
    public static void learningNeverOverridesRealBodyClearance(GameTestHelper t) {
        var a = t.absolutePos(new BlockPos(2, 1, 4)).atY(242);
        var actor = crossing(t, a, 2);
        var nav = ground(actor);
        var sites = Set.of(a.offset(4,4,4));
        var body = actor.getBoundingBox();
        t.getLevel().setBlockAndUpdate(a.above(2), Blocks.GLASS.defaultBlockState());
        t.assertTrue(nav.learnedPath(null, sites) != null, "The normal worker should fit");
        actor.setBoundingBox(body.expandTowards(0, .5, 0));
        t.assertTrue(nav.learnedPath(null, sites) == null, "A tall body hit the lintel");
        t.getLevel().removeBlock(a.above(2), false);
        actor.setBoundingBox(body.inflate(.3, 0, .3));
        t.getLevel().setBlockAndUpdate(a.north(), Blocks.GLASS.defaultBlockState());
        t.assertTrue(nav.learnedPath(null, sites) == null, "A wide body clipped through the side wall");
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="spatial130_long")
    public static void aLongClosedSpanUsesASeparateKnownStairwell(GameTestHelper t) {
        var a = t.absolutePos(new BlockPos(2, 1, 2)).atY(263);
        var actor = worker(t);
        var end = a.east(8);
        var first = new ArrayList<BlockPos>();
        var second = new ArrayList<BlockPos>();
        for (int i = 0; i <= 6; i++) first.add(a.offset(0, Math.min(i, 2), i));
        var corner = first.get(6);
        for (int i = 1; i <= 4; i++) first.add(corner.east(i));
        for (int i = 4; i <= 8; i++) second.add(corner.east(i));
        for (int i = 5; i >= 0; i--) second.add(end.offset(0, Math.min(i, 2), i));
        travel(t, actor, first, first.get(10).south());
        travel(t, actor, second, end.east());
        var copy = reload(t, actor, end);
        var straight = new ArrayList<BlockPos>();
        for (int i = 0; i <= 8; i++) straight.add(end.west(i));
        travel(t, copy, straight, null);
        var nav = ground(copy);
        var original = nav.returnPath(Set.of(end));
        t.assertTrue(original != null && original.getNodeCount() == 9 && nav.moveTo(original, .9),
                "Did not initially prefer the short bridge");
        for (int i = 1; i <= 5; i++) t.getLevel().removeBlock(a.east(i).below(), false);
        nav.tick();
        var bypass = nav.getPath();
        t.assertTrue(!nav.isDone() && end.equals(bypass.getTarget()) && bypass.getNodeCount() == 21
                && bypass.getNodePos(6).equals(corner), "Abandoned the order when the local detour was too short");
        t.assertTrue(copy.jobs.freight.isEmpty() && copy.blockPosition().equals(a)
                && t.getLevel().isEmptyBlock(a.east().below()), "Rerouting moved the worker, cargo or blocks");
        t.succeed();
    }
}
