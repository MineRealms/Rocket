package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class ZombieConductTests {
    @GameTest(template = "hand_meadow", batch = "bandfolk_zombie_sprint", timeoutTicks = 65)
    public static void woundedZombieEquipsWeaponAndSprints(GameTestHelper test) {
        var level = test.getLevel();
        prepareFloor(test, 26);
        // Keep generated sand and gravel from falling into the measured lane.
        for (BlockPos roof : BlockPos.betweenClosed(new BlockPos(2, 12, 1), new BlockPos(7, 12, 26))) {
            test.setBlock(roof, Blocks.STONE);
        }
        for (int z = 1; z <= 26; z++) {
            for (int y = 9; y <= 11; y++) {
                test.setBlock(1, y, z, Blocks.STONE);
                test.setBlock(8, y, z, Blocks.STONE);
            }
        }
        var zombie = test.spawn(EntityType.HUSK, new BlockPos(4, 9, 2));
        zombie.setBaby(false);
        var villager = test.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(4, 9, 23));
        var sword = new ItemEntity(level, zombie.getX(), zombie.getY(), zombie.getZ(), new ItemStack(Items.IRON_SWORD));
        level.addFreshEntity(sword);
        zombie.setHealth(1);
        zombie.setTarget(villager);
        var crops = BlockPos.betweenClosedStream(new BlockPos(2, 9, 8), new BlockPos(7, 9, 8))
                .map(BlockPos::immutable).toList();
        for (var crop : crops) {
            test.setBlock(crop.below(), Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7));
            test.setBlock(crop, Blocks.WHEAT);
        }
        test.runAfterDelay(32, () -> {
            Vec3 start = zombie.position();
            var toward = villager.position().subtract(start).multiply(1, 0, 1).normalize();
            test.runAfterDelay(12, () -> {
                double speed = zombie.position().subtract(start).dot(toward) * 20 / 12;
                LogUtils.getLogger().info("Husk ground sprint: {} blocks/s ({} to {}, target {}, speed {}, movement {}, grounded {})",
                        speed, start, zombie.position(), villager.position(), zombie.getSpeed(),
                        zombie.getAttributeValue(Attributes.MOVEMENT_SPEED), zombie.onGround());
                test.assertTrue(zombie.getMainHandItem().is(Items.IRON_SWORD) && !sword.isAlive(),
                        "The wounded zombie failed to pick up its sword");
                test.assertTrue(zombie.isSprinting() && zombie.getTarget() == villager,
                        "The wounded zombie stopped its pursuit");
                test.assertTrue(speed >= 4.8 && speed <= 6.3, "Expected a speed near a player's 5.61 blocks/s, got " + speed);
                test.succeedWhen(() -> test.assertTrue(crops.stream().anyMatch(crop -> test.getBlockState(crop).isAir()),
                        "The husk crossed the field without trampling any wheat"));
            });
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_zombie_raid", timeoutTicks = 540)
    public static void zombiesRaidOwnedChestsAndSpareDungeonLoot(GameTestHelper test) {
        var level = test.getLevel();
        prepareFloor(test, 14);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ChestOwner"));
        var playerChest = new BlockPos(5, 9, 6);
        var villagerChest = new BlockPos(5, 9, 5);
        var dungeonChest = new BlockPos(6, 9, 5);
        var spawner = new BlockPos(6, 9, 6);
        var unmarkedChest = new BlockPos(6, 9, 8);
        test.setBlock(dungeonChest, Blocks.CHEST);
        test.setBlock(spawner, Blocks.SPAWNER);
        test.setBlock(unmarkedChest, Blocks.CHEST);
        var legacyPos = test.absolutePos(unmarkedChest);
        var unchanged = BlockSnapshot.create(level.dimension(), level, legacyPos);
        ZombieChestOwnership.placed(new BlockEvent.EntityPlaceEvent(unchanged, Blocks.STONE.defaultBlockState(), player));
        test.assertTrue(!ZombieChestOwnership.raidTarget(level, legacyPos),
                "Updating one half of a double chest must not reclassify an existing chest as newly placed");
        var dungeon = (ChestBlockEntity)test.getBlockEntity(dungeonChest);
        dungeon.setLootTable(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE, ResourceLocation.parse("minecraft:chests/simple_dungeon")), 14);
        var zombieStart = new BlockPos(5, 9, 4);
        var zombie = test.spawnWithNoFreeWill(EntityType.HUSK, zombieStart);
        zombie.setYRot(0);
        zombie.setYHeadRot(0);
        zombie.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));

        placePlayerChest(test, player, new BlockPos(5, 9, 12));
        placePlayerChest(test, player, new BlockPos(5, 9, 3));
        test.setBlock(villagerChest, Blocks.STONE);
        test.setBlock(villagerChest.above(), Blocks.STONE);
        var owned = placePlayerChest(test, player, playerChest);
        test.assertTrue(!new ZombieRaidGoal(zombie).canUse(),
                "The zombie targeted fresh bait, a hidden chest or protected dungeon loot");

        owned.setItem(0, new ItemStack(Items.NETHER_STAR, 7));
        test.setBlock(villagerChest.above(), Blocks.AIR);
        test.setBlock(villagerChest, Blocks.CHEST);
        var village = (ChestBlockEntity)test.getBlockEntity(villagerChest);
        village.setLootTable(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE, ResourceLocation.parse("minecraft:chests/village/village_plains_house")), 13);
        test.assertTrue(ZombieChestOwnership.raidTarget(level, owned.getBlockPos())
                && ZombieChestOwnership.raidTarget(level, village.getBlockPos())
                && !ZombieChestOwnership.raidTarget(level, dungeon.getBlockPos()), "Chest origins were misclassified");
        village.unpackLootTable(null);
        dungeon.unpackLootTable(null);
        test.assertTrue(ZombieChestOwnership.raidTarget(level, village.getBlockPos())
                && !ZombieChestOwnership.raidTarget(level, dungeon.getBlockPos()), "Opening loot changed its protection");
        var firstRaid = new ZombieRaidGoal(zombie);
        test.assertTrue(firstRaid.canUse(), "The zombie did not choose the old village chest");
        firstRaid.start();
        for (int tick = 0; tick < 20; tick++) firstRaid.tick();
        firstRaid.stop();
        test.assertBlockPresent(Blocks.AIR, villagerChest);
        test.runAfterDelay(100, () -> {
            test.assertTrue(!new ZombieRaidGoal(zombie).canUse(), "Fresh storage attracted an idle zombie");
            test.assertBlockPresent(Blocks.CHEST, playerChest);
        });
        test.runAfterDelay(405, () -> {
            test.assertTrue(!ZombieChestOwnership.newlyPlaced(level, owned.getBlockPos())
                    && ZombieChestOwnership.raidTarget(level, owned.getBlockPos()), "The player chest did not age into an eligible target");
            zombie.discard();
            // Use the open approach left by the first raid to test the expired grace period within reach.
            var approach = playerChest.north();
            test.assertBlockPresent(Blocks.AIR, approach);
            var raider = test.spawnWithNoFreeWill(EntityType.HUSK, approach);
            raider.setBaby(false);
            raider.setYRot(0);
            raider.setYHeadRot(0);
            var raid = new ZombieRaidGoal(raider);
            test.assertTrue(raid.canUse(), "Ordinary player storage remained protected after the placement grace period");
            raid.start();
            for (int tick = 0; tick < 20; tick++) raid.tick();
            raid.stop();
            test.assertBlockPresent(Blocks.AIR, playerChest);
            test.assertBlockPresent(Blocks.CHEST, dungeonChest);
            test.assertBlockPresent(Blocks.SPAWNER, spawner);
            int dropped = level.getEntitiesOfClass(ItemEntity.class, new AABB(test.absolutePos(playerChest)).inflate(3),
                    e -> e.getItem().is(Items.NETHER_STAR)).stream().mapToInt(e -> e.getItem().getCount()).sum();
            test.assertTrue(dropped == 7, "The destroyed player chest dropped " + dropped + " out of 7 items");
            test.succeed();
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_zombie_crops", timeoutTicks = 95)
    public static void zombiesAndHusksDestroyDifferentCropsWithoutBreakingFarmland(GameTestHelper test) {
        // Keep the crop fixtures outside the targeting range of the other batches.
        for (int x = 2; x <= 7; x++) {
            for (int z = 2; z <= 5; z++) {
                for (int y = 50; y <= 52; y++) test.setBlock(x, y, z, Blocks.AIR);
            }
        }
        var wheat = new BlockPos(3, 50, 3);
        var huskStart = new BlockPos(6, 50, 3);
        var melon = huskStart.south();
        test.setBlock(huskStart.below(), Blocks.STONE);
        test.setBlock(melon.below(), Blocks.STONE);
        test.setBlock(melon.south(), Blocks.STONE);
        for (var enclosed : new BlockPos[]{wheat, huskStart}) {
            for (var wall : new BlockPos[]{enclosed.west(), enclosed.east(), enclosed.north()}) {
                test.setBlock(wall, Blocks.STONE);
                test.setBlock(wall.above(), Blocks.STONE);
            }
        }
        test.setBlock(wheat.south(), Blocks.STONE);
        test.setBlock(wheat.south().above(), Blocks.STONE);
        test.setBlock(wheat.above(2), Blocks.STONE);
        test.setBlock(wheat.below(), Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7));
        test.setBlock(wheat, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 1));
        test.setBlock(melon, Blocks.MELON);
        test.spawn(EntityType.ZOMBIE, wheat);
        var husk = test.spawnWithNoFreeWill(EntityType.HUSK, huskStart);
        husk.setYRot(0);
        husk.setYHeadRot(0);
        var raid = new ZombieRaidGoal(husk);
        test.startSequence()
                .thenExecute(() -> {
                    var cropPos = test.absolutePos(melon);
                    test.assertTrue(ZombieRaidGoal.isCrop(test.getLevel(), cropPos, test.getBlockState(melon)),
                            "The melon is missing from the crop tag: " + test.getBlockState(melon));
                    test.assertTrue(raid.canUse(), "The husk did not recognize the reachable melon");
                    raid.start();
                })
                .thenExecuteFor(8, raid::tick)
                .thenWaitUntil(() -> {
                    test.assertBlockPresent(Blocks.AIR, wheat);
                    test.assertBlockPresent(Blocks.AIR, melon);
                    test.assertBlockPresent(Blocks.FARMLAND, wheat.below());
                }).thenSucceed();
    }

    @GameTest(template = "hand_meadow")
    public static void markedAndUsedChestsAreRaidableWhileSpawnerLootIsProtected(GameTestHelper test) {
        var level = test.getLevel();
        var marked = new BlockPos(3, 2, 4);
        var used = new BlockPos(4, 2, 6);
        var treasure = new BlockPos(12, 2, 4);
        test.setBlock(marked, Blocks.CHEST);
        test.setBlock(used, Blocks.CHEST);
        test.setBlock(treasure, Blocks.CHEST);
        test.setBlock(treasure.east(), Blocks.SPAWNER);
        var team = new BandData.Band(UUID.randomUUID());
        team.marks.put(net.minecraft.core.GlobalPos.of(level.dimension(), test.absolutePos(marked)), BandData.ChestMode.SORT_GEAR);
        BandData.get(level).add(team);
        ZombieChestOwnership.recordUse(level, test.absolutePos(used));
        ZombieChestOwnership.recordUse(level, test.absolutePos(treasure));
        test.assertTrue(ZombieChestOwnership.raidTarget(level, test.absolutePos(marked))
                && ZombieChestOwnership.raidTarget(level, test.absolutePos(used))
                && !ZombieChestOwnership.raidTarget(level, test.absolutePos(treasure)),
                "Regular storage or a legacy chest near a spawner was misclassified");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_zombie_breach", timeoutTicks = 295)
    public static void chasingZombiesBreachWoodenDoorsAndBuiltPlanks(GameTestHelper test) {
        var level = test.getLevel();
        for (int x = 4; x <= 6; x++) {
            for (int z = 2; z <= 10; z++) test.setBlock(x, 12, z, Blocks.STONE);
        }
        prepareFloor(test, 12);
        var door = new BlockPos(5, 9, 5);
        var unowned = new BlockPos(3, 9, 4);
        var plank = new BlockPos(5, 10, 6);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "BarricadeBuilder"));
        var beforeDoor = BlockSnapshot.create(level.dimension(), level, test.absolutePos(door));
        test.setBlock(door, Blocks.OAK_DOOR);
        test.setBlock(door.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        ZombieChestOwnership.placed(new BlockEvent.EntityPlaceEvent(beforeDoor, Blocks.STONE.defaultBlockState(), player));
        test.setBlock(unowned, Blocks.OAK_PLANKS);
        var priorState = BlockSnapshot.create(level.dimension(), level, test.absolutePos(plank));
        test.setBlock(plank, Blocks.OAK_PLANKS);
        ZombieChestOwnership.placed(new BlockEvent.EntityPlaceEvent(priorState, Blocks.STONE.defaultBlockState(), player));
        test.setBlock(plank.below(), Blocks.STONE);
        for (int z = 2; z <= 10; z++) {
            for (int y = 9; y <= 11; y++) {
                test.setBlock(4, y, z, Blocks.STONE);
                test.setBlock(6, y, z, Blocks.STONE);
            }
        }
        for (int y = 9; y <= 11; y++) {
            test.setBlock(5, y, 2, Blocks.STONE);
            test.setBlock(5, y, 10, Blocks.STONE);
        }
        var zombie = test.spawn(EntityType.HUSK, new BlockPos(5, 9, 4));
        zombie.setYHeadRot(0);
        test.assertTrue(!new ZombieRaidGoal(zombie).canUse(), "A newly placed door attracted an idle zombie");
        var quarry = test.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(5, 9, 8));
        zombie.setTarget(quarry);
        test.assertTrue(new ZombieRaidGoal(zombie).canUse(), "The raid goal could not select the closed door");
        test.succeedWhen(() -> {
            test.assertBlockPresent(Blocks.AIR, door);
            test.assertBlockPresent(Blocks.AIR, plank);
            test.assertBlockPresent(Blocks.OAK_PLANKS, unowned);
            test.assertBlockPresent(Blocks.STONE, plank.below());
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_zombie_door_approach", timeoutTicks = 180)
    public static void zombiesApproachAndBreachADoorWhileLockedOnAVillager(GameTestHelper test) {
        var doorway = new BlockPos(5, 45, 7);
        for (int x = -1; x <= 1; x++) {
            for (int z = -6; z <= 5; z++) {
                test.setBlock(doorway.offset(x, -1, z), Blocks.STONE);
                for (int y = 0; y <= 2; y++)
                    test.setBlock(doorway.offset(x, y, z), x != 0 || z == -6 || z == 5 ? Blocks.STONE : Blocks.AIR);
            }
        }
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        test.setBlock(doorway, door);
        test.setBlock(doorway.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        var husk = test.spawn(EntityType.HUSK, doorway.north(4));
        husk.setOnGround(true);
        var resident = test.spawnWithNoFreeWill(EntityType.VILLAGER, doorway.south(3));
        husk.setTarget(resident);
        test.assertTrue(!husk.hasLineOfSight(resident), "The door did not obstruct the villager");
        test.assertTrue(new ZombieRaidGoal(husk).canUse(), "The raid goal ignored a blocking door outside claw range");
        test.succeedWhen(() -> {
            test.assertBlockPresent(Blocks.AIR, doorway);
            test.assertTrue(husk.getTarget() == resident && resident.getHealth() < resident.getMaxHealth(),
                    "The husk did not resume its attack on the same villager after breaking the door");
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_zombie_low_door")
    public static void zombiesBreachDoorsTheyCanSeeOver(GameTestHelper test) {
        var doorway = new BlockPos(5, 45, 6);
        for (int z = -4; z <= 4; z++) {
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 3; y++)
                    test.setBlock(doorway.offset(x, y, z),
                            x != 0 || Math.abs(z) == 4 || y == -1 || y == 3 || y == 0 && z != 0 ? Blocks.STONE : Blocks.AIR);
            }
        }
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        test.setBlock(doorway, door);
        test.setBlock(doorway.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        var husk = test.spawnWithNoFreeWill(EntityType.HUSK, doorway.above().north());
        husk.setBaby(false);
        husk.setOnGround(true);
        var resident = test.spawnWithNoFreeWill(EntityType.VILLAGER, doorway.above().south(2));
        resident.setAge(0);
        husk.setTarget(resident);
        test.assertTrue(husk.hasLineOfSight(resident), "The husk must be able to see over the door from the step");
        var raid = new ZombieRaidGoal(husk);
        test.assertTrue(raid.canUse(), "The husk ignored the door blocking its body");
        raid.start();
        for (int tick = 0; tick < 24; tick++) raid.tick();
        raid.stop();
        test.assertBlockPresent(Blocks.AIR, doorway);
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_zombie_priority")
    public static void zombieVariantsRaidStorageBeforeCloserCrops(GameTestHelper test) {
        var level = test.getLevel();
        prepareFloor(test, 9);
        var crop = new BlockPos(4, 9, 5);
        var chest = new BlockPos(5, 9, 6);
        var start = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(5, 9, 4)));
        for (String id : new String[]{"minecraft:zombie", "minecraft:husk", "minecraft:drowned", "minecraft:zombie_villager",
                "thaumcraft:brainy_zombie", "thaumcraft:giant_brainy_zombie", "thaumcraft:inhabited_zombie"}) {
            var key = ResourceLocation.parse(id);
            if (!key.getNamespace().equals("minecraft") && !net.neoforged.fml.ModList.get().isLoaded(key.getNamespace())) continue;
            test.assertTrue(BuiltInRegistries.ENTITY_TYPE.containsKey(key), "Missing zombie variant: " + id);
            var type = BuiltInRegistries.ENTITY_TYPE.get(key);
            var entity = type == null ? null : type.create(level);
            test.assertTrue(entity instanceof Zombie, "Missing zombie variant: " + id);
            Zombie zombie = (Zombie)entity;
            zombie.moveTo(start.x, start.y, start.z, 0, 0);
            zombie.setYHeadRot(0);
            var raids = zombie.goalSelector.getAvailableGoals().stream().map(goal -> goal.getGoal())
                    .filter(ZombieRaidGoal.class::isInstance).map(ZombieRaidGoal.class::cast).toList();
            test.assertTrue(raids.size() == 1, "Expected one raid goal for " + id);
            test.setBlock(crop, Blocks.MELON);
            test.setBlock(chest, Blocks.CHEST);
            ZombieChestOwnership.recordUse(level, test.absolutePos(chest));
            var raid = raids.get(0);
            test.assertTrue(raid.canUse(), id + " did not find reachable storage");
            raid.start();
            for (int tick = 0; tick < 19; tick++) raid.tick();
            test.assertBlockPresent(Blocks.CHEST, chest);
            raid.tick();
            test.assertBlockPresent(Blocks.AIR, chest);
            test.assertBlockPresent(Blocks.MELON, crop);
            raid.stop();
            LogUtils.getLogger().info("Raid priority and 20-tick chest break verified for {}", id);
        }
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_zombie_focus", timeoutTicks = 180)
    public static void zombieKeepsVictimUntilLineOfSightIsLost(GameTestHelper test) {
        for (int x = 3; x <= 9; x++) {
            for (int z = 3; z <= 10; z++) {
                test.setBlock(x, 44, z, Blocks.STONE);
                for (int y = 45; y <= 47; y++)
                    test.setBlock(x, y, z, x == 3 || x == 9 || z == 3 || z == 10 ? Blocks.STONE : Blocks.AIR);
            }
        }
        var zombie = test.spawn(EntityType.HUSK, new BlockPos(5, 45, 4));
        zombie.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        var first = test.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(5, 45, 9));
        var second = test.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(7, 45, 5));
        zombie.setTarget(first);
        test.runAfterDelay(12, () -> {
            zombie.setTarget(second);
            test.assertTrue(zombie.getTarget() == first, "A visible victim was replaced prematurely");
            for (int x = 4; x <= 8; x++) {
                for (int y = 45; y <= 47; y++) test.setBlock(x, y, 6, Blocks.STONE);
            }
            test.assertTrue(!zombie.hasLineOfSight(first) && zombie.hasLineOfSight(second),
                    "The wall must conceal only the first victim");
        });
        test.runAfterDelay(28, () -> test.assertTrue(zombie.getTarget() == first,
                "The zombie immediately abandoned a victim behind brief cover"));
        test.runAfterDelay(60, () -> test.succeedWhen(() -> test.assertTrue(zombie.getTarget() == second,
                "The zombie did not acquire the second victim; target = " + zombie.getTarget()
                        + ", first = " + first + " (visible: " + zombie.hasLineOfSight(first) + "), second = " + second
                        + " (visible: " + zombie.hasLineOfSight(second) + "), zombie = " + zombie)));
    }

    private static ChestBlockEntity placePlayerChest(GameTestHelper test, FakePlayer player, BlockPos pos) {
        var floor = test.absolutePos(pos.below());
        player.setPos(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 2.5);
        var chestItem = new ItemStack(Items.CHEST);
        player.setItemInHand(InteractionHand.MAIN_HAND, chestItem);
        var hit = new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false);
        test.assertTrue(chestItem.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction(),
                "Failed to place the player's chest");
        return (ChestBlockEntity)test.getBlockEntity(pos);
    }

    private static void prepareFloor(GameTestHelper test, int length) {
        for (int x = 2; x <= 7; x++) {
            for (int z = 1; z <= length; z++) {
                test.setBlock(x, 8, z, Blocks.STONE);
                for (int y = 9; y <= 11; y++) test.setBlock(x, y, z, Blocks.AIR);
            }
        }
    }
}
