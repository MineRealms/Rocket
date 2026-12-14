package cn.minerealms.ImmersiveAstra.frontier.mars;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.civilization.Civilization;
import cn.minerealms.ImmersiveAstra.frontier.biology.BioResources;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import static cn.minerealms.ImmersiveAstra.frontier.mars.MarsFrontier.*;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class RedvaultTests {
    @GameTest(template = "mars_city_redvault", batch = "redvault", timeoutTicks = 300)
    public static void redvaultSuppliesAllFourGuilds(GameTestHelper test) {
        // The first template layer is one block above the GameTest origin.
        test.assertBlockPresent(BOARD.get(), 18, 2, 23);
        test.assertBlockPresent(Blocks.LADDER, 22, 11, 23);
        test.assertBlockPresent(ForgeRegistries.BLOCKS.getValue(id("martian_lantern_crop")), 14, 2, 11);
        test.assertBlockPresent(ForgeRegistries.BLOCKS.getValue(id("martian_tuber_crop")), 9, 2, 11);
        var level = test.getLevel();
        var bounds = new AABB(test.absolutePos(BlockPos.ZERO), test.absolutePos(new BlockPos(47, 23, 47)));
        // Large templates can straddle chunks whose entity ticking starts on different ticks.
        // Wait for the actual posts before starting the non-repeatable merchant transactions.
        test.startSequence().thenWaitUntil(() -> {
            var guards = level.getEntities(WARDEN.get(), bounds, VaultWarden::hasRestriction);
            test.assertTrue(guards.size() == 4, "Expected four initialized patrols, got " + guards.size());
            for (var guild : GUILDS) {
                test.assertTrue(level.getEntities(guild.get(), bounds, GuildTrader::hasRestriction).size() == 2,
                        "Waiting for guild " + guild.getId());
            }
        }).thenExecute(() -> {
            immunity(test, WARDEN.get());
            var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "GuildCourier"));
            var goods = new ItemStack(ForgeRegistries.ITEMS.getValue(id("martian_lantern_fruit")), 6);
            for (int i = 0; i < GUILDS.size(); i++) {
                var guild = GUILDS.get(i).get();
                immunity(test, guild);
                var staff = level.getEntities(guild, bounds, GuildTrader::hasRestriction);
                test.assertTrue(staff.size() == 2, "Guild is unstaffed: " + guild);
                var trader = staff.get(0);
                var offers = trader.getOffers();
                test.assertTrue(offers.stream().allMatch(o -> !o.getResult().isEmpty() && !o.getCostA().isEmpty()),
                        "Trade references an unregistered item");
                test.assertTrue(offers.stream().anyMatch(o -> o.getResult().is(BioResources.CLONER_ITEM.get())) == (i == 3),
                        "The cloning machine should be sold by the Pack Union");
                var offer = offers.get(0);
                var extra = switch (i) {
                    case 1 -> new ItemStack(Items.SNOWBALL, 4);
                    case 2 -> new ItemStack(Items.CLAY_BALL, 3);
                    default -> ItemStack.EMPTY;
                };
                test.assertTrue(offer.take(goods, extra) && goods.isEmpty() && extra.isEmpty(), "Broken leg " + i);
                trader.setTradingPlayer(player);
                trader.notifyTrade(offer);
                trader.setTradingPlayer(null);
                goods = offer.getResult().copy();
            }
            test.assertTrue(goods.is(MARK.get()) && goods.getCount() == 8, "Incorrect freight value");
            GuildRecord.consult(player, goods);
            test.assertTrue(goods.isEmpty() && player.getInventory().countItem(EMBLEM.get().asItem()) == 4,
                    "Contract was not paid");
            var duplicate = new ItemStack(MARK.get(), 8);
            GuildRecord.consult(player, duplicate);
            test.assertTrue(duplicate.getCount() == 8, "Ledger allowed repeated redemption");
            var porter = level.getEntities(Civilization.PORTER.get(), bounds, worker -> worker.isAlive()).get(0);
            player.setItemInHand(InteractionHand.MAIN_HAND, duplicate);
            var ordinary = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, porter);
            GuildRecord.supply(ordinary);
            test.assertTrue(!ordinary.isCanceled() && duplicate.getCount() == 8, "A normal interaction was intercepted");
            player.setShiftKeyDown(true);
            var delivery = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, porter);
            GuildRecord.supply(delivery);
            test.assertTrue(delivery.isCanceled() && duplicate.getCount() == 7 && player.getInventory().countItem(Items.SNOWBALL) == 6,
                    "Pack Union branch failed to exchange marks");
            GuildRecord.alarm(player);
            GuildRecord.supply(new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, porter));
            test.assertTrue(duplicate.getCount() == 7, "Embargoed worker accepted payment");
            test.assertTrue(GuildRecord.embargo(player), "Embargo was ignored");
        }).thenSucceed();
    }

    private static void immunity(GameTestHelper test, EntityType<?> type) {
        for (String key : new String[]{"ignore_oxygen", "ignore_temperature"}) {
            var tag = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath("gcyr", key));
            test.assertTrue(type.is(tag), "Missing " + key + " for " + type);
        }
    }

    private RedvaultTests() {}
}
