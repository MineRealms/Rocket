package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("immersiveastra")
@PrefixGameTestTemplate(false)
public final class ResidentSocialGameTests {
    @GameTest(template = "drift_empty", batch = "resident_social")
    public static void friendshipAndMeals(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(3, 1, 3)).atY(level.getMaxBuildHeight() - 20);
        var host = LunarVillage.VILLAGER.get().create(level);
        var guest = LunarVillage.VILLAGER.get().create(level);
        host.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5, 0, 0);
        guest.moveTo(pos.getX() + 1.5, pos.getY(), pos.getZ() + .5, 0, 0);
        host.restrictTo(pos, 8);
        guest.restrictTo(pos.east(20), 8);
        host.getInventory().setItem(0, new ItemStack(Items.BREAD, 6));
        var memory = ResidentBehavior.social(host);
        test.assertTrue(memory != null && level.addFreshEntity(guest), "No social guest");
        try {
            memory.aidedBy(guest);
            memory.idle(level, 6000);
            test.assertTrue(host.getInventory().countItem(Items.BREAD) == 6, "Shared across settlements");
            guest.restrictTo(pos, 8);
            memory.idle(level, 14000);
            test.assertTrue(host.getInventory().countItem(Items.BREAD) == 6, "Interrupted rest");
            memory.idle(level, 6000);
            ResidentBehavior.social(guest).idle(level, 6000);
            test.assertTrue(host.getInventory().countItem(Items.BREAD) == 5
                    && guest.getInventory().countItem(Items.BREAD) == 1, "Meal lost, duplicated or repeated");
            test.assertTrue(memory.bond(guest.getUUID()) == 4, "Social cooldown failed");
            var saved = host.saveWithoutId(new CompoundTag());
            var restored = LunarVillage.VILLAGER.get().create(level);
            restored.load(saved);
            test.assertTrue(ResidentBehavior.social(restored).bond(guest.getUUID()) == 4,
                    "Friendship was lost on reload");
        } finally {
            guest.discard();
        }
        test.succeed();
    }
}
