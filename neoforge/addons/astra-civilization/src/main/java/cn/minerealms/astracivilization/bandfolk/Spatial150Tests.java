package cn.minerealms.astracivilization.bandfolk;

import static cn.minerealms.astracivilization.bandfolk.Spatial140Tests.*;
import static cn.minerealms.astracivilization.bandfolk.Spatial140Tests.*;

import cn.minerealms.astracivilization.storage.NpcGroundNavigation;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Spatial150Tests {
    private static boolean crosses(Path path,BlockPos p) {
        if (path!=null && path.canReach()) for (int i=0;i<path.getNodeCount();i++)
            if (path.getNodePos(i).equals(p)) return true;
        return false;
    }

    @GameTest(template="hand_meadow",batch="spatial150_city")
    public static void workTripIncludesEarlierFlightsAndChecksTheBasementOnReturn(GameTestHelper t) {
        var start=t.absolutePos(new BlockPos(2,1,2)).atY(180);
        var actor=courier(t);
        var stairs=tower(t,actor,start,11,10);
        var top=stairs.get(110);
        var copy=reload(t,actor,start);
        var ground=nav(copy);
        t.assertTrue(book(copy).getList("CityLegs",10).size()==3,"Lost overflow after reload");
        follows(t,ground.workPath(Set.of(top)),stairs,false);
        stand(copy,top);
        follows(t,ground.returnPath(Set.of(start)),stairs,true);
        var low=stairs.get(7);
        t.getLevel().setBlockAndUpdate(low.above(),Blocks.GLASS.defaultBlockState());
        t.assertTrue(ground.returnPath(Set.of(start))==null,"Walked through the sealed basement window");
        t.getLevel().removeBlock(low.above(),false);
        follows(t,ground.returnPath(Set.of(start)),stairs,true);
        t.assertTrue(book(actor).equals(book(copy)),"Replanning changed the travel record");
        t.succeed();
    }

    private static BlockPos platform(GameTestHelper t,int height) {
        var a=t.absolutePos(new BlockPos(1,1,5)).atY(height);
        for (var p:BlockPos.betweenClosed(a.north(4),a.south(4).east(15))) {
            t.getLevel().setBlock(p.below(),Blocks.STONE.defaultBlockState(),2);
            for (int y=0;y<3;y++) t.getLevel().setBlock(p.above(y),Blocks.AIR.defaultBlockState(),2);
        }
        return a;
    }

    @GameTest(template="hand_meadow",batch="spatial150_personal")
    public static void longTripIsPersonalAndIsRetiredWhenItsEndpointFails(GameTestHelper t) {
        var start=t.absolutePos(new BlockPos(2,1,2)).atY(202);
        var cells=tower(t,courier(t),start,9,10);
        var top=cells.get(90);
        var actor=courier(t);
        walk(t,actor,cells,null);
        actor.mind.lessons.route(start,top.east(),true,450);
        var copy=reload(t,actor,start);
        t.assertTrue(!book(copy).contains("PassageExample") && book(copy).getList("CityLegs",10).size()==1,
                "A long personal journey was truncated into a teaching example");
        follows(t,nav(copy).returnPath(Set.of(top)),cells,false);
        copy.mind.lessons.route(start,top.east(),false,45);
        t.assertTrue(!book(copy).contains("CityLegs") && nav(copy).returnPath(Set.of(top))==null,
                "Retained the failed endpoint");
        t.succeed();
    }

    private static HandEntity survey(GameTestHelper t,BlockPos a) {
        var actor=courier(t);
        for (var at:List.of(a.east(4),a.east(11))) {
            var station=at.north();
            walk(t,actor,List.of(at.west(3),at.west(2),at.west(),at),null);
            t.getLevel().setBlockAndUpdate(station,Blocks.CRAFTING_TABLE.defaultBlockState());
            actor.mind.lessons.route(at.west(3),station,true,16);
        }
        var copy=reload(t,actor,a);
        var bays=copy.getPersistentData().getList("AstraWorkBays",10);
        t.assertTrue(bays.size()==2 && bays.getCompound(0).getLongArray("Open").length<=2
                && copy.mind.social.biography().contains("大型车间"),"Expected two compact, visited work areas");
        return copy;
    }

    @GameTest(template="hand_meadow",batch="spatial150_bays")
    public static void overlappingWorkBaysReplanAroundRailsFireAndAnAlteredDoorway(GameTestHelper t) {
        var a=platform(t,213);
        var copy=survey(t,a);
        var ground=nav(copy);
        var sites=Set.of(a.east(15));
        var cut=a.east(8);
        var opening=cut.south(3);
        var before=copy.getPersistentData().getList("AstraWorkBays",10).copy();
        t.assertTrue(crosses(ground.learnedPath(null,sites),cut),"Overlapping work floors did not connect");
        for (int z=-4;z<=4;z++) if (z!=3)
            t.getLevel().setBlockAndUpdate(cut.south(z),Blocks.IRON_BARS.defaultBlockState());
        var bypass=ground.learnedPath(null,sites);
        t.assertTrue(crosses(bypass,opening) && !crosses(bypass,cut),"Cut through the new railing");
        t.getLevel().setBlock(opening,Blocks.LAVA.defaultBlockState(),2);
        t.assertTrue(ground.learnedPath(null,sites)==null,"Crossed lava in the only gate");
        t.getLevel().setBlock(opening,Blocks.FIRE.defaultBlockState(),2);
        t.getLevel().removeBlock(cut,false);
        var repaired=ground.learnedPath(null,sites);
        t.assertTrue(crosses(repaired,cut) && !crosses(repaired,opening)
                && before.equals(copy.getPersistentData().getList("AstraWorkBays",10))
                && t.getLevel().getBlockState(cut.north()).is(Blocks.IRON_BARS) && copy.jobs.freight.isEmpty(),
                "Replanning changed cargo, railings or the survey");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="spatial150_budget")
    public static void temporaryQueueChangesTheRouteAndSearchesYieldToTheNextTick(GameTestHelper t) {
        var a=platform(t,226);
        var worker=survey(t,a);
        var nav=nav(worker);
        var crowded=a.east(8);
        var peer=courier(t);
        stand(peer,crowded.west());
        var node=new Node(crowded.getX(),crowded.getY(),crowded.getZ());
        nav(peer).bypass(new Path(List.of(node),crowded,true));
        var sites=Set.of(a.east(15));
        for (int i=0;i<4;i++) {
            var route=nav.learnedPath(null,sites);
            t.assertTrue(route!=null && route.canReach() && !crosses(route,crowded),"Ignored a live queue");
        }
        t.assertTrue(nav.learnedPath(null,sites)==null,"Exceeded four joined searches in one world tick");
        t.runAfterDelay(38,()->{
            t.assertTrue(crosses(nav.learnedPath(null,sites),crowded),"Traffic became a permanent obstruction");
            t.succeed();
        });
    }

    @GameTest(template="hand_meadow",batch="spatial150_air")
    public static void firstWorkPathSamplesAirAtEyeHeight(GameTestHelper t) {
        var a=platform(t,236);
        var worker=courier(t);
        stand(worker,a);
        var bad=a.east(4).above();
        var ground=new NpcGroundNavigation(worker,t.getLevel(),null,
                eyes->eyes.getX()!=bad.getX() || eyes.getY()!=bad.getY() || eyes.getZ()>bad.getZ()+1);
        var route=ground.workPath(Set.of(a.east(8)));
        t.assertTrue(route!=null && route.canReach() && !crosses(route,bad.below()),
                "Did not go around an unbreathable strip");
        for (int i=0;i<route.getNodeCount();i++) {
            var p=route.getNodePos(i);
            t.assertTrue(p.getX()!=bad.getX() || p.getZ()>bad.getZ()+1,"Sampled air at the wrong height");
        }
        t.succeed();
    }
}
