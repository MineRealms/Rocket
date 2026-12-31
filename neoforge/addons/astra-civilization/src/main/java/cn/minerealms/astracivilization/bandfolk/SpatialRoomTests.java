package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcAid;
import cn.minerealms.astracivilization.storage.NpcCombat;
import cn.minerealms.astracivilization.storage.NpcGroundNavigation;
import cn.minerealms.astracivilization.storage.NpcStoragePath;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
public final class SpatialRoomTests {
    private static HandEntity worker(GameTestHelper t,BlockPos at) {
        var actor=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        actor.setNoAi(true);
        actor.syncBand(new BandData.Band(UUID.randomUUID()),
                new BandData.Member("Courier",BandData.Profession.HAULER,BandData.TradeTheme.FIELD));
        stand(actor,at);
        return actor;
    }

    private static void stand(HandEntity actor,BlockPos at) {
        actor.setPos(Vec3.atBottomCenterOf(at));
        actor.setDeltaMovement(Vec3.ZERO);
        actor.setOnGround(true);
    }

    private static NpcGroundNavigation nav(HandEntity actor) {
        return (NpcGroundNavigation)actor.getNavigation();
    }

    private static BlockPos room(GameTestHelper t,int height) {
        var p=t.absolutePos(new BlockPos(7,1,4)).atY(height);
        var level=t.getLevel();
        for (int x=-4;x<=4;x++) for (int z=-3;z<=4;z++) {
            var at=p.offset(x,0,z);
            boolean wall=(Math.abs(x)==3 && z!=0 && z!=4 || Math.abs(z)==3 && Math.abs(x)<=3);
            level.setBlockAndUpdate(at.below(),Blocks.STONE.defaultBlockState());
            for (int y=0;y<=2;y++) level.setBlockAndUpdate(at.above(y),
                    (wall?Blocks.STONE_BRICKS:Blocks.AIR).defaultBlockState());
        }
        return p;
    }

    private static boolean crosses(Path route,BlockPos cell) {
        if (route==null || !route.canReach()) return false;
        for (int i=0;i<route.getNodeCount();i++) if (route.getNodePos(i).equals(cell)) return true;
        return false;
    }

    private static void approach(GameTestHelper t,HandEntity actor,BlockPos room,Direction entrance) {
        var start=room.south(4);
        var cells=new ArrayList<BlockPos>();
        for (int i=0;i<=4;i++) cells.add(start.relative(entrance,i));
        for (int i=3;i>=0;i--) cells.add(room.relative(entrance,4).south(i));
        for (int i=3;i>=0;i--) cells.add(room.relative(entrance,i));
        var nodes=new ArrayList<Node>();
        for (var p:cells) nodes.add(new Node(p.getX(),p.getY(),p.getZ()));
        stand(actor,start);
        var nav=nav(actor);
        t.assertTrue(nav.moveTo(new Path(nodes,room,true),.9),"Could not enter the room");
        for (var p:cells) { stand(actor,p); nav.tick(); }
        nav.stop();
        actor.mind.lessons.route(start,room.south(),true,65);
    }

    @GameTest(template="hand_meadow",batch="room136_halls")
    public static void differentDoorsServeANewStandingPointAfterReload(GameTestHelper t) {
        var p=room(t,232);
        var level=t.getLevel();
        level.setBlockAndUpdate(p.south(),Blocks.BARREL.defaultBlockState());
        var actor=worker(t,p);
        approach(t,actor,p,Direction.WEST);
        approach(t,actor,p,Direction.EAST);
        var copy=worker(t,p);
        copy.load(actor.saveWithoutId(new CompoundTag()));
        stand(copy,p.south(4));
        var before=copy.getPersistentData().getList("AstraRooms",10).copy();
        var sites=Set.of(p.south().east());
        var east=p.east(3);
        var west=p.west(3);
        var first=nav(copy).learnedPath(p.south(),sites);
        t.assertTrue(crosses(first,east) && first.getTarget().equals(p.south().east()),
                "Did not connect a walked corridor to the nearer approach inside the room");
        level.setBlockAndUpdate(east.above(),Blocks.GLASS.defaultBlockState());
        var alternate=nav(copy).learnedPath(p.south(),sites);
        t.assertTrue(crosses(alternate,west) && !crosses(alternate,east),"Did not switch entrances after a low lintel");
        level.setBlockAndUpdate(west.below(),Blocks.MAGMA_BLOCK.defaultBlockState());
        t.assertTrue(nav(copy).learnedPath(p.south(),sites)==null,"Crossed magma after the other door closed");
        level.removeBlock(east.above(),false);
        t.assertTrue(crosses(nav(copy).learnedPath(p.south(),sites),east)
                && before.equals(copy.getPersistentData().getList("AstraRooms",10))
                && level.getBlockState(west.below()).is(Blocks.MAGMA_BLOCK) && copy.jobs.freight.isEmpty(),
                "A route proposal rewrote history, moved inventory or built a floor");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="room136_egress")
    public static void realRetreatChecksTheSecondDoorAndEveryPermission(GameTestHelper t) {
        var p=room(t,241);
        var actor=worker(t,p);
        var threat=EntityType.ZOMBIE.create(t.getLevel());
        threat.setPos(Vec3.atBottomCenterOf(p.north(2)));
        var combat=new NpcCombat(actor,List::of,(who,block)->false);
        t.assertTrue(nav(actor).escapeRoom(threat,q->true)!=null,"Did not survey both open doors");
        t.getLevel().setBlockAndUpdate(p.west(3),Blocks.GLASS.defaultBlockState());
        t.assertTrue(combat.retreatToSafety(t.getLevel(),threat,q->q.getZ()==p.getZ())
                && crosses(nav(actor).getPath(),p.east(3)) && nav(actor).getPath().getTarget().equals(p.east(4)),
                "The combat fallback did not retreat through the open exit");
        nav(actor).stop();
        // An isolated forbidden floor tile still has a legal route around it.
        var detour=nav(actor).escapeRoom(threat,q->!q.equals(p.east()));
        t.assertTrue(crosses(detour,p.east(3)) && !crosses(detour,p.east()),
                "Crossed the forbidden tile instead of going around");
        t.assertTrue(nav(actor).escapeRoom(threat,q->!q.equals(p.east(3)))==null,
                "Validated only the endpoint and crossed a forbidden approach");
        t.getLevel().removeBlock(p.west(3),false);
        t.runAfterDelay(1,()->{
            t.assertTrue(crosses(nav(actor).escapeRoom(threat,q->!q.equals(p.east(3))),p.west(3)),
                    "The repaired west doorway did not reopen");
            t.succeed();
        });
    }

    @GameTest(template="hand_meadow",batch="room136_use")
    public static void medicalUseNeedsAReceiptAndDifferentFloorsStayApart(GameTestHelper t) {
        var p=room(t,250);
        var upper=room(t,256);
        var actor=worker(t,p);
        var level=t.getLevel();
        level.setBlockAndUpdate(p.south(),Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(p.north(),Blocks.CRAFTING_TABLE.defaultBlockState());
        approach(t,actor,p,Direction.EAST);
        var report=actor.mind.social.biography();
        t.assertTrue(report.contains("仓库") && report.contains("车间") && !report.contains("医疗补给点"),
                "Mistook a visible barrel for a medical receipt "+report);
        var aid=new NpcAid<HandEntity>(actor,HandEntity.class,h->null);
        aid.collected(p.south());
        level.setBlockAndUpdate(upper.south(),Blocks.BARREL.defaultBlockState());
        var bed=Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING,Direction.NORTH);
        level.setBlock(upper.north(),bed,2);
        level.setBlock(upper.north(2),bed.setValue(net.minecraft.world.level.block.BedBlock.PART,
                net.minecraft.world.level.block.state.properties.BedPart.HEAD),2);
        approach(t,actor,upper,Direction.EAST);
        var after=actor.mind.social.biography();
        t.assertTrue(after.contains("医疗补给点") && after.contains("住宅") && after.contains("2层的2间房")
                && !after.contains(p.toShortString()),"Mixed floors or exposed private coordinates "+after);
        t.assertTrue(nav(actor).learnedPath(null,Set.of(p.east()))==null,
                "Joined rooms without a stair just because the floor plans match");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="room136_operation")
    public static void storageComparesRaisedAndLowerWorkPoints(GameTestHelper t) {
        var p=room(t,264);
        var actor=worker(t,p);
        var level=t.getLevel();
        var shelf=p.east().above();
        var raised=p.east().north().above();
        level.setBlockAndUpdate(shelf,Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(raised.below(),Blocks.STONE.defaultBlockState());
        new NpcAid<HandEntity>(actor,HandEntity.class,h->null).collected(shelf);
        stand(actor,p.west(2).north());
        var preferred=NpcStoragePath.approach(level,actor,shelf);
        t.assertTrue(preferred!=null && preferred.canReach() && preferred.getTarget().equals(raised),
                "Ignored the operation point at shelf height");
        level.setBlockAndUpdate(raised.above(),Blocks.GLASS.defaultBlockState());
        var lower=NpcStoragePath.approach(level,actor,shelf);
        t.assertTrue(lower!=null && lower.canReach() && lower.getTarget().equals(p)
                && !crosses(lower,raised),"Did not switch to the reachable lower face");
        t.succeed();
    }

    private static BlockPos stepOut(CrewOrder order,LinePlan.Cell target) {
        stand(order.hand,target.pos());
        if (!LineAccess.leaveCell(order,target)) return null;
        var move=order.hand.getMoveControl();
        return BlockPos.containing(move.getWantedX(),move.getWantedY(),move.getWantedZ());
    }

    @GameTest(template="hand_meadow",batch="room134_builder")
    public static void builderRotatesTheWorkingFaceButNeverCopiesADeadEnd(GameTestHelper t) {
        var p=room(t,279);
        var origin=room(t,286);
        var actor=worker(t,p);
        var level=t.getLevel();
        var band=new BandData.Band(actor.commander());
        var first=Direction.Plane.HORIZONTAL.iterator().next();
        var depot=p.relative(first,2);
        var box=new CompoundTag();
        box.putString("World",level.dimension().location().toString());
        box.putLong("At",depot.asLong());
        band.workOrder.put(LineOrders.BOX,box);
        level.setBlockAndUpdate(depot,Blocks.BARREL.defaultBlockState());
        var work=new CrewOrder(level,actor,band);
        var template=new LinePlan.Cell(BlockPos.ZERO,Blocks.BARREL,first,Direction.UP,false,-1,0);
        var old=template.transform(origin,net.minecraft.world.level.block.Rotation.NONE);
        var next=template.transform(p,net.minecraft.world.level.block.Rotation.CLOCKWISE_90);
        var preferred=p.relative(next.front());
        var usual=p.relative(first);
        t.assertTrue(usual.equals(stepOut(work,next)),"Initial position was not a neutral tie");
        stand(actor,origin.relative(first));
        LineAccess.learnSide(actor,old,true);
        t.assertTrue(usual.equals(stepOut(work,next)),"A missing block was credited as built");
        stand(actor,origin.relative(first));
        level.setBlockAndUpdate(origin,old.state());
        LineAccess.learnSide(actor,old,true);
        t.assertTrue(preferred.equals(stepOut(work,next)),"Working face did not rotate with the blueprint");
        var different=new LinePlan.Cell(p,Blocks.CRAFTING_TABLE,next.front(),Direction.UP,false,-1,0);
        t.assertTrue(usual.equals(stepOut(work,different)),"Transferred a preference to a different fixture");
        level.setBlockAndUpdate(preferred.above(),Blocks.GLASS.defaultBlockState());
        t.assertTrue(usual.equals(stepOut(work,next)),"Learned preference bypassed head clearance");
        level.removeBlock(preferred.above(),false);
        var walls=List.of(preferred.relative(next.front()),preferred.relative(first),preferred.relative(first.getOpposite()));
        for (var wall:walls) for (int y=0;y<2;y++) level.setBlockAndUpdate(wall.above(y),Blocks.GLASS.defaultBlockState());
        t.assertTrue(usual.equals(stepOut(work,next)),"Selected a side cut off after placement");
        stand(actor,preferred);
        t.assertTrue(!LineAccess.clear(work,next),"Closed off the only route to the depot");
        for (var wall:walls) for (int y=0;y<2;y++) level.removeBlock(wall.above(y),false);
        t.assertTrue(usual.equals(stepOut(work,next)) && level.isEmptyBlock(p) && work.bag.isEmpty(),
                "Failure did not correct future positioning or changed work materials");
        t.succeed();
    }
}
