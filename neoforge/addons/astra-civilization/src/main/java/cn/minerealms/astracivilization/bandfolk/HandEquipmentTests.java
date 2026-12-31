package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.OptionalInt;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class HandEquipmentTests {
    @GameTest(template = "crew_yard")
    public static void equipmentEditsFollowCurrentCrewPermissions(GameTestHelper test) {
        var level = test.getLevel();
        var hand = (HandEntity) test.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(4, 1, 4));
        var captain = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "GearCaptain"));
        var manager = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "GearManager")) {
            @Override public OptionalInt openMenu(MenuProvider provider) {
                containerMenu = provider.createMenu(1, getInventory(), this);
                return OptionalInt.of(1);
            }
        };
        captain.setPos(hand.position());
        manager.setPos(hand.position());
        var band = new BandData.Band(captain.getUUID());
        band.playerMembers.add(manager.getUUID());
        band.administrators.add(manager.getUUID());
        var data = BandData.get(level);
        data.add(band);
        var member = new BandData.Member("Quartermaster", BandData.Profession.HAULER, BandData.TradeTheme.FIELD);
        data.addHand(band, hand.getUUID(), member);
        hand.syncBand(band, member);

        manager.setShiftKeyDown(true);
        test.assertTrue(hand.mobInteract(manager, InteractionHand.MAIN_HAND).consumesAction()
                        && manager.containerMenu instanceof HandEquipmentMenu,
                "Sneak-right-click did not open the hired hand's equipment menu for an administrator");
        var menu = (HandEquipmentMenu) manager.containerMenu;
        var sword = new ItemStack(Items.IRON_SWORD);
        NeoCivilCompat.named(sword, Component.literal("Test sword"));
        manager.getInventory().setItem(9, sword);
        menu.quickMoveStack(manager, HandEquipmentMenu.EQUIPMENT.size());
        test.assertTrue(hand.getMainHandItem().is(Items.IRON_SWORD) && hand.getMainHandItem().has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)
                        && manager.getInventory().countItem(Items.IRON_SWORD) == 0,
                "A manager could not equip a sword from their inventory without losing its data");

        manager.getInventory().setItem(10, new ItemStack(Items.IRON_CHESTPLATE));
        menu.quickMoveStack(manager, HandEquipmentMenu.EQUIPMENT.size() + 1);
        test.assertTrue(hand.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE)
                        && !menu.getSlot(2).mayPlace(new ItemStack(Items.IRON_CHESTPLATE)),
                "Shift-click or armor slot validation equipped the wrong slot");

        band.administrators.remove(manager.getUUID());
        manager.containerMenu = manager.inventoryMenu;
        hand.mobInteract(manager, InteractionHand.MAIN_HAND);
        test.assertTrue(manager.containerMenu == manager.inventoryMenu, "A revoked manager reopened the equipment menu");
        menu.clicked(0, 0, ClickType.PICKUP, manager);
        test.assertTrue(!menu.stillValid(manager) && menu.quickMoveStack(manager, 0).isEmpty()
                        && hand.getMainHandItem().is(Items.IRON_SWORD) && menu.getCarried().isEmpty(),
                "A revoked administrator could still take equipment from an already open screen");

        var captainMenu = new HandEquipmentMenu(2, captain.getInventory(), hand);
        captainMenu.quickMoveStack(captain, 0);
        test.assertTrue(hand.getMainHandItem().isEmpty() && captain.getInventory().countItem(Items.IRON_SWORD) == 1,
                "Taking equipped gear did not return exactly one item to the captain's inventory");
        data.removeHand(band, hand.getUUID());
        test.assertTrue(!captainMenu.stillValid(captain), "A former captain could edit a departed hand");
        test.succeed();
    }
}
