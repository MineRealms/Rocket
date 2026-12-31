package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcGroundNavigation;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Spatial120Tests {
    private static HandEntity worker(GameTestHelper t, BlockPos at) {
        var hand = (HandEntity)EntityType.VILLAGER.create(t.getLevel());
        hand.setNoAi(true);
        hand.syncBand(new BandData.Band(UUID.randomUUID()),
                new BandData.Member("Walker", BandData.Profession.HAULER, BandData.TradeTheme.FIELD));
        hand.moveTo(at, 0, 0);
        hand.setOnGround(true);
        t.assertTrue(t.getLevel().addFreshEntity(hand), "Could not register the worker for block updates");
        return hand;
    }

    private static void span(GameTestHelper t, BlockPos at, int length) {
        for (int i = 0; i <= length; i++)
            t.getLevel().setBlockAndUpdate(at.east(i).below(), Blocks.STONE.defaultBlockState());
    }

    private static NpcGroundNavigation start(GameTestHelper t, HandEntity actor, BlockPos goal) {
        var nav = (NpcGroundNavigation)actor.getNavigation();
        var path = nav.workPath(Set.of(goal));
        t.assertTrue(path != null && path.canReach() && nav.moveTo(path, .9), "Could not start a work route");
        return nav;
    }

    private static boolean crosses(Path path, BlockPos cell) {
        for (int i = 0; i < path.getNodeCount(); i++) if (path.getNodePos(i).equals(cell)) return true;
        return false;
    }

    @GameTest(template="hand_meadow", batch="spatial120_detour")
    public static void missingTreadUsesHighWalkAndKeepsTheSameDestination(GameTestHelper t) {
        var base = t.absolutePos(new BlockPos(3, 1, 3)).atY(192);
        var end = base.east(6);
        span(t, base, 6);
        var actor = worker(t, base);
        var nav = start(t, actor, end);
        // The original path is already active. This detour has not been taught.
        var raised = base.south().above();
        span(t, raised, 3);
        t.getLevel().removeBlock(base.east().below(), false);
        nav.tick();
        var bypass = nav.getPath();
        t.assertTrue(!nav.isDone() && bypass.canReach() && end.equals(bypass.getTarget())
                && crosses(bypass, raised.east()) && !crosses(bypass, base.east()) && crosses(bypass, end.west()),
                "Did not splice the short raised walk onto the existing destination");
        t.assertTrue(actor.blockPosition().equals(base) && actor.jobs.freight.isEmpty()
                && t.getLevel().isEmptyBlock(base.east().below()), "A new plan moved goods, moved the worker or filled the gap");
        // A second change while entering the detour must brake, not force it.
        t.getLevel().removeBlock(raised.below(), false);
        nav.tick();
        t.assertTrue(nav.isDone(), "A pending route repair prevented a safety stop");
        actor.discard();
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="spatial120_blocked")
    public static void forbiddenAndBurningAlternativesCannotRescueAnOrder(GameTestHelper t) {
        var base = t.absolutePos(new BlockPos(3, 1, 3)).atY(201);
        var end = base.east(6);
        span(t, base, 6);
        var actor = worker(t, base);
        var nav = start(t, actor, end);
        // The south span leaves the assigned radius. The north span burns.
        span(t, base.south().above(), 3);
        span(t, base.north(), 3);
        t.getLevel().setBlockAndUpdate(base.north().east().below(), Blocks.MAGMA_BLOCK.defaultBlockState());
        actor.restrictTo(base.east(3).north(2), 4);
        t.getLevel().removeBlock(base.east().below(), false);
        nav.tick();
        t.assertTrue(nav.isDone() && actor.blockPosition().equals(base),
                "The detour ignored a hazard or walked outside the assigned area");
        t.getLevel().setBlockAndUpdate(base.east().below(), Blocks.STONE.defaultBlockState());
        var restored = nav.workPath(Set.of(end));
        t.assertTrue(restored != null && restored.canReach() && crosses(restored, base.east()),
                "Restoring only the failed tread did not reopen the original way");
        actor.discard();
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="spatial120_recheck")
    public static void removingTheLowLintelReopensTheStairImmediately(GameTestHelper t) {
        var base = t.absolutePos(new BlockPos(3, 1, 3)).atY(210);
        var top = base.east().above();
        span(t, base, 0);
        span(t, top, 3);
        var actor = worker(t, base);
        var nav = start(t, actor, top.east(3));
        t.getLevel().setBlockAndUpdate(base.above(2), Blocks.GLASS.defaultBlockState());
        nav.tick();
        t.assertTrue(nav.isDone() && t.getLevel().getBlockState(base.above(2)).is(Blocks.GLASS),
                "Ignored the low ceiling or removed it without authority");
        t.getLevel().removeBlock(base.above(2), false);
        var retry = nav.workPath(Set.of(top.east(3)));
        t.assertTrue(retry != null && retry.canReach(), "The lintel changed but the stair stayed blacklisted");
        actor.discard();
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="spatial120_return")
    public static void interruptedReturnRejoinsTheTripWithoutInventingFootsteps(GameTestHelper t) {
        var base = t.absolutePos(new BlockPos(3, 1, 3)).atY(220);
        var end = base.east(6);
        span(t, base, 6);
        var actor = worker(t, base);
        var nav = start(t, actor, end);
        for (int i = 0; i <= 6; i++) {
            actor.setPos(Vec3.atBottomCenterOf(base.east(i)));
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setOnGround(true);
            nav.tick();
        }
        nav.stop();
        var back = nav.returnPath(Set.of(base));
        t.assertTrue(back != null && nav.moveTo(back, .9), "No verified return path");
        span(t, end.west(3).south(), 3);
        span(t, end.west(3).north().above(), 3);
        t.getLevel().removeBlock(end.west().below(), false);
        nav.tick();
        var replacement = nav.getPath();
        t.assertTrue(!nav.isDone() && base.equals(replacement.getTarget()) && crosses(replacement, end.south())
                && !crosses(replacement, end.north().above()), "Did not compare level and elevated bypasses");
        t.assertTrue(nav.returnPath(Set.of(base)) == null, "Proposed bypass already appeared in the footfall journal");
        actor.discard();
        t.succeed();
    }
}
