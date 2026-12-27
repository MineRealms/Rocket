package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.storage.NpcEmergency;
import cn.minerealms.ImmersiveAstra.storage.NpcGroundNavigation;
import cn.minerealms.ImmersiveAstra.storage.NpcStoragePath;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class SpatialResidentTests {
    private static PathfinderMob porter(GameTestHelper test, BlockPos feet) {
        var level = test.getLevel();
        var worker = Civilization.PORTER.get().create(level);
        worker.setNoAi(true);
        worker.setPos(Vec3.atBottomCenterOf(feet));
        worker.setOnGround(true);
        worker.restrictTo(feet, 12);
        level.addFreshEntity(worker);
        return worker;
    }

    @GameTest(template = "drift_empty", batch = "spatial_alien_stairs")
    public static void porterNeedsAContinuousApproachToAnUpperStore(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(3,3,5)).atY(level.getMaxBuildHeight()-75);
        for (int dx=0;dx<=5;dx++) level.setBlockAndUpdate(start.east(dx).above(Math.min(3,dx)).below(),
                Blocks.STONE.defaultBlockState());
        var box = start.east(5).above(3);
        level.setBlockAndUpdate(box, Blocks.BARREL.defaultBlockState());
        var worker = porter(test, start);
        var path = NpcStoragePath.approach(level, worker, box);
        test.assertTrue(worker.getNavigation() instanceof NpcGroundNavigation && path != null && path.canReach()
                        && path.getTarget().getY() == box.getY(), "No approach to the upper store via the stair");
        level.removeBlock(start.east(2).above(),false);
        var gap = NpcStoragePath.approach(level, worker, box);
        test.assertTrue(gap == null || !gap.canReach(), "The porter tried to step across an unsupported stair");
        test.succeed();
    }

    // Simulate the saved state after spending one of four reserve blocks on a repair stand.
    private static void interrupted(PathfinderMob worker, BlockPos base) {
        var tag = new CompoundTag();
        tag.putString("Dimension",worker.level().dimension().location().toString());
        tag.putLong("Settlement",17);
        tag.putUUID("Builder",worker.getUUID());
        tag.putLong("Pos",base.asLong());
        tag.putInt("Height",1);
        worker.getPersistentData().put("AstraWorkStand",tag);
        worker.getPersistentData().putInt("AstraRescueStone",3);
    }

    @GameTest(template = "drift_empty", batch = "spatial_stand")
    public static void porterReclaimsOnlyItsEmptyUnchangedStand(GameTestHelper test) {
        var level = test.getLevel();
        var base = test.absolutePos(new BlockPos(5,3,5)).atY(level.getMaxBuildHeight()-75);
        for (var pos:BlockPos.betweenClosed(base.west(2).below(),base.east(2).below()))
            level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        var worker = porter(test,base.west());
        level.setBlockAndUpdate(base,Blocks.COBBLESTONE.defaultBlockState());
        interrupted(worker,base);
        var neighbor = porter(test,base.above());
        var work = new NpcEmergency(worker);
        test.assertTrue(work.begin(level,base::equals,17), "Did not recover the interrupted stand");
        work.advance(level,base::equals);
        test.assertTrue(level.getBlockState(base).is(Blocks.COBBLESTONE)
                        && worker.getPersistentData().getInt("AstraRescueStone")==3, "Removed an occupied footing");
        neighbor.discard();
        var ladder = base.east();
        level.setBlockAndUpdate(ladder, Blocks.LADDER.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LadderBlock.FACING, net.minecraft.core.Direction.EAST));
        work = new NpcEmergency(worker);
        test.assertTrue(work.begin(level,base::equals,17), "Could not review the supported fixture");
        work.advance(level,base::equals);
        test.assertTrue(level.getBlockState(ladder).is(Blocks.LADDER) && level.getBlockState(base).is(Blocks.COBBLESTONE),
                "Reclaiming a stand destroyed a fixture attached after the interruption");
        level.removeBlock(ladder,false);
        work = new NpcEmergency(worker);
        test.assertTrue(work.begin(level,base::equals,17), "The unoccupied stand could not be resumed");
        work.advance(level,base::equals);
        test.assertTrue(level.isEmptyBlock(base) && worker.getPersistentData().getInt("AstraRescueStone")==4
                        && !worker.getPersistentData().contains("AstraWorkStand"), "A spent block was not returned exactly once");
        level.setBlockAndUpdate(base,Blocks.COBBLESTONE.defaultBlockState());
        interrupted(worker,base);
        NpcEmergency.trackObstruction(level,base,Blocks.AIR.defaultBlockState(),level.getBlockState(base));
        work = new NpcEmergency(worker);
        if (work.begin(level,base::equals,17)) work.advance(level,base::equals);
        test.assertTrue(level.getBlockState(base).is(Blocks.COBBLESTONE)
                        && worker.getPersistentData().getInt("AstraRescueStone")==3,
                "A player's replacement was mistaken for the original stand");
        test.succeed();
    }
}
