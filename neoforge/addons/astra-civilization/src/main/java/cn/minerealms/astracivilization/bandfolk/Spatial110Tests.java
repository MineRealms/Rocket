package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcGroundNavigation;
import cn.minerealms.astracivilization.storage.NpcStoragePath;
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
public final class Spatial110Tests {
    private static NpcGroundNavigation ground(HandEntity actor) {
        return (NpcGroundNavigation)actor.getNavigation();
    }

    private static CompoundTag notes(HandEntity actor) {
        return actor.getPersistentData().getCompound("WorkLessons");
    }

    private static void place(HandEntity actor,BlockPos at,float yaw) {
        actor.getNavigation().stop();
        actor.moveTo(at,yaw,0);
        actor.setYHeadRot(yaw);
        actor.setDeltaMovement(Vec3.ZERO);
        actor.setOnGround(true);
    }

    private static HandEntity worker(GameTestHelper t,BlockPos at) {
        var hand=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        hand.setNoAi(true);
        place(hand,at,0);
        hand.syncBand(new BandData.Band(UUID.randomUUID()),
                new BandData.Member("Walker",BandData.Profession.HAULER,BandData.TradeTheme.FIELD));
        return hand;
    }

    private static List<BlockPos> bend(BlockPos a) {
        return List.of(a,a.east().above(),a.east(2).above(2),a.east(2).above(2).south(),
                a.east(2).above(2).south(2),a.east(3).above(2).south(2),a.east(4).above(2).south(2),
                a.east(4).above(2).south(3));
    }

    private static void build(GameTestHelper t,List<BlockPos> trip,BlockPos shelf) {
        var level=t.getLevel();
        for (var cell:trip) {
            level.setBlockAndUpdate(cell.below(),Blocks.STONE.defaultBlockState());
            for (int i=0;i<=2;i++) level.setBlockAndUpdate(cell.above(i),Blocks.AIR.defaultBlockState());
        }
        level.setBlockAndUpdate(shelf,Blocks.BARREL.defaultBlockState());
    }

    // Deterministic foot contacts drive the actual navigator. No competing
    // goals run between the teacher's arrival and the observer's response.
    private static void walk(GameTestHelper t,HandEntity actor,List<BlockPos> trip,
                             BlockPos shelf,int ticks,java.util.function.IntConsumer watch) {
        var nav=ground(actor);
        var nodes=new ArrayList<Node>();
        for (var at:trip) nodes.add(new Node(at.getX(),at.getY(),at.getZ()));
        place(actor,trip.get(0),0);
        t.assertTrue(nav.moveTo(new Path(nodes,trip.get(trip.size()-1),true),.9),"Could not start field trip");
        for (int i=0;i<trip.size();i++) {
            watch.accept(i);
            actor.setPos(Vec3.atBottomCenterOf(trip.get(i)));
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setOnGround(true);
            nav.tick();
        }
        nav.stop();
        actor.mind.lessons.route(trip.get(0),shelf,true,ticks);
    }

    private static boolean follows(Path path,List<BlockPos> cells,boolean reverse) {
        if (path==null || !path.canReach() || path.getNodeCount()!=cells.size()) return false;
        for (int i=0;i<cells.size();i++)
            if (!path.getNodePos(i).equals(cells.get(reverse ? cells.size()-1-i : i))) return false;
        return true;
    }

    @GameTest(template="hand_meadow",batch="spatial110_switchback")
    public static void shortDisplacementCanRequireALongFirstTrip(GameTestHelper t) {
        var base=t.absolutePos(new BlockPos(2,1,2)).atY(238);
        var cells=new ArrayList<BlockPos>();
        for (int x=0;x<=10;x++) cells.add(base.offset(x,x<2?0:x<5?1:2,0));
        for (int z=1;z<=4;z++) cells.add(base.offset(10,2,z));
        for (int x=9;x>=0;x--) cells.add(base.offset(x,x>8?2:x>5?3:4,4));
        var end=cells.get(cells.size()-1);
        var shelf=end.west();
        build(t,cells,shelf);
        for (int i:new int[]{2,5,16,19})
            t.getLevel().setBlockAndUpdate(cells.get(i).below(),Blocks.STONE_BRICK_STAIRS.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.StairBlock.FACING,
                            i<10?net.minecraft.core.Direction.EAST:net.minecraft.core.Direction.WEST));
        var actor=worker(t,base);
        var nav=ground(actor);
        actor.restrictTo(base,9);
        var outside=NpcStoragePath.approach(t.getLevel(),actor,shelf);
        t.assertTrue(outside==null || !outside.canReach(),"The first walk bypassed the guard's assigned area");
        actor.restrictTo(cells.get(4),9);
        var first=NpcStoragePath.approach(t.getLevel(),actor,shelf);
        t.assertTrue(first!=null && first.canReach() && first.getNodeCount()==cells.size(),"The first trip cut off a landing or the last flight");
        t.assertTrue(nav.moveTo(first,.96),"Walk could not start");
        for (int i=0;i<cells.size()-1;i++) {
            actor.setPos(Vec3.atBottomCenterOf(cells.get(i)));
            actor.setOnGround(true);
            nav.tick();
        }
        // The navigator finished one tick before the worker looked into the barrel.
        place(actor,end,0);
        actor.mind.lessons.route(base,shelf,true,98);
        t.assertTrue(follows(nav.learnedPath(null,Set.of(base)),cells,true),"Lost final foot contact");
        t.getLevel().removeBlock(cells.get(12).below(),false);
        t.assertTrue(nav.learnedPath(null,Set.of(base))==null,"Returned across a hole");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="spatial110_tower")
    public static void aTowerRouteSurvivesReloadAndRechecksEveryFloor(GameTestHelper t) {
        var base=t.absolutePos(new BlockPos(2,1,2)).atY(255);
        var cells=new ArrayList<BlockPos>();
        cells.add(base);
        var at=base;
        for (int lap=0;lap<2;lap++) {
            for (int i=0;i<5;i++) cells.add(at=at.east().above(i<3?1:0));
            for (int i=0;i<4;i++) cells.add(at=at.south());
            for (int i=0;i<5;i++) cells.add(at=at.west().above(i<3?1:0));
            for (int i=0;i<4;i++) cells.add(at=at.north());
        }
        for (int i=0;i<3;i++) cells.add(at=at.east().above());
        var shelf=at.east();
        build(t,cells,shelf);
        var worker=worker(t,base);
        walk(t,worker,cells,shelf,180,i->{});
        var copy=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        copy.load(worker.saveWithoutId(new CompoundTag()));
        place(copy,at,0);
        var exit=Set.of(base);
        var nav=ground(copy);
        var bench=base.west();
        t.getLevel().setBlockAndUpdate(bench,Blocks.BARREL.defaultBlockState());
        t.assertTrue(follows(NpcStoragePath.approach(t.getLevel(),copy,bench),cells,true),
                "The new return target did not reuse its authorized departure landing");
        t.assertTrue(follows(nav.returnPath(exit),cells,true),"Lost the lower flights or confused stacked landings");
        var bridge=cells.get(17).below();
        t.getLevel().removeBlock(bridge,false);
        t.assertTrue(nav.returnPath(exit)==null,"Used a missing intermediate tread after reload");
        t.getLevel().setBlockAndUpdate(bridge,Blocks.STONE_BRICKS.defaultBlockState());
        t.assertTrue(follows(nav.returnPath(exit),cells,true),"Ignored a repaired tread");
        place(copy,base,0);
        t.assertTrue(follows(NpcStoragePath.approach(t.getLevel(),copy,shelf),cells,false),
                "The storage planner did not use the verified upper entrance");
        copy.restrictTo(base,5);
        t.assertTrue(nav.learnedPath(shelf,Set.of(at))==null,"A remembered flight overrode a new duty radius");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="spatial110_turns")
    public static void rotatedCornersAreTriedOnlyAfterPracticeAndBrakeOnChange(GameTestHelper t) {
        var a=t.absolutePos(new BlockPos(5,1,2)).atY(280);
        var b=a.above(7);
        var original=bend(a);
        var rotated=original.stream().map(p->b.offset(a.getZ()-p.getZ(),p.getY()-a.getY(),p.getX()-a.getX())).toList();
        var shelf=a.offset(4,2,4);
        var other=b.offset(-4,2,4);
        build(t,original,shelf);
        build(t,rotated,other);
        var worker=worker(t,a);
        var nav=ground(worker);
        var sites=Set.of(rotated.get(rotated.size()-1));
        walk(t,worker,original,shelf,8,i->{});
        place(worker,b,0);
        t.assertTrue(nav.learnedPath(other,sites)==null,"One trip became a general shortcut");
        walk(t,worker,original,shelf,8,i->{});
        place(worker,b,0);
        t.assertTrue(follows(nav.learnedPath(other,sites),rotated,false)
                && worker.mind.lessons.routeCost(b,other)<0,"A rotated three-turn approach was lost");
        var overhead=rotated.get(4).above();
        t.getLevel().setBlockAndUpdate(overhead,Blocks.GLASS.defaultBlockState());
        t.assertTrue(nav.learnedPath(other,sites)==null && worker.mind.lessons.routeCost(b,other)==0,
                "Ignored a changed ceiling in the middle of the transfer");
        t.getLevel().removeBlock(overhead,false);
        var path=nav.learnedPath(other,sites);
        t.assertTrue(nav.moveTo(path,.9),"Did not retry after the obstruction was cleared");
        var first=rotated.get(1).below();
        t.getLevel().removeBlock(first,false);
        nav.tick();
        t.assertTrue(nav.isDone() && worker.blockPosition().equals(b),"Walked off a span removed after planning");
        t.getLevel().setBlockAndUpdate(first,Blocks.STONE.defaultBlockState());
        t.assertTrue(follows(nav.learnedPath(other,sites),rotated,false),"A real repair did not clear the edge veto");
        var form=notes(worker).getCompound("PassageExample");
        form.putByteArray("Steps",new byte[65]);
        t.assertTrue(nav.learnedPath(other,sites)==null,"Accepted a corrupt oversized trail");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="spatial110_corner")
    public static void aDiagonalRequiresBothCornersAndTheReturnMustBeFresh(GameTestHelper t) {
        var base=t.absolutePos(new BlockPos(3,1,3)).atY(298);
        var first=base.east();
        var turn=first.east().south();
        var cells=List.of(base,first,turn,turn.south(),turn.south(2));
        var end=cells.get(4);
        var shelf=end.south();
        build(t,cells,shelf);
        var corner=first.south().below();
        t.getLevel().setBlockAndUpdate(corner,Blocks.STONE.defaultBlockState());
        t.getLevel().setBlockAndUpdate(first.east().below(),Blocks.STONE.defaultBlockState());
        var worker=worker(t,base);
        walk(t,worker,cells,shelf,6,i->{});
        var nav=ground(worker);
        var sites=Set.of(base);
        t.assertTrue(follows(nav.learnedPath(null,sites),cells,true),"Lost a fully supported diagonal");
        t.getLevel().removeBlock(corner,false);
        t.assertTrue(nav.learnedPath(null,sites)==null,"Cut the corner above a shaft");
        t.getLevel().setBlockAndUpdate(corner,Blocks.STONE.defaultBlockState());
        var form=notes(worker).getCompound("PassageExample");
        form.putLong("When",t.getLevel().getGameTime()-6000);
        t.assertTrue(nav.learnedPath(null,sites)==null,"An expired travel record outlived its evidence");
        t.succeed();
    }

    private static void demonstrate(GameTestHelper t,boolean missTurn) {
        int y=missTurn?304:310;
        SocialNinetyTests.whenReady(t,y,()->new WorkshopTests.Site(t,y),s->{
            var guide=s.lead;
            var pupil=s.one;
            place(guide,s.pad.south(),-90);
            place(pupil,s.pad.south().east(2),90);
            for (int i=0;i<3;i++) guide.mind.receipt(pupil,true);
            var start=s.pad.east().south(2);
            var end=start.east(3);
            var shelf=end.east();
            var cells=List.of(start,start.east(),start.east().north(),start.east(2).north(),end.north(),end);
            s.level.setBlockAndUpdate(shelf,Blocks.BARREL.defaultBlockState());
            guide.mind.lessons.route(start,shelf,true,2);
            guide.mind.social.idle(s.level,HandEntity.class,h->h==pupil?h.mind.social:null);
            long earlier=s.level.getGameTime()-1;
            notes(guide).getCompound("ShowPupil").putLong("At",earlier);
            notes(pupil).getCompound("WatchTeacher").putLong("At",earlier);
            place(pupil,start.east(2).south(2),180);
            walk(t,guide,cells,shelf,3,i->pupil.setYHeadRot(missTurn && i==2?0:180));
            var lesson=notes(pupil).getCompound("WatchTeacher").getString("Task");
            var tip=notes(pupil).getCompound("Advice").getCompound(lesson);
            t.assertTrue(tip.contains("ObservedAt") && tip.contains("Walk")!=missTurn
                    && !notes(pupil).contains("Road"),"Confused seeing the arrival with seeing the whole walk "+tip);
            place(pupil,start,0);
            var nav=ground(pupil);
            var sites=Set.of(end);
            if (missTurn) {
                t.assertTrue(nav.learnedPath(shelf,sites)==null,"Filled a gap in a partly witnessed demonstration");
                return;
            }
            t.assertTrue(follows(nav.learnedPath(shelf,sites),cells,false),"The observer never used the lesson");
            t.assertTrue(follows(NpcStoragePath.approach(s.level,pupil,shelf),cells,false),"The work path ignored the lesson");
            pupil.mind.social.membership(()->"Crew/changed",true);
            t.assertTrue(nav.learnedPath(shelf,sites)==null,"An old teacher retained access after a group change");
            pupil.mind.social.membership(()->"Crew/"+pupil.commander(),true);
            walk(t,pupil,cells,shelf,4,i->{});
            t.assertTrue(notes(pupil).getCompound("PassageExample").getBoolean("Confirmed")
                    && !notes(pupil).contains("WatchTeacher") && pupil.jobs.freight.isEmpty(),
                    "The first matching trial did not confirm the witnessed route, or fabricated cargo");
        });
    }

    @GameTest(template="hand_meadow",batch="spatial110_observe")
    public static void witnessTriesTheTeachersActualTurns(GameTestHelper t) { demonstrate(t,false); }

    @GameTest(template="hand_meadow",batch="spatial110_missed")
    public static void lookingAwayAtOneBendOnlyTeachesTheArrival(GameTestHelper t) { demonstrate(t,true); }
}
