package cn.minerealms.ImmersiveAstra.lunar.village;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class LunarVillageGameTests {
    @GameTest(template = "lunar_village")
    public static void lunarVillagePlacesResidentsAndGrowingCrops(GameTestHelper test) {
        test.assertBlockPresent(LunarVillage.PAVING.get(), 21, 5, 20);
        test.assertBlockPresent(LunarVillage.GLOWSTONE.get(), 20, 10, 18);
        test.assertBlockPresent(Blocks.DARK_OAK_DOOR, 14, 6, 9);
        test.assertBlockPresent(Blocks.AIR, 14, 8, 9);
        test.assertBlockPresent(Blocks.CHEST, 6, 6, 12);
        assertGrowing(test, new BlockPos(29, 6, 6), LunarVillage.DUSTROOT_CROP.get());
        assertGrowing(test, new BlockPos(34, 6, 6), LunarVillage.SILVERMOSS_CROP.get());
        var level = test.getLevel();
        var bounds = new AABB(test.absolutePos(BlockPos.ZERO), test.absolutePos(new BlockPos(43, 13, 39)));
        test.succeedWhen(() -> {
            var residents = level.getEntities(LunarVillage.VILLAGER.get(), bounds, LunarVillager::hasRestriction);
            test.assertTrue(residents.size() == 6, "The village did not spawn six residents with local homes");
            var resident = residents.get(0);
            test.assertTrue(resident.interact(test.makeMockSurvivalPlayer(), InteractionHand.MAIN_HAND) == InteractionResult.PASS,
                    "The lunar resident exposed a player interaction");
            for (String tag : new String[]{"ignore_oxygen", "ignore_temperature"}) {
                var immunity = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath("gcyr", tag));
                test.assertTrue(resident.getType().is(immunity), "The lunar resident lacks environmental protection: " + tag);
            }
        });
    }

    private static void assertGrowing(GameTestHelper test, BlockPos relative, LunarCrop crop) {
        var pos = test.absolutePos(relative);
        var level = test.getLevel();
        var state = level.getBlockState(pos);
        test.assertTrue(state.is(crop) && state.canSurvive(level, pos), "A lunar crop failed to survive on cultivated regolith");
        var drops = Block.getDrops(crop.getStateForAge(crop.getMaxAge()), level, pos, null);
        test.assertTrue(drops.stream().anyMatch(stack -> stack.is(crop.getBaseSeedId().asItem()))
                        && drops.stream().anyMatch(stack -> !stack.is(crop.getBaseSeedId().asItem())),
                "A mature lunar crop did not provide produce and a seed to replant");
        var sprout = crop.defaultBlockState();
        level.setBlockAndUpdate(pos, sprout);
        crop.performBonemeal(level, level.getRandom(), pos, sprout);
        test.assertTrue(crop.getAge(level.getBlockState(pos)) > 0, "A lunar crop did not grow on cultivated regolith");
    }

    private LunarVillageGameTests() {}
}
