package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class HandRecoveryTests {
    @GameTest(template = "hand_meadow", batch = "bandfolk_food_recovery", timeoutTicks = 280)
    public static void hiredAndUnhiredHandsEatFromNearbyChests(GameTestHelper test) {
        var residentPos = new BlockPos(4, 45, 3);
        var hiredPos = residentPos.east(5);
        var resident = patient(test, residentPos);
        var hired = patient(test, hiredPos);
        var team = hire(test, hired);
        var residentChest = pantry(test, residentPos.south(2));
        var hiredChest = pantry(test, hiredPos.south(2));
        team.marks.put(GlobalPos.of(test.getLevel().dimension(), test.absolutePos(hiredPos.south(2))), BandData.ChestMode.SORT_FOOD);
        test.succeedWhen(() -> {
            test.assertTrue(resident.getHealth() >= 10.5F && hired.getHealth() >= 10.5F,
                    "Both hired and unhired NPCs must heal after eating from a chest");
            for (var chest : new Container[]{residentChest, hiredChest}) {
                test.assertTrue(chest.getItem(0).is(Items.ENCHANTED_GOLDEN_APPLE) && chest.getItem(0).getCount() == 2,
                        "A hand used an enchanted golden apple");
                test.assertTrue(chest.getItem(1).is(Items.BREAD) && chest.getItem(1).getCount() < 3,
                        "The hand healed without taking any bread");
            }
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_potion_recovery", timeoutTicks = 360)
    public static void hiredAndUnhiredHandsFindAndDrinkHealingPotions(GameTestHelper test) {
        var residentPos = new BlockPos(4, 45, 3);
        var hiredPos = residentPos.east(5);
        var resident = patient(test, residentPos);
        var hired = patient(test, hiredPos);
        hire(test, hired).order = BandData.Order.WORK;
        var harmful = drop(test, residentPos.south(2), PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HARMING));
        var health = drop(test, residentPos.south(5), PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING));
        var regeneration = drop(test, hiredPos.south(5), PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.REGENERATION));
        test.succeedWhen(() -> {
            test.assertTrue(!health.isAlive() && resident.getHealth() == 12, "The resident did not drink the healing potion");
            test.assertTrue(!regeneration.isAlive() && hired.hasEffect(MobEffects.REGENERATION) && hired.getHealth() > 8,
                    "The hired hand did not gain and benefit from regeneration");
            test.assertTrue(harmful.isAlive(), "A hand drank a harming potion");
            for (var hand : new HandEntity[]{resident, hired}) {
                var bottles = test.getLevel().getEntitiesOfClass(ItemEntity.class, hand.getBoundingBox().inflate(4),
                        item -> item.getItem().is(Items.GLASS_BOTTLE));
                test.assertTrue(!bottles.isEmpty(), "Drinking the potion did not leave a glass bottle");
            }
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_standby_supplies", timeoutTicks = 230)
    public static void waitingHandsUseReachableSuppliesWithoutLeavingTheirPosts(GameTestHelper test) {
        var pos = new BlockPos(4, 45, 3);
        var hired = patient(test, pos);
        hire(test, hired);
        var start = hired.position();
        var chest = pantry(test, pos.south());
        chest.setItem(1, new ItemStack(Items.BREAD));
        var distantPotion = drop(test, pos.south(5), PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING));
        test.runAfterDelay(200, () -> {
            test.assertTrue(hired.getHealth() == 10.5F && chest.getItem(1).isEmpty(),
                    "The waiting hand did not use the reachable food");
            test.assertTrue(hired.position().distanceToSqr(start) < 0.25 && distantPotion.isAlive(),
                    "The waiting hand left its post for a distant potion");
            test.succeed();
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_slow_recovery", timeoutTicks = 660)
    public static void hiredAndUnhiredHandsRecoverSlowlyWithoutUsableSupplies(GameTestHelper test) {
        var residentPos = new BlockPos(4, 45, 3);
        var hiredPos = residentPos.east(5);
        var resident = patient(test, residentPos);
        var hired = patient(test, hiredPos);
        hire(test, hired);
        for (var hand : new HandEntity[]{resident, hired})
            hand.provisions.setItem(0, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
        var apple = drop(test, residentPos.south(2), new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
        var reserved = pantry(test, hiredPos.south(2));
        var otherTeam = new BandData.Band(UUID.randomUUID());
        otherTeam.strongbox = GlobalPos.of(test.getLevel().dimension(), test.absolutePos(hiredPos.south(2)));
        BandData.get(test.getLevel()).add(otherTeam);
        test.runAfterDelay(570, () -> test.assertTrue(resident.getHealth() == 8 && hired.getHealth() == 8,
                "Hands without supplies should not recover before the resting interval"));
        test.runAfterDelay(620, () -> {
            test.assertTrue(resident.getHealth() == 9 && hired.getHealth() == 9, "Both hands should slowly recover one health");
            test.assertTrue(apple.isAlive() && resident.provisions.getItem(0).is(Items.ENCHANTED_GOLDEN_APPLE)
                    && hired.provisions.getItem(0).is(Items.ENCHANTED_GOLDEN_APPLE), "An enchanted apple was consumed");
            test.assertTrue(reserved.getItem(1).getCount() == 3, "A hand took supplies from another team's chest");
            test.succeed();
        });
    }

    private static HandEntity patient(GameTestHelper test, BlockPos start) {
        for (int z = -1; z <= 6; z++) {
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 3; y++) {
                    boolean wall = x != 0 || z == -1 || z == 6 || y == -1 || y == 3;
                    test.setBlock(start.offset(x, y, z), wall ? Blocks.STONE : Blocks.AIR);
                }
            }
        }
        var hand = (HandEntity)test.spawn(EntityType.VILLAGER, start);
        hand.setProfession(BandData.Profession.FARMHAND);
        hand.setHealth(8);
        return hand;
    }

    private static BandData.Band hire(GameTestHelper test, HandEntity hand) {
        var data = BandData.get(test.getLevel());
        var team = new BandData.Band(UUID.randomUUID());
        team.order = BandData.Order.STAY;
        var member = new BandData.Member("Medic test", BandData.Profession.FARMHAND, BandData.TradeTheme.FIELD);
        data.add(team);
        data.addHand(team, hand.getUUID(), member);
        hand.syncBand(team, member);
        return team;
    }

    private static Container pantry(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, Blocks.CHEST);
        var container = (Container)test.getBlockEntity(pos);
        container.setItem(0, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 2));
        container.setItem(1, new ItemStack(Items.BREAD, 3));
        return container;
    }

    private static ItemEntity drop(GameTestHelper test, BlockPos pos, ItemStack stack) {
        var level = test.getLevel();
        Vec3 p = Vec3.atBottomCenterOf(test.absolutePos(pos));
        var item = new ItemEntity(level, p.x, p.y, p.z, stack);
        item.setDeltaMovement(Vec3.ZERO);
        item.setNoPickUpDelay();
        level.addFreshEntity(item);
        return item;
    }
}
