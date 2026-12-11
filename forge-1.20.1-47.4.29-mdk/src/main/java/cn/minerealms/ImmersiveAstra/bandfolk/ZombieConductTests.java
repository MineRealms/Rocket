package cn.minerealms.ImmersiveAstra.bandfolk;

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
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class ZombieConductTests {
    @GameTest(template = "hand_meadow", batch = "bandfolk_zombie_sprint", timeoutTicks = 65)
    public static void woundedZombieEquipsWeaponAndSprints(GameTestHelper test) {
        var level = test.getLevel();
        prepareFloor(test, 26);
        var zombie = test.spawn(EntityType.HUSK, new BlockPos(4, 9, 2));
        zombie.setBaby(false);
        var villager = test.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(4, 9, 23));
        var sword = new ItemEntity(level, zombie.getX(), zombie.getY(), zombie.getZ(), new ItemStack(Items.IRON_SWORD));
        level.addFreshEntity(sword);
        zombie.setHealth(1);
        zombie.setTarget(villager);
        var crop = new BlockPos(4, 9, 8);
        test.setBlock(crop.below(), Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7));
        test.setBlock(crop, Blocks.WHEAT);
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
                test.succeedWhen(() -> test.assertBlockPresent(Blocks.AIR, crop));
            });
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_zombie_raid", timeoutTicks = 250)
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
        dungeon.setLootTable(new ResourceLocation("minecraft:chests/simple_dungeon"), 14);
        var zombie = test.spawn(EntityType.HUSK, new BlockPos(5, 9, 4));
        zombie.setYRot(0);
        zombie.setYHeadRot(0);
        zombie.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));

        placePlayerChest(test, player, new BlockPos(5, 9, 12));
        placePlayerChest(test, player, new BlockPos(5, 9, 3));
        test.setBlock(villagerChest, Blocks.STONE);
        test.setBlock(villagerChest.above(), Blocks.STONE);
        var owned = placePlayerChest(test, player, playerChest);
        test.assertTrue(!new ZombieRaidGoal(zombie).canUse(),
                "The zombie found a chest behind it, out of reach, behind a wall, or protected by dungeon loot");

        owned.setItem(0, new ItemStack(Items.NETHER_STAR, 7));
        test.setBlock(villagerChest.above(), Blocks.AIR);
        test.setBlock(villagerChest, Blocks.CHEST);
        var village = (ChestBlockEntity)test.getBlockEntity(villagerChest);
        village.setLootTable(new ResourceLocation("minecraft:chests/village/village_plains_house"), 13);
        test.assertTrue(ZombieChestOwnership.raidTarget(level, owned.getBlockPos())
                && ZombieChestOwnership.raidTarget(level, village.getBlockPos())
                && !ZombieChestOwnership.raidTarget(level, dungeon.getBlockPos()), "Chest origins were misclassified");
        village.unpackLootTable(null);
        dungeon.unpackLootTable(null);
        test.assertTrue(ZombieChestOwnership.raidTarget(level, village.getBlockPos())
                && !ZombieChestOwnership.raidTarget(level, dungeon.getBlockPos()), "Opening loot changed its protection");
        test.succeedWhen(() -> {
            test.assertBlockPresent(Blocks.AIR, playerChest);
            test.assertBlockPresent(Blocks.AIR, villagerChest);
            test.assertBlockPresent(Blocks.CHEST, dungeonChest);
            test.assertBlockPresent(Blocks.SPAWNER, spawner);
            int dropped = level.getEntitiesOfClass(ItemEntity.class, new AABB(test.absolutePos(playerChest)).inflate(3),
                    e -> e.getItem().is(Items.NETHER_STAR)).stream().mapToInt(e -> e.getItem().getCount()).sum();
            test.assertTrue(dropped == 7, "The destroyed player chest dropped " + dropped + " out of 7 items");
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
        prepareFloor(test, 12);
        var door = new BlockPos(5, 9, 5);
        var unowned = new BlockPos(3, 9, 4);
        var plank = new BlockPos(5, 10, 6);
        test.setBlock(door, Blocks.OAK_DOOR);
        test.setBlock(door.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        test.setBlock(unowned, Blocks.OAK_PLANKS);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "BarricadeBuilder"));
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
