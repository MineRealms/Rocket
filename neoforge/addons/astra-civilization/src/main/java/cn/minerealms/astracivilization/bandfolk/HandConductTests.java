package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcLoot;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class HandConductTests {
    private static long previousCombatTime;
    private static boolean previousAutonomy;

    @BeforeBatch(batch = "bandfolk_hand_combat_door")
    public static void prepareDoorCombat(net.minecraft.server.level.ServerLevel level) {
        previousCombatTime = level.getDayTime();
        previousAutonomy = BandConfig.get().legacyVillageAutonomy;
        BandConfig.get().legacyVillageAutonomy = true;
        level.setDayTime(3000);
    }

    @AfterBatch(batch = "bandfolk_hand_combat_door")
    public static void finishDoorCombat(net.minecraft.server.level.ServerLevel level) {
        level.setDayTime(previousCombatTime);
        BandConfig.get().legacyVillageAutonomy = previousAutonomy;
    }

    @BeforeBatch(batch = "bandfolk_outside_equipment")
    public static void prepareOutsideEquipment(net.minecraft.server.level.ServerLevel level) {
        prepareDoorCombat(level);
    }

    @AfterBatch(batch = "bandfolk_outside_equipment")
    public static void finishOutsideEquipment(net.minecraft.server.level.ServerLevel level) {
        finishDoorCombat(level);
    }

    @BeforeBatch(batch = "bandfolk_legacy_equipment")
    public static void prepareEquipmentCombat(net.minecraft.server.level.ServerLevel level) {
        prepareDoorCombat(level);
    }

    @AfterBatch(batch = "bandfolk_legacy_equipment")
    public static void finishEquipmentCombat(net.minecraft.server.level.ServerLevel level) {
        finishDoorCombat(level);
    }

    private static void faceEnemy(HandEntity hand, net.minecraft.world.entity.LivingEntity enemy) {
        hand.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, enemy.getEyePosition());
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_legacy_barrel")
    public static void handOpensAndClosesBarrelWhenStoringSupplies(GameTestHelper test) {
        var pos = new BlockPos(5, 2, 5);
        test.setBlock(pos.below(), Blocks.STONE);
        test.setBlock(pos.west().below(), Blocks.STONE);
        test.setBlock(pos, Blocks.BARREL);
        var barrel = (BarrelBlockEntity) test.getBlockEntity(pos);
        var hand = (HandEntity) test.spawnWithNoFreeWill(EntityType.VILLAGER, pos.west());
        hand.valuables.setItem(0, new ItemStack(Items.EMERALD, 3));
        var level = test.getLevel();
        var worldPos = test.absolutePos(pos);
        test.assertTrue(hand.jobs.storeSupplies(level, hand, null, false)
                        && barrel.getItem(0).getCount() == 3
                        && level.getBlockState(worldPos).getValue(BarrelBlock.OPEN),
                "The hand did not open the barrel when putting away its emeralds");
        test.runAfterDelay(19, () -> {
            test.assertTrue(!level.getBlockState(worldPos).getValue(BarrelBlock.OPEN),
                    "The hand left the barrel open after depositing the emeralds");
            test.succeed();
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_resident_self_defense", timeoutTicks = 100)
    public static void onlyTheStruckResidentDefendsAgainstAHiredAttacker(GameTestHelper test) {
        var level = test.getLevel();
        var victimPosition = new BlockPos(5, 95, 5);
        for (BlockPos pos : BlockPos.betweenClosed(victimPosition.offset(-2, -1, -3), victimPosition.offset(2, -1, 3))) {
            test.setBlock(pos, Blocks.STONE);
            test.setBlock(pos.above(), Blocks.AIR);
            test.setBlock(pos.above(2), Blocks.AIR);
        }
        var victim = (HandEntity) test.spawn(EntityType.VILLAGER, victimPosition);
        var witness = (HandEntity) test.spawn(EntityType.VILLAGER, victimPosition.north());
        var hire = (HandEntity) test.spawnWithNoFreeWill(EntityType.VILLAGER, victimPosition.south());
        recruitWarden(test, hire);
        victim.setProfession(BandData.Profession.WARDEN);
        witness.setProfession(BandData.Profession.WARDEN);
        var village = new net.minecraft.world.level.ChunkPos(victim.blockPosition()).toLong();
        var chunks = new java.util.HashSet<Long>();
        chunks.add(village);
        chunks.add(new net.minecraft.world.level.ChunkPos(witness.blockPosition()).toLong());
        chunks.add(new net.minecraft.world.level.ChunkPos(hire.blockPosition()).toLong());
        VillageTerritories.get(level).register(village, chunks);
        victim.setHomeVillage(village);
        witness.setHomeVillage(village);
        test.assertTrue(witness.hasLineOfSight(hire) && victim.hurt(level.damageSources().mobAttack(hire), 1),
                "The resident or witness did not perceive the hired attack");
        // Continue checking the bystander for the full observation window even after the first hit.
        for (int tick = 1; tick <= 55; tick++) {
            test.runAfterDelay(tick, () -> test.assertTrue(witness.getTarget() == null,
                    "A nearby resident joined a fight it was not involved in"));
        }
        // A successful counterattack can finish before tick 55. Observe the hit while the target is alive.
        test.startSequence().thenWaitUntil(() -> {
            test.assertTrue(victim.getTarget() == hire && hire.getHealth() < hire.getMaxHealth(),
                    "The struck resident did not defend itself");
        }).thenWaitUntil(() -> test.assertTrue(test.getTick() >= 55, "Waiting for bystander observation"))
                .thenExecute(() -> test.assertTrue(witness.getTarget() == null,
                "A nearby resident joined a fight it was not involved in")).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_shared_lock", timeoutTicks = 260)
    public static void bothHandsStopTrackingAnOpponentAfterLosingSight(GameTestHelper test) {
        var firstLane = new BlockPos(4, 45, 5);
        var secondLane = firstLane.east(5);
        var resident = hallwayHand(test, firstLane);
        var hired = hallwayHand(test, secondLane);
        var crew = recruitWarden(test, hired);
        resident.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        hired.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        var first = test.spawnWithNoFreeWill(EntityType.HUSK, firstLane.south(5));
        var second = test.spawnWithNoFreeWill(EntityType.HUSK, secondLane.south(5));
        directAttack(test, crew, hired, second);

        test.runAfterDelay(60, () -> {
            test.assertTrue(resident.getTarget() == first && hired.getTarget() == second, "The initial targets were not acquired");
            var closer = test.spawnWithNoFreeWill(EntityType.HUSK, firstLane.south(2));
            var closerToHire = test.spawnWithNoFreeWill(EntityType.HUSK, secondLane.south(1));
            // The resident must still be fighting it, on this side of the wall, when the switch is checked.
            closer.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
            closer.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400);
            closer.setHealth(400);
            resident.hurt(test.getLevel().damageSources().mobAttack(closer), 1);
            hired.hurt(test.getLevel().damageSources().mobAttack(closerToHire), 1);
            test.runAfterDelay(35, () -> {
                test.assertTrue(resident.getTarget() == first && hired.getTarget() == second,
                        "A closer attacker replaced an opponent that was still visible");
                for (var lane : new BlockPos[]{firstLane, secondLane}) {
                    for (int y = 0; y <= 2; y++) test.setBlock(lane.south(3).above(y), Blocks.STONE);
                }
                test.runAfterDelay(13, () -> test.assertTrue(resident.getTarget() == first && hired.getTarget() == second,
                        "A hand immediately switched targets after losing sight"));
                test.runAfterDelay(60, () -> test.succeedWhen(() -> test.assertTrue(
                        resident.getTarget() == closer && hired.getTarget() != second,
                        "A hand held onto an opponent after losing sight. Resident " + resident.getTarget() + ", hired "
                                + hired.getTarget() + ", closer " + closer)));
            });
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_shared_sorting", timeoutTicks = 380)
    public static void bothHandsFetchLootAndStoreSpareGearAndValuables(GameTestHelper test) {
        var firstLane = new BlockPos(4, 45, 5);
        var secondLane = firstLane.east(5);
        var resident = hallwayHand(test, firstLane);
        var hired = hallwayHand(test, secondLane);
        var team = recruitWarden(test, hired);
        team.strongbox = net.minecraft.core.GlobalPos.of(test.getLevel().dimension(), test.absolutePos(secondLane.north(2)));
        var lockedPos = firstLane.south(4);
        test.setBlock(lockedPos, Blocks.CHEST);
        var lockedChest = (net.minecraft.world.level.block.entity.ChestBlockEntity)test.getBlockEntity(lockedPos);
        var lockedData = lockedChest.saveWithoutMetadata(NeoCivilCompat.REGISTRIES);
        lockedData.putString("Lock", "Private");
        lockedChest.loadWithComponents(lockedData, NeoCivilCompat.REGISTRIES);
        for (var lane : new BlockPos[]{firstLane, secondLane}) {
            test.setBlock(lane.north(2), Blocks.CHEST);
            Vec3 loot = Vec3.atBottomCenterOf(test.absolutePos(lane.south(3)));
            for (var stack : new ItemStack[]{new ItemStack(Items.IRON_SWORD), new ItemStack(Items.GOLD_INGOT, 3),
                    new ItemStack(Items.EMERALD, 4), new ItemStack(Items.ENCHANTED_BOOK)}) {
                var drop = new ItemEntity(test.getLevel(), loot.x, loot.y, loot.z, stack);
                drop.setDeltaMovement(Vec3.ZERO);
                drop.setNoPickUpDelay();
                test.getLevel().addFreshEntity(drop);
            }
        }
        for (var hand : new HandEntity[]{resident, hired})
            hand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        test.succeedWhen(() -> {
            for (var lane : new BlockPos[]{firstLane, secondLane}) {
                var chest = (net.minecraft.world.Container)test.getBlockEntity(lane.north(2));
                test.assertTrue(chest.countItem(Items.EMERALD) == 4 && chest.countItem(Items.GOLD_INGOT) == 3
                        && chest.countItem(Items.ENCHANTED_BOOK) == 1 && chest.countItem(Items.IRON_SWORD) == 1,
                        "A hand did not move its loot from the floor into its own nearby chest");
            }
            test.assertTrue(resident.getMainHandItem().is(Items.DIAMOND_SWORD) && hired.getMainHandItem().is(Items.DIAMOND_SWORD),
                    "A hand put away the weapon it was using");
            test.assertTrue(lockedChest.isEmpty(), "The resident bypassed a locked chest");
        });
    }

    private static HandEntity hallwayHand(GameTestHelper test, BlockPos center) {
        for (int z = -3; z <= 6; z++) {
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 3; y++) {
                    boolean wall = x != 0 || z == -3 || z == 6 || y == -1 || y == 3;
                    test.setBlock(center.offset(x, y, z), wall ? Blocks.STONE : Blocks.AIR);
                }
            }
        }
        var hand = (HandEntity)test.spawn(EntityType.VILLAGER, center);
        hand.setAge(0);
        hand.setProfession(BandData.Profession.WARDEN);
        return hand;
    }

    private static BandData.Band recruitWarden(GameTestHelper test, HandEntity hand) {
        var data = BandData.get(test.getLevel());
        var team = new BandData.Band(UUID.randomUUID());
        var member = new BandData.Member("Warden", BandData.Profession.WARDEN, BandData.TradeTheme.GEAR);
        data.add(team);
        data.addHand(team, hand.getUUID(), member);
        hand.syncBand(team, member);
        return team;
    }

    private static void directAttack(GameTestHelper test, BandData.Band band, HandEntity hand,
                                     net.minecraft.world.entity.LivingEntity target) {
        band.order = BandData.Order.FOLLOW;
        band.followCombat = true;
        hand.syncBand(band, band.hands.get(hand.getUUID()));
        var owner = new FakePlayer(test.getLevel(), new GameProfile(band.commander, "FollowTestCaptain"));
        owner.setPos(hand.position());
        test.assertTrue(target.hurt(test.getLevel().damageSources().playerAttack(owner), 1),
                "Test captain could not mark the target by attacking it");
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_hand_combat_door", timeoutTicks = 180)
    public static void handsOpenWoodenDoorsWhilePursuingZombies(GameTestHelper test) {
        var level = test.getLevel();
        var data = BandData.get(level);
        var band = new BandData.Band(UUID.randomUUID());
        band.order = BandData.Order.STAY;
        data.add(band);
        var room = new BlockPos(5, 45, 6);
        for (int offset : new int[]{0, 4}) {
            var door = room.east(offset);
            for (int x = -1; x <= 1; x++) {
                for (int z = -4; z <= 4; z++) {
                    test.setBlock(door.offset(x, -1, z), Blocks.STONE);
                    for (int y = 0; y <= 2; y++)
                        test.setBlock(door.offset(x, y, z), x != 0 || Math.abs(z) == 4 ? Blocks.STONE : Blocks.AIR);
                }
            }
            var state = Blocks.OAK_DOOR.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.DoorBlock.FACING, net.minecraft.core.Direction.NORTH)
                    .setValue(net.minecraft.world.level.block.DoorBlock.OPEN, true);
            test.setBlock(door, state);
            test.setBlock(door.above(), state.setValue(net.minecraft.world.level.block.DoorBlock.HALF,
                    net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        }
        var resident = (HandEntity)test.spawn(EntityType.VILLAGER, room.north(2));
        resident.setHomeVillage(0L);
        resident.setProfession(BandData.Profession.WARDEN);
        var hired = (HandEntity)test.spawn(EntityType.VILLAGER, room.east(4).north(2));
        var member = new BandData.Member("Door guard", BandData.Profession.WARDEN, BandData.TradeTheme.GEAR);
        data.addHand(band, hired.getUUID(), member);
        hired.syncBand(band, member);
        var first = test.spawnWithNoFreeWill(EntityType.HUSK, room.south(3));
        var second = test.spawnWithNoFreeWill(EntityType.HUSK, room.east(4).south(3));
        faceEnemy(resident, first);
        faceEnemy(hired, second);
        directAttack(test, band, hired, second);
        float healthAfterCommand = second.getHealth();
        test.startSequence().thenWaitUntil(() -> test.assertTrue(resident.getTarget() == first && hired.getTarget() == second,
                "Both guards must first see and acquire their respective targets")).thenExecute(() -> {
            for (var door : new BlockPos[]{room, room.east(4)}) {
                for (var half : new BlockPos[]{door, door.above()}) {
                    test.setBlock(half, test.getBlockState(half).setValue(net.minecraft.world.level.block.DoorBlock.OPEN, false));
                }
            }
            test.assertTrue(!resident.hasLineOfSight(first) && !hired.hasLineOfSight(second), "The doors did not block both guards");
        }).thenWaitUntil(() -> {
            test.assertTrue(first.getHealth() < first.getMaxHealth(), "The resident could not get through a wooden door");
            test.assertTrue(second.getHealth() < healthAfterCommand, "The hired guard could not get through a wooden door");
            test.assertBlockPresent(Blocks.OAK_DOOR, room);
            test.assertBlockPresent(Blocks.OAK_DOOR, room.east(4));
        }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_night", timeoutTicks = 165)
    public static void unhiredVillagerSleepsInsteadOfHuntingAtNight(GameTestHelper test) {
        var level = test.getLevel();
        for (int x = 3; x <= 8; x++) {
            for (int z = 4; z <= 8; z++) {
                test.setBlock(x, 8, z, Blocks.STONE);
                for (int y = 9; y <= 11; y++) {
                    test.setBlock(x, y, z, x == 3 || x == 8 || z == 4 || z == 8 ? Blocks.STONE : Blocks.AIR);
                }
                test.setBlock(x, 12, z, Blocks.STONE);
            }
        }
        var head = new BlockPos(5, 9, 6);
        var bed = Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING, net.minecraft.core.Direction.SOUTH);
        test.setBlock(head.north(), bed.setValue(net.minecraft.world.level.block.BedBlock.PART,
                net.minecraft.world.level.block.state.properties.BedPart.FOOT));
        test.setBlock(head, bed.setValue(net.minecraft.world.level.block.BedBlock.PART,
                net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        var resident = (HandEntity)test.spawn(EntityType.VILLAGER, new BlockPos(6, 9, 6));
        resident.setProfession(BandData.Profession.WARDEN);
        resident.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME,
                net.minecraft.core.GlobalPos.of(level.dimension(), test.absolutePos(head)));
        test.setBlock(9, 8, 6, Blocks.STONE);
        test.setBlock(9, 9, 6, Blocks.AIR);
        test.setBlock(9, 10, 6, Blocks.AIR);
        var husk = test.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(9, 9, 6));
        long before = level.getDayTime();
        level.setDayTime(14000);
        test.runAfterDelay(145, () -> level.setDayTime(before));
        test.succeedWhen(() -> {
            test.assertTrue(resident.isSleeping() && resident.getTarget() == null && husk.getHealth() == husk.getMaxHealth(),
                    "An unhired warden hunted a nearby monster instead of sleeping indoors");
            level.setDayTime(before);
        });
    }
    @GameTest(template="hand_meadow")
    public static void legacyHandLoadsAsTheSameVillagerCrewMember(GameTestHelper test) {
        var level=test.getLevel();
        var worker = (HandEntity)EntityType.VILLAGER.create(level);
        var crew = new BandData.Band(UUID.randomUUID());
        var record = new BandData.Member("Legacy Guard", BandData.Profession.WARDEN, BandData.TradeTheme.GEAR);
        var data = BandData.get(level);
        data.add(crew);
        data.addHand(crew, worker.getUUID(), record);
        worker.syncBand(crew, record);
        worker.setHealth(29);
        worker.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));

        var old = worker.saveWithoutId(new CompoundTag());
        old.merge(old.getCompound("Bandfolk"));
        old.remove("Bandfolk");
        old.putString("id", "bandfolk:hand");
        old.remove("VillagerData");
        var loaded = EntityType.create(old, level).orElse(null);
        test.assertTrue(loaded instanceof HandEntity && loaded.getType() == EntityType.VILLAGER, "Old hand did not load as a villager");
        var villager = (HandEntity)loaded;
        test.assertTrue(villager.getUUID().equals(worker.getUUID()) && data.forHand(villager.getUUID()) == crew,
                "Migrated villager lost its UUID or crew membership");
        test.assertTrue(crew.commander.equals(villager.commander()) && villager.profession() == BandData.Profession.WARDEN
                && villager.getHealth() == 29 && villager.getMainHandItem().is(Items.IRON_SWORD),
                "Migrated villager lost its role, health or equipment");
        var resaved = new CompoundTag();
        test.assertTrue(villager.save(resaved) && resaved.getString("id").equals("minecraft:villager"),
                "Migrated villager did not save under the vanilla entity ID");
        test.succeed();
    }

    @GameTest(template="hand_meadow", batch = "bandfolk_dismissal")
    public static void dismissalEndsCombatAndDropsGearOnce(GameTestHelper test) {
        var level=test.getLevel();
        var start = new BlockPos(6, 85, 4);
        var guard = hallwayHand(test, start);
        float originalMaxHealth = guard.getMaxHealth();
        var owner=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"DismissOwner"));
        owner.setPos(guard.getX(),guard.getY(),guard.getZ());
        owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Bandfolk.LEDGER.get()));
        var team=new BandData.Band(owner.getUUID());
        var member=new BandData.Member("Guard",BandData.Profession.WARDEN,BandData.TradeTheme.GEAR);
        var data=BandData.get(level); data.add(team); data.addHand(team,guard.getUUID(),member);
        guard.syncBand(team,member);
        test.assertTrue(guard.getMaxHealth() > originalMaxHealth, "Hiring did not apply the guard's stats");
        var attacker=test.spawnWithNoFreeWill(EntityType.HUSK,start.south());
        guard.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));
        guard.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Items.IRON_CHESTPLATE));
        guard.hurt(level.damageSources().mobAttack(attacker),2);
        guard.brain.tick();
        test.assertTrue(guard.getTarget()==attacker,"guard must have a live combat target before dismissal");
        test.assertTrue(BandService.action(owner,"dismiss",guard.getUUID(),""),"commander dismissal failed");
        test.assertTrue(guard.commander()==null,"dismissal retained commander");
        test.assertTrue(guard.getTarget()==null,"dismissal retained combat target");
        test.assertTrue(guard.getMaxHealth() == originalMaxHealth, "Dismissal did not restore the villager's stats");
        test.assertTrue(guard.getMainHandItem().isEmpty() && guard.getItemBySlot(EquipmentSlot.CHEST).isEmpty(),"dismissal retained equipment");
        guard.syncBand(null,null);
        var drops=level.getEntitiesOfClass(ItemEntity.class,guard.getBoundingBox().inflate(2));
        for(var item:new net.minecraft.world.item.Item[]{Items.IRON_SWORD,Items.IRON_CHESTPLATE}) {
            test.assertTrue(drops.stream().filter(e->e.getItem().is(item)).mapToInt(e->e.getItem().getCount()).sum()==1,
                    "dismissal must return each equipped item exactly once");
        }
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_thief_defense", timeoutTicks = 180)
    public static void awakeResidentAndWaitingGuardInterceptAThiefAtNight(GameTestHelper test) {
        var thiefType = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("astrathief", "thief")).orElse(null);
        if (thiefType == null) {
            test.succeed();
            return;
        }
        var level = test.getLevel();
        var firstLane = new BlockPos(4, 96, 5);
        var secondLane = firstLane.east(4);
        var resident = hallwayHand(test, firstLane);
        resident.setProfession(BandData.Profession.FARMHAND);
        var guard = hallwayHand(test, secondLane);
        recruitWarden(test, guard).order = BandData.Order.STAY;
        for (var hand : new HandEntity[] {resident, guard}) {
            hand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        }
        var first = (Mob) thiefType.create(level);
        var second = (Mob) thiefType.create(level);
        first.moveTo(test.absolutePos(firstLane.south(5)), 0, 0);
        second.moveTo(test.absolutePos(secondLane.south(5)), 0, 0);
        for (var thief : new Mob[] {first, second}) {
            thief.setNoAi(true);
            thief.setPersistenceRequired();
            thief.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
            test.assertTrue(level.addFreshEntity(thief) && thief.getTarget() == null,
                    "The thief fixture could not be spawned without an attack target");
        }
        long previousTime = level.getDayTime();
        level.setDayTime(14000);
        test.runAfterDelay(172, () -> level.setDayTime(previousTime));
        test.startSequence().thenIdle(25).thenExecute(() -> {
            test.assertTrue(first.getHealth() == first.getMaxHealth() && second.getHealth() == second.getMaxHealth(),
                    "An awake resident or waiting guard detected a quiet thief from five blocks away");
            first.setPos(resident.position().add(0, 0, 1.25));
            second.setPos(guard.position().add(0, 0, 1.25));
        }).thenWaitUntil(() -> {
            test.assertTrue(level.isNight() && first.getHealth() < first.getMaxHealth()
                            && second.getHealth() < second.getMaxHealth(),
                    "An awake resident or waiting guard did not defend itself against a nearby thief");
        }).thenExecute(() -> level.setDayTime(previousTime)).thenSucceed();
    }

    @GameTest(template="hand_meadow", batch="bandfolk_work_and_standby_combat", timeoutTicks=140)
    public static void workingAndWaitingHandsDefendTheirPositions(GameTestHelper test) {
        var level = test.getLevel();
        var start = new BlockPos(4, 45, 5);
        var work = start.east(5);
        var owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "StandbyCaptain"));
        var guard = hallwayHand(test, start);
        var farmer = hallwayHand(test, work);
        owner.setPos(guard.position());
        var skeleton = test.spawnWithNoFreeWill(EntityType.SKELETON, start.south(4));
        var rebel = test.spawnWithNoFreeWill(Bandfolk.REBEL.get(), work.south(4));
        skeleton.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        rebel.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        var crew = new BandData.Band(owner.getUUID());
        crew.order = BandData.Order.STAY;
        var data = BandData.get(level);
        data.add(crew);
        var guardRecord = new BandData.Member("Guard", BandData.Profession.WARDEN, BandData.TradeTheme.GEAR);
        var farmerRecord = new BandData.Member("Farmer", BandData.Profession.FARMHAND, BandData.TradeTheme.FIELD);
        farmerRecord.personalOrder = BandData.Order.WORK;
        data.addHand(crew, guard.getUUID(), guardRecord);
        data.addHand(crew, farmer.getUUID(), farmerRecord);
        guard.syncBand(crew, guardRecord);
        farmer.syncBand(crew, farmerRecord);
        test.assertTrue(!BandService.quickFollowCombat(owner, guard.getId()), "A team without followers could start combat");
        var follower = new BandData.Member("Follower", BandData.Profession.FARMHAND, BandData.TradeTheme.FIELD);
        follower.personalOrder = BandData.Order.FOLLOW;
        data.addHand(crew, UUID.randomUUID(), follower);
        test.assertTrue(BandService.quickFollowCombat(owner, guard.getId()), "A team with a follower could not start combat");
        test.assertTrue(skeleton.hurt(level.damageSources().playerAttack(owner), 1), "The captain could not hit the skeleton");
        test.assertTrue(rebel.hurt(level.damageSources().playerAttack(owner), 1), "The captain could not hit the rebel");
        float skeletonHealth = skeleton.getHealth();
        float rebelHealth = rebel.getHealth();
        var guardPosition = guard.position();
        var farmerPosition = farmer.position();
        test.runAfterDelay(45, () -> {
            test.assertTrue(guard.getTarget() == null && farmer.getTarget() == null
                            && skeleton.getHealth() == skeletonHealth && rebel.getHealth() == rebelHealth,
                    "The guard or farmer chased a target while waiting or working");
            skeleton.setPos(guardPosition.add(0, 0, 1));
            rebel.setPos(farmerPosition.add(0, 0, 1));
            test.succeedWhen(() -> {
                test.assertTrue(skeleton.getHealth() < skeletonHealth && rebel.getHealth() < rebelHealth,
                        "The guard or farmer did not defend against a nearby hostile");
                test.assertTrue(guard.position().distanceToSqr(guardPosition) < 0.5
                                && farmer.position().distanceToSqr(farmerPosition) < 0.5,
                        "Local defense took the guard or farmer away from their position");
            });
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_crew_defense", timeoutTicks = 140)
    public static void hiredFarmhandDefendsAnotherTeamMember(GameTestHelper test) {
        var level = test.getLevel();
        var start = new BlockPos(4, 45, 5);
        var farmer = hallwayHand(test, start);
        var teammate = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "CrewTeammate"));
        teammate.setPos(test.absoluteVec(Vec3.atBottomCenterOf(start.south(4))));
        var data = BandData.get(level);
        var crew = new BandData.Band(UUID.randomUUID());
        crew.playerMembers.add(teammate.getUUID());
        crew.order = BandData.Order.STAY;
        var member = new BandData.Member("Farmer", BandData.Profession.FARMHAND, BandData.TradeTheme.FIELD);
        data.add(crew);
        data.addHand(crew, farmer.getUUID(), member);
        farmer.syncBand(crew, member);
        farmer.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        var enemy = test.spawnWithNoFreeWill(EntityType.SKELETON, start.south(1));
        enemy.setTarget(teammate);
        test.succeedWhen(() -> test.assertTrue(enemy.getHealth() < enemy.getMaxHealth(),
                "The hired farmhand ignored a skeleton attacking its teammate"));
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_legacy_equipment", timeoutTicks = 100)
    public static void residentPicksUpArmorAndFightsARebel(GameTestHelper test) {
        var level = test.getLevel();
        var resident = (HandEntity)test.spawn(EntityType.VILLAGER, new BlockPos(6, 2, 4));
        resident.setHomeVillage(0L);
        var rebel = test.spawn(Bandfolk.REBEL.get(), new BlockPos(8, 2, 4));
        HandRecoveryTests.prepareUnarmedResident(resident);
        resident.setProfession(BandData.Profession.WARDEN);
        faceEnemy(resident, rebel);
        rebel.setTarget(resident);
        var armor = new ItemEntity(level, resident.getX(), resident.getY(), resident.getZ(), new ItemStack(Items.IRON_CHESTPLATE));
        var sword = new ItemEntity(level, resident.getX(), resident.getY(), resident.getZ(), new ItemStack(Items.IRON_SWORD));
        level.addFreshEntity(armor);
        level.addFreshEntity(sword);
        test.succeedWhen(() -> {
            test.assertTrue(resident.commander() == null
                    && resident.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE)
                    && resident.getMainHandItem().is(Items.IRON_SWORD) && !armor.isAlive() && !sword.isAlive(),
                    "The unhired hand did not collect and equip the gear: " + resident.getMainHandItem()
                            + ", " + resident.getItemBySlot(EquipmentSlot.CHEST) + ", drops=" + armor.isAlive() + "/" + sword.isAlive());
            test.assertTrue(rebel.getTarget() == resident && resident.getTarget() == rebel
                    && rebel.getHealth() < rebel.getMaxHealth(), "The resident and rebel did not engage each other");
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_outside_equipment", timeoutTicks = 80)
    public static void villagersEquipOutsideVillagesAndOnlyUnhiredCiviliansRetreat(GameTestHelper test) {
        var level = test.getLevel();
        // Keep the escape lane independent of the surrounding test world.
        for (int x = 1; x <= 10; x++) {
            for (int z = 3; z <= 5; z++) {
                test.setBlock(x, 1, z, Blocks.STONE);
                test.setBlock(x, 2, z, Blocks.AIR);
                test.setBlock(x, 3, z, Blocks.AIR);
            }
        }
        var civilian = (HandEntity)test.spawn(EntityType.VILLAGER, new BlockPos(5, 2, 4));
        var warden = (HandEntity)test.spawn(EntityType.VILLAGER, new BlockPos(9, 2, 5));
        var hired = (HandEntity)test.spawn(EntityType.VILLAGER, new BlockPos(9, 2, 3));
        var husk = test.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(8, 2, 4));
        husk.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        // It has to outlive the two fighters until the civilian has equipped both items and got away.
        husk.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(400);
        husk.setHealth(400);
        HandRecoveryTests.prepareUnarmedResident(civilian);
        civilian.setHealth(3);
        warden.setHomeVillage(0);
        warden.setProfession(BandData.Profession.WARDEN);
        warden.setHealth(3);
        var crew = new BandData.Band(UUID.randomUUID());
        crew.order = BandData.Order.STAY;
        var member = new BandData.Member("Field Hand", BandData.Profession.FARMHAND, BandData.TradeTheme.FIELD);
        var data = BandData.get(level);
        data.add(crew);
        data.addHand(crew, hired.getUUID(), member);
        hired.syncBand(crew, member);
        hired.setHealth(3);
        faceEnemy(civilian, husk);
        faceEnemy(warden, husk);
        faceEnemy(hired, husk);
        for (var gear : new ItemStack[]{new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_CHESTPLATE)}) {
            var drop = new ItemEntity(level, civilian.getX(), civilian.getY(), civilian.getZ(), gear);
            level.addFreshEntity(drop);
        }
        double originalDistance = civilian.distanceToSqr(husk);
        test.succeedWhen(() -> {
            test.assertTrue(civilian.homeVillage() == null && civilian.getMainHandItem().is(Items.IRON_SWORD)
                    && civilian.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE),
                    "The outside villager did not equip both items or was promoted to a village resident");
            test.assertTrue(civilian.getTarget() == null && civilian.distanceToSqr(husk) > originalDistance + 4,
                    "The wounded civilian did not move away from the threat");
            test.assertTrue(warden.getTarget() == husk && !warden.brain.shouldRetreat(husk, false),
                    "An unhired wounded guard abandoned the fight: " + warden + " health=" + warden.getHealth()
                            + " alive=" + warden.isAlive() + " target=" + warden.getTarget() + " running=" + warden.getBrain().getRunningBehaviors());
            test.assertTrue(hired.getTarget() == husk && husk.getHealth() < husk.getMaxHealth(),
                    "A wounded hired farmer stopped fighting");
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_supplies", timeoutTicks = 300)
    public static void villagerCollectsPlayerGearAndKeepsGemsAcrossReload(GameTestHelper test) {
        for (int x = 3; x <= 10; x++) {
            for (int z = 3; z <= 5; z++) test.setBlock(x, 8, z, Blocks.STONE);
        }
        var level = test.getLevel();
        var villager = (HandEntity)test.spawn(EntityType.VILLAGER, new BlockPos(4, 9, 4));
        HandRecoveryTests.prepareUnarmedResident(villager);
        var thrower = test.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(10, 9, 5));
        thrower.setCanPickUpLoot(false);
        // Otherwise it tidies up its own litter before the villager arrives.
        thrower.setNoAi(true);
        var center = test.absoluteVec(new net.minecraft.world.phys.Vec3(8.5, 9, 4.5));
        var items = new ItemStack[]{new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_CHESTPLATE),
                new ItemStack(Items.DIAMOND, 3), new ItemStack(Items.ENCHANTED_BOOK), new ItemStack(Items.EMERALD, 4)};
        for (var stack : items) {
            var item = new ItemEntity(level, center.x, center.y, center.z, stack);
            item.setThrower(thrower);
            level.addFreshEntity(item);
        }
        var reserved = new ItemEntity(level, center.x, center.y, center.z, new ItemStack(Items.EMERALD, 2));
        reserved.setTarget(UUID.randomUUID());
        level.addFreshEntity(reserved);
        test.succeedWhen(() -> {
            test.assertTrue(villager.getMainHandItem().is(Items.IRON_SWORD)
                    && villager.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE),
                    "The villager did not approach and equip the discarded equipment. Holding " + villager.getMainHandItem()
                            + ", wearing " + villager.getItemBySlot(EquipmentSlot.CHEST));
            test.assertTrue(villager.valuables.countItem(Items.DIAMOND) == 3 && reserved.isAlive()
                            && villager.valuables.countItem(Items.ENCHANTED_BOOK) == 1
                            && villager.valuables.countItem(Items.EMERALD) == 4,
                    "The villager lost a supply item or took another entity's reserved item");
            var loaded = (HandEntity)EntityType.VILLAGER.create(level);
            loaded.readAdditionalSaveData(villager.saveWithoutId(new CompoundTag()));
            test.assertTrue(loaded.valuables.countItem(Items.DIAMOND) == 3, "Stored valuables were lost on reload");
        });
    }

    @GameTest(template = "hand_meadow", timeoutTicks = 100)
    public static void handsSortSuppliesAndStopWhenInventoryIsFull(GameTestHelper test) {
        var level = test.getLevel();
        var hand = (HandEntity)test.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(5, 2, 4));
        var gearPos = new BlockPos(6, 2, 4);
        var gemsPos = new BlockPos(5, 2, 5);
        test.setBlock(gearPos, Blocks.CHEST);
        test.setBlock(gemsPos, Blocks.CHEST);
        var team = new BandData.Band(UUID.randomUUID());
        team.marks.put(net.minecraft.core.GlobalPos.of(level.dimension(), test.absolutePos(gearPos)), BandData.ChestMode.SORT_GEAR);
        team.marks.put(net.minecraft.core.GlobalPos.of(level.dimension(), test.absolutePos(gemsPos)), BandData.ChestMode.SORT_ORE);
        var record = new BandData.Member("Sorter", BandData.Profession.TRADER, BandData.TradeTheme.GEAR);
        var data = BandData.get(level);
        data.add(team);
        data.addHand(team, hand.getUUID(), record);
        hand.syncBand(team, record);
        hand.valuables.setItem(0, new ItemStack(Items.ENCHANTED_BOOK));
        hand.valuables.setItem(1, new ItemStack(Items.EMERALD, 64));
        hand.valuables.setItem(2, new ItemStack(Items.DIAMOND, 64));
        hand.valuables.setItem(3, new ItemStack(Items.AMETHYST_SHARD, 64));
        test.assertTrue(!hand.wantsToPickUp(new ItemStack(Items.EMERALD)), "A full satchel kept taking emeralds");
        var gearBox = (net.minecraft.world.Container)test.getBlockEntity(gearPos);
        var gemsBox = (net.minecraft.world.Container)test.getBlockEntity(gemsPos);
        test.succeedWhen(() -> {
            hand.jobs.storeSupplies(level, hand, team, true);
            test.assertTrue(gearBox.countItem(Items.ENCHANTED_BOOK) == 1 && gemsBox.countItem(Items.EMERALD) == 64,
                    "The worker did not sort enchanted books and gems into the designated chests");
            test.assertTrue(hand.wantsToPickUp(new ItemStack(Items.EMERALD)), "The worker failed to use the space it cleared");
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_loan_free_loot", timeoutTicks = 200)
    public static void aHiredHaulerSortsOreAndLeavesGroundLitter(GameTestHelper test) {
        var level = test.getLevel();
        var origin = test.absolutePos(new BlockPos(5, 9, 5));
        for (var pos : BlockPos.betweenClosed(origin.offset(-2, -1, -2), origin.offset(3, -1, 3)))
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        var boxPos = origin.east();
        level.setBlockAndUpdate(boxPos, Blocks.BARREL.defaultBlockState());
        var box = (net.minecraft.world.Container)level.getBlockEntity(boxPos);
        var crew = new BandData.Band(UUID.randomUUID());
        var data = BandData.get(level);
        data.add(crew);
        var mark = net.minecraft.core.GlobalPos.of(level.dimension(), boxPos);
        crew.marks.put(mark, BandData.ChestMode.SORT_ORE);
        crew.strongbox = mark;
        var hand = (HandEntity)test.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(5, 9, 5));
        var member = new BandData.Member("Sorter", BandData.Profession.HAULER, BandData.TradeTheme.GEAR);
        data.addHand(crew, hand.getUUID(), member);
        hand.syncBand(crew, member);
        var other = test.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(3, 9, 5));
        other.setNoAi(true);
        other.setCanPickUpLoot(false);

        var ore = new ItemEntity(level, hand.getX(), hand.getY(), hand.getZ() + .75, new ItemStack(Items.RAW_IRON, 3));
        var junk = new ItemEntity(level, hand.getX(), hand.getY(), hand.getZ() + .3, new ItemStack(Items.DIRT, 4));
        for (var drop : java.util.List.of(ore, junk)) {
            drop.setDeltaMovement(Vec3.ZERO);
            level.addFreshEntity(drop);
        }
        NpcLoot.reserve(ore, other);
        test.runAfterDelay(45, () -> {
            test.assertTrue(ore.isAlive() && box.countItem(Items.RAW_IRON) == 0, "The hauler took another worker's ore");
            test.assertTrue(junk.isAlive() && box.countItem(Items.DIRT) == 0, "The hauler swept dirt into its strongbox");
            NpcLoot.release(ore, other);
        });
        test.onEachTick(() -> hand.jobs.work(hand));
        test.succeedWhen(() -> {
            test.assertTrue(box.countItem(Items.RAW_IRON) == 3 && ore.isRemoved(), "The hauler did not collect or sort the ore after the lease was released");
            test.assertTrue(box.countItem(Items.DIRT) == 0 && junk.isAlive(), "Ground clutter entered the valuables shipment");
        });
    }

}
