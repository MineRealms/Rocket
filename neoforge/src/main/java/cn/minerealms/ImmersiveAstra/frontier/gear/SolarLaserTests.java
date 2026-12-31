package cn.minerealms.ImmersiveAstra.frontier.gear;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Astra.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SolarLaserTests {
    private static void charge(ItemStack laser, int amount) {
        CustomData.update(DataComponents.CUSTOM_DATA, laser, tag -> tag.putInt("SolarCharge", amount));
    }

    @GameTest(template = "drift_empty", batch = "solar_frontier")
    public static void handLaserFiresOnStoredChargeAndRespectsCover(GameTestHelper test) {
        for (var pos : BlockPos.betweenClosed(new BlockPos(2, 2, 1), new BlockPos(11, 2, 6)))
            test.setBlock(pos, Blocks.STONE);
        var level = test.getLevel();
        var player = test.makeMockPlayer(GameType.SURVIVAL);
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
        charge(laser, 1);
        var result = item.use(level, player, InteractionHand.MAIN_HAND);
        test.assertTrue(result.getResult().consumesAction() && mob.getHealth() < health && mob.getRemainingFireTicks() > 0
                && SolarLaserItem.charge(laser) == 0, "The laser could not fire and consume exactly one charge with no gunpowder");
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
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(center.below()));
        var samplePoint = BlockPos.containing(player.getEyePosition());
        var item = (SolarLaserItem) FrontierGear.LASER.get();
        var laser = new ItemStack(item);
        charge(laser, 24);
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
                    level.setBlockAndUpdate(samplePoint.east(), Blocks.GLOWSTONE.defaultBlockState());
                })
                .thenWaitUntil(() -> test.assertTrue(level.getBrightness(LightLayer.BLOCK, samplePoint) > 0
                                && !level.canSeeSky(samplePoint), "The indoor lamp did not light the player"))
                .thenExecute(() -> {
                    chargeTick.run();
                    test.assertTrue(SolarLaserItem.charge(laser) == 25, "Artificial light did not recharge the carried laser");
                    for (int i = 0; i < 35; i++) chargeTick.run();
                    test.assertTrue(SolarLaserItem.charge(laser) == 50 && item.getBarWidth(laser) == 13,
                            "The battery did not cap at 50 charges");
                }).thenSucceed();
    }
}
