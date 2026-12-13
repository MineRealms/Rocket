package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class HandCoverTests {
    @GameTest(template = "hand_meadow", batch = "bandfolk_raised_enemy")
    public static void guardAcquiresEnemyAboveItsGroundSearchRadius(GameTestHelper test) {
        var center = platform(test);
        var hand = guard(test, center);
        var ledge = center.offset(5, 13, 0);
        for (int y = 0; y < 13; y++) test.getLevel().setBlockAndUpdate(center.offset(5, y, 0), Blocks.DIRT.defaultBlockState());
        var zombie = EntityType.ZOMBIE.create(test.getLevel());
        zombie.setNoAi(true);
        zombie.setPos(Vec3.atBottomCenterOf(ledge));
        test.getLevel().addFreshEntity(zombie);
        test.assertTrue(hand.brain.nearbyMonster(true, null) == zombie, "The guard ignored a hostile above its former spherical search radius");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_cover_dig", timeoutTicks = 120)
    public static void closeFighterDigsThroughBlockedCorridor(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test);
        var wall = center.east();
        for (var pos : BlockPos.betweenClosed(wall.north(), wall.south().above(2)))
            level.setBlockAndUpdate(pos, Blocks.OAK_PLANKS.defaultBlockState());
        var hand = guard(test, center);
        var target = target(test, center.east(3));
        test.assertTrue(!hand.hasLineOfSight(target), "The fixture did not block the guard's sight");
        test.onEachTick(() -> hand.brain.defendVillage(target));
        test.succeedWhen(() -> test.assertTrue(level.isEmptyBlock(wall.above()),
                "The guard did not remove the block obscuring the enemy"));
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_cover_pillar", timeoutTicks = 120)
    public static void closeFighterDigsTheBlocksUnderAPillaringPlayer(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test);
        var pillar = center.east(2);
        for (int y = 0; y < 3; y++) level.setBlockAndUpdate(pillar.above(y), Blocks.DIRT.defaultBlockState());
        var hand = guard(test, center);
        var target = target(test, pillar.above(3));
        test.onEachTick(() -> hand.brain.defendVillage(target));
        test.succeedWhen(() -> test.assertTrue(level.isEmptyBlock(pillar) && level.isEmptyBlock(pillar.above())
                        && level.isEmptyBlock(pillar.above(2)),
                "The guard left the player's isolated pillar floating above its reach"));
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_hired_cover", timeoutTicks = 135)
    public static void hiredGuardLeavesCoverAndPillarsIntact(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test);
        var wall = center.east();
        for (var pos : BlockPos.betweenClosed(wall.north(), wall.south().above(2)))
            level.setBlockAndUpdate(pos, Blocks.OAK_PLANKS.defaultBlockState());
        var hand = hiredGuard(test, center);
        var zombie = EntityType.ZOMBIE.create(level);
        zombie.setNoAi(true);
        zombie.setPos(Vec3.atBottomCenterOf(center.east(3)));
        level.addFreshEntity(zombie);
        test.onEachTick(() -> hand.brain.defendVillage(zombie));

        var pillar = center.east(2);
        test.runAfterDelay(55, () -> {
            test.assertTrue(hand.getTarget() == zombie && level.getBlockState(wall.above()).is(Blocks.OAK_PLANKS),
                    "A hired guard dismantled cover or stopped fighting");
            for (var pos : BlockPos.betweenClosed(wall.north(), wall.south().above(2)))
                level.removeBlock(pos, false);
            for (int y = 0; y < 3; y++) level.setBlockAndUpdate(pillar.above(y), Blocks.DIRT.defaultBlockState());
            zombie.setPos(Vec3.atBottomCenterOf(pillar.above(3)));
        });
        test.runAfterDelay(110, () -> {
            test.assertTrue(hand.getTarget() == zombie && level.getBlockState(pillar).is(Blocks.DIRT)
                            && level.getBlockState(pillar.above()).is(Blocks.DIRT)
                            && level.getBlockState(pillar.above(2)).is(Blocks.DIRT),
                    "A hired guard dismantled the hostile's pillar or stopped fighting");
            test.succeed();
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_hired_trample")
    public static void hiredHandDoesNotTrampleFarmland(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test);
        var ground = center.below();
        var farmland = Blocks.FARMLAND.defaultBlockState();
        level.setBlockAndUpdate(ground, farmland);
        var hand = hiredGuard(test, center);
        Blocks.FARMLAND.fallOn(level, farmland, ground, hand, 4);
        test.assertTrue(level.getBlockState(ground).is(Blocks.FARMLAND), "A hired hand trampled farmland");
        var resident = guard(test, center.east());
        Blocks.FARMLAND.fallOn(level, farmland, ground, resident, 4);
        test.assertTrue(level.getBlockState(ground).is(Blocks.DIRT), "An unassigned resident unexpectedly became trample-safe");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_supported_ledge", timeoutTicks = 120)
    public static void connectedOverhangDoesNotCollapse(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test);
        var pillar = center.east(2);
        for (int y = 0; y < 6; y++) level.setBlockAndUpdate(pillar.above(y), Blocks.DIRT.defaultBlockState());
        var attached = pillar.above(5).east();
        level.setBlockAndUpdate(attached, Blocks.OAK_PLANKS.defaultBlockState());
        var hand = guard(test, center);
        var target = target(test, pillar.above(6));
        test.onEachTick(() -> hand.brain.defendVillage(target));
        test.succeedWhen(() -> {
            test.assertTrue(level.isEmptyBlock(pillar), "The guard did not attempt to dig where it could reach");
            test.assertTrue(level.getBlockState(pillar.above(5)).is(Blocks.DIRT)
                            && level.getBlockState(attached).is(Blocks.OAK_PLANKS),
                    "The isolated-pillar behavior removed blocks joined to a platform");
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_cover_bow", timeoutTicks = 115)
    public static void armedGuardDrawsBowAndSpendsAnArrowOnTheRaisedEnemy(GameTestHelper test) {
        var center = platform(test);
        var hand = guard(test, center);
        var target = target(test, center.offset(5, 3, 0));
        hand.valuables.setItem(0, new ItemStack(Items.BOW));
        hand.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.ARROW, 3));
        test.onEachTick(() -> hand.brain.defendVillage(target));
        test.startSequence().thenWaitUntil(() -> test.assertTrue(hand.isUsingItem(), "The guard did not draw its bow"))
                .thenWaitUntil(() -> {
                    var arrows = test.getLevel().getEntitiesOfClass(AbstractArrow.class, hand.getBoundingBox().inflate(12),
                            arrow -> arrow.getOwner() == hand && arrow.getDeltaMovement().y > 0);
                    test.assertTrue(hand.getOffhandItem().getCount() == 2 && !arrows.isEmpty(),
                            "The guard did not fire an arrow upwards at the enemy");
                }).thenSucceed();
    }

    private static BlockPos platform(GameTestHelper test) {
        var level = test.getLevel();
        var center = test.absolutePos(new BlockPos(2, 2, 5)).atY(level.getMaxBuildHeight() - 42);
        for (var floor : BlockPos.betweenClosed(center.offset(-1, -1, -1), center.offset(7, -1, 1)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        return center;
    }

    private static HandEntity guard(GameTestHelper test, BlockPos pos) {
        var level = test.getLevel();
        var guard = (HandEntity) EntityType.VILLAGER.create(level);
        guard.setProfession(BandData.Profession.WARDEN);
        guard.setPos(Vec3.atBottomCenterOf(pos));
        guard.setNoAi(true);
        level.addFreshEntity(guard);
        return guard;
    }

    private static HandEntity hiredGuard(GameTestHelper test, BlockPos pos) {
        var hand = guard(test, pos);
        var data = BandData.get(test.getLevel());
        var band = new BandData.Band(UUID.randomUUID());
        data.add(band);
        var member = new BandData.Member("Hired guard", BandData.Profession.WARDEN, BandData.TradeTheme.GEAR);
        data.addHand(band, hand.getUUID(), member);
        hand.syncBand(band, member);
        return hand;
    }

    private static FakePlayer target(GameTestHelper test, BlockPos pos) {
        var player = new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), "CoverTarget"));
        player.setPos(Vec3.atBottomCenterOf(pos));
        return player;
    }
}
