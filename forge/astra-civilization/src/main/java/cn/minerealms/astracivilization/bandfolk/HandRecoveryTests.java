package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class HandRecoveryTests {
    @GameTest(template="hand_meadow", batch="bandfolk_medical268", timeoutTicks=240)
    public static void medicineHandoff268(GameTestHelper test) {
        var center = new BlockPos(5, 49, 5);
        clinic(test, center);
        var level = test.getLevel();
        var first = (HandEntity) test.spawn(EntityType.VILLAGER, center.west(2));
        var relief = (HandEntity) test.spawn(EntityType.VILLAGER, center.east(2));
        var crew = hire(test, first);
        var helper = new BandData.Member("Relief", BandData.Profession.FARMHAND, BandData.TradeTheme.FIELD);
        BandData.get(level).addHand(crew, relief.getUUID(), helper);
        relief.syncBand(crew, helper);
        first.setNoAi(true);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(relief.lastDepotTick != Long.MIN_VALUE
                && relief.atLeisure(level), "Responder still restoring its order"))
            .thenExecute(() -> {
                first.setNoAi(false);
                first.moveTo(test.absolutePos(center.west(2)), -90, 0);
                relief.moveTo(test.absolutePos(center.east(2)), 90, 0);
                for (var hand : java.util.List.of(first, relief)) {
                    hand.setHealth(hand.getMaxHealth());
                    hand.provisions.clearContent();
                    hand.getInventory().clearContent();
                }
                var casualty = stillPatient(test, center, 4);
                var patient = new BandData.Member("Patient", BandData.Profession.FARMHAND, BandData.TradeTheme.FIELD);
                BandData.get(level).addHand(crew, casualty.getUUID(), patient);
                casualty.syncBand(crew, patient);
                casualty.setHealth(4);
                var outsider = stillPatient(test, center.south(2), 2);
                var medicine = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING);
                var left = test.absolutePos(center.west(2).north());
                var right = left.east();
                var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
                level.setBlock(left, chest.setValue(ChestBlock.TYPE, ChestType.LEFT), 2);
                level.setBlock(right, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT), 2);
                var stock = (Container) level.getBlockEntity(left);
                stock.setItem(0, medicine.copy());
                var opened = first.recovery.medicalStore(level, crew, left);
                test.assertTrue(opened != null && opened.getContainerSize() == 54, "Double medicine chest unavailable");
                level.getBlockEntity(right).getPersistentData().putBoolean("astrathief:generated_loot", true);
                test.assertTrue(first.recovery.medicalStore(level, crew, left) == null
                        && first.recovery.medicalStore(level, crew, right) == null, "Partner protection bypassed");
                relief.provisions.setItem(0, medicine.copy());
                relief.provisions.setItem(1, medicine.copy());
                first.valuables.setItem(0, medicine.copy());
                first.provisions.setItem(0, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HARMING));
                first.recovery.seek(level, crew, false);
                test.assertTrue(!first.recovery.occupied() && casualty.getHealth() == 4
                        && relief.provisions.countItem(Items.POTION) == 2, "Claim retained or remote transfer");
                test.assertTrue(relief.recovery.seek(level, crew, false) && casualty.getHealth() == 8
                        && relief.provisions.countItem(Items.POTION) == 1, "Relief did not use exactly one healing potion");
                test.assertTrue(outsider.getHealth() == 2 && first.valuables.countItem(Items.POTION) == 1
                        && first.provisions.countItem(Items.POTION) == 1 && first.getTarget() == null && relief.getTarget() == null
                        && crew.order == BandData.Order.STAY, "Aid changed cargo, post, allegiance or combat authority");
                test.assertTrue(stock.getItem(0).is(Items.POTION), "Medicine taken after partner access was revoked");
                System.out.println("HAND268 takeover=true dose=1 cargo=untouched outsider=untouched order=STAY doubleChest=blocked");
            }).thenSucceed();
    }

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

    @GameTest(template = "hand_meadow", batch = "bandfolk_carried_and_chest_medicine", timeoutTicks = 320)
    public static void handsUseCarriedFoodAndChestPotions(GameTestHelper test) {
        var residentPos = new BlockPos(4, 45, 3);
        var hiredPos = residentPos.east(5);
        var resident = patient(test, residentPos);
        var hired = patient(test, hiredPos);
        var crew = hire(test, hired);
        resident.getInventory().setItem(0, new ItemStack(Items.BREAD));
        var chest = pantry(test, hiredPos.south(2));
        chest.setItem(1, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING));
        crew.marks.put(GlobalPos.of(test.getLevel().dimension(), test.absolutePos(hiredPos.south(2))),
                BandData.ChestMode.SORT_FOOD);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(resident.getHealth() == 10.5F && resident.getInventory().getItem(0).isEmpty()
                                && hired.getHealth() == 12 && chest.getItem(1).isEmpty(),
                        "The resident did not eat its carried food, or the hired hand did not drink from its chest"))
                .thenExecute(() -> {
                    resident.provisions.setItem(0, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING));
                    chest.setItem(1, new ItemStack(Items.BREAD));
                })
                .thenWaitUntil(() -> test.assertTrue(resident.getHealth() == 14.5F && resident.provisions.getItem(0).isEmpty()
                                && hired.getHealth() == 14.5F && chest.getItem(1).isEmpty()
                                && chest.getItem(0).is(Items.ENCHANTED_GOLDEN_APPLE),
                        "The resident did not drink its carried medicine, or the hired hand did not eat from its chest"))
                .thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_dropped_weapon_priority", timeoutTicks = 150)
    public static void unarmedHandKeepsItsBowAndApproachesDroppedSword(GameTestHelper test) {
        var start = new BlockPos(4, 45, 3);
        var hand = patient(test, start);
        hire(test, hand).order = BandData.Order.WORK;
        hand.setHealth(hand.getMaxHealth());
        hand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
        hand.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.ARROW, 3));
        var gem = drop(test, start.south(2), new ItemStack(Items.EMERALD));
        var sword = drop(test, start.south(4), new ItemStack(Items.IRON_SWORD));
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(test.absolutePos(start.south(4)).equals(hand.getNavigation().getTargetPos())
                                || !sword.isAlive() && hand.getMainHandItem().is(Items.IRON_SWORD),
                        "The unarmed hand did not prioritize the dropped sword over an emerald"))
                .thenWaitUntil(() -> test.assertTrue(hand.getMainHandItem().is(Items.IRON_SWORD) && !sword.isAlive()
                                && hand.getOffhandItem().is(Items.BOW) && hand.getInventory().countItem(Items.ARROW) == 3,
                        "Picking up the sword did not preserve the held bow and its ammunition"))
                .thenExecute(gem::discard)
                .thenSucceed();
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

    @GameTest(template = "hand_meadow", batch = "bandfolk_arming", timeoutTicks = 240)
    public static void unarmedHandsEquipWeaponsAndArmorFromChests(GameTestHelper test) {
        var residentPos = new BlockPos(4, 45, 3);
        var hiredPos = residentPos.east(5);
        var resident = patient(test, residentPos);
        prepareUnarmedResident(resident);
        var hired = patient(test, hiredPos);
        var team = hire(test, hired);
        var residentChest = pantry(test, residentPos.south(2));
        var hiredChest = pantry(test, hiredPos.south(2));
        team.marks.put(GlobalPos.of(test.getLevel().dimension(), test.absolutePos(hiredPos.south(2))), BandData.ChestMode.SORT_GEAR);
        var sword = new ItemStack(Items.IRON_SWORD);
        sword.setDamageValue(7);
        for (var chest : new Container[]{residentChest, hiredChest}) {
            chest.setItem(1, sword.copy());
            chest.setItem(2, new ItemStack(Items.IRON_CHESTPLATE));
        }
        resident.setHealth(resident.getMaxHealth());
        hired.setHealth(hired.getMaxHealth());
        test.succeedWhen(() -> {
            for (var hand : new HandEntity[]{resident, hired}) {
                test.assertTrue(ItemStack.matches(hand.getMainHandItem(), sword)
                                && hand.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE),
                        "A hand did not equip its sword and chestplate");
            }
            test.assertTrue(residentChest.getItem(1).isEmpty() && hiredChest.getItem(1).isEmpty()
                    && residentChest.getItem(2).isEmpty() && hiredChest.getItem(2).isEmpty(),
                    "Equipment was duplicated while arming");
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_village_aid", timeoutTicks = 150)
    public static void villagerTreatsTheWorstInjuryInItsOwnVillage(GameTestHelper test) {
        var pos = new BlockPos(5, 49, 5);
        clinic(test, pos);
        var helper = (HandEntity) test.spawn(EntityType.VILLAGER, pos);
        var severe = stillPatient(test, pos.east(2), 4);
        var mild = stillPatient(test, pos.north(2), 13);
        var outsider = stillPatient(test, pos.west(2), 2);
        long village = test.absolutePos(pos).asLong();
        helper.setHomeVillage(village);
        helper.setHealth(18);
        severe.setHomeVillage(village);
        mild.setHomeVillage(village);
        outsider.setHomeVillage(village + 1);
        helper.provisions.setItem(0, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
        helper.provisions.setItem(1, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING));
        test.succeedWhen(() -> test.assertTrue(severe.getHealth() == 8 && helper.getHealth() == 18
                        && mild.getHealth() == 13 && outsider.getHealth() == 2
                        && helper.provisions.getItem(1).isEmpty() && helper.provisions.getItem(0).is(Items.ENCHANTED_GOLDEN_APPLE),
                "The helper did not prioritise its own village's most seriously injured resident"));
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_crew_aid", timeoutTicks = 170)
    public static void waitingHandFetchesNearbyMedicineForTeammateWithoutLeavingPost(GameTestHelper test) {
        var pos = new BlockPos(5, 49, 5);
        clinic(test, pos);
        var helper = (HandEntity) test.spawn(EntityType.VILLAGER, pos);
        var patient = stillPatient(test, pos.south(2), 4);
        var outsider = stillPatient(test, pos.east(2), 2);
        var crew = hire(test, helper);
        hire(test, outsider);
        var member = new BandData.Member("Patient", BandData.Profession.FARMHAND, BandData.TradeTheme.FIELD);
        BandData.get(test.getLevel()).addHand(crew, patient.getUUID(), member);
        patient.syncBand(crew, member);
        var chestPos = pos.north();
        var chest = pantry(test, chestPos);
        chest.setItem(1, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HARMING));
        chest.setItem(2, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING));
        crew.marks.put(GlobalPos.of(test.getLevel().dimension(), test.absolutePos(chestPos)), BandData.ChestMode.SORT_FOOD);
        var start = helper.position();
        test.succeedWhen(() -> test.assertTrue(patient.getHealth() == 8 && outsider.getHealth() == 2 && chest.getItem(2).isEmpty()
                        && !chest.getItem(1).isEmpty() && chest.getItem(0).getCount() == 2 && helper.distanceToSqr(start) < 0.25,
                "The waiting hand did not treat its teammate from the accessible medicine chest"));
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_aid_coordination", timeoutTicks = 170)
    public static void onlyOneCrewHandApproachesAndTreatsTheSamePatient(GameTestHelper test) {
        var pos = new BlockPos(5, 49, 5);
        clinic(test, pos);
        var first = (HandEntity) test.spawn(EntityType.VILLAGER, pos.west(3));
        var second = (HandEntity) test.spawn(EntityType.VILLAGER, pos.north(3));
        var patient = stillPatient(test, pos.offset(2, 0, 2), 4);
        var crew = hire(test, first);
        crew.order = BandData.Order.WORK;
        for (var hand : new HandEntity[]{second, patient}) {
            var member = new BandData.Member("Medic crew", BandData.Profession.FARMHAND, BandData.TradeTheme.FIELD);
            BandData.get(test.getLevel()).addHand(crew, hand.getUUID(), member);
            hand.syncBand(crew, member);
        }
        for (var helper : new HandEntity[]{first, second}) {
            helper.setHealth(helper.getMaxHealth());
            helper.provisions.setItem(0, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING));
        }
        test.runAfterDelay(140, () -> test.assertTrue(patient.getHealth() >= 8,
                "The casualty was not reached. Positions " + first.position() + ", " + second.position()
                        + ", casualty " + patient.position() + ", health " + patient.getHealth()
                        + ", navigation " + first.getNavigation().getTargetPos() + " and " + second.getNavigation().getTargetPos()));
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(patient.getHealth() == 8, "Neither crew medic reached the casualty"))
                .thenIdle(25)
                .thenExecute(() -> test.assertTrue(patient.getHealth() == 8
                                && first.provisions.countItem(Items.POTION) + second.provisions.countItem(Items.POTION) == 1,
                        "Multiple helpers used supplies on the same patient during one treatment interval"))
                .thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_aid_routing", timeoutTicks = 250)
    public static void crewHelperTreatsReachableAllyAndReturnsWhenEntranceOpens(GameTestHelper test) {
        var pos = new BlockPos(5, 49, 5);
        clinic(test, pos);
        var helper = (HandEntity) test.spawn(EntityType.VILLAGER, pos);
        var trappedPos = pos.east(2);
        for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            for (int y = 0; y <= 2; y++) {
                test.setBlock(trappedPos.relative(side).above(y), Blocks.STONE);
            }
        }
        var trapped = stillPatient(test, trappedPos, 2);
        // The west entrance must be visible from the first treatment position.
        var reachable = stillPatient(test, pos.west(3), 6);
        var crew = hire(test, helper);
        crew.order = BandData.Order.WORK;
        helper.setHealth(helper.getMaxHealth());
        for (var hand : new HandEntity[]{trapped, reachable}) {
            var member = new BandData.Member("Routing patient", BandData.Profession.FARMHAND, BandData.TradeTheme.FIELD);
            BandData.get(test.getLevel()).addHand(crew, hand.getUUID(), member);
            hand.syncBand(crew, member);
        }
        for (int slot = 0; slot < 2; slot++)
            helper.provisions.setItem(slot, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING));
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(reachable.getHealth() == 10 && trapped.getHealth() == 2
                                && helper.provisions.countItem(Items.POTION) == 1,
                        "The medic did not skip the enclosed patient and reach the exposed teammate"))
                .thenExecute(() -> {
                    test.assertTrue(!helper.hasLineOfSight(trapped), "The sealed patient was visible through the wall");
                    test.setBlock(trappedPos.west(), Blocks.AIR);
                    test.setBlock(trappedPos.west().above(), Blocks.AIR);
                    test.assertTrue(helper.hasLineOfSight(trapped), "The opening did not expose the patient to the medic");
                })
                .thenWaitUntil(() -> test.assertTrue(trapped.getHealth() == 6 && reachable.getHealth() == 10
                                && helper.provisions.countItem(Items.POTION) == 0,
                        "The medic failed to retry the more seriously injured teammate once the entrance opened"))
                .thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_distant_medical_aid", timeoutTicks = 260)
    public static void medicCanReachAnInjuredTeammateFourteenBlocksAway(GameTestHelper test) {
        var level = test.getLevel();
        var origin = test.absolutePos(BlockPos.ZERO);
        var start = new BlockPos((origin.getX() & ~15) + 1, level.getMaxBuildHeight() - 32, (origin.getZ() & ~15) + 8);
        for (var floor : BlockPos.betweenClosed(start.offset(-1, -1, -2), start.offset(14, -1, 2)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());

        var medic = (HandEntity) EntityType.VILLAGER.create(level);
        medic.setPos(Vec3.atBottomCenterOf(start));
        level.addFreshEntity(medic);
        var patient = (HandEntity) EntityType.VILLAGER.create(level);
        patient.setNoAi(true);
        patient.setPos(Vec3.atBottomCenterOf(start.east(14)));
        patient.setHealth(4);
        level.addFreshEntity(patient);
        var crew = hire(test, medic);
        crew.order = BandData.Order.WORK;
        medic.setHealth(medic.getMaxHealth());
        var member = new BandData.Member("Distant patient", BandData.Profession.FARMHAND, BandData.TradeTheme.FIELD);
        BandData.get(test.getLevel()).addHand(crew, patient.getUUID(), member);
        patient.syncBand(crew, member);
        medic.provisions.setItem(0, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING));

        test.succeedWhen(() -> test.assertTrue(patient.getHealth() == 8 && medic.provisions.getItem(0).isEmpty()
                        && medic.distanceToSqr(patient) <= 3 * 3,
                "The medic did not walk to its injured teammate 14 blocks away. Medic: " + medic.position()
                        + ", patient: " + patient.position() + ", health: " + patient.getHealth()
                        + ", treatment: " + medic.provisions.getItem(0) + ", navigation: " + medic.getNavigation().getTargetPos()
                        + ", target: " + medic.getTarget()));
    }

    private static void clinic(GameTestHelper test, BlockPos center) {
        for (var pos : BlockPos.betweenClosed(center.offset(-4, -1, -4), center.offset(4, 3, 4))) {
            test.setBlock(pos, pos.getY() == center.getY() - 1 || pos.getY() == center.getY() + 3 ? Blocks.STONE : Blocks.AIR);
        }
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_civilian_triage", timeoutTicks = 240)
    public static void civilianTriageReleasesItsErrandWhenTheHelperIsInjured(GameTestHelper test) {
        var pos = new BlockPos(5, 49, 5);
        clinic(test, pos);
        var helper = (HandEntity) test.spawn(EntityType.VILLAGER, pos);
        var casualty = stillPatient(test, pos.offset(3, 0, 3), 4);
        var stranger = stillPatient(test, pos.west(3), 2);
        long village = test.absolutePos(pos).asLong();
        helper.setHomeVillage(village);
        casualty.setHomeVillage(village);
        stranger.setHomeVillage(village + 1);
        var medicine = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING);
        helper.provisions.setItem(0, medicine.copy());
        var treatment = test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(!helper.getNavigation().isDone()
                                && casualty.distanceToSqr(helper) < 18 && casualty.getHealth() == 4,
                        "The civilian did not start a trip to the injured neighbor"))
                .thenExecute(() -> helper.setHealth(4))
                .thenWaitUntil(() -> test.assertTrue(helper.getHealth() == 8 && casualty.getHealth() == 4
                                && helper.provisions.countItem(Items.POTION) == 0,
                        "The injured helper did not stop and use its own medicine first"))
                .thenExecute(() -> {
                    helper.setHealth(helper.getMaxHealth());
                    helper.provisions.setItem(0, medicine.copy());
                })
                .thenWaitUntil(() -> test.assertTrue(casualty.getHealth() == 8 && stranger.getHealth() == 2,
                        "The recovered helper did not return to treating its own neighbor"));
        treatment.thenSucceed();
    }

    private static HandEntity stillPatient(GameTestHelper test, BlockPos pos, float health) {
        var hand = (HandEntity) test.spawnWithNoFreeWill(EntityType.VILLAGER, pos);
        hand.setNoAi(true);
        hand.setHealth(health);
        return hand;
    }

    static void prepareUnarmedResident(HandEntity resident) {
        // This resident lost its issued kit before the test. The first AI tick must not replace it.
        resident.setProfession(BandData.Profession.FARMHAND);
        resident.getPersistentData().putBoolean("AstraNpcEquipmentIssued", true);
        resident.getPersistentData().putBoolean("BandfolkTradeWeaponRepaired", true);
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
