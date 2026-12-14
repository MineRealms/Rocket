package cn.minerealms.ImmersiveAstra.frontier.gear;

import cn.minerealms.ImmersiveAstra.IA;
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
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IA.MODID)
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
    public static void handLaserFiresOnStoredChargeAndRespectsCover(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var player = test.makeMockSurvivalPlayer();
        player.setPos(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 3, 3))));
        player.setYRot(-90);
        player.setXRot(0);
        var item = (SolarLaserItem) FrontierGear.LASER.get();
        var laser = new ItemStack(item);
        player.setItemInHand(InteractionHand.MAIN_HAND, laser);
        var mob = test.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(7, 3, 3));
        float health = mob.getHealth();
        test.assertTrue(!item.use(level, player, InteractionHand.MAIN_HAND).getResult().consumesAction()
                && mob.getHealth() == health, "An empty laser fired");
        var wall = test.absolutePos(new BlockPos(5, 4, 3));
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        var from = player.getEyePosition();
        test.assertTrue(SolarBeam.trace(level, player, from, from.add(player.getLookAngle().scale(12))).target() == null,
                "The laser ignored stone cover");
        level.removeBlock(wall, false);
        laser.getOrCreateTag().putInt("SolarCharge", 1);
        var result = item.use(level, player, InteractionHand.MAIN_HAND);
        test.assertTrue(result.getResult().consumesAction() && mob.getHealth() < health && mob.getRemainingFireTicks() > 0
                && player.getInventory().countItem(Items.GUNPOWDER) == 0 && SolarLaserItem.charge(laser) == 0,
                "The laser could not fire and consume exactly one charge with no gunpowder");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "solar_laser_light", timeoutTicks = 150)
    public static void handLaserRechargesFromIndoorLightUpToFifty(GameTestHelper test) {
        var level = test.getLevel();
        var center = test.absolutePos(new BlockPos(5, 5, 5));
        for (var pos : BlockPos.betweenClosed(center.offset(-2, -2, -2), center.offset(2, 2, 2))) {
            boolean wall = Math.abs(pos.getX() - center.getX()) == 2 || Math.abs(pos.getY() - center.getY()) == 2
                    || Math.abs(pos.getZ() - center.getZ()) == 2;
            level.setBlockAndUpdate(pos, (wall ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        }
        var player = test.makeMockSurvivalPlayer();
        player.setPos(Vec3.atBottomCenterOf(center.below()));
        var samplePoint = BlockPos.containing(player.getEyePosition());
        var item = (SolarLaserItem) FrontierGear.LASER.get();
        var laser = new ItemStack(item);
        laser.getOrCreateTag().putInt("SolarCharge", 24);
        var light = samplePoint.east();
        player.tickCount = Math.floorMod(-player.getId(), SolarBeam.CHARGE_INTERVAL);
        Runnable chargeTick = () -> {
            player.tickCount += SolarBeam.CHARGE_INTERVAL;
            item.inventoryTick(laser, level, player, 2, false);
        };
        test.startSequence().thenWaitUntil(() -> test.assertTrue(level.getMaxLocalRawBrightness(samplePoint) == 0,
                        "The charging fixture never became dark"))
                .thenExecute(() -> {
                    chargeTick.run();
                    test.assertTrue(SolarLaserItem.charge(laser) == 24, "The laser charged in darkness or lost its saved charge");
                    level.setBlockAndUpdate(light, Blocks.GLOWSTONE.defaultBlockState());
                })
                .thenWaitUntil(() -> test.assertTrue(level.getBrightness(LightLayer.BLOCK, samplePoint) > 0
                                && !level.canSeeSky(samplePoint), "The indoor lamp did not light the player"))
                .thenExecute(() -> {
                    chargeTick.run();
                    test.assertTrue(SolarLaserItem.charge(laser) == 25, "Artificial light did not recharge the carried laser");
                    for (int i = 0; i < 35; i++) chargeTick.run();
                    test.assertTrue(laser.getTag().getInt("SolarCharge") == 50 && item.getBarWidth(laser) == 13,
                            "The battery did not cap at 50 charges");
                }).thenSucceed();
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
