package cn.minerealms.astracivilization.bandfolk;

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
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class SpatialHundredTests {
    private static HandEntity worker(GameTestHelper test, BlockPos start) {
        var level = test.getLevel();
        var worker = (HandEntity)EntityType.VILLAGER.create(level);
        worker.setNoAi(true);
        worker.moveTo(start, 0, 0);
        worker.setOnGround(true);
        var owner = new BandData.Band(UUID.randomUUID());
        worker.syncBand(owner, new BandData.Member("Carrier", BandData.Profession.HAULER, BandData.TradeTheme.FIELD));
        level.addFreshEntity(worker);
        return worker;
    }

    private static Path path(List<BlockPos> cells) {
        var nodes = new ArrayList<Node>();
        for (var at : cells) nodes.add(new Node(at.getX(), at.getY(), at.getZ()));
        return new Path(nodes, cells.get(cells.size() - 1), true);
    }

    private static void floor(GameTestHelper test, List<BlockPos> cells) {
        for (var at : cells) test.getLevel().setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
    }

    // As in SpatialNinetyTests, the real navigator samples each confirmed
    // contact. Disable competing goals and advance positions deterministically.
    private static void travel(GameTestHelper test, HandEntity actor, List<BlockPos> cells) {
        var ground = (NpcGroundNavigation)actor.getNavigation();
        ground.stop();
        actor.setPos(Vec3.atBottomCenterOf(cells.get(0)));
        test.assertTrue(ground.moveTo(path(cells), .9), "Cannot start a measured trip");
        for (var at : cells) {
            actor.setPos(Vec3.atBottomCenterOf(at));
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setOnGround(true);
            ground.tick();
        }
        ground.stop();
    }

    private static boolean uses(Path path, BlockPos pos) {
        if (path == null || !path.canReach()) return false;
        for (int i = 0; i < path.getNodeCount(); i++) if (pos.equals(path.getNodePos(i))) return true;
        return false;
    }

    @GameTest(template="hand_meadow", batch="spatial100_junction")
    public static void closingOneEntranceKeepsTheOtherStairAndChecksTheBridge(GameTestHelper test) {
        var level = test.getLevel();
        var base = test.absolutePos(new BlockPos(2,1,2)).atY(272);
        var top = base.east(5).above(2);
        var gate = top.west();
        var bridge = gate.south(2);
        var near = List.of(base, base.east().above(), base.east(2).above(2), gate.west(), gate, top);
        var far = List.of(top, top.south(), top.south(2), bridge, bridge.west(), bridge.west(2),
                base.east().above().south(2), base.south(2), base.south(), base);
        floor(test, near);
        floor(test, far);
        var open = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST)
                .setValue(DoorBlock.OPEN, true);
        level.setBlock(gate, open, 2);
        level.setBlock(gate.above(), open.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
        var worker = worker(test, base);
        var ground = (NpcGroundNavigation)worker.getNavigation();
        var goal = Set.of(top);
        travel(test, worker, near);
        travel(test, worker, far);
        test.assertTrue(uses(ground.returnPath(goal), gate), "Revisiting the junction erased the shorter stair");
        level.setBlock(gate, open.setValue(DoorBlock.OPEN, false), 2);
        level.setBlock(gate.above(), open.setValue(DoorBlock.OPEN, false).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
        test.assertTrue(uses(ground.returnPath(goal), bridge), "Did not change to the previously traversed side entrance");
        level.removeBlock(bridge.below(), false);
        test.assertTrue(ground.returnPath(goal) == null && !level.getBlockState(gate).getValue(DoorBlock.OPEN),
                "Invented a connection, forced the door or crossed a missing bridge");
        level.setBlockAndUpdate(bridge.below(), Blocks.STONE_BRICKS.defaultBlockState());
        test.assertTrue(uses(ground.returnPath(goal), bridge), "Did not notice the bridge repair");
        worker.restrictTo(base, 3);
        test.assertTrue(ground.returnPath(goal) == null, "Memory bypassed a new assignment boundary");
        worker.discard();
        test.succeed();
    }

    @GameTest(template="hand_meadow", batch="spatial100_return")
    public static void storageTripsNeedAnExitAndReactToRepairs(GameTestHelper test) {
        var level = test.getLevel();
        var base = test.absolutePos(new BlockPos(2,1,2)).atY(278);
        var store = base.east(6);
        var strip = List.of(base, base.east(), base.east(2), base.east(3), base.east(4), base.east(5), store);
        floor(test, strip);
        level.setBlockAndUpdate(store, Blocks.BARREL.defaultBlockState());
        var worker = worker(test, base.east());
        var ground = (NpcGroundNavigation)worker.getNavigation();
        ground.bypass(path(List.of(base)));
        worker.setPos(Vec3.atBottomCenterOf(base));
        var trapped = NpcStoragePath.approach(level, worker, store);
        test.assertTrue(trapped == null || !trapped.canReach(), "An outward route ignored the only blocked exit");
        level.setBlockAndUpdate(base.east().below(), Blocks.STONE_BRICKS.defaultBlockState());
        var repaired = NpcStoragePath.approach(level, worker, store);
        test.assertTrue(uses(repaired, base.east()), "The changed edge remained blocked");
        level.setBlockAndUpdate(base.east(2).below(), Blocks.MAGMA_BLOCK.defaultBlockState());
        var burnt = NpcStoragePath.approach(level, worker, store);
        test.assertTrue(burnt == null || !burnt.canReach(), "Only the end of the route was checked for burns");
        worker.discard();
        test.succeed();
    }

    @GameTest(template="hand_meadow", batch="spatial100_save")
    public static void ambiguousLegacyRoadsDoNotMixTwoFloors(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(2,1,2)).atY(288);
        var other = start.above(3);
        var store = start.east(5);
        var worker = worker(test, start);
        var lesson = worker.mind.lessons;
        lesson.route(start, store, false, 19);
        var roads = worker.getPersistentData().getCompound("WorkLessons").getCompound("Road");
        var current = roads.getAllKeys().iterator().next();
        var legacy = level.dimension().location()+"/"+(start.getX()>>3)+"/"+(start.getY()>>3)
                +"/"+(start.getZ()>>3)+"/"+store.asLong();
        roads.put(legacy, roads.getCompound(current));
        roads.remove(current);
        var copy = (HandEntity)EntityType.VILLAGER.create(level);
        copy.load(worker.saveWithoutId(new CompoundTag()));
        var saved = copy.mind.lessons;
        test.assertTrue(saved.routeCost(start, store) == 0 && saved.routeCost(other, store) == 0,
                "Guessed an exact floor from an old eight-block band");
        saved.route(start, store, false, 17);
        saved.route(other, store, true, 4);
        test.assertTrue(saved.routeCost(start, store) > 5 && saved.routeCost(other, store) < 0
                && !saved.sameLeg(start, other, store), "A successful upstairs visit cleared a downstairs obstruction");
        saved.route(start, store, true, 4);
        test.assertTrue(saved.routeCost(start, store) <= 0, "A reopened route stayed penalized");
        worker.discard();
        test.succeed();
    }

    @GameTest(template="hand_meadow", batch="spatial100_transfer")
    public static void repeatedStairWalkTransfersOnlyToMatchingRotatedSpan(GameTestHelper test) {
        var level = test.getLevel();
        var a = test.absolutePos(new BlockPos(2,1,2)).atY(293);
        var b = a.above(5);
        var steps = List.of(a, a.east().above(), a.east(2).above(2), a.east(3).above(2), a.east(4).above(2));
        var rotated = List.of(b, b.south().above(), b.south(2).above(2), b.south(3).above(2), b.south(4).above(2));
        var first = a.east(5).above(2);
        var second = b.south(5).above(2);
        floor(test, steps);
        floor(test, rotated);
        level.setBlockAndUpdate(first, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(second, Blocks.BARREL.defaultBlockState());
        var worker = worker(test, a);
        var lesson = worker.mind.lessons;
        travel(test, worker, steps);
        lesson.route(a, first, true, 8);
        lesson.route(a, first, true, 8);
        worker.setPos(Vec3.atBottomCenterOf(b));
        test.assertTrue(lesson.routeCost(b, second) == 0, "Two callbacks were mistaken for two trips");
        travel(test, worker, steps);
        lesson.route(a, first, true, 8);
        var copy = (HandEntity)EntityType.VILLAGER.create(level);
        copy.load(worker.saveWithoutId(new CompoundTag()));
        copy.setPos(Vec3.atBottomCenterOf(b));
        copy.setOnGround(true);
        var saved = copy.mind.lessons;
        double hint = saved.routeCost(b, second);
        test.assertTrue(hint < 0 && hint >= -.6 && saved.routeCost(b, second.above()) == 0,
                "The repeated walk did not transfer after reload, or generalized to a different floor");
        level.setBlockAndUpdate(rotated.get(2).above(), Blocks.GLASS.defaultBlockState());
        test.assertTrue(saved.routeCost(b, second) == 0, "An obstructed staircase inherited the shortcut");
        level.removeBlock(rotated.get(2).above(), false);
        test.assertTrue(saved.routeCost(b, second) < 0, "Did not recheck the cleared landing");
        saved.route(b, second, false, 48);
        test.assertTrue(saved.routeCost(b, second) > 5
                && !copy.getPersistentData().getCompound("WorkLessons").contains("PassageExample"),
                "A failed trial did not retire the analogy");
        worker.discard();
        test.succeed();
    }
}
