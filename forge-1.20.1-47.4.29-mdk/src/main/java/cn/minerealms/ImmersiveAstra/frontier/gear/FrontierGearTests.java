package cn.minerealms.ImmersiveAstra.frontier.gear;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.civilization.Civilization;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class FrontierGearTests {
    @GameTest(template = "drift_empty")
    public static void wallPassFindsSafeLandingAndTakesPearlRepairs(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var player = test.makeMockSurvivalPlayer();
        player.setPos(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 3, 3))));
        var wall = test.absolutePos(new BlockPos(4, 3, 3));
        for (BlockPos block : BlockPos.betweenClosed(wall, wall.east().above()))
            level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
        var beyond = wall.east(2);
        test.assertTrue(Vec3.atBottomCenterOf(beyond).equals(WallPassItem.findExit(level, player, wall, Direction.WEST)),
                "A two-block wall did not lead to the first safe landing");
        level.setBlockAndUpdate(beyond, Blocks.LAVA.defaultBlockState());
        test.assertTrue(WallPassItem.findExit(level, player, wall, Direction.WEST) == null,
                "The device accepted a lava exit");
        var item = FrontierGear.WALL_PASS.get();
        test.assertTrue(item.isValidRepairItem(new ItemStack(item), new ItemStack(Items.ENDER_PEARL))
                && !item.isValidRepairItem(new ItemStack(item), new ItemStack(Items.IRON_INGOT)),
                "The wall passage device did not require the matching repair item");
        test.succeed();
    }

    @GameTest(template = "drift_empty")
    public static void engineerExchangesEmeraldsForCollector(GameTestHelper test) {
        var player = test.makeMockSurvivalPlayer();
        test.setBlock(new BlockPos(3, 3, 3), Civilization.PUMP.get());
        var engineer = test.spawnWithNoFreeWill(Civilization.ENGINEER.get(), new BlockPos(4, 3, 3));
        var emeralds = new ItemStack(Items.EMERALD, 23);
        player.setItemInHand(InteractionHand.MAIN_HAND, emeralds);
        engineer.interact(player, InteractionHand.MAIN_HAND);
        test.assertTrue(emeralds.getCount() == 23 && player.getInventory().countItem(FrontierGear.COLLECTOR.get()) == 0,
                "Partial engineer payment was consumed");
        emeralds.grow(1);
        engineer.interact(player, InteractionHand.MAIN_HAND);
        test.assertTrue(emeralds.isEmpty() && player.getInventory().countItem(FrontierGear.COLLECTOR.get()) == 1,
                "The pump engineer did not give a collector for 24 emeralds");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "solar_frontier")
    public static void handLaserUsesPowderAndRespectsCover(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var player = test.makeMockSurvivalPlayer();
        player.setPos(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 3, 3))));
        player.setYRot(-90);
        player.setXRot(0);
        var item = (SolarLaserItem) FrontierGear.LASER.get();
        var laser = new ItemStack(item);
        player.setItemInHand(InteractionHand.MAIN_HAND, laser);
        var powder = new ItemStack(Items.GUNPOWDER, 2);
        player.getInventory().setItem(1, powder);
        var mob = test.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 3, 3));
        float health = mob.getHealth();
        test.assertTrue(!item.use(level, player, InteractionHand.MAIN_HAND).getResult().consumesAction()
                && powder.getCount() == 2, "Uncharged laser consumed ammunition");
        var wall = test.absolutePos(new BlockPos(5, 4, 3));
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        var from = player.getEyePosition();
        test.assertTrue(SolarBeam.trace(level, player, from, from.add(player.getLookAngle().scale(12))).target() == null,
                "The laser ignored stone cover");
        level.removeBlock(wall, false);
        laser.getOrCreateTag().putInt("SolarCharge", 1);
        item.use(level, player, InteractionHand.MAIN_HAND);
        test.assertTrue(mob.getHealth() < health && mob.getRemainingFireTicks() > 0
                && powder.getCount() == 1 && SolarLaserItem.charge(laser) == 0,
                "A laser shot did not consume one powder and charge or ignite the target");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "solar_turret")
    public static void turretFiresAtMonstersWithStoredPower(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(4, 3, 3));
        level.setBlockAndUpdate(pos, FrontierGear.TURRET.get().defaultBlockState());
        var turret = (SolarTurret) level.getBlockEntity(pos);
        var data = new CompoundTag();
        data.putInt("Charge", 10);
        data.putInt("Powder", 1);
        turret.load(data);
        var mob = test.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(8, 3, 3));
        float health = mob.getHealth();
        test.succeedWhen(() -> test.assertTrue(mob.getHealth() < health && mob.getRemainingFireTicks() > 0
                && turret.saveWithoutMetadata().getInt("Powder") == 0, "Turret did not use a powder charge against the visible monster"));
    }

    private static void floor(GameTestHelper test) {
        for (var pos : BlockPos.betweenClosed(new BlockPos(2, 2, 1), new BlockPos(11, 2, 6)))
            test.setBlock(pos, Blocks.STONE);
    }
}
