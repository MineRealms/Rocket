package cn.minerealms.astracivilization.storage;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Exercises the same compiled workshop as the living residents. */
public final class WorkshopCapacityTests {
    public static void makeFromFullBag(GameTestHelper t) {
        var level = t.getLevel();
        var worker = EntityType.VILLAGER.create(level);
        var site = t.absolutePos(new net.minecraft.core.BlockPos(4, 1, 4));
        worker.moveTo(site, 0, 0);
        var bag = new SimpleContainer(2);
        var protectedItem = new ItemStack(Items.DIAMOND);
        bag.setItem(1, protectedItem);
        var shop = new NpcWorkshop(worker, other -> bag, (w, p) -> null, () -> true);
        for (int n : new int[]{7, 6}) {
            bag.setItem(0, new ItemStack(Items.OAK_PLANKS, n));
            new NpcTask(worker).begin("REPAIR", site, "SETTLEMENT");
            var order = new NpcWorkshop.Order(1, new NpcWoodPlan.Need(Items.OAK_STAIRS, 1), null, level.getGameTime());
            shop.accept(order, level.getGameTime());
            var result = shop.advance(level, site, p -> false); // no outside access at all
            if (n == 7) {
                t.assertTrue(result == NpcWorkshop.Result.BLOCKED && shop.failure() == NpcTask.Reason.FULL
                        && bag.countItem(Items.OAK_PLANKS) == n, "Consumed input with nowhere to put output");
            } else {
                t.assertTrue(result == NpcWorkshop.Result.WORKING && bag.countItem(Items.OAK_STAIRS) > 0
                        && bag.countItem(Items.OAK_PLANKS) == 0, "Failed to anticipate a released slot " + result + shop.failure());
            }
            t.assertTrue(bag.getItem(1) == protectedItem, "Unrelated stack moved");
            shop.stop();
        }
        t.succeed();
    }
}
