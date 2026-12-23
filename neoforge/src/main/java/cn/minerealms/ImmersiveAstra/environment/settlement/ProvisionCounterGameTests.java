package cn.minerealms.ImmersiveAstra.environment.settlement;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("immersiveastra")
@PrefixGameTestTemplate(false)
public final class ProvisionCounterGameTests {
    @GameTest(template="venus_underground_base", batch="agriculture_provisions")
    public static void taggedIngredientsRequireRealStockAndFuel(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(4, 2, 4));
        level.setBlockAndUpdate(pos, HabitatCivic.COUNTER.get().defaultBlockState());
        var tile = (ProvisionCounter.Tile) level.getBlockEntity(pos);
        var inventory = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, pos, net.minecraft.core.Direction.UP);
        test.assertTrue(inventory != null, "Counter item capability is missing");
        test.assertTrue(!inventory.insertItem(0, new ItemStack(Items.ROTTEN_FLESH), true).isEmpty()
                && !inventory.insertItem(0, new ItemStack(Items.POISONOUS_POTATO), true).isEmpty(),
                "Counter accepted an unsafe ingredient");
        int prepared = 0;
        for (String name : List.of("immersiveastra:martian_salt_tuber", "immersiveastra:dustroot",
                "immersiveastra:proxima_frost_cap", "farmersdelight:cabbage",
                "farmersdelight:onion", "farmersdelight:tomato", "farmersdelight:rice")) {
            var id = ResourceLocation.parse(name);
            if (!BuiltInRegistries.ITEM.containsKey(id)) continue;
            var ingredient = new ItemStack(BuiltInRegistries.ITEM.get(id), 2);
            test.assertTrue(inventory.insertItem(0, ingredient, false).isEmpty(), "Ingredient rejected: " + name);
            if (prepared == 0) {
                test.assertTrue(!tile.cook() && inventory.getStackInSlot(0).getCount() == 2,
                        "Cooking without fuel consumed ingredients");
                test.assertTrue(inventory.insertItem(1, new ItemStack(Items.COAL), false).isEmpty(), "Coal rejected");
            }
            test.assertTrue(tile.cook() && inventory.getStackInSlot(0).isEmpty(),
                    "Cooking failed or did not consume two ingredients: " + name);
            var output = inventory.extractItem(2, 1, false);
            test.assertTrue(output.is(HabitatCivic.RATION.get()) && output.getCount() == 1
                    && inventory.getStackInSlot(2).isEmpty(), "Cooking produced an incorrect ration");
            prepared++;
        }
        test.assertTrue(prepared >= 3 && !tile.cook(), "Native ingredients missing or empty stock made food");
        test.succeed();
    }
}
