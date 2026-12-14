package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class HandCoverTests {
    @GameTest(template = "hand_meadow", batch = "bandfolk_thief_awareness")
    public static void handNoticesThievesOnlyCloseAndInItsFieldOfView(GameTestHelper test) {
        var type = ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.fromNamespaceAndPath("astrathief", "thief"));
        if (type == null) {
            test.succeed();
            return;
        }
        var level = test.getLevel();
        var center = platform(test);
        var hand = guard(test, center);
        var thief = (Mob)type.create(level);
        hand.setYHeadRot(-90);
        thief.setPos(Vec3.atBottomCenterOf(center.east(3)));
        test.assertTrue(!hand.brain.canAcquire(thief), "A quiet thief was seen from outside its notice range");
        thief.setSprinting(true);
        test.assertTrue(hand.brain.canAcquire(thief), "A nearby running thief went unnoticed in front of a guard");
        thief.setSprinting(false);
        thief.setPos(Vec3.atBottomCenterOf(center.east(2)));
        hand.setYHeadRot(90);
        test.assertTrue(!hand.brain.canAcquire(thief), "A quiet thief was seen behind a guard");
        hand.setYHeadRot(-90);
        test.assertTrue(hand.brain.canAcquire(thief), "A quiet thief directly in front of the guard went unnoticed");
        level.setBlockAndUpdate(center.east().above(), Blocks.STONE.defaultBlockState());
        test.assertTrue(!hand.brain.canAcquire(thief), "A quiet thief was detected through a wall");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_starting_gear")
    public static void adultHandsReceiveBoundedStartingEquipmentOnlyOnce(GameTestHelper test) {
        var level = test.getLevel();
        var pos = platform(test);
        var hand = guard(test, pos);
        hand.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.SPAWN_EGG, null, null);
        var weapon = hand.getMainHandItem();
        double damage = weapon.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_DAMAGE).stream()
                .mapToDouble(modifier -> modifier.getAmount()).sum() + 1;
        double armor = 0;
        for (var slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            armor += hand.getItemBySlot(slot).getAttributeModifiers(slot).get(Attributes.ARMOR).stream()
                    .mapToDouble(modifier -> modifier.getAmount()).sum();
        }
        test.assertTrue(damage >= 7 && damage <= 18 && armor >= 8 && armor <= 28, "A starting loadout is out of range");
        hand.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        hand.equipStartingGear();
        test.assertTrue(hand.getMainHandItem().isEmpty(), "Starter equipment was issued more than once");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_infinite_arrows", timeoutTicks = 105)
    public static void infiniteBowFiresWithoutCarriedAmmoAndCannotDropArrows(GameTestHelper test) {
        var center = platform(test);
        var hand = guard(test, center);
        var target = target(test, center.east(5));
        var bow = new ItemStack(Items.BOW);
        bow.enchant(Enchantments.INFINITY_ARROWS, 1);
        hand.setItemInHand(InteractionHand.OFF_HAND, bow);
        hand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        test.onEachTick(() -> hand.brain.defendVillage(target));
        test.succeedWhen(() -> {
            var shots = test.getLevel().getEntitiesOfClass(AbstractArrow.class, hand.getBoundingBox().inflate(10),
                    arrow -> arrow.getOwner() == hand && arrow.pickup == AbstractArrow.Pickup.DISALLOWED);
            test.assertTrue(!shots.isEmpty() && bow.getDamageValue() > 0 && hand.getMainHandItem().is(Items.IRON_SWORD),
                    "An ammo-free archer did not shoot or replaced its melee weapon");
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_posted_archer", timeoutTicks = 140)
    public static void postedArcherDrawsAndHitsAnOrdinaryHostile(GameTestHelper test) {
        var level = test.getLevel();
        var origin = test.absolutePos(BlockPos.ZERO);
        var center = new BlockPos((origin.getX() & ~15) + 1, level.getMaxBuildHeight() - 20, (origin.getZ() & ~15) + 8);
        for (var floor : BlockPos.betweenClosed(center.offset(-1, -1, -2), center.offset(14, -1, 2)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());

        var hand = hiredGuard(test, center);
        BandData.get(level).forHand(hand.getUUID()).order = BandData.Order.STAY;
        var bow = new ItemStack(Items.BOW);
        bow.enchant(Enchantments.INFINITY_ARROWS, 1);
        hand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        hand.setItemInHand(InteractionHand.OFF_HAND, bow);
        hand.setNoAi(false);
        var skeleton = EntityType.SKELETON.create(level);
        skeleton.setNoAi(true);
        skeleton.setNoGravity(true);
        skeleton.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        skeleton.setPos(Vec3.atBottomCenterOf(center.east(14)));
        test.assertTrue(level.addFreshEntity(skeleton) && hand.brain.canAcquire(skeleton),
                "The fixture did not place a visible skeleton");

        test.startSequence().thenWaitUntil(() -> test.assertTrue(hand.getTarget() == skeleton && hand.isUsingItem()
                        && hand.getUsedItemHand() == InteractionHand.OFF_HAND,
                "The guard did not draw its offhand bow. Target: " + hand.getTarget() + ", hand: "
                        + hand.position() + ", skeleton: " + skeleton.position()))
                .thenWaitUntil(() -> {
                    test.assertTrue(skeleton.getHealth() < skeleton.getMaxHealth() && bow.getDamageValue() > 0,
                            "The guard did not hit the distant skeleton with a real arrow");
                    test.assertTrue(hand.blockPosition().equals(center) && hand.getMainHandItem().is(Items.IRON_SWORD),
                            "The archer abandoned its standby post or lost its sword");
                }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_melee_watch")
    public static void villageGuardNoticesCreepersOutsideMeleeRange(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test).above(8);
        for (var floor : BlockPos.betweenClosed(center.below(), center.east(17).below()))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var hand = guard(test, center);
        var creeper = EntityType.CREEPER.create(level);
        creeper.setNoAi(true);
        creeper.setPos(Vec3.atBottomCenterOf(center.east(17)));
        test.assertTrue(level.addFreshEntity(creeper) && hand.brain.canAcquire(creeper),
                "The fixture did not place a visible creeper");
        var watched = hand.brain.nearbyMonster();
        test.assertTrue(watched == creeper, "Expected a creeper seventeen blocks away, found " + watched);
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_retreat_judgment")
    public static void civilianRetreatsWhenOutmatchedOrWounded(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test);
        var hand = guard(test, center);
        hand.setProfession(BandData.Profession.HAULER);
        var enemy = EntityType.ZOMBIE.create(level);
        enemy.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(12);
        test.assertTrue(hand.brain.shouldRetreat(enemy, false), "An unarmed villager ignored a stronger enemy");
        enemy.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(1);
        test.assertTrue(!hand.brain.shouldRetreat(enemy, false), "A healthy villager fled a weak enemy");
        hand.setHealth(hand.getMaxHealth() / 4);
        test.assertTrue(hand.brain.shouldRetreat(enemy, false), "A badly wounded villager stood its ground");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_distant_support", timeoutTicks = 220)
    public static void villagerDefendsADistantNeighborAtNight(GameTestHelper test) {
        var level = test.getLevel();
        var origin = test.absolutePos(BlockPos.ZERO);
        var center = new BlockPos((origin.getX() & ~15) + 1, level.getMaxBuildHeight() - 96, (origin.getZ() & ~15) + 8);
        for (var floor : BlockPos.betweenClosed(center.offset(-1, -1, -2), center.offset(25, -1, 2)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());

        var defender = guard(test, center);
        defender.setProfession(BandData.Profession.FARMHAND);
        defender.setHomeVillage(center.asLong());
        defender.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        defender.setNoAi(false);
        var neighbor = guard(test, center.east(23));
        neighbor.setHomeVillage(center.asLong());
        var zombie = EntityType.ZOMBIE.create(level);
        zombie.setNoAi(true);
        zombie.setPos(Vec3.atBottomCenterOf(center.east(22)));
        zombie.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        test.assertTrue(level.addFreshEntity(zombie), "The fixture did not place the distant zombie");

        var initialTime = level.getDayTime();
        level.setDayTime(14000);
        test.runAfterDelay(215, () -> level.setDayTime(initialTime));
        test.startSequence().thenIdle(18).thenExecute(() -> {
            test.assertTrue(defender.getTarget() == null, "The defender started hunting a distant idle zombie at night");
            zombie.setTarget(neighbor);
        }).thenWaitUntil(() -> {
            test.assertTrue(defender.getTarget() == zombie && zombie.getHealth() < zombie.getMaxHealth()
                            && defender.distanceToSqr(zombie) <= 9,
                    "The defender did not reach its threatened neighbor 22 blocks away: " + defender.position());
        }).thenExecute(() -> level.setDayTime(initialTime)).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_group_defense", timeoutTicks = 180)
    public static void healthyVillagersStandTogetherWhileTheWoundedOneRetreats(GameTestHelper test) {
        var level = test.getLevel();
        var origin = test.absolutePos(BlockPos.ZERO);
        var center = new BlockPos((origin.getX() & ~15) + 7, level.getMaxBuildHeight() - 68, (origin.getZ() & ~15) + 7);
        for (var floor : BlockPos.betweenClosed(center.offset(-7, -1, -7), center.offset(7, -1, 7)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());

        var volunteers = List.of(guard(test, center.west(2)), guard(test, center.east(2)), guard(test, center.north(2)));
        var patient = guard(test, center.south(3));
        for (var hand : volunteers) {
            hand.setProfession(BandData.Profession.FARMHAND);
            hand.setHomeVillage(center.asLong());
            hand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WOODEN_SWORD));
            hand.setNoAi(false);
        }
        patient.setProfession(BandData.Profession.HAULER);
        patient.setHomeVillage(center.asLong());
        patient.setHealth(3);
        patient.setNoAi(false);
        var zombie = EntityType.ZOMBIE.create(level);
        zombie.setNoAi(true);
        zombie.setPos(Vec3.atBottomCenterOf(center));
        zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(12);
        zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(80);
        zombie.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        zombie.setHealth(80);
        level.addFreshEntity(zombie);
        zombie.setTarget(volunteers.get(0));

        var initialTime = level.getDayTime();
        level.setDayTime(14000);
        test.runAfterDelay(175, () -> level.setDayTime(initialTime));
        test.succeedWhen(() -> {
            test.assertTrue(volunteers.stream().allMatch(hand -> hand.getTarget() == zombie)
                            && zombie.getHealth() < zombie.getMaxHealth(),
                    "The healthy villagers did not defend their neighbor together at night");
            test.assertTrue(patient.getTarget() == null && patient.distanceToSqr(zombie) > 16,
                    "The injured villager did not retreat while the others fought");
            level.setDayTime(initialTime);
        });
    }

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
        test.assertTrue(hand.brain.nearbyMonster() == zombie, "The guard ignored a hostile above its former spherical search radius");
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

    @GameTest(template = "hand_meadow", batch = "bandfolk_swim_follow", timeoutTicks = 145)
    public static void hiredHandSwimsToItsSubmergedLeader(GameTestHelper test) {
        var level = test.getLevel();
        var center = test.absolutePos(new BlockPos(2, 2, 5)).atY(level.getMaxBuildHeight() - 38);
        for (var pos : BlockPos.betweenClosed(center.offset(-1, -1, -2), center.offset(11, 4, 2))) {
            boolean wall = pos.getY() < center.getY() || Math.abs(pos.getZ() - center.getZ()) == 2
                    || pos.getX() == center.getX() - 1 || pos.getX() == center.getX() + 11;
            level.setBlockAndUpdate(pos, (wall ? Blocks.STONE : Blocks.WATER).defaultBlockState());
        }
        var hand = guard(test, center);
        var leader = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "BandSwimTest")) {
            @Override public boolean isInWater() { return true; }
        };
        leader.setPos(Vec3.atBottomCenterOf(center.offset(9, 2, 0)));
        leader.setNoGravity(true);
        level.addNewPlayer(leader);
        var data = BandData.get(level);
        var band = new BandData.Band(leader.getUUID());
        band.order = BandData.Order.FOLLOW;
        data.add(band);
        var member = new BandData.Member("Swimmer", BandData.Profession.WARDEN, BandData.TradeTheme.GEAR);
        data.addHand(band, hand.getUUID(), member);
        hand.syncBand(band, member);
        hand.setNoAi(false);
        test.succeedWhen(() -> {
            test.assertTrue(hand.swimFollowing() && hand.isInWater() && hand.distanceToSqr(leader) < 16,
                    "The hired follower did not swim to its submerged leader. Position: " + hand.position());
            leader.discard();
        });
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

    @GameTest(template = "hand_meadow", batch = "bandfolk_cover_bow", timeoutTicks = 150)
    public static void armedGuardDrawsBowAndSpendsAnArrowOnTheRaisedEnemy(GameTestHelper test) {
        var center = platform(test);
        var hand = guard(test, center);
        var target = target(test, center.offset(5, 3, 0));
        var sword = new ItemStack(Items.IRON_SWORD);
        sword.setDamageValue(7);
        sword.setHoverName(Component.literal("Guard's sword"));
        hand.setItemInHand(InteractionHand.MAIN_HAND, sword.copy());
        hand.valuables.setItem(0, new ItemStack(Items.BOW));
        hand.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.ARROW, 3));
        test.onEachTick(() -> hand.brain.defendVillage(target));
        test.startSequence().thenWaitUntil(() -> test.assertTrue(hand.isUsingItem(), "The guard did not draw its bow"))
                .thenWaitUntil(() -> {
                    var arrows = test.getLevel().getEntitiesOfClass(AbstractArrow.class, hand.getBoundingBox().inflate(12),
                            arrow -> arrow.getOwner() == hand && arrow.getDeltaMovement().y > 0);
                    test.assertTrue(hand.valuables.countItem(Items.ARROW) == 2 && !arrows.isEmpty()
                                    && hand.rangedStance() && ItemStack.matches(hand.getMainHandItem(), sword),
                            "The guard could not shoot upward while keeping its sword ready");
                })
                .thenExecute(() -> {
                    var chest = center.west();
                    test.getLevel().setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
                    test.assertTrue(!hand.jobs.storeSupplies(test.getLevel(), hand, null, false)
                                    && hand.valuables.countItem(Items.ARROW) == 2,
                            "The guard filed the arrows it still needed into a supply chest");
                    target.setPos(hand.position().add(1, 0, 0));
                })
                .thenWaitUntil(() -> {
                    test.assertTrue(!hand.isUsingItem() && !hand.rangedStance()
                                    && ItemStack.matches(hand.getMainHandItem(), sword) && hand.getOffhandItem().is(Items.BOW),
                            "The guard did not switch back to its original sword when the enemy closed in");
                    var reload = (HandEntity) EntityType.VILLAGER.create(test.getLevel());
                    reload.load(hand.saveWithoutId(new CompoundTag()));
                    test.assertTrue(ItemStack.matches(reload.getMainHandItem(), sword)
                                    && ItemStack.matches(reload.getOffhandItem(), hand.getOffhandItem()),
                            "The sword or bow changed after saving and loading");
                })
                .thenSucceed();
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
