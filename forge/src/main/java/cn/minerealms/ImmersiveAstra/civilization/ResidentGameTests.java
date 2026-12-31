package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.frontier.europa.Europa;
import cn.minerealms.ImmersiveAstra.frontier.vehicle.ArmoredVehicles;
import cn.minerealms.ImmersiveAstra.frontier.biology.BioResources;
import cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage;
import cn.minerealms.ImmersiveAstra.storage.NpcCombat;
import cn.minerealms.ImmersiveAstra.storage.NpcEmergency;
import cn.minerealms.ImmersiveAstra.storage.NpcStoragePath;
import cn.minerealms.ImmersiveAstra.storage.NpcTask;
import cn.minerealms.ImmersiveAstra.storage.ResidentMind;
import cn.minerealms.ImmersiveAstra.venus.VenusContent;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class ResidentGameTests {
    @GameTest(template = "drift_empty", batch = "alien_pit_rescue", timeoutTicks = 240)
    public static void alienResidentUsesSharedNavigationAndBuildsItsWayOut(GameTestHelper test) {
        var level = test.getLevel();
        var bottom = test.absolutePos(new BlockPos(5, 3, 5)).atY(level.getMaxBuildHeight() - 60);
        for (var pos : BlockPos.betweenClosed(bottom.offset(-2, -1, -2), bottom.offset(2, 2, 2))) {
            if (pos.getY() < bottom.getY() || pos.getX() != bottom.getX() || pos.getZ() != bottom.getZ())
                level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        var resident = Civilization.PORTER.get().create(level);
        resident.setPos(Vec3.atBottomCenterOf(bottom));
        level.addFreshEntity(resident);
        test.assertTrue(resident.getNavigation() instanceof cn.minerealms.ImmersiveAstra.storage.NpcGroundNavigation,
                "The alien resident did not get the shared safe walking planner");
        test.succeedWhen(() -> {
            test.assertTrue(resident.onGround() && resident.getY() >= bottom.getY() + 3
                            && level.getBlockState(bottom).is(Blocks.COBBLESTONE),
                    "The alien resident did not build its way out at " + resident.position());
            resident.discard();
        });
    }

    @GameTest(template = "drift_empty", batch = "alien_wood_repair", timeoutTicks = 270)
    public static void alienResidentCombinesPartialPlanksAndTimber(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 5));
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var worker = test.spawn(Civilization.PORTER.get(), new BlockPos(6, 3, 5));
        worker.restrictTo(post, 10);
        var site = post.east(3).above();
        level.setBlockAndUpdate(site.below(), Blocks.STONE_BRICKS.defaultBlockState());
        level.setBlockAndUpdate(site, Blocks.SPRUCE_STAIRS.defaultBlockState());
        var store = post.north(2);
        level.setBlockAndUpdate(store, Blocks.BARREL.defaultBlockState());
        var barrel = (Container) level.getBlockEntity(store);
        barrel.setItem(0, new ItemStack(Items.SPRUCE_LOG, 1));
        barrel.setItem(1, new ItemStack(Items.SPRUCE_PLANKS, 2));
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "StairMiner"));
        player.setGameMode(GameType.CREATIVE);
        test.assertTrue(player.gameMode.destroyBlock(site) && level.isEmptyBlock(site), "Could not damage stairs");
        test.succeedWhen(() -> {
            test.assertTrue(level.getBlockState(site).is(Blocks.SPRUCE_STAIRS), "The porter failed to restore spruce stairs: at "
                    + worker.position() + ", site " + site + ", task " + worker.getPersistentData().getCompound(NpcTask.KEY)
                    + ", barrel " + barrel.getItem(0) + " " + barrel.getItem(1) + ", bag " + worker.residentBehavior().inventory()
                    + ", target " + worker.getTarget() + ", moving " + worker.getNavigation().isInProgress()
                    + ", sleeping " + worker.isSleeping() + ", day time " + level.getDayTime() + ", age " + worker.tickCount);
            test.assertTrue(barrel.isEmpty() && worker.residentBehavior().inventory().countItem(Items.SPRUCE_STAIRS) == 3,
                    "The porter did not combine partial stocks into one batch");
        });
    }

    @GameTest(template = "drift_empty", batch = "alien_hidden_store", timeoutTicks = 540)
    public static void antWalksAroundAnObstructionBeforeReportingMissingWood(GameTestHelper test) {
        if (warmingUp(test,ResidentGameTests::antWalksAroundAnObstructionBeforeReportingMissingWood)) return;
        floor(test);
        test.getLevel().setDayTime(3000);
        var level = test.getLevel();
        // Keep adjacent combat trials and surface patrols out of this pathfinding test.
        // The pedestal, worker, barrel and three independent repair rounds stay unchanged.
        for (var p : BlockPos.betweenClosed(new BlockPos(1, 3, 1), new BlockPos(13, 7, 12))) {
            if (p.getX()==1 || p.getX()==13 || p.getZ()==1 || p.getZ()==12)
                test.setBlock(p, Blocks.STONE);
        }
        var post = test.absolutePos(new BlockPos(4, 3, 7));
        var store = post.north(2);
        var site = post.east(3).above();
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        level.setBlockAndUpdate(store, Blocks.BARREL.defaultBlockState());
        var barrel = (Container) level.getBlockEntity(store);
        level.setBlockAndUpdate(site.below(), Blocks.STONE_BRICKS.defaultBlockState());
        var original = Blocks.SPRUCE_STAIRS.defaultBlockState();
        level.setBlockAndUpdate(site, original);
        var start = new BlockPos(11, 3, 9);
        var ant = spawn(test, "proxima_ant_grower", start);
        ant.restrictTo(post, 22);
        var bag = ResidentBehavior.of(ant).inventory();
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "AntStairMiner"));
        player.setGameMode(GameType.CREATIVE);
        var sequence = test.startSequence();
        for (int round = 1; round <= 3; round++) {
            int expected = round;
            sequence.thenExecute(() -> {
                // Keep the same resident and memory, but require fresh crafting every time.
                bag.clearContent();
                barrel.setItem(0, new ItemStack(Items.SPRUCE_LOG));
                barrel.setItem(1, new ItemStack(Items.SPRUCE_PLANKS, 2));
                ant.getNavigation().stop();
                ant.setPos(Vec3.atBottomCenterOf(test.absolutePos(start)));
                ant.setDeltaMovement(Vec3.ZERO);
                test.assertTrue(player.gameMode.destroyBlock(site), "Could not remove the stair");
                test.assertTrue(!NpcStoragePath.canReachFrom(level, ant, store, ant.getEyePosition()),
                        "The pedestal must hide the barrel at the start");
            }).thenWaitUntil(() -> test.assertTrue(level.getBlockState(site).equals(original),
                    "Waiting for stair repair #" + expected + " ant=" + ant.position() + " bag=" + bag
                            + " work=" + ant.getPersistentData().getCompound(NpcTask.KEY)
                            + " target=" + ant.getTarget() + " hp=" + ant.getHealth() + " ticks=" + ant.tickCount
                            + " district=" + ResidentBehavior.of(ant).district(level) + " state=" + level.getBlockState(site)))
                    .thenExecute(() -> {
                        var work = ant.getPersistentData().getCompound(NpcTask.KEY);
                        test.assertTrue(work.getLong("SUCCESS") == expected && work.getLong("StartedCount") == expected
                                        && work.getLong("FAILED") == 0 && barrel.isEmpty()
                                        && bag.countItem(Items.SPRUCE_STAIRS) == 3,
                                "Expected one batch and no retry in round " + expected + ": " + work);
                    });
        }
        sequence.thenSucceed();
    }

    @GameTest(template = "drift_empty", batch = "alien_ram_repair", timeoutTicks = 320)
    public static void porterRepairsStairsAfterVehicleImpact(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(4, 3, 7));
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var porter = test.spawn(Civilization.PORTER.get(), new BlockPos(5, 3, 7));
        porter.restrictTo(post, 10);
        var site = post.east(4);
        var original = Blocks.SPRUCE_STAIRS.defaultBlockState()
                .setValue(net.minecraft.world.level.block.StairBlock.FACING, Direction.WEST);
        level.setBlockAndUpdate(site.east(2), Blocks.STONE_BRICKS.defaultBlockState());
        level.setBlockAndUpdate(site.east(), Blocks.STONE_BRICKS.defaultBlockState());
        level.setBlockAndUpdate(site, original);
        var bag = porter.residentBehavior().inventory();
        bag.addItem(new ItemStack(Items.SPRUCE_STAIRS));
        var tank = ArmoredVehicles.VEHICLE.get().create(level);
        var driver = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "PortDriver"));
        driver.setGameMode(GameType.CREATIVE);
        tank.moveTo(site.north(5), 0, 0);
        driver.setPos(tank.position());
        test.assertTrue(level.addFreshEntity(tank) && driver.startRiding(tank), "Failed to board at the outpost");
        driver.setPlayerInput(0, 1, false, false);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(level.isEmptyBlock(site) && level.isEmptyBlock(site.east()),
                        "Tank did not break the stairs and adjoining wall"))
                .thenExecute(() -> {
                    driver.stopRiding();
                    tank.discard();
                })
                .thenWaitUntil(() -> test.assertTrue(level.getBlockState(site).equals(original)
                                && level.getBlockState(site.east()).is(Blocks.STONE_BRICKS),
                        "Porter failed to restore both the stair facing and adjoining wall"))
                .thenSucceed();
    }

    @GameTest(template = "drift_empty", batch = "alien_hull_repair", timeoutTicks = 160)
    public static void residentsSealADamagedHullAfterWaterReachesTheOpening(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 5));
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var porter = test.spawn(Civilization.PORTER.get(), new BlockPos(6, 3, 5));
        porter.restrictTo(post, 10);
        var breach = post.east(3).above();
        level.setBlockAndUpdate(breach.north(), Blocks.IRON_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(breach.south(), Blocks.IRON_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(breach, Europa.GLASS.get().defaultBlockState());
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "HullRepairMiner"));
        player.setGameMode(GameType.CREATIVE);
        test.assertTrue(player.gameMode.destroyBlock(breach) && level.isEmptyBlock(breach), "The hull fixture was not broken");
        level.setBlockAndUpdate(breach, Blocks.WATER.defaultBlockState());
        test.succeedWhen(() -> test.assertTrue(level.getBlockState(breach).is(Europa.GLASS.get()),
                "The resident did not restore the glass after water reached the opening"));
    }

    @GameTest(template = "drift_empty")
    public static void onlyWitnessedActionsInAnAlienClaimAlert(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 5));
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var porter = test.spawn(Civilization.PORTER.get(), new BlockPos(6, 3, 5));
        porter.restrictTo(post, 10);
        porter.setYHeadRot(-45);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "StationVisitor"));
        player.setGameMode(GameType.SURVIVAL);
        var box = post.offset(2, 0, 2);
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState());
        var neighbor = post.offset(7, 0, 0);
        player.setPos(neighbor.getX() + .5, neighbor.getY(), neighbor.getZ() + .5);
        level.setBlockAndUpdate(neighbor, Blocks.OAK_PLANKS.defaultBlockState());
        test.assertTrue(player.gameMode.destroyBlock(neighbor) && !porter.residentBehavior().wantsToDefend(player),
                "An action outside the selected claim was treated as trespass");

        var hidden = post.offset(2, -2, 2);
        player.setPos(hidden.getX() + .5, hidden.getY() - .7, hidden.getZ() + .5);
        level.setBlockAndUpdate(hidden, Blocks.OAK_PLANKS.defaultBlockState());
        test.assertTrue(player.gameMode.destroyBlock(hidden), "An unwitnessed mining attempt was blocked");
        test.assertTrue(!porter.residentBehavior().wantsToDefend(player), "The resident recorded an unseen trespasser");

        player.setPos(box.getX() + .5, box.getY(), box.getZ() - .5);
        var click = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, box, hit(box));
        AlienTerritory.openBox(click);
        test.assertTrue(click.isCanceled() && porter.residentBehavior().wantsToDefend(player),
                "A resident failed to register a witnessed chest opening");
        AlienSettlementLaw.died(new LivingDeathEvent(player, level.damageSources().generic()));
        var event = new BlockEvent.BreakEvent(level, box, level.getBlockState(box), player);
        AlienTerritory.startMining(box);
        AlienTerritory.miningAboutToComplete(event);
        AlienTerritory.finishMining(box, false);
        test.assertTrue(!porter.residentBehavior().wantsToDefend(player), "An interrupted break registered a trespass");
        test.assertTrue(player.gameMode.destroyBlock(box) && level.isEmptyBlock(box)
                && porter.residentBehavior().wantsToDefend(player),
                "A completed break did not register a trespass");

        var placed = post.offset(2, 0, 1);
        var snapshot = BlockSnapshot.create(level.dimension(), level, placed);
        level.setBlockAndUpdate(placed, Blocks.OAK_PLANKS.defaultBlockState());
        var place = new BlockEvent.EntityPlaceEvent(snapshot, Blocks.AIR.defaultBlockState(), player);
        AlienTerritory.placeBlock(place);
        test.assertTrue(place.isCanceled(), "Witnessed placement in the claim succeeded");
        for (var bucket : new ItemStack[]{ new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.LAVA_BUCKET) }) {
            var pour = new FillBucketEvent(player, bucket, level, hit(placed));
            AlienTerritory.bucket(pour);
            test.assertTrue(pour.isCanceled(), "Witnessed pouring in the claim succeeded");
        }
        level.removeBlock(placed, false);
        var farm = post.offset(1, 0, 1);
        level.setBlockAndUpdate(farm, Blocks.FARMLAND.defaultBlockState());
        level.setBlockAndUpdate(farm.above(), Blocks.WHEAT.defaultBlockState());
        var trample = new BlockEvent.FarmlandTrampleEvent(level, farm, level.getBlockState(farm), 2, player);
        AlienTerritory.trample(trample);
        test.assertTrue(trample.isCanceled() && player.gameMode.destroyBlock(farm.above()),
                "Farmland protection and completed crop mining did not use their respective rules");

        porter.discard();
        var moon = test.spawn(LunarVillage.VILLAGER.get(), new BlockPos(6, 3, 5));
        moon.restrictTo(post, 10);
        moon.setYHeadRot(-45);
        level.setBlockAndUpdate(box, Blocks.OAK_PLANKS.defaultBlockState());
        test.assertTrue(moon.hasLineOfSight(player) && moon.residentBehavior().claim(level).contains(box),
                "The lunar fixture requires sight and a valid claim");
        test.assertTrue(player.gameMode.destroyBlock(box) && moon.residentBehavior().wantsToDefend(player),
                "A lunar villager failed to enforce territory");
        moon.discard();
        level.removeBlock(post, false);
        var unassigned = test.spawn(Civilization.PORTER.get(), new BlockPos(6, 3, 5));
        unassigned.restrictTo(post, 10);
        test.assertTrue(!AlienTerritory.witnessed(player, box), "A loose NPC claimed the player's storage without a site or bed");
        unassigned.discard();
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "alien_distant_defense", timeoutTicks = 220)
    public static void martianResidentApproachesAVisibleDistantHostile(GameTestHelper test) {
        var level = test.getLevel();
        var origin = test.absolutePos(BlockPos.ZERO);
        var center = new BlockPos((origin.getX() & ~15) + 1, 196, (origin.getZ() & ~15) + 8);
        for (var floor : BlockPos.betweenClosed(center.offset(-2, -1, -2), center.offset(25, -1, 2)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var porter = Civilization.PORTER.get().create(level);
        porter.setPos(Vec3.atBottomCenterOf(center));
        porter.setYRot(-90);
        porter.setYHeadRot(-90);
        porter.getLookControl().setLookAt(center.getX() + 19.5, center.getY() + 1.5, center.getZ() + .5);
        var zombie = EntityType.ZOMBIE.create(level);
        zombie.setNoAi(true);
        zombie.setNoGravity(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        zombie.setPos(Vec3.atBottomCenterOf(center.east(19)));
        test.assertTrue(level.addFreshEntity(porter) && level.addFreshEntity(zombie),
                "The Mars defense fixture did not load both mobs");
        // Keep this a melee pursuit test when the resident's generated kit includes a bow.
        porter.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        porter.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        var initialTime = level.getDayTime();
        level.setDayTime(6000);
        test.runAfterDelay(215, () -> level.setDayTime(initialTime));
        test.onEachTick(() -> {
            level.setDayTime(6000);
            if (porter.getTarget() == null) porter.getLookControl().setLookAt(zombie, 30, 30);
        });
        test.startSequence().thenWaitUntil(() -> test.assertTrue(porter.getTarget() == zombie,
                        "The Mars resident missed a visible zombie. Porter: " + porter.position()
                                + ", zombie: " + zombie.position() + ", yaw: " + porter.getYHeadRot()
                                + ", pitch: " + porter.getXRot() + ", visible: " + NpcCombat.canNotice(porter, zombie)))
                .thenWaitUntil(() -> test.assertTrue(porter.getTarget() == zombie && porter.distanceToSqr(zombie) < 225,
                        "The Mars resident saw the zombie but did not approach. Started at " + center
                                + ", porter: " + porter.position() + ", zombie: " + zombie.position()))
                .thenExecute(() -> level.setDayTime(initialTime)).thenSucceed();
    }

    @GameTest(template = "drift_empty", batch = "alien_range_swap", timeoutTicks = 200)
    public static void antFiresAcrossTheStreetAndSwitchesWhenTheEnemyCloses(GameTestHelper test) {
        var level = test.getLevel();
        var origin = test.absolutePos(BlockPos.ZERO);
        var center = new BlockPos((origin.getX() & ~15) + 1, 205, (origin.getZ() & ~15) + 8);
        for (var pos : BlockPos.betweenClosed(center.offset(-1, -1, -2), center.offset(25, -1, 2)))
            level.setBlockAndUpdate(pos, Blocks.STONE_BRICKS.defaultBlockState());
        var ant = spawn(test, "proxima_ant_grower", new BlockPos(3, 3, 3));
        ant.setPos(Vec3.atBottomCenterOf(center));
        ant.restrictTo(center, 34);
        var zombie = EntityType.ZOMBIE.create(level);
        zombie.setNoAi(true);
        zombie.setNoGravity(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        zombie.setPos(Vec3.atBottomCenterOf(center.east(23)));
        test.assertTrue(level.addFreshEntity(zombie), "Failed to add the distant enemy");
        var bow = new ItemStack(Items.BOW);
        bow.enchant(Enchantments.INFINITY_ARROWS, 1);
        ant.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        ant.setItemSlot(EquipmentSlot.OFFHAND, bow);
        face(ant, zombie.position());
        test.onEachTick(() -> {
            if (ant.getTarget() == null) ant.getLookControl().setLookAt(zombie, 30, 30);
        });
        test.startSequence().thenWaitUntil(() ->
                test.assertTrue(ant.getTarget() == zombie && ant.isUsingItem() && ant.distanceToSqr(zombie) > 400,
                        "The ant did not respond at distance: " + ant.position() + " versus " + zombie.position()))
                .thenWaitUntil(() -> test.assertTrue(bow.getDamageValue() > 0 && zombie.getHealth() < zombie.getMaxHealth(),
                        "The ant never landed a ranged hit"))
                .thenExecute(() -> {
                    zombie.setDeltaMovement(Vec3.ZERO);
                    zombie.setPos(ant.position().add(1.5, 0, 0));
                    zombie.invulnerableTime = 0;
                    zombie.setHealth(zombie.getMaxHealth());
                }).thenWaitUntil(() -> test.assertTrue(!ant.isUsingItem() && ant.swinging
                        && ant.swingingArm == InteractionHand.MAIN_HAND && ant.getMainHandItem().is(Items.IRON_SWORD)
                        && zombie.getHealth() < zombie.getMaxHealth(), "The ant failed to switch at close range: "
                                + ant.position() + ", swinging=" + ant.swinging + "/" + ant.swingingArm
                                + ", enemy=" + zombie.position() + " hp=" + zombie.getHealth()))
                .thenIdle(10).thenExecute(() -> {
                    test.assertTrue(!ant.swinging, "The first melee animation is still locked");
                    zombie.setDeltaMovement(Vec3.ZERO);
                    zombie.setPos(ant.position().add(1.5, 0, 0));
                    zombie.setHealth(zombie.getMaxHealth());
                }).thenWaitUntil(() -> test.assertTrue(ant.swinging && ant.swingingArm == InteractionHand.MAIN_HAND
                        && zombie.getHealth() < zombie.getMaxHealth(), "The ant could not repeat its melee attack"))
                .thenSucceed();
    }

    @GameTest(template = "drift_empty", batch = "alien_directed_strike")
    public static void directedStrikeChargesOnlyThePair(GameTestHelper test) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("bandfolk")) {
            test.succeed(); // Vanilla villagers have neither employment nor ordered attacks.
            return;
        }
        floor(test);
        var level = test.getLevel();
        var pos = new BlockPos(5, 3, 4);
        var post = test.absolutePos(pos);
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var victim = test.spawn(Civilization.PORTER.get(), pos);
        var witness = test.spawn(Civilization.ENGINEER.get(), pos.east(3));
        victim.restrictTo(post, 9);
        witness.restrictTo(post, 9);
        var law = AlienSettlementLaw.get(level);
        var district = victim.residentBehavior().district(level);
        test.assertTrue(district != null && victim.residentBehavior().civilian(), "Missing civilian district");
        var issuer = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "OrderAdmin"));
        issuer.setPos(Vec3.atBottomCenterOf(post.south(2)));
        var hand = test.spawnWithNoFreeWill(EntityType.VILLAGER, pos.east());
        var bystander = test.spawnWithNoFreeWill(EntityType.VILLAGER, pos.south());
        var combat = new NpcCombat(hand, java.util.List::of, (target, block) -> false);
        level.addNewPlayer(issuer);
        try {
            test.assertTrue(victim.hurt(level.damageSources().mobAttack(hand), 2), "Defensive hit failed");
            test.assertTrue(law.wantedUntil(district, hand.getUUID()) == 0, "Indirect defense raised a warrant");
            victim.invulnerableTime = 0;
            hand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            combat.strike(victim, issuer);
            long until = law.wantedUntil(district, issuer.getUUID());
            test.assertTrue(until > level.getGameTime() && until == law.wantedUntil(district, hand.getUUID())
                    && law.wantedUntil(district, bystander.getUUID()) == 0, "Invalid responsibility for attack");
            var saved = AlienSettlementLaw.load(law.save(new CompoundTag()));
            test.assertTrue(saved.wantedUntil(district, hand.getUUID()) == until, "Lost the actual offender on load");
            issuer.setPos(Vec3.atBottomCenterOf(post.east(80)));
            face(witness, hand.position());
            test.assertTrue(law.target(level, district, witness) == hand && witness.residentBehavior().wantsToDefend(hand)
                    && !witness.residentBehavior().wantsToDefend(bystander), "Wrong suspect selected in the district");
            hand.setPos(Vec3.atBottomCenterOf(post.east(81)));
            test.assertTrue(!witness.residentBehavior().wantsToDefend(hand), "District pursued hand beyond its boundary");
            hand.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
            test.assertTrue(law.wantedUntil(district, hand.getUUID()) == 0
                    && law.wantedUntil(district, issuer.getUUID()) == until, "Wrong suspect cleared on death");
        } finally {
            level.removePlayerImmediately(issuer, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        }
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "alien_succession")
    public static void sameSpeciesSuccessionAndWarrantStayInTheOriginalDistrict(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 4));
        var otherPost = post.south(8);
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        level.setBlockAndUpdate(otherPost, Civilization.PUMP.get().defaultBlockState());
        var leader = test.spawn(Civilization.PORTER.get(), new BlockPos(5, 3, 4));
        var successor = test.spawn(Civilization.ENGINEER.get(), new BlockPos(7, 3, 4));
        var distant = test.spawn(Civilization.PORTER.get(), new BlockPos(5, 3, 12));
        var visitor = spawn(test, "interstellar_banker", new BlockPos(4, 3, 5));
        leader.restrictTo(post, 9);
        successor.restrictTo(post, 9);
        distant.restrictTo(otherPost, 9);
        visitor.restrictTo(post, 9);
        var law = AlienSettlementLaw.get(level);
        var district = leader.residentBehavior().district(level);
        law.tickResident(district, leader);
        law.tickResident(district, successor);
        var killer = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "LeaderAttacker"));
        killer.setPos(Vec3.atBottomCenterOf(post.east()));
        test.assertTrue(leader.hasCustomName() && !successor.hasCustomName(), "The settlement did not elect one leader");
        successor.setCustomName(Component.literal("Engineer"));
        leader.hurt(level.damageSources().playerAttack(killer), 100);
        test.assertTrue(law.wantedUntil(district, killer.getUUID()) == Long.MAX_VALUE
                && successor.residentBehavior().wantsToDefend(killer) && !distant.residentBehavior().wantsToDefend(killer),
                "The leader's death did not establish a shared, local warrant");
        test.assertTrue(successor.getCustomName().getString().equals("Engineer") && !visitor.hasCustomName(),
                "The succession replaced a name or appointed a visiting banker");
        killer.setPos(Vec3.atBottomCenterOf(otherPost.south()));
        test.assertTrue(!successor.residentBehavior().wantsToDefend(killer)
                && !distant.residentBehavior().wantsToDefend(killer), "The warrant followed the player into another claim");
        killer.setPos(Vec3.atBottomCenterOf(post.east()));
        AlienSettlementLaw.died(new LivingDeathEvent(killer, level.damageSources().generic()));
        test.assertTrue(!successor.residentBehavior().wantsToDefend(killer), "The dead player's warrant survived");
        successor.setCustomName(null);
        law.tickResident(district, successor);
        var restored = AlienSettlementLaw.load(law.save(new CompoundTag()));
        restored.tickResident(district, successor);
        test.assertTrue(successor.hasCustomName() && !distant.hasCustomName(),
                "The same-species successor lost the title across a reload");
        var legacy = law.save(new CompoundTag());
        for (Tag tag : legacy.getList("Districts", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) tag;
            if (entry.hasUUID("Leader") && successor.getUUID().equals(entry.getUUID("Leader"))) makeLegacyVacancy(entry);
        }
        successor.setCustomName(null);
        var migrated = AlienSettlementLaw.load(legacy);
        migrated.tickResident(district, visitor);
        migrated.tickResident(district, successor);
        test.assertTrue(successor.hasCustomName() && !visitor.hasCustomName(),
                "A legacy Martian vacancy was not restored for local residents");
        successor.hurt(level.damageSources().playerAttack(killer), 100);
        test.assertTrue(law.wantedUntil(district, killer.getUUID()) == Long.MAX_VALUE,
                "A successor in the same settlement did not trigger the leader's warrant");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "fungal_succession")
    public static void fungusInheritsTheKingsOfficeAndRepairsTheOldFungalVacancy(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 4));
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var king = spawn(test, "proxima_fungal_king", new BlockPos(5, 3, 4));
        var guard = spawn(test, "proxima_fungal_guard", new BlockPos(7, 3, 4));
        king.restrictTo(post, 9);
        guard.restrictTo(post, 9);
        var law = AlienSettlementLaw.get(level);
        var district = ResidentBehavior.of(king).district(level);
        law.tickResident(district, king);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "FungalSuccessionTester"));
        player.setPos(Vec3.atBottomCenterOf(post.east()));
        king.hurt(level.damageSources().playerAttack(player), 200);
        test.assertTrue(guard.hasCustomName() && guard.getType() != king.getType() && guard.getMaxHealth() < king.getMaxHealth()
                        && law.wantedUntil(district, player.getUUID()) == Long.MAX_VALUE,
                "The fungal heir failed to gain the office, copied boss stats, or lost the territorial warrant");
        var legacy = law.save(new CompoundTag());
        for (Tag tag : legacy.getList("Districts", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) tag;
            if (entry.hasUUID("Leader") && guard.getUUID().equals(entry.getUUID("Leader"))) makeLegacyVacancy(entry);
        }
        guard.setCustomName(null);
        AlienSettlementLaw.load(legacy).tickResident(district, guard);
        test.assertTrue(guard.hasCustomName(), "A saved fungal vacancy did not reopen for its known native species");
        test.succeed();
    }

    private static void makeLegacyVacancy(CompoundTag entry) {
        entry.remove("Leader");
        entry.remove("LeaderSpecies");
        entry.remove("SuccessionRecorded");
        entry.putString("Vacancy", "CLOSED");
    }

    @GameTest(template = "drift_empty", batch = "ant_inheritance")
    public static void onlyAnAntInheritsTheQueensSettlement(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 4));
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var queen = spawn(test, "proxima_ant_queen", new BlockPos(5, 3, 4));
        var scout = spawn(test, "proxima_ant_scout", new BlockPos(7, 3, 4));
        var neighbor = spawn(test, "proxima_grove_tender", new BlockPos(4, 3, 5));
        for (var member : new PathfinderMob[]{queen, scout, neighbor}) member.restrictTo(post, 9);
        var law = AlienSettlementLaw.get(level);
        var district = ResidentBehavior.of(queen).district(level);
        test.assertTrue(district.equals(ResidentBehavior.of(neighbor).district(level)),
                "The non-ant candidate must share the claim to exercise the species restriction");
        law.tickResident(district, queen);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "AntSuccessionTester"));
        player.setPos(Vec3.atBottomCenterOf(post.east()));
        queen.hurt(level.damageSources().playerAttack(player), 200);
        test.assertTrue(scout.hasCustomName() && !neighbor.hasCustomName(), "A non-ant was allowed to inherit the queen's title");
        scout.hurt(level.damageSources().playerAttack(player), 200);
        law.tickResident(district, neighbor);
        var restored = AlienSettlementLaw.load(law.save(new CompoundTag()));
        restored.tickResident(district, neighbor);
        test.assertTrue(!neighbor.hasCustomName(), "A non-ant took the vacant title when the colony temporarily had no heirs");
        var grower = spawn(test, "proxima_ant_grower", new BlockPos(6, 3, 6));
        grower.restrictTo(post, 9);
        restored.tickResident(district, grower);
        test.assertTrue(grower.hasCustomName(), "A later ant resident did not fill its colony's vacant title");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "alien_bow", timeoutTicks = 120)
    public static void armedResidentShootsUpwardWithoutDiscardingMeleeWeapon(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 5));
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var resident = test.spawn(Civilization.PORTER.get(), new BlockPos(5, 3, 5));
        resident.restrictTo(post, 9);
        resident.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        var behavior = resident.residentBehavior();
        behavior.inventory().setItem(0, new ItemStack(Items.BOW));
        resident.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.ARROW, 3));
        var target = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "RaisedTrespasser"));
        target.setPos(Vec3.atBottomCenterOf(post.offset(4, 6, 0)));
        target.setNoGravity(true);
        level.addNewPlayer(target);
        AlienSettlementLaw.report(behavior.district(level), target);
        resident.setYRot(-90);
        resident.setYHeadRot(-90);
        resident.setXRot(-45);
        test.assertTrue(behavior.wantsToDefend(target), "A wanted player became safe by pillaring above the local territory");
        test.onEachTick(() -> {
            if (resident.getTarget() == null) resident.getLookControl().setLookAt(target, 30, 30);
        });
        test.succeedWhen(() -> {
            var shots = level.getEntitiesOfClass(AbstractArrow.class, resident.getBoundingBox().inflate(9),
                    arrow -> arrow.getOwner() == resident && arrow.getDeltaMovement().y > 0);
            test.assertTrue(!shots.isEmpty() && behavior.inventory().countItem(Items.ARROW) == 2
                    && resident.getMainHandItem().is(Items.IRON_SWORD), "The resident did not shoot upward with its supplied bow");
            target.discard();
        });
    }

    @GameTest(template = "drift_empty", batch = "alien_raised_enemy", timeoutTicks = 180)
    public static void unarmedResidentApproachesAndDigsBeneathRaisedMonster(GameTestHelper test) {
        if (warmingUp(test,ResidentGameTests::unarmedResidentApproachesAndDigsBeneathRaisedMonster)) return;
        floor(test);
        test.getLevel().setDayTime(3000);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(4, 3, 5));
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var defender = test.spawn(Civilization.PORTER.get(), new BlockPos(4, 3, 5));
        defender.restrictTo(post, 6);
        var pillar = post.east(5);
        int height = 23;
        for (int y = 0; y < height; y++) level.setBlockAndUpdate(pillar.above(y), Blocks.DIRT.defaultBlockState());
        var monster = test.spawn(EntityType.ZOMBIE, new BlockPos(9, 3 + height, 5));
        monster.setNoAi(true);
        monster.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        // Spawn equipment and yaw are random. This case specifically needs a melee-only observer.
        defender.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        defender.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        face(defender, monster.getEyePosition());
        monster.getAttribute(Attributes.MAX_HEALTH).setBaseValue(50);
        monster.setHealth(50); // survive the 23-block drop to test the follow-up melee hit
        test.assertTrue(NpcCombat.canNotice(defender, monster), "The fixture did not expose the zombie's head above the pillar");
        test.startSequence().thenWaitUntil(() -> {
            for (int y = 0; y < height; y++) test.assertTrue(level.isEmptyBlock(pillar.above(y)),
                    "The resident left part of the isolated pillar suspended at height " + y
                            + " pos=" + defender.position() + " target=" + defender.getTarget() + " ground=" + monster.onGround());
            test.assertTrue(defender.getTarget() == monster, "The resident lost track of the monster during the dismantling");
        }).thenExecute(() -> monster.setNoAi(false))
                .thenWaitUntil(() -> test.assertTrue(monster.getLastHurtByMob() == defender,
                        "The unarmed resident failed to land a melee hit after taking down the perch"))
                .thenSucceed();
    }

    @GameTest(template = "drift_empty", batch = "alien_reachable_footing", timeoutTicks = 120)
    public static void armedResidentDigsReachableFootingBeforeShooting(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(4, 3, 5));
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var base = post.east(2);
        var footing = base.above();
        level.setBlockAndUpdate(base, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(footing, Blocks.DIRT.defaultBlockState());
        var resident = test.spawn(Civilization.PORTER.get(), new BlockPos(4, 3, 5));
        resident.restrictTo(post, 6);
        var bow = new ItemStack(Items.BOW);
        bow.enchant(Enchantments.INFINITY_ARROWS, 1);
        resident.setItemInHand(InteractionHand.OFF_HAND, bow);
        var monster = test.spawn(EntityType.ZOMBIE, new BlockPos(6, 5, 5));
        monster.setNoAi(true);
        monster.setOnGround(true);
        monster.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        face(resident, monster.getEyePosition());
        test.succeedWhen(() -> {
            test.assertTrue(level.isEmptyBlock(footing), "The resident did not dig the reachable block under the zombie. "
                    + "Target: " + resident.getTarget() + ", positions: " + resident.position() + " and " + monster.position()
                    + ", grounded: " + monster.onGround() + ", footing: " + monster.getOnPos() + ", bow damage: " + bow.getDamageValue());
            test.assertTrue(level.getBlockState(base).is(Blocks.STONE) && bow.getDamageValue() == 0,
                    "The resident shot or dug the lower block before the footing");
        });
    }

    @GameTest(template = "drift_empty", batch = "venus_high_enemy", timeoutTicks = 120)
    public static void venusResidentKeepsAnEnemyOnHighGroundTargeted(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(4, 3, 5));
        var resident = test.spawn(VenusContent.RESIDENT.get(), new BlockPos(4, 3, 5));
        resident.restrictTo(post, 9);
        var ledge = post.east(6).above(25);
        for (var block : BlockPos.betweenClosed(ledge.offset(-1, -1, -1), ledge.offset(1, -1, 1)))
            level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
        var monster = test.spawn(EntityType.SKELETON, new BlockPos(9, 28, 5));
        monster.setNoAi(true);
        monster.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        face(resident, monster.getEyePosition());
        test.assertTrue(NpcCombat.canNotice(resident, monster), "The fixture did not expose the skeleton at the ledge");
        test.startSequence().thenWaitUntil(() ->
                test.assertTrue(resident.getTarget() == monster, "The Venus resident ignored the visible high-ground monster"))
                .thenExecuteFor(20, () -> test.assertTrue(resident.getTarget() == monster,
                        "The Venus resident kept dropping its high-ground target"))
                .thenSucceed();
    }

    @GameTest(template = "drift_empty", batch = "alien_cover", timeoutTicks = 150)
    public static void residentCanDigThroughCoverAfterAnAlarm(GameTestHelper test) {
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 5)).atY(level.getMaxBuildHeight() - 15);
        for (var floor : BlockPos.betweenClosed(post.offset(-1, -1, -1), post.offset(5, -1, 1)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var wall = post.east(2);
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var resident = Civilization.PORTER.get().create(level);
        resident.setPos(Vec3.atBottomCenterOf(post.east()));
        resident.setYRot(-90);
        resident.setYHeadRot(-90);
        resident.restrictTo(post, 9);
        level.addFreshEntity(resident);
        var target = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "BlockedTrespasser"));
        target.setPos(Vec3.atBottomCenterOf(post.east(4)));
        level.addNewPlayer(target);
        var district = resident.residentBehavior().district(level);
        test.assertTrue(district != null && NpcCombat.canNotice(resident, target),
                "The resident must see a suspect before they reach cover");
        AlienSettlementLaw.report(district, target);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(resident.getTarget() == target, "The resident did not draw on the visible suspect"))
                .thenExecute(() -> {
                    for (int height = 0; height < 4; height++) {
                        for (int side = -1; side <= 1; side++)
                            level.setBlockAndUpdate(wall.offset(0, height, side), Blocks.OAK_PLANKS.defaultBlockState());
                    }
                    test.assertTrue(!resident.hasLineOfSight(target), "The test corridor must block line of sight");
                }).thenWaitUntil(() -> test.assertTrue(level.isEmptyBlock(wall.above()), "The resident never removed the cover in its path"))
                .thenExecute(target::discard).thenSucceed();
    }

    @GameTest(template = "drift_empty", batch = "mars_supplies", timeoutTicks = 260)
    public static void marsNeighborsShareSupplies(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 5));
        level.setBlockAndUpdate(post, Civilization.PUMP.get().defaultBlockState());
        var supplies = post.offset(2, 0, 1);
        level.setBlockAndUpdate(supplies, Blocks.BARREL.defaultBlockState());
        var box = (Container) level.getBlockEntity(supplies);
        box.setItem(0, new ItemStack(Items.IRON_SWORD));
        box.setItem(1, new ItemStack(Items.IRON_CHESTPLATE));
        box.setItem(2, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
        var engineer = test.spawn(Civilization.ENGINEER.get(), new BlockPos(6, 3, 6));
        engineer.restrictTo(post, 8);
        engineer.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        engineer.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        engineer.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        var guild = spawn(test, "mars_city_grower", new BlockPos(7, 3, 5));
        guild.restrictTo(post, 8);
        guild.setNoAi(true);
        guild.setHealth(8);
        var mercury = spawn(test, "mercury_solar_clerk", new BlockPos(4, 3, 6));
        mercury.restrictTo(post, 8);
        mercury.setNoAi(true);
        mercury.setHealth(10);
        var behavior = engineer.residentBehavior();
        behavior.inventory().addItem(new ItemStack(Items.BREAD, 1));
        test.succeedWhen(() -> {
            test.assertTrue(guild.getHealth() > 8, "An engineer did not treat their injured Martian guild neighbor");
            test.assertTrue(mercury.getHealth() == 10, "A Martian gave organic medicine to an unrelated Mercury machine");
            test.assertTrue(engineer.getMainHandItem().is(Items.IRON_SWORD)
                    && engineer.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE),
                    "The engineer did not arm and equip from their own store");
            test.assertTrue(box.getItem(2).is(Items.ENCHANTED_GOLDEN_APPLE), "The engineer used an enchanted golden apple");
        });
    }

    @GameTest(template = "drift_empty", batch = "ant_aid", timeoutTicks = 150)
    public static void antsCanTreatInjuredNestmates(GameTestHelper test) {
        floor(test);
        var post = test.absolutePos(new BlockPos(5, 3, 5));
        test.getLevel().setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var nurse = spawn(test, "proxima_ant_grower", new BlockPos(5, 3, 5));
        var patient = spawn(test, "proxima_ant_scout", new BlockPos(7, 3, 5));
        nurse.restrictTo(post, 8);
        patient.restrictTo(post, 8);
        patient.setNoAi(true);
        patient.setHealth(5);
        var supplies = ResidentBehavior.of(nurse).inventory();
        supplies.addItem(PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING));
        test.succeedWhen(() -> test.assertTrue(patient.getHealth() == 9 && supplies.countItem(Items.POTION) == 0
                        && new ResidentMind(patient).colleague(nurse.getUUID(), "AID") < 0
                        && new ResidentMind(patient).social.bond(nurse.getUUID()) >= 2
                        && new ResidentMind(nurse).social.bond(patient.getUUID()) >= 1,
                "An ant did not give or remember its nestmate's healing potion"));
    }

    @GameTest(template = "drift_empty", batch = "alien_social")
    public static void antsComfortFriendsWithoutBefriendingEnemies(GameTestHelper test) {
        if (warmingUp(test,ResidentGameTests::antsComfortFriendsWithoutBefriendingEnemies)) return;
        floor(test);
        // Test social preference during visiting hours, not during a private hobby or rest.
        test.getLevel().setDayTime(10400);
        var pos = new BlockPos(5, 3, 5);
        var home = test.absolutePos(pos);
        test.getLevel().setBlockAndUpdate(home, Civilization.HOOFPRINTS.get().defaultBlockState());
        var carer = spawn(test, "proxima_ant_grower", pos.west(2));
        var friend = spawn(test, "proxima_ant_scout", pos.east(2));
        var stranger = spawn(test, "proxima_fungal_guard", pos.south());
        for (var resident : java.util.List.of(carer, friend, stranger)) resident.restrictTo(home, 8);
        var a = new ResidentMind(carer);
        var b = new ResidentMind(friend);
        var enemy = new ResidentMind(stranger);
        face(carer, friend.position());
        // At the first idle opportunity the closer faction enemy must not be chosen.
        carer.tickCount = 120 - Math.floorMod(carer.getId(), 40);
        visit(carer);
        test.assertTrue(a.social.bond(friend.getUUID()) == 1 && b.social.bond(carer.getUUID()) == 1
                && enemy.social.bond(carer.getUUID()) == 0, "Idle introductions crossed faction boundaries or never ran"
                + " at="+carer.blockPosition()+" friend="+friend.blockPosition()
                + " visible="+carer.hasLineOfSight(friend)+" found="+(test.getLevel().getEntity(friend.getUUID())==friend)
                + " ally="+a.social.bond(friend.getUUID())+" enemy="+enemy.social.bond(carer.getUUID())
                + " state="+carer.getPersistentData());
        for (int i = 0; i < 2; i++) a.social.receipt(b.social, true);
        test.assertTrue(a.social.friend(friend.getUUID()), "No friendship from shared work");
        var attacker = test.spawnWithNoFreeWill(EntityType.HUSK, pos.east(3));
        test.assertTrue(friend.hurt(test.getLevel().damageSources().mobAttack(attacker), 4), "Hit failed");
        test.assertTrue(b.social.bond(attacker.getUUID()) < 0 && a.social.bond(attacker.getUUID()) < 0
                && enemy.social.bond(attacker.getUUID()) == 0, "A bystander learned an unwitnessed event or missed a hit");
        attacker.discard();
        friend.hurtTime = 0;
        friend.setTarget(null);
        int sad = b.social.mood();
        a.social.idle(test.getLevel(), PathfinderMob.class, peer -> peer == friend ? b.social : null);
        test.assertTrue(b.social.mood() == sad, "Conversation cooldown bypassed");
        for (var resident : java.util.List.of(carer, friend)) {
            var book = resident.getPersistentData().getCompound("AstraResidentLessons");
            book.remove("NextTalk");
            var other = resident == carer ? friend : carer;
            book.getCompound("Bonds").getCompound(other.getUUID().toString()).remove("Talked");
        }
        face(carer, friend.position());
        new ResidentMind(carer).social.idle(test.getLevel(), PathfinderMob.class, peer -> peer == friend ? b.social : null);
        test.assertTrue(sad <= -10 && b.social.mood() == sad + 16, "Distressed friend was not comforted");
        friend.kill();
        test.assertTrue(a.social.feeling().equals("悲伤"), "Visible friend's death was forgotten");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "civilization_combat_parity")
    public static void civilizationHumanoidsShareSightAndArmAccordingToTheirRole(GameTestHelper test) {
        floor(test);
        var types = java.util.List.of("lunar_villager", "mercury_solar_clerk", "ice_porter", "venus_resident",
                "proxima_ant_grower", "proxima_fungal_guard", "europa_medusan", "interstellar_banker");
        var threat = test.spawn(EntityType.ZOMBIE, new BlockPos(10, 3, 6));
        threat.setNoAi(true);
        for (int index = 0; index < types.size(); index++) {
            var name = types.get(index);
            var resident = spawn(test, name, new BlockPos(7, 3, index + 2));
            resident.setNoAi(true);
            var mind = ResidentBehavior.of(resident);
            test.assertTrue(mind != null, "No common behavior for " + name);
            test.assertTrue(!resident.getMainHandItem().isEmpty() || !resident.getOffhandItem().isEmpty(),
                    "The adult resident had no equipment: " + name);
            face(resident, threat.position());
            test.assertTrue(NpcCombat.canNotice(resident, threat), "The resident did not see its forward threat: " + name);
            resident.setYHeadRot(resident.getYHeadRot() + 180);
            test.assertTrue(!NpcCombat.canNotice(resident, threat), "The resident saw behind itself: " + name);
            resident.discard();
        }
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "civilization_risk_judgment")
    public static void civiliansJudgeHostileStrengthAndNearbyAllies(GameTestHelper test) {
        if (warmingUp(test,ResidentGameTests::civiliansJudgeHostileStrengthAndNearbyAllies)) return;
        floor(test);
        var post = test.absolutePos(new BlockPos(5, 3, 5));
        var porter = test.spawn(Civilization.PORTER.get(), new BlockPos(5, 3, 5));
        porter.restrictTo(post, 10);
        var foe = test.spawn(EntityType.ZOMBIE, new BlockPos(8, 3, 5));
        foe.setNoAi(true);
        foe.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(12);
        foe.getAttribute(Attributes.MAX_HEALTH).setBaseValue(80);
        foe.setHealth(80);
        face(porter, foe.position());
        for (var slot : EquipmentSlot.values()) {
            if (slot.isArmor()) porter.setItemSlot(slot, ItemStack.EMPTY);
        }
        var mind = porter.residentBehavior();
        test.assertTrue(mind.shouldRetreat(foe, false), "A lone worker failed to recognize a stronger opponent");
        var stranger = spawn(test, "mercury_solar_clerk", new BlockPos(7, 3, 6));
        stranger.restrictTo(post, 10);
        test.assertTrue(mind.shouldRetreat(foe, false), "An unrelated resident counted as combat support");
        var ally = test.spawn(Civilization.ENGINEER.get(), new BlockPos(7, 3, 4));
        ally.restrictTo(post, 10);
        test.assertTrue(!mind.shouldRetreat(foe, false), "A visible, armed ally did not improve the worker's chances"
                + " found="+(test.getLevel().getEntity(ally.getUUID())==ally)
                + " visible="+NpcCombat.canNotice(porter,ally)+" target="+ally.hasLineOfSight(foe)
                + " armed="+ally.getMainHandItem()+" damage="+ally.getAttributeValue(Attributes.ATTACK_DAMAGE));
        ally.setPos(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 3, 5))));
        test.assertTrue(mind.shouldRetreat(foe, false), "An ally behind the worker counted as visible support");
        ally.setPos(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(7, 3, 4))));
        porter.setHealth(4);
        test.assertTrue(mind.shouldRetreat(foe, false), "A badly wounded worker stayed in danger");
        var queen = spawn(test, "proxima_ant_queen", new BlockPos(8, 3, 7));
        queen.setHealth(4);
        test.assertTrue(!ResidentBehavior.of(queen).shouldRetreat(foe, false), "The ant queen lost her role's resolve");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "resident_production")
    public static void localProductionOnDemand(GameTestHelper test) {
        if (warmingUp(test,ResidentGameTests::localProductionOnDemand)) return;
        floor(test);
        var level = test.getLevel();
        level.setDayTime(3000);
        var pos = new BlockPos(5, 3, 5);
        var post = test.absolutePos(pos);
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        level.setBlockAndUpdate(post.west().north(), Blocks.CRAFTING_TABLE.defaultBlockState());
        for (var type : java.util.List.of("venus_resident", "lunar_villager", "pump_engineer", "europa_medusan",
                "proxima_ant_grower", "mercury_solar_clerk")) {
            boolean machine = type.equals("mercury_solar_clerk");
            var a = spawn(test,type,pos.west());
            var b = spawn(test,type,pos.east());
            a.restrictTo(post,8);
            b.restrictTo(post,8);
            var maker = ResidentBehavior.of(a).inventory();
            var buyer = ResidentBehavior.of(b).inventory();
            maker.clearContent();
            buyer.clearContent();
            var one = new ResidentMind(a).social;
            var two = new ResidentMind(b).social;
            for (int i=0;i<3;i++) one.receipt(two,true);
            var raw = new ItemStack(Items.WHEAT, 3);
            if (machine) {
                // Some packs disable unpacking copper blocks, but allow a full grid of copper nuggets.
                raw = level.getRecipeManager().getAllRecipesFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING)
                        .stream().filter(r -> r.getResultItem(level.registryAccess()).is(Items.COPPER_INGOT)
                                && r.getIngredients().size()==9 && r.getIngredients().get(0).getItems().length>0)
                        .map(r -> r.getIngredients().get(0).getItems()[0].copyWithCount(9)).findFirst()
                        .orElse(new ItemStack(Items.COPPER_BLOCK));
            }
            var material=raw.getItem();
            int excess=raw.is(Items.COPPER_BLOCK) ? 8 : 0;
            while (!raw.isEmpty()) test.assertTrue(ResidentBehavior.sponsor(a,raw),"Could not donate "+type);
            face(a,b.position());
            a.tickCount = 120 - Math.floorMod(a.getId(),40);
            visit(a);
            var result = machine ? Items.COPPER_INGOT : Items.BREAD;
            test.assertTrue(buyer.countItem(result)==1 && maker.countItem(result)==excess
                    && maker.countItem(material)==0,
                    "Unbalanced "+type+" "+maker+" "+buyer);
            a.discard();
            b.discard();
        }
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "resident_market")
    public static void barterUsesLocalPocketsAndMechanicalSpares(GameTestHelper test) {
        if (warmingUp(test,ResidentGameTests::barterUsesLocalPocketsAndMechanicalSpares)) return;
        floor(test);
        var level = test.getLevel();
        level.setDayTime(3000);
        var pos = new BlockPos(5, 3, 5);
        var post = test.absolutePos(pos);
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        for (var type : java.util.List.of("venus_resident", "lunar_villager", "pump_engineer", "europa_medusan",
                "proxima_ant_grower", "mercury_solar_clerk")) {
            boolean machine = type.equals("mercury_solar_clerk");
            var a = spawn(test, type, pos.west());
            var b = spawn(test, type, pos.east());
            a.restrictTo(post, 8);
            b.restrictTo(post, 8);
            var giver = ResidentBehavior.of(a).inventory();
            var receiver = ResidentBehavior.of(b).inventory();
            giver.clearContent();
            receiver.clearContent();
            if (machine) {
                giver.setItem(0, new ItemStack(Items.COPPER_INGOT, 3));
                var one = new ResidentMind(a).social;
                var two = new ResidentMind(b).social;
                for (int i = 0; i < 3; i++) one.receipt(two, true);
            } else giver.setItem(0, new ItemStack(Items.BREAD, 3));
            receiver.setItem(0, new ItemStack(Items.CARROT, 4));
            face(a, b.position());
            a.tickCount = 120 - Math.floorMod(a.getId(), 40);
            visit(a);
            var item = machine ? Items.COPPER_INGOT : Items.BREAD;
            test.assertTrue(receiver.countItem(item) == 1 && giver.countItem(item) == 2
                    && giver.countItem(Items.CARROT) == (machine ? 0 : 1)
                    && receiver.countItem(Items.CARROT) == (machine ? 4 : 3),
                    "Invalid personal exchange " + type + " " + giver + " " + receiver);
            a.discard();
            b.discard();
        }
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "resident_night")
    public static void exchangeWatchKeepsPostAndStock(GameTestHelper test) {
        if (warmingUp(test,ResidentGameTests::exchangeWatchKeepsPostAndStock)) return;
        floor(test);
        var level = test.getLevel();
        var guard = spawn(test, "exchange_guard", new BlockPos(4,3,5));
        var trader = spawn(test, "interstellar_trader", new BlockPos(6,3,5));
        var seller = (net.minecraft.world.item.trading.Merchant)trader;
        var stock = seller.getOffers().createTag();
        var before = guard.position();
        level.setDayTime(15000);
        face(guard, trader.position());
        guard.tickCount = 120 - Math.floorMod(guard.getId(), 40);
        visit(guard);
        test.assertTrue(new ResidentMind(guard).social.bond(trader.getUUID()) > 0 && !guard.isSleeping()
                && guard.position().equals(before) && stock.equals(seller.getOffers().createTag()),
                "Night staff moved, slept or used listings as payment");
        level.setDayTime(3000);
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "resident_save")
    public static void alienLessonsArePrivateBoundedAndSurviveSaving(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(5, 3, 6));
        var store = start.east(4);
        for (var id : java.util.List.of("lunar_villager", "ice_porter", "pump_engineer", "mars_city_grower",
                "mercury_solar_clerk", "proxima_grove_tender", "proxima_ant_scout", "proxima_ant_queen",
                "proxima_fungal_guard", "proxima_fungal_king", "europa_medusan", "venus_resident",
                "well_patrol", "silent_priest", "interstellar_banker")) {
            var type = ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.fromNamespaceAndPath(IA.MODID, id));
            var original = (PathfinderMob)type.create(level);
            var copy = (PathfinderMob)type.create(level);
            test.assertTrue(ResidentBehavior.of(original) != null, "No resident mind for " + id);
            var mind = new ResidentMind(original);
            for (int n = 1; n <= 42; n++) mind.route(start, store.south(n), false, 26);
            mind.route(start, store, false, 30);
            mind.injury();
            test.assertTrue(new ResidentMind(copy).stress() == 0, "Shared a personal record: " + id);
            copy.load(original.saveWithoutId(new CompoundTag()));
            var saved = new ResidentMind(copy);
            test.assertTrue(saved.routeCost(start, store) > 0 && saved.stress() == 18
                            && saved.routeCost(start.above(8), store) == 0
                            && copy.getPersistentData().getCompound("AstraResidentLessons").getCompound("Road").size() == 32,
                    "Invalid saved route or scope: " + id);
            saved.route(start, store, true, 8);
            test.assertTrue(saved.routeCost(start, store) <= 0, "Reopened route remained penalized: " + id);
        }
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "resident_reroute", timeoutTicks = 460)
    public static void porterRemembersBlockedBarrelAndTriesItAgain(GameTestHelper t) {
        floor(t);
        var level = t.getLevel();
        var home = t.absolutePos(new BlockPos(6, 3, 6));
        var start = home.south();
        var blocked = start.west(4);
        var alternative = start.east(5);
        level.setBlockAndUpdate(home, Civilization.HOOFPRINTS.get().defaultBlockState());
        level.setBlockAndUpdate(blocked, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(alternative, Blocks.BARREL.defaultBlockState());
        var first = (Container) level.getBlockEntity(blocked);
        var second = (Container) level.getBlockEntity(alternative);
        var worker = t.spawn(Civilization.PORTER.get(), new BlockPos(6, 3, 7));
        worker.restrictTo(home, 12);
        var bag = worker.residentBehavior().inventory();
        var mind = new ResidentMind(worker);
        // Compare choices from the SAME 8-block cell. During the cooldown a free stroll can cross
        // that boundary, making the previous observation legitimately irrelevant to this trip.
        boolean[] awaitingChoice = {false};
        t.onEachTick(() -> {
            if (worker.residentBehavior().busy()) awaitingChoice[0] = false;
            if (awaitingChoice[0] && worker.getNavigation().isInProgress()) worker.getNavigation().stop();
        });
        for (var dir : Direction.Plane.HORIZONTAL)
            for (int i = 0; i < 3; i++) level.setBlockAndUpdate(blocked.relative(dir).above(i), Blocks.BARRIER.defaultBlockState());
        Runnable reset = () -> {
            awaitingChoice[0] = true;
            worker.getNavigation().stop();
            worker.setPos(Vec3.atBottomCenterOf(start));
            worker.setDeltaMovement(Vec3.ZERO);
            worker.setOnGround(true);
            bag.addItem(new ItemStack(Items.DIAMOND));
        };
        t.startSequence().thenIdle(6).thenExecute(reset)
                .thenWaitUntil(() -> t.assertTrue(second.countItem(Items.DIAMOND) == 1 && mind.routeCost(start, blocked) > 0,
                        "Did not record blocked near barrel and reach the alternative, stored=" + second.countItem(Items.DIAMOND)
                                + " worker=" + worker.position() + " start=" + start + " bag=" + bag
                                + " target=" + worker.getTarget() + " ticks=" + worker.tickCount + " hp=" + worker.getHealth()
                                + " district=" + worker.residentBehavior().district(level) + " ground=" + worker.onGround()
                                + " memory=" + worker.getPersistentData().getCompound("AstraResidentLessons")))
                .thenExecute(() -> {
                    for (var dir : Direction.Plane.HORIZONTAL)
                        for (int i = 0; i < 3; i++) level.setBlockAndUpdate(blocked.relative(dir).above(i), Blocks.AIR.defaultBlockState());
                    reset.run();
                })
                .thenWaitUntil(() -> t.assertTrue(second.countItem(Items.DIAMOND) == 2 && first.isEmpty(),
                        "Ignored the previous failed route"))
                .thenExecute(() -> {
                    for (int i = 0; i < second.getContainerSize(); i++) second.setItem(i, new ItemStack(Items.DIRT, 64));
                    reset.run();
                })
                .thenWaitUntil(() -> t.assertTrue(first.countItem(Items.DIAMOND) == 1
                                && bag.countItem(Items.DIAMOND) == 0 && mind.routeCost(start, blocked) < 6,
                        "Did not try the restored route when the other store filled, stored=" + first.countItem(Items.DIAMOND)
                                + " remaining=" + bag.countItem(Items.DIAMOND) + " pos=" + worker.position()
                                + " barrel=" + level.getBlockState(blocked) + " access=" + level.getBlockState(blocked.east())
                                + " floor=" + level.getBlockState(blocked.east().below()) + " goals=" + worker.getPersistentData().getCompound(NpcTask.KEY)
                                + " roads="
                                + worker.getPersistentData().getCompound("AstraResidentLessons").getCompound("Road")))
                .thenSucceed();
    }

    @GameTest(template = "drift_empty", batch = "resident_team", timeoutTicks = 380)
    public static void returningCraftsmanGetsFirstChanceButBusyOneDoesNotBlockRepair(GameTestHelper t) {
        floor(t);
        var level = t.getLevel();
        var site = t.absolutePos(new BlockPos(6, 3, 5));
        var owner = t.spawnWithNoFreeWill(Civilization.PORTER.get(), new BlockPos(6, 3, 6));
        var expert = t.spawnWithNoFreeWill(Civilization.ENGINEER.get(), new BlockPos(7, 3, 6));
        var spare = t.spawnWithNoFreeWill(Civilization.PORTER.get(), new BlockPos(5, 3, 6));
        var people = java.util.List.of(owner, expert, spare);
        // Explicitly drive the real workshop in a fixed order, without random goal-selector races.
        var jobs = people.stream().map(m -> new NpcEmergency(m, () -> java.util.List.of(m.residentBehavior().inventory()))
                .woodworking(w -> people.contains(w) ? ResidentBehavior.of(w).inventory() : null, (l, p) -> null, () -> true)
                .learn(new ResidentMind(m))).toList();
        var contacts = new ResidentMind(owner);
        var wood = expert.residentBehavior().inventory();
        var reserve = spare.residentBehavior().inventory();
        var stairs = Blocks.SPRUCE_STAIRS.defaultBlockState();
        var sequence = t.startSequence();
        for (int round = 0; round < 3; round++) {
            int attempt = round;
            sequence.thenExecute(() -> {
                level.setBlockAndUpdate(site, Blocks.AIR.defaultBlockState());
                NpcEmergency.trackRepair(level, site, stairs);
                for (var m : people) m.residentBehavior().inventory().clearContent();
                wood.addItem(new ItemStack(Items.SPRUCE_PLANKS, 6));
                reserve.addItem(new ItemStack(Items.SPRUCE_PLANKS, 6));
            }).thenIdle(22).thenWaitUntil(() -> {
                // The owner checks eligibility when posting, before either volunteer polls.
                // Position everyone first, including the busy expert who skips the third queue.
                for (int i = 0; i < people.size(); i++) {
                    var worker = people.get(i);
                    worker.setPos(Vec3.atBottomCenterOf(site.south().offset(i == 2 ? -1 : i, 0, 0)));
                    worker.setDeltaMovement(Vec3.ZERO);
                }
                // First task teaches the recipient. Thereafter the novice volunteers FIRST.
                for (int i : attempt == 0 ? new int[]{0, 1} : attempt == 1 ? new int[]{0, 2, 1} : new int[]{0, 2}) {
                    var job = jobs.get(i);
                    boolean ready = i == 0 ? !level.getBlockState(site).is(stairs.getBlock()) : jobs.get(0).isWorking();
                    if (job.isWorking() || ready && job.begin(level, site::equals, site.asLong()))
                        job.advance(level, site::equals);
                }
                t.assertTrue(level.getBlockState(site).is(stairs.getBlock()), "Waiting for repair #" + attempt
                        + " " + people.stream().map(m -> m.getPersistentData().getCompound(NpcTask.KEY).toString()).toList());
            }).thenExecute(() -> {
                boolean fallback = attempt == 2;
                var used = fallback ? reserve : wood;
                var idle = fallback ? wood : reserve;
                String details = " round " + attempt + " expert=" + wood + " spare=" + reserve
                        + " feedback=" + owner.getPersistentData().getCompound("AstraResidentLessons").getCompound("Peer")
                        + " expert target=" + expert.getTarget();
                t.assertTrue(used.countItem(Items.SPRUCE_STAIRS) == 3 && used.countItem(Items.SPRUCE_PLANKS) == 0,
                        "Expected a single batch from the chosen helper," + details);
                t.assertTrue(idle.countItem(Items.SPRUCE_PLANKS) == 6 && idle.countItem(Items.SPRUCE_STAIRS) == 0,
                        "Other helper also crafted," + details);
                t.assertTrue(contacts.colleague((fallback ? spare : expert).getUUID(), "MAKE") < 0,
                        "Missing craft feedback," + details);
            });
        }
        sequence.thenSucceed();
    }

    private static void face(PathfinderMob resident, Vec3 point) {
        var delta = point.subtract(resident.position());
        float yaw = (float) Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90;
        resident.setYRot(yaw);
        resident.setYHeadRot(yaw);
        resident.setXRot(0);
    }

    private static PathfinderMob spawn(GameTestHelper test, String id, BlockPos relative) {
        var type = ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.fromNamespaceAndPath(IA.MODID, id));
        return (PathfinderMob) test.spawn(type, relative);
    }

    private static BlockHitResult hit(BlockPos pos) {
        return new BlockHitResult(Vec3.atCenterOf(pos).add(0, .5, 0), Direction.UP, pos, false);
    }

    // Across a chunk boundary blocks can be readable before the entity lookup is populated.
    /** One manual sensor tick. The real server tick may already have spent the time slice for social visits. */
    static void visit(PathfinderMob mob) {
        cn.minerealms.ImmersiveAstra.storage.NpcLifeMap.startFrame(mob.getServer().getTickCount());
        ResidentBehavior.tick(new net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent(mob));
    }

    static boolean warmingUp(GameTestHelper test, java.util.function.Consumer<GameTestHelper> retry) {
        for (int x : new int[]{1,13}) for (int z : new int[]{1,12}) {
            var at=test.absolutePos(new BlockPos(x,3,z));
            if (test.getTick()>=3 && test.getLevel().isPositionEntityTicking(at)
                    && test.getLevel().getServer().getTickCount()>=12) continue;
            test.assertTrue(test.getTick()<30,"Test settlement not ticking "+at);
            test.runAfterDelay(1,() -> retry.accept(test));
            return true;
        }
        return false;
    }

    private static void floor(GameTestHelper test) {
        for (var pos : BlockPos.betweenClosed(new BlockPos(1, 2, 1), new BlockPos(13, 2, 12)))
            test.setBlock(pos, Blocks.STONE);
    }

    @GameTest(template = "drift_empty", batch = "alien_loot_return", timeoutTicks = 340)
    public static void martianReturnsGemsToItsLocalBarrelAfterLeavingThePost(GameTestHelper test) {
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 5)).atY(162);
        for (var pos : BlockPos.betweenClosed(post.offset(-7, -1, -2), post.offset(8, -1, 2)))
            level.setBlockAndUpdate(pos, Blocks.STONE_BRICKS.defaultBlockState());
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var store = post.west(6);
        level.setBlockAndUpdate(store, Blocks.BARREL.defaultBlockState());
        var box = (Container) level.getBlockEntity(store);
        var worker = test.spawn(Civilization.PORTER.get(), new BlockPos(5, 3, 5));
        worker.setPos(Vec3.atBottomCenterOf(post.east()));
        worker.restrictTo(post, 16);
        var drop = new ItemEntity(level, post.getX() + 6.5, post.getY() + .1, post.getZ() + .5,
                new ItemStack(Items.DIAMOND, 6));
        drop.setDeltaMovement(Vec3.ZERO);
        drop.setDefaultPickUpDelay();
        level.addFreshEntity(drop);
        test.succeedWhen(() -> test.assertTrue(drop.isRemoved() && box.countItem(Items.DIAMOND) == 6
                        && worker.residentBehavior().inventory().countItem(Items.DIAMOND) == 0,
                "Resident did not deliver: drop=" + drop.isAlive() + " worker=" + worker.position()
                        + " stored=" + box.countItem(Items.DIAMOND)));
    }

    @GameTest(template = "drift_empty", batch = "alien_selective_loot", timeoutTicks = 230)
    public static void venusResidentSeeksARecognizedRelicAndIgnoresDirt(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 5));
        var resident = test.spawn(VenusContent.RESIDENT.get(), new BlockPos(6, 3, 5));
        resident.restrictTo(post, 12);
        var relic = new ItemEntity(level, post.getX() + 5.5, post.getY() + .2, post.getZ() + .5,
                new ItemStack(BioResources.CRYSTAL.get()));
        var junk = new ItemEntity(level, post.getX() + 1.5, post.getY() + .2, post.getZ() + 1.5, new ItemStack(Items.DIRT));
        for (var drop : java.util.List.of(relic, junk)) {
            drop.setDeltaMovement(Vec3.ZERO);
            drop.setNoPickUpDelay();
            level.addFreshEntity(drop);
        }
        test.succeedWhen(() -> {
            test.assertTrue(relic.isRemoved() && resident.getInventory().countItem(BioResources.CRYSTAL.get()) == 1,
                    "The Venus resident did not approach and take the modded collectible");
            test.assertTrue(junk.isAlive() && resident.getInventory().countItem(Items.DIRT) == 0,
                    "The Venus resident collected ground clutter");
        });
    }

}
