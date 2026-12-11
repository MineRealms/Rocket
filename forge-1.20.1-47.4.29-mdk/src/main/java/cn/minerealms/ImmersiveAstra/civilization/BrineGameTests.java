package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class BrineGameTests {
    @GameTest(template = "martian_pumping_station", rotationSteps = 2)
    public static void ventedPumpSkipsSwarm(GameTestHelper test) { repair(test, true); }

    @GameTest(template = "martian_pumping_station")
    public static void noisyPumpDisturbsNestOnce(GameTestHelper test) { repair(test, false); }

    private static void repair(GameTestHelper test, boolean vent) {
        var level = test.getLevel();
        var pump = test.absolutePos(new BlockPos(7, 2, 9));
        var console = (PumpConsole) level.getBlockState(pump).getBlock();
        var player = test.makeMockPlayer();
        player.getAbilities().instabuild = false;
        for (int x : new int[]{4, 10}) {
            var pos = test.absolutePos(new BlockPos(x, 2, 9));
            var direction = Direction.getNearest(pump.getX() - pos.getX(), 0, pump.getZ() - pos.getZ());
            level.setBlockAndUpdate(pos, level.getBlockState(pos).setValue(DialBlock.FACING, direction));
        }
        var hand = InteractionHand.MAIN_HAND;
        test.assertTrue(console.operate(level.getBlockState(pump), level, pump, player, hand).equals("brine_warning"),
                "Aligned unvented pump must signal the nest");
        if (vent) {
            player.setShiftKeyDown(true);
            console.operate(level.getBlockState(pump), level, pump, player, hand);
            test.assertTrue(level.getBlockState(pump).getValue(PumpConsole.VENTED), "Bypass should remain open");
            player.setShiftKeyDown(false);
        }
        var rule = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        boolean previous = rule.get();
        try {
            rule.set(true, level.getServer());
            player.setItemInHand(hand, new ItemStack(Items.COPPER_INGOT));
            console.operate(level.getBlockState(pump), level, pump, player, hand);
            int count = level.getEntities(Civilization.SALT_SWARM.get(), new AABB(pump).inflate(4), mob -> true).size();
            test.assertTrue(level.getBlockState(pump).getValue(BlockStateProperties.LIT), "Pump must still repair");
            boolean quiet = vent || level.getDifficulty() == Difficulty.PEACEFUL;
            test.assertTrue(quiet ? count == 0 : count > 0 && count <= 3, "Unexpected insects after first startup: " + count);
            console.operate(level.getBlockState(pump), level, pump, player, hand);
            test.assertTrue(level.getEntities(Civilization.SALT_SWARM.get(), new AABB(pump).inflate(4), mob -> true).size() == count,
                    "Refilling a repaired pump must not release more insects");
        } finally {
            rule.set(previous, level.getServer());
        }
        test.succeed();
    }
}
