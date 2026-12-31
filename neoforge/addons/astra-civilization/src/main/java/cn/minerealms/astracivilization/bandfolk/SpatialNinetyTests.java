package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcGroundNavigation;
import cn.minerealms.astracivilization.storage.NpcSpatial;
import cn.minerealms.astracivilization.storage.NpcStoragePath;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class SpatialNinetyTests {
    private static HandEntity worker(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(3, 3, 5)).atY(level.getMaxBuildHeight() - 68);
        var worker = (HandEntity)EntityType.VILLAGER.create(level);
        worker.setNoAi(true);
        worker.setPos(Vec3.atBottomCenterOf(pos));
        worker.setOnGround(true);
        level.addFreshEntity(worker);
        return worker;
    }

    private static Node node(BlockPos pos) { return new Node(pos.getX(),pos.getY(),pos.getZ()); }

    @GameTest(template = "hand_meadow", batch = "spatial_edges")
    public static void twoFailedEdgesStayLocalUntilTheTreadChanges(GameTestHelper test) {
        var level = test.getLevel();
        var worker = worker(test);
        var start = worker.blockPosition();
        for (var p : BlockPos.betweenClosed(start.below(), start.east(5).below()))
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        var ground = (NpcGroundNavigation)worker.getNavigation();
        var goal = Set.of(start.east(5));
        var direct = ground.workPath(goal);
        test.assertTrue(direct != null && direct.canReach(), "The initial one-wide bridge was not reachable");
        test.assertTrue(ground.moveTo(direct,.9), "Could not enter the bridge");
        ground.tick();
        // A missed first step can precede a previous path node. Simulate the falling sample.
        worker.setOnGround(false);
        worker.setPos(Vec3.atBottomCenterOf(start.east().below(2)));
        worker.setDeltaMovement(0,-.35,0);
        ground.tick();
        test.assertTrue(ground.isDone(), "The navigator ignored a drop on the first step");
        worker.setPos(Vec3.atBottomCenterOf(start));
        worker.setDeltaMovement(Vec3.ZERO);
        worker.setOnGround(true);
        ground.bypass(new Path(List.of(node(start.south())),start.south(),true));
        var blocked = ground.workPath(goal);
        test.assertTrue(blocked == null || !blocked.canReach(), "A second failed step erased the first");
        var other = worker(test);
        var independent = ((NpcGroundNavigation)other.getNavigation()).workPath(goal);
        test.assertTrue(independent != null && independent.canReach(), "A different worker inherited the failed step");
        level.setBlockAndUpdate(start.east().below(), Blocks.STONE_BRICKS.defaultBlockState());
        var reopened = ground.workPath(goal);
        test.assertTrue(reopened != null && reopened.canReach(), "Replacing the tread did not reopen this approach");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "spatial_return")
    public static void travelledStairsAreRecheckedBeforeTheReturn(GameTestHelper test) {
        var level = test.getLevel();
        var worker = worker(test);
        var base = worker.blockPosition();
        var steps = List.of(base, base.east().above(), base.east(2).above(2), base.east(3).above(2),
                base.east(4).above(2));
        var nodes = new ArrayList<Node>();
        for (var pos : steps) {
            level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
            nodes.add(node(pos));
        }
        var ground = (NpcGroundNavigation)worker.getNavigation();
        test.assertTrue(ground.moveTo(new Path(nodes,steps.get(4),true),.9), "Could not start the outbound path");
        // Advance the real navigator once on each confirmed tread with autonomous goals disabled.
        for (var pos : steps) {
            worker.setPos(Vec3.atBottomCenterOf(pos));
            worker.setOnGround(true);
            ground.tick();
        }
        var back = ground.returnPath(Set.of(base));
        test.assertTrue(back != null && back.getTarget().equals(base) && back.getNodeCount() == steps.size(),
                "No return route along the visited landings");
        level.removeBlock(steps.get(2).below(), false);
        test.assertTrue(ground.returnPath(Set.of(base)) == null, "The worker replayed an unsupported return path");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "spatial_storage")
    public static void storageRejectsScaldingTreadsAndSealedFloors(GameTestHelper test) {
        var level = test.getLevel();
        var worker = worker(test);
        var base = worker.blockPosition();
        level.setBlockAndUpdate(base.below(), Blocks.STONE.defaultBlockState());
        var upper = base.above(3);
        level.setBlockAndUpdate(upper.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(upper, Blocks.BARREL.defaultBlockState());
        test.assertTrue(!NpcStoragePath.canReachFrom(level,worker,upper,worker.getEyePosition())
                        && NpcSpatial.cost(worker.position(),upper) > NpcSpatial.cost(worker.position(),base.east(5)),
                "The floor above was treated as an open shelf on the same landing");
        var box = base.east(5);
        for (int dx=1; dx<=5; dx++) level.setBlockAndUpdate(base.east(dx).below(),
                (dx < 3 ? Blocks.STONE : Blocks.MAGMA_BLOCK).defaultBlockState());
        level.setBlockAndUpdate(box, Blocks.BARREL.defaultBlockState());
        var route = NpcStoragePath.approach(level, worker, box);
        test.assertTrue(route == null || !route.canReach(), "A storage approach ended on magma");
        test.succeed();
    }
}
