package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcCombat;
import cn.minerealms.astracivilization.storage.NpcSight;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.ShowTradesToPlayer;
import net.minecraft.world.entity.ai.behavior.UseBonemeal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class HandCoverTests {
    @GameTest(template = "hand_meadow", batch = "interstellar_warrant")
    public static void warrantExemptsHiredHands(GameTestHelper test) {
        var effect = BuiltInRegistries.MOB_EFFECT.getHolder(ResourceLocation.parse("immersiveastra:interstellar_wanted")).orElse(null);
        if (effect == null) {
            test.succeed(); // Standalone civilization installs have no exchange.
            return;
        }
        var level = test.getLevel();
        var center = platform(test);
        var player = new FakePlayer(level, new com.mojang.authlib.GameProfile(UUID.randomUUID(), "WantedGuest"));
        player.moveTo(center, 0, 0);
        var free = guard(test, center.east(4));
        var hired = hiredGuard(test, center.east(2));
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(effect, 48000));
        test.assertTrue(VillageRules.withinPursuit(free, player), "Free villager ignored warrant");
        test.assertTrue(!VillageRules.withinPursuit(hired, player), "Hired hand enforced warrant");
        player.removeEffect(effect);
        test.assertTrue(!VillageRules.withinPursuit(free, player), "Warrant left a permanent local feud");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_thief_awareness")
    public static void handNoticesThievesOnlyCloseAndInItsFieldOfView(GameTestHelper test) {
        var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                .getOptional(ResourceLocation.fromNamespaceAndPath("astrathief", "thief")).orElse(null);
        if (type == null) {
            test.succeed();
            return;
        }
        var level = test.getLevel();
        var center = platform(test);
        var hand = guard(test, center);
        var thief = (Mob)type.create(level);
        test.assertTrue(NpcCombat.isStealthyThief(thief), "The thief fixture is missing astrathief:stealthy_thieves");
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
        hand.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.SPAWN_EGG, null);
        var weapon = hand.getMainHandItem();
        double damage = NeoCivilCompat.modifier(weapon, EquipmentSlot.MAINHAND, Attributes.ATTACK_DAMAGE) + 1;
        double armor = 0;
        for (var slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            armor += NeoCivilCompat.modifier(hand.getItemBySlot(slot), slot, Attributes.ARMOR);
        }
        test.assertTrue(damage >= 7 && damage <= 18 && armor >= 8 && armor <= 28, "A starting loadout is out of range");
        hand.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        hand.equipStartingGear();
        test.assertTrue(hand.getMainHandItem().isEmpty(), "Starter equipment was issued more than once");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_loaded_village_gear", timeoutTicks = 120)
    public static void anExistingResidentArmsAndDrawsWithoutRespawning(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test);
        var hand = guard(test, center);
        hand.setHomeVillage(center.asLong());
        hand.setNoAi(false);
        test.assertTrue(hand.getMainHandItem().isEmpty(), "The fixture unexpectedly ran the spawn equipment setup");
        test.runAfterDelay(5, () -> {
            test.assertTrue(HandEntity.isMeleeWeapon(hand.getMainHandItem()) && !hand.displaysGear(InteractionHand.MAIN_HAND),
                    "The old villager did not get an issued weapon or showed it at rest");
            var threat = target(test, center.east());
            hand.brain.defendVillage(threat);
            test.assertTrue(hand.combatReady() && hand.displaysGear(InteractionHand.MAIN_HAND),
                    "The villager did not draw its weapon when it acquired a threat");
            test.succeed();
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_work_preserves_weapon")
    public static void tradePreviewAndFarmingPreserveVillageWeapons(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test);
        var hand = guard(test, center);
        var weapon = new ItemStack(Items.IRON_SWORD);
        weapon.setDamageValue(17);
        hand.setItemSlot(EquipmentSlot.MAINHAND, weapon);

        var customer = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "VillageCustomer"));
        customer.setPos(Vec3.atBottomCenterOf(center.east()));
        customer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD));
        hand.getOffers().add(new MerchantOffer(new net.minecraft.world.item.trading.ItemCost(Items.EMERALD), new ItemStack(Items.BREAD), 8, 2, 0.05F));
        hand.getBrain().setMemory(MemoryModuleType.INTERACTION_TARGET, customer);
        var preview = new ShowTradesToPlayer(400, 1600);
        test.assertTrue(preview.tryStart(level, hand, level.getGameTime()), "The player did not trigger the vanilla trade preview");
        preview.tickOrStop(level, hand, level.getGameTime() + 1);
        test.assertTrue(ItemStack.matches(hand.getMainHandItem(), weapon), "Previewing a trade overwrote the weapon");
        preview.doStop(level, hand, level.getGameTime() + 2);
        test.assertTrue(ItemStack.matches(hand.getMainHandItem(), weapon), "Ending a trade preview cleared the weapon");

        hand.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
        hand.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        hand.getInventory().addItem(new ItemStack(Items.BONE_MEAL, 4));
        var crop = center.east();
        level.setBlockAndUpdate(crop.below(), Blocks.FARMLAND.defaultBlockState());
        level.setBlockAndUpdate(crop, Blocks.WHEAT.defaultBlockState());
        var farming = new UseBonemeal();
        test.assertTrue(farming.tryStart(level, hand, level.getGameTime()), "The villager did not start applying bone meal");
        test.assertTrue(ItemStack.matches(hand.getMainHandItem(), weapon), "Starting farm work hid the weapon in the real slot");
        farming.tickOrStop(level, hand, level.getGameTime() + 1);
        farming.doStop(level, hand, level.getGameTime() + 2);
        test.assertTrue(ItemStack.matches(hand.getMainHandItem(), weapon), "Ending farm work cleared the weapon");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_witness_arms", timeoutTicks = 110)
    public static void unarmedLegacyResidentDrawsAndStrikesAWitnessedTntCarrier(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test);
        var hand = guard(test, center);
        long id = ChunkPos.asLong(center);
        var village = VillageTerritories.get(level).register(id, java.util.Set.of(id));
        var entrance = center.east(3);
        village.rememberFootprint(List.of(new BoundingBox(entrance.getX(), center.getY() - 1, entrance.getZ() - 2,
                entrance.getX() + 5, center.getY() + 4, entrance.getZ() + 2)));
        hand.setHomeVillage(id);
        hand.equipStartingGear();
        hand.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        hand.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        hand.setNoAi(false);

        var hits = new java.util.concurrent.atomic.AtomicInteger();
        var intruder = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "DangerousIntruder")) {
            @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
                if (source.getEntity() != hand || amount <= 0) return false;
                hits.incrementAndGet();
                return true;
            }
        };
        var threshold = center.east();
        intruder.setPos(Vec3.atBottomCenterOf(threshold));
        level.addNewPlayer(intruder);
        Runnable remove = () -> {
            if (!intruder.isRemoved()) level.removePlayerImmediately(intruder, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        };
        test.runAfterDelay(106, remove);
        test.startSequence().thenIdle(5).thenExecute(() -> {
            test.assertTrue(hand.getMainHandItem().is(Items.IRON_SWORD) && hand.getTarget() == null
                            && !hand.displaysGear(InteractionHand.MAIN_HAND),
                    "The old loadout was not repaired quietly before the incident");
            test.assertTrue(!village.contains(center) && village.canRespondFrom(center) && village.contains(threshold),
                    "The fixture did not place the guard just outside the entrance");
            face(hand, threshold);
            intruder.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TNT));
            VillageRules.observeHeldHazard(intruder);
            test.assertTrue(village.wanted.containsKey(intruder.getUUID()), "The TNT held at the entrance did not trigger a warrant");
        }).thenWaitUntil(() -> test.assertTrue(hand.getTarget() == intruder && hand.displaysGear(InteractionHand.MAIN_HAND)
                                && hits.get() > 0,
                        "The local resident did not draw its weapon and deliver a real melee hit"))
                .thenExecute(() -> intruder.setPos(Vec3.atBottomCenterOf(center.west(5))))
                .thenWaitUntil(() -> test.assertTrue(hand.getTarget() == null, "The resident pursued outside its territory"))
                .thenExecute(remove).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_collect_and_support")
    public static void villageHandsGatherNearbyValuablesAndSupportAnEngagedAlly(GameTestHelper test) {
        var level = test.getLevel();
        var center = test.absolutePos(new BlockPos(2, 2, 5)).atY(230);
        for (var floor : BlockPos.betweenClosed(center.offset(-1, -1, -1), center.offset(20, -1, 1)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var hand = guard(test, center);
        face(hand, center.east());
        var ally = guard(test, center.east(18));
        long village = center.asLong();
        hand.setHomeVillage(village);
        ally.setHomeVillage(village);
        var enemy = EntityType.ZOMBIE.create(level);
        enemy.setNoAi(true);
        enemy.setPos(Vec3.atBottomCenterOf(center.east(19)));
        level.addFreshEntity(enemy);
        ally.setTarget(enemy);
        var item = new ItemEntity(level, hand.getX(), hand.getY(), hand.getZ() + .6, new ItemStack(Items.EMERALD, 2));
        level.addFreshEntity(item);
        test.assertTrue(hand.brain.scavenge() && item.isRemoved() && hand.valuables.countItem(Items.EMERALD) == 2,
                "The hand did not pick up valuables already within reach");
        var allyChunk = new ChunkPos(ally.blockPosition());
        var threatChunk = new ChunkPos(enemy.blockPosition());
        boolean forcedAlly = level.setChunkForced(allyChunk.x, allyChunk.z, true);
        boolean forcedEnemy = level.setChunkForced(threatChunk.x, threatChunk.z, true);
        Runnable releaseChunks = () -> {
            if (forcedAlly) level.setChunkForced(allyChunk.x, allyChunk.z, false);
            if (forcedEnemy) level.setChunkForced(threatChunk.x, threatChunk.z, false);
        };
        test.runAfterDelay(80, releaseChunks);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(
                        level.getEntitiesOfClass(HandEntity.class, ally.getBoundingBox()).contains(ally),
                        "The distant ally's entity section did not load"))
                .thenExecute(() -> {
                    test.assertTrue(hand.brain.villageSupport() == enemy, "The hand missed its village ally fighting 18 blocks away");
                    var wall = BlockPos.betweenClosed(center.east(6), center.east(6).above(2));
                    for (var block : wall) level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
                    test.assertTrue(hand.brain.villageSupport() == null, "The hand shared a distant target through a solid wall");
                    for (var block : wall) level.removeBlock(block, false);
                    ally.setHomeVillage(village + 1);
                    test.assertTrue(hand.brain.villageSupport() == null, "The hand shared a target with an unrelated village");
                    releaseChunks.run();
                }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_controlled_drop", timeoutTicks = 105)
    public static void fighterCanStepOffALedgeToASafeLowerFloor(GameTestHelper test) {
        var level = test.getLevel();
        var origin = test.absolutePos(BlockPos.ZERO);
        var center = new BlockPos((origin.getX() & ~15) + 5, level.getMaxBuildHeight() - 45, (origin.getZ() & ~15) + 8);
        level.setBlockAndUpdate(center.below(), Blocks.STONE.defaultBlockState());
        var hand = hiredGuard(test, center);
        BandData.get(level).forHand(hand.getUUID()).order = BandData.Order.STAY;
        hand.setNoAi(false);
        var lower = center.east().below(5);
        var enemy = target(test, lower.east(2));
        var combat = new NpcCombat(hand, () -> List.of(), (target, pos) -> false);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(hand.onGround(),
                        "The fighter has not reached its starting platform at " + center
                                + ". Entity tick " + hand.tickCount + ", position " + hand.position()))
                .thenExecute(() -> {
                    test.assertTrue(!combat.descendToward(level, enemy), "A fighter committed to a ledge with no safe landing");
                    for (var floor : BlockPos.betweenClosed(lower.below(), lower.east(3).below()))
                        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
                    test.assertTrue(combat.descendToward(level, enemy), "The fighter refused a bounded drop from "
                            + hand.position() + " to " + lower);
                    test.onEachTick(combat::continueDescent);
                })
                .thenWaitUntil(() -> test.assertTrue(hand.onGround() && Math.abs(hand.getY() - lower.getY()) < .1
                                && hand.getX() > lower.getX() && hand.isAlive(),
                        "The fighter did not physically descend to the lower floor. Last position: " + hand.position()))
                .thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_stair_route", timeoutTicks = 240)
    public static void residentFollowsStairsBothWaysPastAnOpenLedge(GameTestHelper test) {
        var level = test.getLevel();
        var top = test.absolutePos(BlockPos.ZERO).offset(4, 180, 8);
        var bottom = top.offset(2, -3, 2);
        level.setBlockAndUpdate(top.below(), Blocks.STONE.defaultBlockState());
        for (int step = 1; step <= 3; step++) {
            level.setBlockAndUpdate(top.west(step).below(step),
                    Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST));
        }
        for (var floor : BlockPos.betweenClosed(top.offset(-4, -4, 1), bottom.below()))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(top.offset(-4, -4, 0), Blocks.STONE.defaultBlockState());
        var resident = guard(test, top);
        resident.setProfession(BandData.Profession.HAULER);
        resident.setNoAi(false);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(resident.onGround(), "The resident has not landed on the upper platform"))
                .thenExecute(() -> {
                    var route = resident.getNavigation().createPath(bottom, 0);
                    test.assertTrue(route != null && route.canReach(), "The staircase did not have a safe route from "
                            + resident.position() + " to " + bottom.toShortString() + ", ended at "
                            + (route == null || route.getEndNode() == null ? null : route.getEndNode().asBlockPos().toShortString()));
                    for (int i = 1; i < route.getNodeCount(); i++)
                        test.assertTrue(route.getNode(i - 1).y - route.getNode(i).y <= 1,
                                "The route cut across the three-block drop");
                    resident.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(bottom, .8f, 0));
                })
                .thenWaitUntil(() -> test.assertTrue(resident.blockPosition().equals(bottom) && resident.onGround(),
                        "Resident did not finish following the stairs down. Position: " + resident.position()))
                // Let the previous MoveToTargetSink finish before assigning the next walk target.
                .thenWaitUntil(() -> test.assertTrue(resident.getNavigation().isDone()
                                && !resident.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET),
                        "The first walk behavior has not stopped"))
                .thenExecute(() -> resident.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(top, .8f, 0)))
                .thenWaitUntil(() -> test.assertTrue(resident.blockPosition().equals(top) && resident.onGround(),
                        "Resident did not climb back to the top. Position: " + resident.position()
                                + " target=" + resident.getBrain().getMemory(MemoryModuleType.WALK_TARGET).map(goal -> goal.getTarget().currentBlockPosition())
                                + " path=" + resident.getNavigation().getPath() + " running=" + resident.getBrain().getRunningBehaviors()))
                .thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_reachable_storage", timeoutTicks = 210)
    public static void residentSortsLitterIntoReachableStorageInsteadOfTryingTheRoof(GameTestHelper test) {
        var level = test.getLevel();
        var center = test.absolutePos(BlockPos.ZERO).offset(3, 182, 7);
        var roof = center.east().above(4);
        var groundBin = center.east(6);
        for (var pos : BlockPos.betweenClosed(center.offset(-2, -1, -2), center.offset(8, -1, 2)))
            level.setBlockAndUpdate(pos, Blocks.POLISHED_ANDESITE.defaultBlockState());
        for (var pos : BlockPos.betweenClosed(roof.offset(-1, -1, -1), roof.offset(1, -1, 1)))
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        for (var pos : List.of(roof, groundBin)) {
            level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
            NeoCivilCompat.named((BarrelBlockEntity) level.getBlockEntity(pos), Component.translatable("container.bandfolk.street_bin"));
        }
        var resident = guard(test, center);
        resident.setProfession(BandData.Profession.HAULER);
        resident.valuables.setItem(0, new ItemStack(Items.STICK, 3));
        test.assertTrue(HandEntity.isStreetLitter(resident.valuables.getItem(0)), "Common sticks should be treated as litter");
        resident.setNoAi(false);
        test.onEachTick(() -> resident.jobs.storeSupplies(level, resident, null, true));
        test.succeedWhen(() -> {
            var barrel = (BarrelBlockEntity) level.getBlockEntity(groundBin);
            test.assertTrue(barrel.countItem(Items.STICK) == 3 && resident.valuables.isEmpty(),
                    "Resident did not finish delivering litter to the reachable street bin at " + resident.position()
                            + "; carried sticks: " + resident.valuables.countItem(Items.STICK));
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_infinite_arrows", timeoutTicks = 105)
    public static void infiniteBowFiresWithoutCarriedAmmoAndCannotDropArrows(GameTestHelper test) {
        var center = platform(test);
        var hand = guard(test, center);
        var target = target(test, center.east(5));
        var bow = new ItemStack(Items.BOW);
        NeoCivilCompat.enchant(bow, Enchantments.INFINITY, 1);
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
        face(hand, center.east());
        BandData.get(level).forHand(hand.getUUID()).order = BandData.Order.STAY;
        var bow = new ItemStack(Items.BOW);
        NeoCivilCompat.enchant(bow, Enchantments.INFINITY, 1);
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
                            "The guard did not hit the distant skeleton with a real arrow. Health=" + skeleton.getHealth()
                                    + ", bow damage=" + bow.getDamageValue() + ", held=" + hand.getOffhandItem()
                                    + ", target=" + hand.getTarget() + ", position=" + skeleton.position());
                    test.assertTrue(hand.blockPosition().equals(center) && hand.getMainHandItem().is(Items.IRON_SWORD),
                            "The archer abandoned its standby post or lost its sword");
                }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_melee_watch", timeoutTicks = 300)
    public static void villageGuardNoticesCreepersOutsideMeleeRange(GameTestHelper test) {
        var level = test.getLevel();
        var origin = test.absolutePos(BlockPos.ZERO);
        var center = new BlockPos((origin.getX() & ~15) + 4, level.getMaxBuildHeight() - 31, (origin.getZ() & ~15) + 7);
        for (var floor : BlockPos.betweenClosed(center.below(), center.east(34).below()))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var hand = guard(test, center);
        hand.setNoGravity(true);
        hand.setProfession(BandData.Profession.FARMHAND);
        hand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        var creeper = EntityType.CREEPER.create(level);
        creeper.setNoAi(true);
        creeper.setNoGravity(true);
        creeper.setPos(Vec3.atBottomCenterOf(center.east(32)));
        test.assertTrue(level.addFreshEntity(creeper), "The fixture did not place the creeper");
        // Its chunk lies outside the test structure, so nothing can find the creeper until that has loaded.
        test.startSequence().thenWaitUntil(() -> test.assertTrue(level.getEntity(creeper.getUUID()) == creeper,
                "The creeper has not entered the entity lookup")).thenExecute(() -> {
            face(hand, center.west());
            test.assertTrue(!hand.brain.canAcquire(creeper) && hand.brain.nearbyMonster() == null,
                    "The villager detected a creeper behind its head");
            face(hand, center.east());
            var eyes = hand.getEyePosition();
            test.assertTrue(!NpcSight.isFacing(hand, eyes.add(0, 0, 3)), "The villager saw directly to the side");
            test.assertTrue(!NpcSight.isFacing(hand, eyes.add(1, 3, 0)), "The villager saw a steep target without looking up");
            hand.setXRot(-65);
            test.assertTrue(NpcSight.isFacing(hand, eyes.add(1, 3, 0)), "Looking up did not move the view with the head");
            hand.setXRot(0);
        }).thenWaitUntil(() -> {
            test.assertTrue(hand.brain.canAcquire(creeper), "The villager did not see the creeper in front at "
                    + hand.distanceToSqr(creeper) + " squared blocks. Villager: " + hand.position() + ", creeper: " + creeper.position());
            test.assertTrue(hand.brain.nearbyMonster() == creeper, "The villager did not acquire the clearly visible creeper");
            hand.brain.defendVillage(creeper);
            test.assertTrue(hand.combatReady() && hand.displaysGear(InteractionHand.MAIN_HAND),
                    "The villager approached a visible threat with its weapon hidden");
            creeper.setPos(Vec3.atBottomCenterOf(center.east(33)));
            test.assertTrue(!hand.brain.canAcquire(creeper) && hand.brain.nearbyMonster() == null,
                    "The villager noticed a creeper outside its range");
        }).thenSucceed();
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
        var center = new ChunkPos(test.absolutePos(BlockPos.ZERO)).getBlockAt(4, level.getMaxBuildHeight() - 96, 8);
        var targetPos = center.east(19);
        var forced = ChunkPos.rangeClosed(new ChunkPos(center), new ChunkPos(targetPos))
                .filter(chunk -> level.setChunkForced(chunk.x, chunk.z, true)).toList();
        for (var floor : BlockPos.betweenClosed(center.offset(-2, -1, -3), center.offset(23, -1, 3))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            for (int y = 1; y <= 3; y++) level.setBlockAndUpdate(floor.above(y), Blocks.AIR.defaultBlockState());
        }

        var defender = guard(test, center);
        face(defender, center.east());
        // Exercise a melee response. A random starter bow lets this farmer
        // defend the neighbor from a distance without approaching the zombie.
        HandRecoveryTests.prepareUnarmedResident(defender);
        defender.setHomeVillage(center.asLong());
        defender.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        defender.setNoAi(false);
        var neighbor = guard(test, center.east(20));
        neighbor.setHomeVillage(center.asLong());
        var zombie = EntityType.ZOMBIE.create(level);
        zombie.setNoAi(true);
        zombie.setNoGravity(true);
        zombie.setPos(Vec3.atBottomCenterOf(targetPos));
        zombie.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        test.assertTrue(level.addFreshEntity(zombie), "The fixture did not place the distant zombie");

        var initialTime = level.getDayTime();
        level.setDayTime(14000);
        Runnable restore = () -> {
            level.setDayTime(initialTime);
            forced.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
        };
        test.runAfterDelay(215, restore);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(
                level.getEntitiesOfClass(Mob.class,
                        defender.getBoundingBox().inflate(NpcSight.VIEW_RANGE)).contains(zombie),
                "The distant zombie has not entered the defender's search area")).thenIdle(18).thenExecute(() -> {
            test.assertTrue(defender.getTarget() == null, "The defender started hunting a distant idle zombie at night");
            defender.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, zombie.getEyePosition());
            test.assertTrue(defender.brain.canAcquire(zombie), "The defender could not see down the open lane: "
                    + defender.position() + " to " + zombie.position() + ", sleeping=" + defender.isSleeping()
                    + ", line of sight=" + defender.hasLineOfSight(zombie));
            zombie.setTarget(neighbor);
            test.assertTrue(zombie.getTarget() == neighbor, "The zombie did not target the neighboring villager");
            test.assertTrue(defender.brain.immediateThreat() == zombie, "The defender missed the threat to its neighbor: "
                    + defender.homeVillage() + " / " + neighbor.homeVillage() + ", threat=" + defender.brain.immediateThreat());
        }).thenWaitUntil(() -> {
            test.assertTrue(defender.getTarget() == zombie && zombie.getHealth() < zombie.getMaxHealth()
                            && defender.distanceToSqr(zombie) <= 9,
                    "The defender did not reach its threatened neighbor 19 blocks away: " + defender.position()
                            + ", target=" + defender.getTarget() + ", path=" + defender.getNavigation().getPath()
                            + ", threat=" + zombie.getTarget() + ", health=" + zombie.getHealth());
        }).thenExecute(restore).thenSucceed();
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
            face(hand, center);
            HandRecoveryTests.prepareUnarmedResident(hand);
            hand.setHomeVillage(center.asLong());
            hand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WOODEN_SWORD));
            hand.setNoAi(false);
        }
        face(patient, center);
        HandRecoveryTests.prepareUnarmedResident(patient);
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
        test.assertTrue(volunteers.stream().allMatch(hand -> hand.brain.canAcquire(zombie)),
                "All three volunteers must be able to see the attacking zombie");
        test.assertTrue(volunteers.stream().allMatch(hand -> hand.brain.immediateThreat() == zombie),
                "The zombie must threaten a member of the volunteers' village");

        var initialTime = level.getDayTime();
        level.setDayTime(14000);
        test.runAfterDelay(175, () -> level.setDayTime(initialTime));
        test.onEachTick(() -> {
            level.setDayTime(14000);
            for (var hand : volunteers) {
                if (hand.getTarget() == null) hand.getLookControl().setLookAt(zombie, 30, 30);
            }
        });
        test.succeedWhen(() -> {
            test.assertTrue(volunteers.stream().allMatch(hand -> hand.getTarget() == zombie)
                            && zombie.getHealth() < zombie.getMaxHealth(),
                    "The healthy villagers did not defend together at night. Targets: "
                            + volunteers.stream().map(HandEntity::getTarget).toList() + ", zombie health: " + zombie.getHealth()
                            + ", threat=" + zombie.getTarget() + ", ticks=" + volunteers.get(0).tickCount
                            + ", autonomy=" + BandConfig.get().legacyVillageAutonomy);
            test.assertTrue(patient.getTarget() == null && patient.distanceToSqr(zombie) > 16,
                    "The injured villager did not retreat while the others fought");
            level.setDayTime(initialTime);
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_raised_enemy")
    public static void villagerAcquiresEnemyAboveItsGroundSearchRadius(GameTestHelper test) {
        var center = platform(test);
        var hand = guard(test, center);
        hand.setProfession(BandData.Profession.FARMHAND);
        var pillar = center.east(8);
        var ledge = pillar.above(28);
        for (int y = 0; y < 28; y++) test.getLevel().setBlockAndUpdate(pillar.above(y), Blocks.DIRT.defaultBlockState());
        var zombie = EntityType.ZOMBIE.create(test.getLevel());
        zombie.setNoAi(true);
        zombie.setPos(Vec3.atBottomCenterOf(ledge));
        test.getLevel().addFreshEntity(zombie);
        face(hand, center.west());
        hand.setXRot(0);
        test.assertTrue(!hand.brain.canAcquire(zombie), "The raised enemy was detected behind the resident");
        face(hand, pillar);
        hand.setXRot(0);
        test.assertTrue(hand.brain.canAcquire(zombie), "The resident did not notice a visible head above its normal vertical scan");
        test.assertTrue(hand.brain.nearbyMonster() == zombie, "The villager ignored a hostile above its ground search radius");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_high_archer", timeoutTicks = 160)
    public static void postedArcherHitsAHostileOnAHighPillar(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test);
        var hand = hiredGuard(test, center);
        face(hand, center.east());
        BandData.get(level).forHand(hand.getUUID()).order = BandData.Order.STAY;
        var bow = new ItemStack(Items.BOW);
        NeoCivilCompat.enchant(bow, Enchantments.INFINITY, 1);
        hand.setItemInHand(InteractionHand.OFF_HAND, bow);
        hand.setNoAi(false);
        var pillar = center.east(7);
        int height = 29;
        for (int y = 0; y < height; y++) level.setBlockAndUpdate(pillar.above(y), Blocks.STONE.defaultBlockState());
        var skeleton = EntityType.SKELETON.create(level);
        skeleton.setNoAi(true);
        skeleton.setNoGravity(true);
        skeleton.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        skeleton.setPos(Vec3.atBottomCenterOf(pillar.above(height)));
        level.addFreshEntity(skeleton);
        hand.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, skeleton.getEyePosition());
        test.assertTrue(hand.brain.canAcquire(skeleton), "The fixture did not expose the skeleton's head above the pillar");
        test.succeedWhen(() -> {
            test.assertTrue(skeleton.getLastHurtByMob() == hand && bow.getDamageValue() > 0,
                    "The guard did not land a shot on the raised hostile. Target: " + hand.getTarget()
                            + ", bow damage=" + bow.getDamageValue() + ", skeleton health=" + skeleton.getHealth()
                            + ", last attacker=" + skeleton.getLastHurtByMob() + ", position=" + skeleton.position()
                            + ", visible=" + hand.brain.canAcquire(skeleton));
            test.assertTrue(hand.blockPosition().equals(center) && level.getBlockState(pillar).is(Blocks.STONE),
                    "The archer abandoned its post or dismantled the pillar");
        });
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

    @GameTest(template = "hand_meadow", batch = "bandfolk_tall_pillar", timeoutTicks = 120)
    public static void guardApproachesAReachableSupportBelowAHighEnemy(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test);
        var pillar = center.east(2);
        int height = 8;
        for (int y = 0; y < height; y++) level.setBlockAndUpdate(pillar.above(y), Blocks.DIRT.defaultBlockState());
        var hand = guard(test, center);
        var opponent = target(test, pillar.above(height));
        opponent.setOnGround(true);
        test.onEachTick(() -> hand.brain.defendVillage(opponent));
        test.succeedWhen(() -> {
            var left = new StringBuilder();
            for (int y = 0; y < height; y++) left.append(level.isEmptyBlock(pillar.above(y)) ? '.' : '#');
            test.assertTrue(level.isEmptyBlock(pillar.above(height - 1)),
                    "The guard did not dismantle the reachable support under the high isolated pillar: " + left + " from "
                            + hand.position().subtract(Vec3.atBottomCenterOf(center)) + ", target " + hand.getTarget());
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_reachable_footing", timeoutTicks = 100)
    public static void armedGuardDigsReachableFootingBeforeShooting(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test);
        var base = center.east(2);
        var footing = base.above();
        level.setBlockAndUpdate(base, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(footing, Blocks.DIRT.defaultBlockState());
        var hand = guard(test, center);
        var bow = new ItemStack(Items.BOW);
        NeoCivilCompat.enchant(bow, Enchantments.INFINITY, 1);
        hand.setItemInHand(InteractionHand.OFF_HAND, bow);
        var target = target(test, footing.above());
        target.setOnGround(true);
        face(hand, target.blockPosition());
        test.assertTrue(hand.brain.canAcquire(target), "The fixture did not expose the target to the guard");
        test.onEachTick(() -> hand.brain.defendVillage(target));
        test.succeedWhen(() -> {
            test.assertTrue(level.isEmptyBlock(footing), "The guard did not dig the reachable block under the target");
            test.assertTrue(level.getBlockState(base).is(Blocks.STONE) && bow.getDamageValue() == 0,
                    "The guard shot or dug the lower block before the footing");
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_occluded_footing", timeoutTicks = 110)
    public static void armedGuardShootsWhenTheFootingIsBlocked(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test);
        var wall = center.east();
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(wall.above(), Blocks.STONE.defaultBlockState());
        var footing = center.offset(2, 1, 0);
        level.setBlockAndUpdate(footing.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(footing, Blocks.DIRT.defaultBlockState());
        var hand = guard(test, center);
        var bow = new ItemStack(Items.BOW);
        NeoCivilCompat.enchant(bow, Enchantments.INFINITY, 1);
        hand.setItemInHand(InteractionHand.OFF_HAND, bow);
        var target = target(test, footing.above());
        target.setOnGround(true);
        face(hand, footing.above());
        test.assertTrue(hand.brain.canAcquire(target), "The fixture did not expose the target above the wall");
        test.onEachTick(() -> hand.brain.defendVillage(target));
        test.succeedWhen(() -> {
            test.assertTrue(bow.getDamageValue() > 0, "The guard did not fall back to the bow");
            test.assertTrue(level.getBlockState(footing).is(Blocks.DIRT) && level.getBlockState(wall.above()).is(Blocks.STONE),
                    "The guard dug through the wall to reach the footing");
        });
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

        var pillar = center.east(5);
        var bow = new ItemStack(Items.BOW);
        NeoCivilCompat.enchant(bow, Enchantments.INFINITY, 1);
        test.runAfterDelay(55, () -> {
            test.assertTrue(hand.getTarget() == zombie && level.getBlockState(wall.above()).is(Blocks.OAK_PLANKS),
                    "A hired guard dismantled cover or stopped fighting");
            for (var pos : BlockPos.betweenClosed(wall.north(), wall.south().above(2)))
                level.removeBlock(pos, false);
            for (int y = 0; y < 3; y++) level.setBlockAndUpdate(pillar.above(y), Blocks.DIRT.defaultBlockState());
            zombie.setPos(Vec3.atBottomCenterOf(pillar.above(3)));
            zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(80);
            zombie.setHealth(80);
            zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            hand.setItemInHand(InteractionHand.OFF_HAND, bow);
        });
        test.runAfterDelay(110, () -> {
            test.assertTrue(hand.getTarget() == zombie && level.getBlockState(pillar).is(Blocks.DIRT)
                            && level.getBlockState(pillar.above()).is(Blocks.DIRT)
                            && level.getBlockState(pillar.above(2)).is(Blocks.DIRT),
                    "A hired guard dismantled the hostile's pillar or stopped fighting");
            test.assertTrue(bow.getDamageValue() > 0, "The hired guard did not switch to arrows against a raised enemy");
            test.succeed();
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_hired_patrol_range", timeoutTicks = 420)
    public static void hiredGuardWaitsThenAdvancesToReachADistantRaisedEnemy(GameTestHelper test) {
        var level = test.getLevel();
        var center = test.absolutePos(new BlockPos(2, 2, 5)).atY(256);
        // The pillar can land two chunks beyond the GameTest origin. Keep
        // the entire firing lane visible to both entity queries and navigation.
        var pillar = center.east(30);
        var forced = ChunkPos.rangeClosed(new ChunkPos(center), new ChunkPos(pillar))
                .filter(chunk -> level.setChunkForced(chunk.x, chunk.z, true)).toList();
        Runnable release = () -> forced.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
        test.runAfterDelay(419, release);
        for (var floor : BlockPos.betweenClosed(center.offset(-2, -1, -3), center.offset(32, -1, 3)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        for (int y = 0; y < 3; y++) level.setBlockAndUpdate(pillar.above(y), Blocks.DIRT.defaultBlockState());
        var hand = hiredGuard(test, center);
        var band = BandData.get(level).forHand(hand.getUUID());
        var member = band.hands.get(hand.getUUID());
        member.personalOrder = BandData.Order.STAY;
        var bow = new ItemStack(Items.BOW);
        NeoCivilCompat.enchant(bow, Enchantments.INFINITY, 1);
        hand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        hand.setItemInHand(InteractionHand.OFF_HAND, bow);
        var zombie = EntityType.ZOMBIE.create(level);
        zombie.setNoAi(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        zombie.setPos(Vec3.atBottomCenterOf(pillar.above(3)));
        test.assertTrue(level.addFreshEntity(zombie), "Failed to spawn the distant patrol target");
        face(hand, pillar.above(3));
        hand.setNoAi(false);
        test.onEachTick(() -> {
            if (hand.getTarget() == null) hand.getLookControl().setLookAt(zombie, 30, 30);
        });
        test.startSequence().thenWaitUntil(() -> test.assertTrue(level.getEntity(zombie.getUUID()) == zombie,
                "The raised patrol target has not entered the entity lookup")).thenIdle(25).thenExecute(() -> {
            test.assertTrue(hand.distanceToSqr(Vec3.atBottomCenterOf(center)) < 1 && bow.getDamageValue() == 0,
                    "The waiting guard left its post or shot outside its range");
            face(hand, pillar.above(3));
            test.assertTrue(hand.brain.canAcquire(zombie), "The guard could not see the target before going on patrol");
            member.personalOrder = BandData.Order.PATROL;
        }).thenWaitUntil(() -> test.assertTrue(hand.getTarget() == zombie && hand.getX() > center.getX() + 5
                && bow.getDamageValue() > 0, "The patrolling guard did not approach: " + hand.position()
                + " target=" + hand.getTarget() + " path=" + hand.getNavigation().getTargetPos()
                + " enemy=" + zombie.position() + " visible=" + hand.brain.canAcquire(zombie)))
                .thenExecute(() -> {
                    for (int y = 0; y < 3; y++) test.assertTrue(level.getBlockState(pillar.above(y)).is(Blocks.DIRT),
                            "The hired guard damaged the pillar");
                    release.run();
                }).thenSucceed();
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
        swimToLeader(test, new BlockPos(9, 2, 0));
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_swim_dive", timeoutTicks = 145)
    public static void hiredHandDivesToItsSubmergedLeader(GameTestHelper test) {
        swimToLeader(test, new BlockPos(5, -8, 0));
    }

    private static void swimToLeader(GameTestHelper test, BlockPos distance) {
        var level = test.getLevel();
        var center = test.absolutePos(new BlockPos(2, 2, 5)).atY(level.getMaxBuildHeight() - 38);
        int floor = Math.min(0, distance.getY()) - 1;
        for (var pos : BlockPos.betweenClosed(center.offset(-1, floor, -2), center.offset(11, 4, 2))) {
            boolean wall = pos.getY() == center.getY() + floor || Math.abs(pos.getZ() - center.getZ()) == 2
                    || pos.getX() == center.getX() - 1 || pos.getX() == center.getX() + 11;
            level.setBlockAndUpdate(pos, (wall ? Blocks.STONE : Blocks.WATER).defaultBlockState());
        }
        var hand = guard(test, center);
        var leader = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "BandSwimTest")) {
            @Override public boolean isInWater() { return true; }
        };
        leader.setPos(Vec3.atBottomCenterOf(center.offset(distance)));
        leader.setNoGravity(true);
        level.addNewPlayer(leader);
        // A leaked player makes vanilla despawn remote hostiles in unrelated batches.
        Runnable cleanup = () -> {
            if (!leader.isRemoved()) level.removePlayerImmediately(leader, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        };
        test.runAfterDelay(144, cleanup);
        face(hand, center.offset(distance));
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
                    "The hired follower did not swim to its submerged leader. Position: " + hand.position()
                            + ", leader=" + leader.position() + ", tracked=" + (level.getPlayerByUUID(leader.getUUID()) == leader)
                            + ", swimming=" + hand.swimFollowing() + ", in water=" + hand.isInWater()
                            + ", speed=" + hand.getSpeed() + ", path=" + hand.getNavigation().getPath());
            cleanup.run();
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
    public static void meleeSwingKeepsTheSwordReadyAsTheTargetStepsBack(GameTestHelper test) {
        var center = platform(test);
        var hand = guard(test, center);
        var target = target(test, center.east());
        var sword = new ItemStack(Items.IRON_SWORD);
        var bow = new ItemStack(Items.BOW);
        NeoCivilCompat.enchant(bow, Enchantments.INFINITY, 1);
        hand.setItemInHand(InteractionHand.MAIN_HAND, bow);
        hand.setItemInHand(InteractionHand.OFF_HAND, sword);
        test.runAtTickTime(22, () -> {
            hand.brain.defendVillage(target);
            test.assertTrue(hand.swinging && hand.getMainHandItem() == sword && hand.displaysGear(InteractionHand.MAIN_HAND),
                    "The guard struck without drawing the sword from its offhand");
            target.setPos(hand.position().add(2.5, 0, 0));
            hand.brain.defendVillage(target);
            test.assertTrue(!hand.isUsingItem() && !hand.rangedStance() && hand.displaysGear(InteractionHand.MAIN_HAND)
                            && !hand.displaysGear(InteractionHand.OFF_HAND),
                    "The guard hid its sword for the bow before the melee swing finished");
            test.runAfterDelay(10, () -> {
                hand.brain.defendVillage(target);
                test.assertTrue(!hand.rangedStance(), "The guard changed weapons while closing a small melee gap");
                target.setPos(hand.position().add(6, 0, 0));
                hand.brain.defendVillage(target);
                test.assertTrue(hand.isUsingItem() && hand.rangedStance() && hand.displaysGear(InteractionHand.OFF_HAND),
                        "The guard did not switch to its bow for a distant target");
                test.succeed();
            });
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_cover_bow", timeoutTicks = 150)
    public static void armedGuardDrawsBowAndSpendsAnArrowOnTheRaisedEnemy(GameTestHelper test) {
        var center = platform(test);
        var hand = guard(test, center);
        var target = target(test, center.offset(5, 3, 0));
        var sword = new ItemStack(Items.IRON_SWORD);
        sword.setDamageValue(7);
        NeoCivilCompat.named(sword, Component.literal("Guard's sword"));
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

    @GameTest(template = "hand_meadow", batch = "bandfolk_range_choice", timeoutTicks = 100)
    public static void guardReactsToClosingDistanceWithoutSwitchingAtEveryStep(GameTestHelper test) {
        var center = platform(test);
        var hand = guard(test, center);
        var target = target(test, center.east(6));
        hand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        var bow = new ItemStack(Items.BOW);
        NeoCivilCompat.enchant(bow, Enchantments.INFINITY, 1);
        hand.setItemInHand(InteractionHand.OFF_HAND, bow);
        hand.brain.defendVillage(target);
        test.assertTrue(hand.isUsingItem() && hand.rangedStance(), "Should use range on open ground");
        target.setPos(hand.position().add(3.5, 0, 0));
        hand.brain.defendVillage(target);
        test.assertTrue(hand.isUsingItem() && hand.rangedStance(), "Small changes must not cancel a draw");
        target.setPos(hand.position().add(2.5, 0, 0));
        hand.brain.defendVillage(target);
        test.assertTrue(!hand.isUsingItem() && !hand.rangedStance(), "Must close a small safe gap");
        test.getLevel().removeBlock(center.east().below(), false);
        hand.brain.defendVillage(target);
        test.assertTrue(hand.isUsingItem() && hand.rangedStance(), "Do not run into a hole to close the same gap");
        target.setPos(hand.position().add(1.5, 0, 0));
        hand.brain.defendVillage(target);
        test.assertTrue(!hand.isUsingItem() && !hand.rangedStance() && hand.getMainHandItem().is(Items.IRON_SWORD)
                && hand.getOffhandItem() == bow, "The nearby target must trigger melee without losing equipment");
        test.succeed();
    }

    private static BlockPos platform(GameTestHelper test) {
        var level = test.getLevel();
        var center = test.absolutePos(new BlockPos(2, 2, 5)).atY(level.getMaxBuildHeight() - 42);
        for (var floor : BlockPos.betweenClosed(center.offset(-1, -1, -1), center.offset(7, -1, 1)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        releaseLand(level, center.west(), center.east(7));
        return center;
    }

    /** A village registered by an earlier test may still claim this land, whose blocks would then be off limits. */
    static void releaseLand(ServerLevel level, BlockPos... corners) {
        for (var corner : corners) {
            VillageTerritories.Territory village;
            while ((village = VillageTerritories.at(level, corner)) != null)
                VillageTerritories.get(level).register(village.id, java.util.Set.of());
        }
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_elevated_firing_lane", timeoutTicks = 200)
    public static void villageArcherMovesAroundAnAllyAndHitsARaisedEnemy(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test);
        for (var pos : BlockPos.betweenClosed(center.offset(-3, -1, -4), center.offset(10, -1, 4)))
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        var archer = guard(test, center);
        archer.equipStartingGear();
        var bow = archer.getOffhandItem();
        test.assertTrue(bow.is(Items.BOW), "The wardens' issued loadout did not include a bow");
        archer.setNoAi(false);
        level.setBlockAndUpdate(center.east(2), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(center.east(2).above(), Blocks.STONE.defaultBlockState());
        var ally = guard(test, center.east(2).above(2));
        var perch = center.offset(8, 3, 0);
        level.setBlockAndUpdate(perch.below(), Blocks.STONE_BRICKS.defaultBlockState());
        var enemy = EntityType.ZOMBIE.create(level);
        enemy.setNoAi(true);
        enemy.setNoGravity(true);
        enemy.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        enemy.setPos(Vec3.atBottomCenterOf(perch));
        level.addFreshEntity(enemy);
        float allyHealth = ally.getHealth();
        test.onEachTick(() -> archer.brain.defendVillage(enemy));
        test.succeedWhen(() -> {
            test.assertTrue(enemy.getHealth() < enemy.getMaxHealth() && bow.getDamageValue() > 0
                            && Math.abs(archer.getZ() - center.getZ() - .5) >= .25
                            && ally.getHealth() == allyHealth && level.getBlockState(perch.below()).is(Blocks.STONE_BRICKS),
                    "Archer at " + archer.position() + ", start " + center + ", bow wear " + bow.getDamageValue()
                            + ", enemy health " + enemy.getHealth() + ", ally health " + ally.getHealth()
                            + ", footing " + level.getBlockState(perch.below()));
        });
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

    private static void face(HandEntity hand, BlockPos pos) {
        var offset = pos.getCenter().subtract(hand.position());
        float yaw = (float) Math.toDegrees(Math.atan2(offset.z, offset.x)) - 90;
        hand.setYRot(yaw);
        hand.setYHeadRot(yaw);
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_guard_armed_player", timeoutTicks = 110)
    public static void hiredWardenDrawsOnAWitnessedWardIntruder(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test);
        var guard = hiredGuard(test, center);
        var owners = BandData.get(level).forHand(guard.getUUID());
        owners.hands.get(guard.getUUID()).personalOrder = BandData.Order.STAY;
        guard.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        face(guard, center.east());
        var hits = new java.util.concurrent.atomic.AtomicInteger();
        var intruder = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "WardIntruder")) {
            @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
                if (source.getEntity() == guard && amount > 0) hits.incrementAndGet();
                return source.getEntity() == guard;
            }
        };
        intruder.setPos(Vec3.atBottomCenterOf(center.east(4)));
        level.addNewPlayer(intruder);
        guard.setNoAi(false);
        Runnable remove = () -> {
            if (!intruder.isRemoved()) level.removePlayerImmediately(intruder, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        };
        test.runAfterDelay(106, remove);
        test.startSequence().thenIdle(5).thenExecute(() -> {
            test.assertTrue(guard.getTarget() == null && !guard.displaysGear(InteractionHand.MAIN_HAND),
                    "The guard drew on a neutral player");
            face(guard, center.east());
            var guardPost = net.minecraft.core.GlobalPos.of(level.dimension(), center);
            test.assertTrue(guard.brain.markAngry(intruder, 80, guardPost), "The guard did not accept the ward alert");
        }).thenWaitUntil(() -> test.assertTrue(guard.getTarget() == intruder && guard.displaysGear(InteractionHand.MAIN_HAND)
                        && hits.get() == 0 && guard.blockPosition().equals(center), "The guard did not draw at its post"))
                .thenExecute(() -> intruder.setPos(Vec3.atBottomCenterOf(center.east())))
                .thenWaitUntil(() -> test.assertTrue(hits.get() > 0, "The guard did not strike when the ward intruder stepped into reach"))
                .thenExecute(() -> intruder.setPos(Vec3.atBottomCenterOf(center.east(23))))
                .thenWaitUntil(() -> test.assertTrue(guard.getTarget() == null, "The guard pursued outside the ward"))
                .thenExecute(remove).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_player_self_defence", timeoutTicks = 100)
    public static void unhiredAdultDrawsAfterBeingHitFromBehind(GameTestHelper test) {
        var level = test.getLevel();
        var center = platform(test);
        var hand = guard(test, center);
        hand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        face(hand, center.west());
        var blows = new java.util.concurrent.atomic.AtomicInteger();
        var attacker = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "RearAttacker")) {
            @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
                if (source.getEntity() == hand && amount > 0) blows.incrementAndGet();
                return source.getEntity() == hand;
            }
        };
        attacker.setPos(Vec3.atBottomCenterOf(center.east()));
        level.addNewPlayer(attacker);
        hand.setNoAi(false);
        Runnable remove = () -> {
            if (!attacker.isRemoved()) level.removePlayerImmediately(attacker, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        };
        test.runAfterDelay(96, remove);
        test.startSequence().thenExecute(() -> {
            test.assertTrue(!hand.brain.canAcquire(attacker), "The resident saw the player behind its head");
            test.assertTrue(hand.hurt(level.damageSources().playerAttack(attacker), 1), "The self-defence fixture could not hit the resident");
        }).thenWaitUntil(() -> test.assertTrue(hand.getTarget() == attacker && hand.displaysGear(InteractionHand.MAIN_HAND)
                        && blows.get() > 0, "The resident never turned, drew its sword and defended itself after being hit"))
                .thenExecute(remove).thenSucceed();
    }

    private static FakePlayer target(GameTestHelper test, BlockPos pos) {
        var player = new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), "CoverTarget"));
        player.setPos(Vec3.atBottomCenterOf(pos));
        return player;
    }
}
