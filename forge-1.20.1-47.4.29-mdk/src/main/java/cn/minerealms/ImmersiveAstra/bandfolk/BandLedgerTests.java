package cn.minerealms.ImmersiveAstra.bandfolk;

import java.util.UUID;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class BandLedgerTests {
    @GameTest(template = "crew_yard")
    public static void ledgerShowsOnlyTheCrewYouCommand(GameTestHelper test) {
        var level = test.getLevel();
        var commander = new FakePlayer(level, new GameProfile(UUID.randomUUID(),"LedgerCommander"));
        var guest = new FakePlayer(level, new GameProfile(UUID.randomUUID(),"LedgerGuest"));
        var hand = test.spawn(Bandfolk.HAND.get(), new BlockPos(4,1,4));
        var second = test.spawn(Bandfolk.HAND.get(), new BlockPos(6,1,4));
        commander.setPos(hand.position());
        guest.setPos(second.position());
        commander.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD,16));
        test.assertTrue(BandService.hire(commander,hand,InteractionHand.MAIN_HAND), "Commander could not hire first hand");
        var data = BandData.get(level);
        var crew = data.owned(commander.getUUID());
        crew.playerMembers.add(guest.getUUID());
        var view = new BandMenu.View(BandMenu.Page.HANDS, hand.getUUID(), 0);
        test.assertTrue(!BandMenu.snapshot(guest,view).getBoolean("owner"), "Guest saw another crew's command buttons");
        guest.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD,16));
        test.assertTrue(BandService.hire(guest,second,InteractionHand.MAIN_HAND), "Member could not create own crew");
        guest.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bandfolk.LEDGER.get()));
        var menu = new BandMenu(100,BandMenu.snapshot(guest,view));
        test.assertTrue(menu.rows().size()==1 && menu.selected().getUUID("id").equals(second.getUUID()), "Ledger leaked another hand");
        test.assertTrue(!BandService.action(guest,"dismiss",hand.getUUID(),"") && crew.hands.containsKey(hand.getUUID()),
                "Member dismissed the commander's hand");
        test.assertTrue(menu.stillValid(guest), "Held ledger closed");
        guest.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        test.assertTrue(!menu.stillValid(guest), "Ledger actions available without holding the ledger");
        test.succeed();
    }

    @GameTest(template = "crew_yard")
    public static void ordinaryVillagerAndCrewRegistries(GameTestHelper test) {
        var level = test.getLevel();
        var farmer = test.spawn(net.minecraft.world.entity.EntityType.VILLAGER, new BlockPos(5,1,5));
        farmer.setVillagerData(farmer.getVillagerData().setProfession(net.minecraft.world.entity.npc.VillagerProfession.FARMER));
        test.assertTrue(!farmer.getOffers().isEmpty(), "Vanilla farmer lost its trade table");
        var registries = level.registryAccess();
        var biomes = registries.registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        var tag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BIOME,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("bandfolk","has_hands"));
        test.assertTrue(biomes.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS).is(tag)
                && !biomes.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.NETHER_WASTES).is(tag),
                "Incorrect natural spawn biomes");
        for (var id : java.util.List.of("ledger","seal")) {
            test.assertTrue(level.getRecipeManager().byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                    "bandfolk", id)).isPresent(), "Missing survival recipe " + id);
        }
        test.succeed();
    }
}
