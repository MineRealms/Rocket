package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcGroundNavigation;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Each batch has its own tick budget for joining remembered walks. */
@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Spatial140Tests {
    static HandEntity courier(GameTestHelper t) {
        var actor=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        actor.setNoAi(true);
        actor.syncBand(new BandData.Band(UUID.randomUUID()),
                new BandData.Member("Courier",BandData.Profession.HAULER,BandData.TradeTheme.FIELD));
        return actor;
    }

    static NpcGroundNavigation nav(HandEntity actor) {
        return (NpcGroundNavigation)actor.getNavigation();
    }

    static CompoundTag book(HandEntity actor) {
        return actor.getPersistentData().getCompound("WorkLessons");
    }

    static void stand(HandEntity actor,BlockPos feet) {
        actor.setPos(Vec3.atBottomCenterOf(feet));
        actor.setDeltaMovement(Vec3.ZERO);
        actor.setOnGround(true);
    }

    static HandEntity reload(GameTestHelper t,HandEntity actor,BlockPos feet) {
        var copy=courier(t);
        copy.load(actor.saveWithoutId(new CompoundTag()));
        stand(copy,feet);
        t.assertTrue(book(actor).equals(book(copy)),"A save lost or altered the route journal");
        return copy;
    }

    private static void pave(GameTestHelper t,List<BlockPos> cells) {
        for (var p:cells) t.getLevel().setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
    }

    // The GameTest template clears its own height only. Modded terrain can
    // fill the bridge, its headroom and even the intended void underneath.
    private static void clearSpan(GameTestHelper t,BlockPos start,BlockPos end) {
        var level=t.getLevel();
        for (var p:BlockPos.betweenClosed(start.west().north().below(3),end.east().south(7).above(4)))
            if (!level.isEmptyBlock(p)) level.setBlock(p,Blocks.AIR.defaultBlockState(),2);
    }

    // A proposed Path alone is insufficient. Feed each grounded footfall to
    // the real navigation tick, and only issue a receipt for completed errands.
    static void walk(GameTestHelper t,HandEntity actor,List<BlockPos> cells,BlockPos box) {
        var start=cells.get(0);
        var end=cells.get(cells.size()-1);
        pave(t,cells);
        if (box!=null) t.getLevel().setBlockAndUpdate(box,Blocks.BARREL.defaultBlockState());
        var nodes=new ArrayList<Node>();
        for (var p:cells) nodes.add(new Node(p.getX(),p.getY(),p.getZ()));
        var ground=nav(actor);
        ground.stop();
        stand(actor,start);
        t.assertTrue(ground.moveTo(new Path(nodes,end,true),.9),"Failed to start at "+start);
        for (var p:cells) {
            stand(actor,p);
            ground.tick();
        }
        ground.stop();
        if (box==null) return;
        actor.mind.lessons.route(start,box,true,cells.size()*5);
        var row=book(actor).getCompound("PassageExample");
        t.assertTrue(row.getLong("Start")==start.asLong() && row.getLong("Landing")==end.asLong()
                && row.getLong("Dest")==box.asLong() && row.getByteArray("Steps").length==cells.size()-1,
                "Missing footfalls on the walk from "+start+" to "+end);
    }

    // Switchbacks fit inside the 18 x 10 meadow footprint. Every other flight
    // repeats X/Z four blocks higher, with room to stand under the next stair.
    static List<BlockPos> tower(GameTestHelper t,HandEntity actor,BlockPos start,int flights,int steps) {
        // The tower is above the meadow template. Each test needs a clear
        // shaft even if a previous batch left blocks in this column.
        var level=t.getLevel();
        for (var p:BlockPos.betweenClosed(start.west(),start.offset(steps-2,2*flights+2,3))) {
            if (!level.isEmptyBlock(p)) level.setBlock(p,Blocks.AIR.defaultBlockState(),2);
        }
        var all=new ArrayList<BlockPos>();
        all.add(start);
        for (int i=0;i<flights;i++) {
            var turn=i%2==0?Direction.SOUTH:Direction.NORTH;
            var hall=i%2==0?Direction.EAST:Direction.WEST;
            var leg=new ArrayList<BlockPos>();
            for (int j=0;j<=steps;j++)
                leg.add(start.relative(turn,Math.min(3,j)).above(Math.min(2,Math.max(0,j-1)))
                        .relative(hall,Math.max(0,j-3)));
            start=leg.get(steps);
            walk(t,actor,leg,start.relative(hall));
            all.addAll(leg.subList(1,leg.size()));
        }
        for (var p:all) {
            t.assertTrue(level.hasChunkAt(p) && actor.isWithinRestriction(p)
                    && level.getBlockState(p.below()).is(Blocks.STONE)
                    && level.isEmptyBlock(p) && level.isEmptyBlock(p.above()),
                    "Stair missing or obstructed at "+p);
        }
        return all;
    }

    static void follows(GameTestHelper t,Path path,List<BlockPos> cells,boolean reverse) {
        int last=cells.size()-1;
        t.assertTrue(path!=null && path.canReach() && path.getNodeCount()==cells.size()
                && path.getTarget().equals(cells.get(reverse?0:last)),"Expected "+last+" steps, got "+path);
        for (int i=0;i<=last;i++) {
            var expected=cells.get(reverse?last-i:i);
            t.assertTrue(path.getNodePos(i).equals(expected),"Skipped a recorded landing at "+expected);
        }
    }

    @GameTest(template="hand_meadow",batch="spatial140_tower")
    public static void sevenWalksJoinInBothDirectionsAfterReload(GameTestHelper t) {
        var start=t.absolutePos(new BlockPos(2,1,2)).atY(79);
        var actor=courier(t);
        var cells=tower(t,actor,start,7,8);
        var end=cells.get(56);
        var copy=reload(t,actor,start);
        var ground=nav(copy);
        follows(t,ground.learnedPath(end.east(),Set.of(end)),cells,false);
        stand(copy,end);
        follows(t,ground.learnedPath(null,Set.of(start)),cells,true);
        stand(copy,start);
        var lintel=cells.get(12).above();
        t.getLevel().setBlockAndUpdate(lintel,Blocks.GLASS.defaultBlockState());
        t.assertTrue(ground.learnedPath(null,Set.of(end))==null,"Walked through a newly sealed hallway");
        t.getLevel().removeBlock(lintel,false);
        follows(t,ground.learnedPath(null,Set.of(end)),cells,false);
        t.assertTrue(book(copy).equals(book(actor)) && copy.blockPosition().equals(start),
                "Planning altered the evidence or moved the courier");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="spatial140_floors")
    public static void stackedLandingsDoNotFillAnUnwalkedGap(GameTestHelper t) {
        var start=t.absolutePos(new BlockPos(2,1,2)).atY(99);
        var actor=courier(t);
        var lower=tower(t,actor,start,2,8);
        var upper=lower.get(16).above(4);
        var higher=tower(t,actor,upper,2,8);
        var copy=reload(t,actor,start);
        var sites=Set.of(higher.get(16));
        t.assertTrue(nav(copy).learnedPath(null,sites)==null,"Joined two floors through an unvisited shaft");
        stand(copy,upper);
        follows(t,nav(copy).learnedPath(null,sites),higher,false);
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="spatial140_bridge")
    public static void collapsedBridgeReplansThroughThreeCompletedLegs(GameTestHelper t) {
        var start=t.absolutePos(new BlockPos(2,1,1)).atY(116);
        var end=start.east(9);
        clearSpan(t,start,end);
        var actor=courier(t);
        var up=new ArrayList<BlockPos>();
        var across=new ArrayList<BlockPos>();
        var down=new ArrayList<BlockPos>();
        var bridge=new ArrayList<BlockPos>();
        for (int i=0;i<=6;i++) {
            up.add(start.offset(0,Math.min(i,2),i));
            down.add(end.offset(0,Math.min(6-i,2),6-i));
        }
        for (int i=0;i<=9;i++) {
            across.add(up.get(6).east(i));
            bridge.add(end.west(i));
        }
        walk(t,actor,up,up.get(6).south());
        walk(t,actor,across,across.get(9).east());
        walk(t,actor,down,end.east());
        var copy=reload(t,actor,end);
        walk(t,copy,bridge,null);
        var ground=nav(copy);
        var direct=ground.returnPath(Set.of(end));
        follows(t,direct,bridge,true);
        t.assertTrue(ground.moveTo(direct,.9),"Failed to start the bridge crossing");
        for (int i=1;i<=6;i++) t.getLevel().removeBlock(start.east(i).below(),false);
        ground.tick();
        var bypass=new ArrayList<>(up);
        bypass.addAll(across.subList(1,across.size()));
        bypass.addAll(down.subList(1,down.size()));
        follows(t,ground.getPath(),bypass,false);
        t.assertTrue(!ground.isDone() && copy.blockPosition().equals(start) && copy.jobs.freight.isEmpty()
                && t.getLevel().isEmptyBlock(start.east().below()) && book(actor).equals(book(copy)),
                "The detour changed cargo, position, world blocks or route evidence");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="spatial140_alternate")
    public static void sameDestinationKeepsTwoDistinctWalks(GameTestHelper t) {
        var start=t.absolutePos(new BlockPos(2,1,2)).atY(122);
        var end=start.east(7);
        clearSpan(t,start,end);
        var actor=courier(t);
        var direct=new ArrayList<BlockPos>();
        var other=new ArrayList<BlockPos>();
        for (int i=0;i<4;i++) other.add(start.south(i));
        for (int i=0;i<=7;i++) {
            direct.add(start.east(i));
            other.add(start.south(4).east(i));
        }
        for (int i=3;i>=0;i--) other.add(end.south(i));
        pave(t,other);
        walk(t,actor,direct,end.east());
        walk(t,actor,other,end.east());
        var copy=reload(t,actor,start);
        var sites=Set.of(end);
        t.getLevel().setBlockAndUpdate(start.south(2),Blocks.STONE.defaultBlockState());
        follows(t,nav(copy).learnedPath(end.east(),sites),direct,false);
        t.getLevel().removeBlock(start.south(2),false);
        t.getLevel().removeBlock(start.east(4).below(),false);
        follows(t,nav(copy).learnedPath(end.east(),sites),other,false);
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="spatial140_archive")
    public static void evictionFailureAndBrokenClocksStayLocal(GameTestHelper t) {
        var start=t.absolutePos(new BlockPos(2,1,2)).atY(130);
        var actor=courier(t);
        var cells=tower(t,actor,start,9,8);
        var copy=reload(t,actor,start);
        var history=book(copy).getList("WalkedFloors",Tag.TAG_COMPOUND);
        t.assertTrue(history.size()==6 && history.getCompound(0).getLong("Start")==cells.get(8).asLong(),
                "Expected the six newest archived walks plus two recent ones");
        t.assertTrue(nav(copy).learnedPath(null,Set.of(cells.get(72)))==null,"Retained an evicted first flight");
        stand(copy,cells.get(8));
        follows(t,nav(copy).learnedPath(null,Set.of(cells.get(72))),cells.subList(8,73),false);
        // One failed endpoint may retire its own walk, not the seven independent legs below it.
        copy.mind.lessons.route(cells.get(64),cells.get(72).east(),false,40);
        var sites=Set.of(cells.get(64));
        follows(t,nav(copy).learnedPath(null,sites),cells.subList(8,65),false);
        var first=history.getCompound(0);
        long when=first.getLong("When");
        first.putLong("When",-1);
        t.assertTrue(nav(copy).learnedPath(null,sites)==null,"A negative archive timestamp was valid");
        first.putLong("When",t.getLevel().getGameTime()+1);
        t.assertTrue(nav(copy).learnedPath(null,sites)==null,"Borrowed a future walk");
        first.putLong("When",when);
        follows(t,nav(copy).learnedPath(null,sites),cells.subList(8,65),false);
        copy.mind.lessons.route(cells.get(8),cells.get(16).west(),false,40);
        t.assertTrue(book(copy).getList("WalkedFloors",Tag.TAG_COMPOUND).size()==5
                && nav(copy).learnedPath(null,sites)==null,"Failed archived destination was not retired");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="spatial140_distance")
    public static void joinedPathStopsAtNinetySixSteps(GameTestHelper t) {
        var start=t.absolutePos(new BlockPos(2,1,2)).atY(154);
        var actor=courier(t);
        var cells=tower(t,actor,start,8,13);
        var copy=reload(t,actor,start);
        follows(t,nav(copy).learnedPath(null,Set.of(cells.get(96))),cells.subList(0,97),false);
        t.assertTrue(nav(copy).learnedPath(null,Set.of(cells.get(97)))==null,
                "Joined more than 96 steps into one path");
        t.succeed();
    }
}
