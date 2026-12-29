package cn.minerealms.ImmersiveAstra.frontier.mars;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import cn.minerealms.ImmersiveAstra.environment.industry.ServiceBlocks;
import com.mojang.authlib.GameProfile;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraftforge.common.util.FakePlayer;

import java.util.UUID;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class WaterContractTests {
    @GameTest(template = "drift_empty", batch = "redvault_water")
    public static void waterStockAndStanding(GameTestHelper test) {
        var player = new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), "WaterCourier"));
        player.setGameMode(GameType.SURVIVAL);
        var contract = new WaterContract();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        contract.serve(player);
        test.assertTrue(player.getMainHandItem().is(Items.WATER_BUCKET), "Untreated water was accepted");
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.CHARCOAL, 5));
        for (int i = 0; i < 4; i++) {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
            contract.serve(player);
            test.assertTrue(player.getMainHandItem().is(Items.BUCKET), "The courier lost a container");
        }
        test.assertTrue(player.getInventory().countItem(ServiceBlocks.FILTER.get()) == 12
                && player.getInventory().countItem(MarsFrontier.MARK.get()) == 4
                && GuildRecord.data(player).getInt("WaterStanding") == 3, "Incorrect settlement");
        var saved = new CompoundTag();
        contract.save(saved);
        var restored = new WaterContract();
        restored.load(saved);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        restored.serve(player);
        test.assertTrue(player.getMainHandItem().is(Items.WATER_BUCKET) && player.getOffhandItem().getCount() == 1,
                "Reload refilled the merchant's daily stock");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MarsFrontier.MARK.get(), 4));
        restored.serve(player);
        restored.serve(player);
        test.assertTrue(player.getMainHandItem().getCount() == 2 && player.getInventory().countItem(ServiceBlocks.FILTER.get()) == 15,
                "Emergency stock was paid twice or withheld");
        GuildRecord.alarm(player);
        test.assertTrue(GuildRecord.embargo(player) && GuildRecord.data(player).getInt("WaterStanding") == 0,
                "An attack left the courier in good standing");
        test.succeed();
    }
}
