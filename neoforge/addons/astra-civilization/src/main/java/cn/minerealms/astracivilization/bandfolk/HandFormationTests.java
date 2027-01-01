package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcCombat;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class HandFormationTests {
    private static BlockPos court(GameTestHelper test) {
        var level = test.getLevel();
        var center = test.absolutePos(new BlockPos(2, 2, 5)).atY(level.getMaxBuildHeight() - 45);
        for (var pos : BlockPos.betweenClosed(center.offset(-1, -1, -3), center.offset(11, -1, 3)))
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        return center;
    }

    private static BandData.Band band(GameTestHelper test) {
        var band = new BandData.Band(UUID.randomUUID());
        band.order = BandData.Order.PATROL;
        BandData.get(test.getLevel()).add(band);
        return band;
    }

    private static HandEntity defender(GameTestHelper test, BlockPos pos, BandData.Band band) {
        var level = test.getLevel();
        var hand = (HandEntity)EntityType.VILLAGER.create(level);
        hand.setProfession(BandData.Profession.WARDEN);
        hand.setPos(Vec3.atBottomCenterOf(pos));
        hand.setOnGround(true);
        hand.setNoAi(true);
        level.addFreshEntity(hand);
        if (band != null) {
            var member = new BandData.Member("Guard", BandData.Profession.WARDEN, BandData.TradeTheme.GEAR);
            BandData.get(level).addHand(band, hand.getUUID(), member);
            hand.syncBand(band, member);
        }
        hand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        hand.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        return hand;
    }

    private static Zombie enemy(GameTestHelper test, BlockPos pos) {
        var zombie = EntityType.ZOMBIE.create(test.getLevel());
        zombie.setNoAi(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        zombie.setPos(Vec3.atBottomCenterOf(pos));
        test.getLevel().addFreshEntity(zombie);
        return zombie;
    }

    private static void onCourt(GameTestHelper test, java.util.function.Consumer<BlockPos> check) {
        var center = court(test);
        SocialNinetyTests.whenIndexed(test, center.offset(-1, 0, -3), center.offset(11, 0, 3), () -> check.accept(center));
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_front")
    public static void hiredFrontAndFlankReleaseTheirRoutesOnStandDown(GameTestHelper test) {
        onCourt(test, center -> standDown(test, center));
    }

    private static void standDown(GameTestHelper test, BlockPos center) {
        var band = band(test);
        var front = defender(test, center, band);
        var flank = defender(test, center.north(), band);
        var target = enemy(test, center.east(8));
        flank.setTarget(target);
        front.brain.defendVillage(target);
        flank.brain.defendVillage(target);
        var first = front.getNavigation().getTargetPos();
        var second = flank.getNavigation().getTargetPos();
        test.assertTrue(first != null && second != null && first.getX() < target.blockPosition().getX()
                        && first.getZ() == center.getZ() && second.getZ() != center.getZ(),
                "Expected a blocker and a flank, got " + first + " and " + second);
        front.brain.stopVillageDefense();
        flank.brain.stopVillageDefense();
        test.assertTrue(front.getTarget() == null && flank.getTarget() == null && front.getNavigation().isDone()
                        && flank.getNavigation().isDone() && band.order == BandData.Order.PATROL
                        && front.getPersistentData().getCompound("AstraAfterAction").getInt("Present") == 1,
                "Standing down left a combat path, lost the order or missed the other participant");
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_field_medicine")
    public static void fieldMedicineUsesOneDoseForTheSameBandOnly(GameTestHelper test) {
        onCourt(test, center -> fieldMedicine(test, center));
    }

    private static void fieldMedicine(GameTestHelper test, BlockPos center) {
        var band = band(test);
        var medic = defender(test, center, band);
        var patient = defender(test, center.south(2), band);
        var stranger = defender(test, center.north(), band(test));
        var target = enemy(test, center.east(8));
        patient.setHealth(2);
        stranger.setHealth(2);
        patient.setTarget(target);
        medic.provisions.setItem(0, new ItemStack(Items.BREAD, 2));
        medic.valuables.setItem(0, new ItemStack(Items.ARROW, 7));
        var nearby = medic.level().getEntities(medic, medic.getBoundingBox().inflate(4));
        test.assertTrue(nearby.contains(patient) && nearby.contains(stranger), "Field participants not both indexed");
        medic.brain.defendVillage(target);
        test.assertTrue(patient.getHealth() > 2 && stranger.getHealth() == 2 && patient.getTarget() == target
                        && !patient.brain.shouldRetreat(target, false) && medic.provisions.countItem(Items.BREAD) == 1,
                "A field dose crossed bands, was not spent or forced a hired hand to flee");
        medic.brain.stopVillageDefense();
        var report = medic.getPersistentData().getCompound("AstraAfterAction");
        test.assertTrue(report.getInt("Wounded") == 1 && report.getInt("Medicine") == 1 && report.getInt("Arrows") == 7,
                "Wrong counts after treatment " + report);
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_field_approach")
    public static void guardCoversTheTripToAnInjuredBandmate(GameTestHelper test) {
        onCourt(test, center -> approach(test, center));
    }

    private static void approach(GameTestHelper test, BlockPos center) {
        var band = band(test);
        var medic = defender(test, center, band);
        var patient = defender(test, center.east(4), band);
        var guard = defender(test, center.east(7), band);
        var target = enemy(test, center.east(10));
        patient.setHealth(2);
        guard.setTarget(target);
        medic.provisions.setItem(0, new ItemStack(Items.BREAD, 2));
        medic.brain.defendVillage(target);
        var destination = medic.getNavigation().getTargetPos();
        test.assertTrue(patient.blockPosition().equals(destination) && patient.getHealth() == 2
                        && medic.provisions.countItem(Items.BREAD) == 2 && guard.getTarget() == target,
                "No approach under cover, or treatment at a distance " + destination);
        guard.provisions.setItem(0, new ItemStack(Items.BREAD, 2));
        test.assertTrue(guard.recovery.canGiveFieldAid(patient) && guard.recovery.cover(patient) == null,
                "The covering guard also left its post for the same casualty");
        medic.setPos(Vec3.atBottomCenterOf(center.east(2)));
        medic.brain.defendVillage(target);
        test.assertTrue(patient.getHealth() > 2 && medic.getNavigation().isDone()
                        && medic.provisions.countItem(Items.BREAD) == 1 && medic.getTarget() == target,
                "Treatment did not finish in reach or interfered with the authorized target");
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_field_strict")
    public static void strictResidentsNeverJoinAnUnauthorizedFormation(GameTestHelper test) {
        if (BandConfig.get().legacyVillageAutonomy) { test.succeed(); return; }
        onCourt(test, center -> strictDefense(test, center));
    }

    private static void strictDefense(GameTestHelper test, BlockPos center) {
        var resident = defender(test, center, null);
        var target = enemy(test, center.east(7));
        resident.brain.defendVillage(target);
        test.assertTrue(resident.getTarget() == null && resident.getNavigation().isDone() && !resident.isUsingItem(),
                "A strict resident started pursuit without self defense");
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_crossfire", timeoutTicks = 80)
    public static void archerHoldsFireWhenAnAllyStepsAcrossTheArc(GameTestHelper test) {
        var center = court(test);
        // Draw time advances only in an entity-ticking section. The arena may
        // straddle the edge of the generated test structure.
        var level=test.getLevel();
        var chunks=new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        var claimed=new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        for (var pos:List.of(center,center.east(5).north(2),center.east(10))) {
            var chunk=new net.minecraft.world.level.ChunkPos(pos);
            if (chunks.add(chunk) && level.setChunkForced(chunk.x,chunk.z,true)) claimed.add(chunk);
        }
        test.startSequence().thenWaitUntil(()->test.assertTrue(chunks.stream().allMatch(c->
                level.isPositionEntityTicking(c.getMiddleBlockPosition(center.getY())) && level.areEntitiesLoaded(c.toLong())),
                "Inactive archer range")).thenExecute(()->draw(test,center,claimed));
    }

    private static void draw(GameTestHelper test, BlockPos center, java.util.Set<net.minecraft.world.level.ChunkPos> claimed) {
        var band = band(test);
        var archer = defender(test, center, band);
        var crossing = defender(test, center.east(5).north(2), band);
        var target = enemy(test, center.east(10));
        var bow = new ItemStack(Items.BOW);
        archer.setItemSlot(EquipmentSlot.OFFHAND, bow);
        archer.valuables.setItem(0, new ItemStack(Items.ARROW, 3));
        var combat = new NpcCombat(archer, () -> List.of(archer.valuables), (victim, pos) -> false);
        test.assertTrue(combat.shoot(test.getLevel(), target) && archer.isUsingItem(), "The clear lane did not start a draw");
        test.runAfterDelay(19, () -> {
            crossing.setDeltaMovement(0, 0, .7);
            test.assertTrue(archer.getTicksUsingItem() >= 16 && !combat.shoot(test.getLevel(), target)
                            && archer.valuables.countItem(Items.ARROW) == 3 && bow.getDamageValue() == 0
                            && !archer.isUsingItem(), "A crossing ally did not interrupt the release, draw="+archer.getTicksUsingItem()
                            +", arrows="+archer.valuables.countItem(Items.ARROW)+", damage="+bow.getDamageValue());
            archer.discard();
            crossing.discard();
            target.discard();
            for (var c:claimed) test.getLevel().setChunkForced(c.x,c.z,false);
            test.succeed();
        });
    }
}
