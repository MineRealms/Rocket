package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.storage.NpcFarm;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("immersiveastra")
@PrefixGameTestTemplate(false)
public final class FarmConservationGameTests {
    @GameTest(template="venus_underground_base", batch="agriculture_supplies", timeoutTicks=140)
    public static void autonomousFarmRequiresSeedsAndHoeBeforeHarvest(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(4, 2, 4)).atY(level.getMaxBuildHeight() - 74);
        level.setBlockAndUpdate(pos.below(2), Blocks.COARSE_DIRT.defaultBlockState());
        level.setBlockAndUpdate(pos.below(), Blocks.DIRT.defaultBlockState());
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(pos.above(2), Blocks.SEA_LANTERN.defaultBlockState());
        var mob = new Villager(EntityType.VILLAGER, level);
        mob.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5, 0, 0);
        var bag = mob.getInventory();
        long district = UUID.randomUUID().getMostSignificantBits();
        var profile = new NpcFarm.Profile(List.of(Blocks.WHEAT),
                Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7),
                state -> state.getBlock() instanceof FarmBlock);
        NpcFarm.census(level, district, () -> List.of(mob), people -> null);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(level.getRawBrightness(pos, 0) >= 9,
                "Farm light not ready")).thenExecute(() -> {
            new NpcFarm(mob).work(level, district, () -> List.of(pos), profile);
            test.assertTrue(level.isEmptyBlock(pos) && level.getBlockState(pos.below()).is(Blocks.DIRT),
                    "Empty private supplies created a seed or farmland");
            bag.setItem(0, new ItemStack(Items.WHEAT_SEEDS));
            new NpcFarm(mob).work(level, district, () -> List.of(pos), profile);
            test.assertTrue(level.isEmptyBlock(pos) && level.getBlockState(pos.below()).is(Blocks.DIRT)
                    && bag.countItem(Items.WHEAT_SEEDS) == 1, "Farmland was prepared without a real hoe");
            bag.setItem(1, new ItemStack(Items.IRON_HOE));
            new NpcFarm(mob).work(level, district, () -> List.of(pos), profile);
            test.assertTrue(level.getBlockState(pos).is(Blocks.WHEAT) && bag.countItem(Items.WHEAT_SEEDS) == 0
                    && bag.getItem(1).getDamageValue() == 1, "Planting failed to debit seed/hoe durability");
            bag.setItem(0, new ItemStack(Items.WHEAT_SEEDS, 5));
            level.setBlockAndUpdate(pos, ((CropBlock) Blocks.WHEAT).getStateForAge(7));
            new NpcFarm(mob).work(level, district, () -> List.of(pos), profile);
            test.assertTrue(level.getBlockState(pos).is(Blocks.WHEAT)
                    && level.getBlockState(pos).getValue(CropBlock.AGE) == 0
                    && bag.countItem(Items.WHEAT) >= 1 && bag.countItem(Items.WHEAT_SEEDS) <= 8,
                    "Harvest failed to collect actual produce and debit a replant seed");
        }).thenSucceed();
    }
}
