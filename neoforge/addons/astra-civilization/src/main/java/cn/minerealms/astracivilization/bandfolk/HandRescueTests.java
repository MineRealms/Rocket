package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcEmergency;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class HandRescueTests {
    @GameTest(template = "hand_meadow", batch = "bandfolk_pit_rescue", timeoutTicks = 240)
    public static void residentBuildsItsWayOutOfAPit(GameTestHelper test) {
        var level = test.getLevel();
        var bottom = test.absolutePos(BlockPos.ZERO).offset(8, 171, 8);
        for (var pos : BlockPos.betweenClosed(bottom.offset(-2, -1, -2), bottom.offset(2, 2, 2))) {
            if (pos.getY() < bottom.getY() || pos.getX() != bottom.getX() || pos.getZ() != bottom.getZ())
                level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        var resident = resident(test, bottom);
        test.succeedWhen(() -> {
            test.assertTrue(level.getBlockState(bottom).is(Blocks.COBBLESTONE)
                            && level.getBlockState(bottom.above()).is(Blocks.COBBLESTONE),
                    "The resident did not actually place two blocks under itself. Position: " + resident.position());
            test.assertTrue(resident.onGround() && resident.getY() >= bottom.getY() + 3
                            && (resident.getBlockX() != bottom.getX() || resident.getBlockZ() != bottom.getZ()),
                    "The resident did not walk onto the rim. Position: " + resident.position());
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_blocked_rescue", timeoutTicks = 160)
    public static void residentOpensASoftExitWhileAHiredHandLeavesItIntact(GameTestHelper test) {
        var level = test.getLevel();
        var civilian = test.absolutePos(BlockPos.ZERO).offset(6, 179, 5);
        var hired = civilian.south(6);
        for (var center : List.of(civilian, hired)) {
            for (var pos : BlockPos.betweenClosed(center.offset(-2, -1, -1), center.offset(3, -1, 1)))
                level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            for (var side : Direction.Plane.HORIZONTAL) {
                var wall = center.relative(side);
                for (int height = 0; height < 3; height++) level.setBlockAndUpdate(wall.above(height), Blocks.STONE.defaultBlockState());
            }
            level.setBlockAndUpdate(center.above(2), Blocks.STONE.defaultBlockState());
            level.removeBlock(center.east(), false);
            level.setBlockAndUpdate(center.east().above(), Blocks.DIRT.defaultBlockState());
        }
        var villager = resident(test, civilian);
        var crewHand = resident(test, hired);
        var bands = BandData.get(level);
        var band = new BandData.Band(UUID.randomUUID());
        bands.add(band);
        var member = new BandData.Member("Rescue fixture", BandData.Profession.HAULER, BandData.TradeTheme.FIELD);
        bands.addHand(band, crewHand.getUUID(), member);
        band.order = BandData.Order.STAY;
        crewHand.syncBand(band, member);
        test.runAfterDelay(100, () -> {
            test.assertTrue(level.isEmptyBlock(civilian.east().above()) && villager.isAlive(),
                    "The villager did not open the only soft exit");
            test.assertTrue(level.getBlockState(hired.east().above()).is(Blocks.DIRT),
                    "A hired hand broke part of an exit");
            test.succeed();
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_ram_repair", timeoutTicks = 360)
    public static void repairAfterArmoredVehicle(GameTestHelper test) {
        ramHouse(test, "armored_vehicle", GameType.CREATIVE, 164);
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_spring_repair", timeoutTicks = 360)
    public static void repairAfterSpringTank(GameTestHelper test) {
        ramHouse(test, "spring_tank", GameType.SURVIVAL, 196);
    }

    private static void ramHouse(GameTestHelper test, String name, GameType mode, int height) {
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("immersiveastra", name));
        if (type.isEmpty()) { // Bandfolk can run without Immersive Astra.
            test.succeed();
            return;
        }
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO));
        var center = chunk.getBlockAt(8, height, 8);
        for (var pos : BlockPos.betweenClosed(center.offset(-6,-1,-7), center.offset(6,-1,7)))
            level.setBlockAndUpdate(pos, Blocks.STONE_BRICKS.defaultBlockState());
        var town = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
        town.rememberFootprint(List.of(BoundingBox.fromCorners(center.offset(-6,-2,-7), center.offset(6,5,7))));
        for (int x = -2; x <= 2; x++) {
            level.setBlockAndUpdate(center.east(x), Blocks.STONE_BRICKS.defaultBlockState());
            level.setBlockAndUpdate(center.east(x).above(), Blocks.GLASS.defaultBlockState());
        }
        var barricade = center.north(2);
        level.setBlockAndUpdate(barricade, Blocks.OAK_PLANKS.defaultBlockState());
        NpcEmergency.trackObstruction(level, barricade, Blocks.AIR.defaultBlockState(), level.getBlockState(barricade));
        var driver = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "RamDriver"));
        driver.setGameMode(mode);
        var tank = type.get().create(level);
        tank.moveTo(center.north(5), 0, 0);
        driver.setPos(tank.position());
        test.assertTrue(level.addFreshEntity(tank) && driver.startRiding(tank), "Failed to board " + name);
        driver.setPlayerInput(0, 1, false, false);
        test.runAfterDelay(28, () -> {
            test.assertTrue(tank.getZ() > center.getZ() + 2 && level.isEmptyBlock(barricade), "Tank did not pass the house");
            for (int x = -1; x <= 1; x++) {
                var base = center.east(x);
                test.assertTrue(level.isEmptyBlock(base) && level.isEmptyBlock(base.above()), "Wall survived impact");
            }
            driver.stopRiding();
            tank.discard();
            var worker = resident(test, center.north(3));
            worker.setHomeVillage(town.id);
            worker.getInventory().addItem(new ItemStack(Items.GLASS, 3));
            worker.getInventory().addItem(new ItemStack(Items.STONE_BRICKS, 3));
            test.succeedWhen(() -> {
                for (int x = -1; x <= 1; x++) {
                    var base = center.east(x);
                    test.assertTrue(level.getBlockState(base).is(Blocks.STONE_BRICKS)
                            && level.getBlockState(base.above()).is(Blocks.GLASS),
                            name + " left an unrepaired breach at " + base + ", worker at " + worker.position());
                }
                test.assertTrue(level.isEmptyBlock(barricade), "Rebuilt the player's temporary barricade");
            });
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_house_repair", timeoutTicks = 280)
    public static void residentConsumesAMatchingBlockToRepairADamagedHouse(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO));
        var floor = chunk.getBlockAt(8, 186, 8);
        for (var pos : BlockPos.betweenClosed(floor.offset(-4, -1, -4), floor.offset(4, -1, 4)))
            level.setBlockAndUpdate(pos, Blocks.CUT_SANDSTONE.defaultBlockState());
        var town = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
        town.rememberFootprint(List.of(new BoundingBox(floor.getX() - 4, floor.getY() - 2,
                floor.getZ() - 4, floor.getX() + 4, floor.getY() + 6, floor.getZ() + 4)));
        var second = floor.east(2).south(2).above();
        var hole = floor.east(2).above();
        var top = floor.east(2).above(5);
        for (var pos : BlockPos.betweenClosed(top.below(2), top))
            level.setBlockAndUpdate(pos, Blocks.CUT_SANDSTONE.defaultBlockState());
        level.setBlockAndUpdate(hole.north(), Blocks.CUT_SANDSTONE.defaultBlockState());
        level.setBlockAndUpdate(hole.south(), Blocks.CUT_SANDSTONE.defaultBlockState());
        var resident = resident(test, floor);
        resident.setHomeVillage(town.id);
        level.setBlockAndUpdate(hole, Blocks.GLASS.defaultBlockState());
        level.setBlockAndUpdate(second.north(), Blocks.CUT_SANDSTONE.defaultBlockState());
        level.setBlockAndUpdate(second, Blocks.GLASS_PANE.defaultBlockState());
        resident.getInventory().addItem(new ItemStack(Items.GLASS));
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MaintenanceMiner"));
        player.setGameMode(GameType.CREATIVE);
        test.assertTrue(player.gameMode.destroyBlock(hole) && level.isEmptyBlock(hole), "The creative player did not break the window");
        test.assertTrue(player.gameMode.destroyBlock(second) && level.isEmptyBlock(second), "The player did not break the second window");
        test.assertTrue(player.gameMode.destroyBlock(top), "The player did not break the gable");
        test.succeedWhen(() -> {
            test.assertTrue(level.getBlockState(hole).is(Blocks.GLASS), "The house opening was not repaired");
            test.assertTrue(level.getBlockState(second).is(Blocks.GLASS_PANE), "The resident did not use community stock");
            test.assertTrue(level.getBlockState(top).is(Blocks.CUT_SANDSTONE), "The resident did not reach the high exposed wall");
            test.assertTrue(resident.getInventory().countItem(Items.GLASS) == 0, "The repair did not spend the carried glass first");
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_maintenance_crew", timeoutTicks = 280)
    public static void aBlockedHouseGetsOneWorkerAndAPrimedFuseInterrupts(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO));
        var center = chunk.getBlockAt(8, 198, 8);
        for (var pos : BlockPos.betweenClosed(center.offset(-6, -1, -6), center.offset(6, -1, 6)))
            level.setBlockAndUpdate(pos, Blocks.ACACIA_PLANKS.defaultBlockState());
        var town = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
        town.rememberFootprint(List.of(new BoundingBox(center.getX() - 7, center.getY() - 2,
                center.getZ() - 7, center.getX() + 7, center.getY() + 4, center.getZ() + 7)));
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MaintenanceBuilder"));
        player.setGameMode(GameType.CREATIVE);
        var firstBlock = center.east(2);
        var nextBlock = center.east(3);
        var intactBlock = center.south(4);
        var tntPos = center.north(2);
        for (var pos : List.of(firstBlock, nextBlock, intactBlock)) {
            var item = pos.equals(intactBlock) ? Items.IRON_BLOCK : Items.STONE;
            var held = new ItemStack(item);
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            test.assertTrue(held.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false))).consumesAction(),
                    "Normal block placement failed");
        }
        var worker = resident(test, center);
        var other = resident(test, center.south(2));
        worker.setHomeVillage(town.id);
        other.setHomeVillage(town.id);
        // Claim the two adjacent jobs outside the villagers' scheduler to verify reservation and reassignment.
        var first = new NpcEmergency(worker);
        var second = new NpcEmergency(other);
        worker.setNoAi(true);
        other.setNoAi(true);
        test.startSequence().thenIdle(30).thenExecute(() -> {
            test.assertTrue(first.begin(level, town::protects, town.id), "Interior floor placement never became a job");
            test.assertTrue(!second.begin(level, town::protects, town.id), "An adjacent obstruction drew a second worker");
            first.stop();
            worker.setNoAi(false);
            other.setNoAi(false);
            level.setBlockAndUpdate(tntPos, Blocks.TNT.defaultBlockState());
        }).thenWaitUntil(() -> {
            test.assertTrue(level.isEmptyBlock(tntPos), "The resident did not disarm unlit TNT");
        }).thenWaitUntil(() -> {
            test.assertTrue(level.isEmptyBlock(firstBlock) && level.isEmptyBlock(nextBlock),
                    "The residents did not clear added blocks from the interior floor");
            test.assertTrue(level.getBlockState(intactBlock).is(Blocks.IRON_BLOCK), "The residents broke the iron limit");
        }).thenExecute(() -> {
            var blast = new PrimedTnt(level, worker.getX(), worker.getY(), worker.getZ(), null);
            blast.setFuse(75);
            blast.setNoGravity(true);
            blast.setDeltaMovement(Vec3.ZERO);
            var origin = worker.position();
            level.addFreshEntity(blast);
            test.runAfterDelay(12, () -> test.assertTrue(worker.position().distanceToSqr(origin) > 1.0,
                    "The villager did not immediately move away from a live fuse"));
            test.runAfterDelay(22, blast::discard);
        }).thenIdle(24).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_repair_parts", timeoutTicks = 460)
    public static void repairsDoorsWindowsFloorFenceAndHighRoof(GameTestHelper test) {
        var level = test.getLevel();
        var center = new ChunkPos(test.absolutePos(BlockPos.ZERO)).getBlockAt(8, 219, 8);
        for (var floor : BlockPos.betweenClosed(center.offset(-6, -1, -6), center.offset(6, -1, 6)))
            level.setBlockAndUpdate(floor, Blocks.SMOOTH_STONE.defaultBlockState());
        var town = VillageTerritories.get(level).register(new ChunkPos(center).toLong(), Set.of(new ChunkPos(center).toLong()));
        town.rememberFootprint(List.of(new BoundingBox(center.getX() - 6, center.getY() - 2, center.getZ() - 6,
                center.getX() + 6, center.getY() + 10, center.getZ() + 6)));
        var hand = resident(test, center);
        hand.setHomeVillage(town.id);
        var miner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "HouseMiner"));
        miner.setGameMode(GameType.CREATIVE);
        var door = center.north(2);
        var lower = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST)
                .setValue(DoorBlock.HINGE, DoorHingeSide.RIGHT);
        var upper = lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        level.setBlock(door, lower, 18);
        level.setBlock(door.above(), upper, 18);
        var pane = center.east(2).above();
        level.setBlockAndUpdate(pane.south(), Blocks.STONE_BRICKS.defaultBlockState());
        level.setBlockAndUpdate(pane.north(), Blocks.STONE_BRICKS.defaultBlockState());
        level.setBlockAndUpdate(pane, Blocks.BLUE_STAINED_GLASS_PANE.defaultBlockState());
        var fence = center.south(2);
        level.setBlockAndUpdate(fence, Blocks.OAK_FENCE.defaultBlockState());
        var roof = center.west().above(8);
        var slab = Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE);
        level.setBlockAndUpdate(roof.west(), Blocks.OAK_PLANKS.defaultBlockState());
        level.setBlockAndUpdate(roof, slab);
        hand.getInventory().addItem(new ItemStack(Items.OAK_SLAB, 2));
        hand.getInventory().addItem(new ItemStack(Items.OAK_DOOR));
        var floor = center.west(2).below();
        for (var pos : List.of(door.above(), pane, fence, floor, roof))
            test.assertTrue(miner.gameMode.destroyBlock(pos) && level.isEmptyBlock(pos), "Failed to break " + pos);
        var built = new boolean[1];
        test.onEachTick(() -> {
            if (hand.getY() >= center.getY() + 2 && level.getBlockState(hand.blockPosition().below()).is(Blocks.COBBLESTONE))
                built[0] = true;
        });
        test.succeedWhen(() -> {
            test.assertTrue(level.getBlockState(door).equals(lower) && level.getBlockState(door.above()).equals(upper)
                    && hand.getInventory().countItem(Items.OAK_DOOR) == 0, "Both door halves must use one door");
            var glass = level.getBlockState(pane);
            test.assertTrue(glass.is(Blocks.BLUE_STAINED_GLASS_PANE) && glass.getValue(IronBarsBlock.NORTH)
                    && glass.getValue(IronBarsBlock.SOUTH), "Stained pane must reconnect to its neighbors");
            test.assertTrue(level.getBlockState(fence).is(Blocks.OAK_FENCE) && level.getBlockState(floor).is(Blocks.SMOOTH_STONE),
                    "Fence and floor failed to recover");
            test.assertTrue(level.getBlockState(roof).equals(slab) && hand.getInventory().countItem(Items.OAK_SLAB) == 0,
                    "The high roof needs two slabs, not one: " + hand.position() + " "
                            + hand.getPersistentData().getCompound("AstraWork"));
            test.assertTrue(built[0] && hand.onGround() && hand.getBlockY() == center.getY()
                    && hand.getPersistentData().getInt("AstraRescueStone") == 4,
                    "Worker did not build and take down its own work stand: " + hand.position());
            for (var pos : BlockPos.betweenClosed(center.offset(-4, 0, -4), center.offset(4, 4, 4)))
                test.assertTrue(!level.getBlockState(pos).is(Blocks.COBBLESTONE), "Abandoned work stand at " + pos);
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_repair_space", timeoutTicks = 200)
    public static void stepsOutOfTheWallBeforeRepairingIt(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO));
        var center = chunk.getBlockAt(8, 232, 8);
        for (var floor : BlockPos.betweenClosed(center.offset(-4, -1, -4), center.offset(4, -1, 4)))
            level.setBlockAndUpdate(floor, Blocks.STONE_BRICKS.defaultBlockState());
        var town = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
        town.rememberFootprint(List.of(new BoundingBox(center.getX() - 4, center.getY() - 2, center.getZ() - 4,
                center.getX() + 4, center.getY() + 3, center.getZ() + 4)));
        var hand = resident(test, center);
        hand.setHomeVillage(town.id);
        hand.getInventory().addItem(new ItemStack(Items.COBBLESTONE_WALL));
        NpcEmergency.trackRepair(level, center, Blocks.COBBLESTONE_WALL.defaultBlockState());
        test.succeedWhen(() -> test.assertTrue(level.getBlockState(center).is(Blocks.COBBLESTONE_WALL)
                && !hand.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(center))
                && hand.getInventory().countItem(Items.COBBLESTONE_WALL) == 0, "Worker must vacate the repair site"));
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_repair_priority", timeoutTicks = 100)
    public static void residentPrefersAReadyFloorRepairOverANearerMissingPart(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO));
        var center = chunk.getBlockAt(8, 246, 8);
        for (var pos : BlockPos.betweenClosed(center.offset(-4, -1, -4), center.offset(4, -1, 4)))
            level.setBlockAndUpdate(pos, Blocks.STONE_BRICKS.defaultBlockState());
        var hand = resident(test, center);
        hand.setNoAi(true);
        hand.getInventory().addItem(new ItemStack(Items.STONE_BRICKS));
        var near = center.west();
        var floor = center.east(3).below();
        level.removeBlock(floor, false);
        NpcEmergency.trackRepair(level, near, Blocks.OAK_STAIRS.defaultBlockState());
        NpcEmergency.trackRepair(level, floor, Blocks.STONE_BRICKS.defaultBlockState());
        var work = new NpcEmergency(hand, () -> List.of(hand.getInventory()));
        test.startSequence().thenIdle(25).thenExecute(() -> {
            test.assertTrue(work.begin(level, pos -> pos.equals(near) || pos.equals(floor), chunk.toLong()),
                    "Both repair sites were ignored");
            test.assertTrue(hand.getPersistentData().getCompound("AstraWork").getLong("Site") == floor.asLong(),
                    "The nearby missing part displaced a floor hole we can fix immediately");
            work.advance(level, floor::equals);
            test.assertTrue(level.getBlockState(floor).is(Blocks.STONE_BRICKS)
                    && hand.getInventory().countItem(Items.STONE_BRICKS) == 0, "The chosen floor was never restored");
        }).thenIdle(20).thenExecute(() -> {
            hand.getInventory().addItem(new ItemStack(Items.OAK_STAIRS));
            test.assertTrue(work.begin(level, near::equals, chunk.toLong()), "The deferred stair repair was lost");
            work.advance(level, near::equals);
            test.assertTrue(level.getBlockState(near).is(Blocks.OAK_STAIRS)
                    && hand.getInventory().countItem(Items.OAK_STAIRS) == 0, "The worker never finished the second job");
        }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_wide_pit", timeoutTicks = 340)
    public static void workerWalksToTheRimAndBuildsOutOfAWidePit(GameTestHelper test) {
        var level = test.getLevel();
        var bottom = new ChunkPos(test.absolutePos(BlockPos.ZERO)).getBlockAt(8, 190, 8);
        for (var pos : BlockPos.betweenClosed(bottom.offset(-4, -1, -4), bottom.offset(4, 3, 4)))
            if (pos.getY() < bottom.getY() || Math.abs(pos.getX() - bottom.getX()) >= 3
                    || Math.abs(pos.getZ() - bottom.getZ()) >= 3)
                level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        var worker = resident(test, bottom);
        test.succeedWhen(() -> {
            test.assertTrue(worker.onGround() && worker.getY() >= bottom.getY() + 4
                    && (Math.abs(worker.getBlockX() - bottom.getX()) >= 3 || Math.abs(worker.getBlockZ() - bottom.getZ()) >= 3),
                    "Worker still inside a five-wide pit: " + worker.position() + " base=" + bottom + " remaining="
                            + worker.getPersistentData().getInt("AstraRescueStone") + " path=" + worker.getNavigation().getTargetPos());
            int placed = 0;
            for (var pos : BlockPos.betweenClosed(bottom.offset(-2, 0, -2), bottom.offset(2, 3, 2)))
                if (level.getBlockState(pos).is(Blocks.COBBLESTONE)) placed++;
            test.assertTrue(placed == 3 && worker.getPersistentData().getInt("AstraRescueStone") == 1,
                    "Expected a single three-block escape column, got " + placed);
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_gather_return", timeoutTicks = 340)
    public static void workerReturnsDroppedGemsToAChestAcrossTheStreet(GameTestHelper test) {
        collectAndReturn(test, false);
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_hauler_return", timeoutTicks = 340)
    public static void hiredHaulerCanUseAnOrdinaryChestWhenNoMarkersExist(GameTestHelper test) {
        collectAndReturn(test, true);
    }

    private static void collectAndReturn(GameTestHelper test, boolean hired) {
        var level = test.getLevel();
        var start = new ChunkPos(test.absolutePos(BlockPos.ZERO)).getBlockAt(7, hired ? 164 : 154, 8);
        for (var pos : BlockPos.betweenClosed(start.offset(-7, -1, -2), start.offset(10, -1, 2)))
            level.setBlockAndUpdate(pos, Blocks.STONE_BRICKS.defaultBlockState());
        var dest = start.west(5);
        level.setBlockAndUpdate(dest, Blocks.CHEST.defaultBlockState());
        var chest = (Container) level.getBlockEntity(dest);
        var full = start.east(4).south();
        level.setBlockAndUpdate(full, Blocks.BARREL.defaultBlockState());
        var barrel = (Container) level.getBlockEntity(full);
        for (int slot = 0; slot < barrel.getContainerSize(); slot++) barrel.setItem(slot, new ItemStack(Items.DIRT, 64));
        var worker = resident(test, start);
        if (hired) {
            var data = BandData.get(level);
            var band = new BandData.Band(UUID.randomUUID());
            data.add(band);
            var member = new BandData.Member("Sorter", BandData.Profession.HAULER, BandData.TradeTheme.GEAR);
            data.addHand(band, worker.getUUID(), member);
            band.order = BandData.Order.WORK;
            worker.syncBand(band, member);
        }
        var drop = new ItemEntity(level, start.getX() + 9.5, start.getY() + .1, start.getZ() + .5, new ItemStack(Items.EMERALD, 7));
        drop.setDeltaMovement(Vec3.ZERO);
        drop.setDefaultPickUpDelay();
        level.addFreshEntity(drop);
        test.succeedWhen(() -> {
            test.assertTrue(drop.isRemoved() && chest.countItem(Items.EMERALD) == 7
                    && worker.valuables.countItem(Items.EMERALD) == 0 && worker.distanceToSqr(dest.getCenter()) < 9,
                    "Expected a complete pickup and delivery: drop=" + drop.isAlive() + " bag="
                            + worker.valuables.countItem(Items.EMERALD) + " chest=" + chest.countItem(Items.EMERALD)
                            + " worker=" + worker.position());
            test.assertTrue(barrel.countItem(Items.DIRT) == 64 * barrel.getContainerSize(), "Full store contents changed");
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_ledge", timeoutTicks = 270)
    public static void residentBuildsBesideAnImpassableLedgeToReachAnEnemy(GameTestHelper test) {
        var level = test.getLevel();
        var start = new ChunkPos(test.absolutePos(BlockPos.ZERO)).getBlockAt(4, 141, 8);
        for (var pos : BlockPos.betweenClosed(start.offset(-2, -1, -3), start.offset(9, -1, 3)))
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        var ledge = start.east(6);
        for (var pos : BlockPos.betweenClosed(ledge.north(2), ledge.offset(2, 3, 2)))
            level.setBlockAndUpdate(pos, Blocks.BEDROCK.defaultBlockState());
        var worker = resident(test, start);
        worker.getPersistentData().putBoolean("AstraNpcEquipmentIssued", true);
        worker.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        worker.setYRot(-90);
        worker.setYHeadRot(-90);
        var enemy = EntityType.ZOMBIE.create(level);
        enemy.setNoAi(true);
        enemy.setPos(Vec3.atBottomCenterOf(ledge.above(4)));
        enemy.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        level.addFreshEntity(enemy);
        // At night, a villager will defend against an immediate threat instead
        // of hunting an idle monster just because it is visible.
        enemy.setTarget(worker);
        worker.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, enemy.getEyePosition());
        test.assertTrue(worker.brain.canAcquire(enemy), "The ledge must leave the attacker's head visible");
        test.onEachTick(() -> {
            if (worker.getTarget() == null) worker.getLookControl().setLookAt(enemy, 30, 30);
        });
        test.succeedWhen(() -> {
            test.assertTrue(enemy.getLastHurtByMob() == worker && worker.getY() >= ledge.getY() + 3,
                    "Resident failed to reach the ledge: " + worker.position() + ", target=" + worker.getTarget()
                            + ", reserve=" + worker.getPersistentData().getInt("AstraRescueStone"));
            test.assertTrue(level.getBlockState(ledge.above(3)).is(Blocks.BEDROCK)
                    && level.getBlockState(ledge.west().above(2)).is(Blocks.COBBLESTONE)
                    && worker.getPersistentData().contains("AstraRescueStone"), "Expected a real climb beside the intact ledge");
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_stand_interruption", timeoutTicks = 300)
    public static void workerTakesDownStandWhenAnotherBuilderFinishes(GameTestHelper test) {
        interruptRoof(test, Interruption.ANOTHER_BUILDER);
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_roof_fuse", timeoutTicks = 380)
    public static void resumesRoofBeforeEasierWorkAfterDanger(GameTestHelper test) {
        interruptRoof(test, Interruption.DANGER);
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_roof_reload", timeoutTicks = 440)
    public static void remembersRoofAndStandAfterReloadAwayFromSite(GameTestHelper test) {
        interruptRoof(test, Interruption.RELOAD);
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_roof_over_gap", timeoutTicks = 440)
    public static void keepsTheWorkStandOutOfAnotherRepair(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO));
        var home = chunk.getBlockAt(8, 281, 8);
        for (var p : BlockPos.betweenClosed(home.offset(-5, -1, -5), home.offset(5, -1, 5)))
            level.setBlockAndUpdate(p, Blocks.SMOOTH_STONE.defaultBlockState());
        var town = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
        town.rememberFootprint(List.of(new BoundingBox(home.getX() - 5, home.getY() - 2, home.getZ() - 5,
                home.getX() + 5, home.getY() + 10, home.getZ() + 5)));
        var roof = home.west().above(8);
        level.setBlockAndUpdate(roof.west(), Blocks.OAK_PLANKS.defaultBlockState());
        level.setBlockAndUpdate(roof, Blocks.OAK_PLANKS.defaultBlockState());
        // The builder is standing in the broken fence, the nearest spot to raise a stand for the roof.
        var worker = resident(test, home);
        worker.setHomeVillage(town.id);
        worker.getInventory().addItem(new ItemStack(Items.OAK_PLANKS));
        level.setBlockAndUpdate(home, Blocks.OAK_FENCE.defaultBlockState());
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "FenceMiner"));
        player.setGameMode(GameType.CREATIVE);
        test.assertTrue(player.gameMode.destroyBlock(roof) && player.gameMode.destroyBlock(home), "Could not open both gaps");
        var raised = new boolean[1];
        test.onEachTick(() -> {
            NpcEmergency.prune(level);
            if (level.isEmptyBlock(roof) && worker.getPersistentData().getInt("AstraRescueStone") == 3) raised[0] = true;
        });
        test.succeedWhen(() -> {
            test.assertTrue(raised[0] && level.getBlockState(roof).is(Blocks.OAK_PLANKS), "The roof was not repaired from a stand: raised=" + raised[0]
                    + ", roof=" + level.getBlockState(roof) + ", fence=" + level.getBlockState(home) + ", at " + worker.position() + " "
                    + worker.getPersistentData());
            test.assertTrue(level.getBlockState(home).is(Blocks.OAK_FENCE), "The stand made the broken fence look repaired");
        });
    }

    private enum Interruption { ANOTHER_BUILDER, DANGER, RELOAD }

    private static void interruptRoof(GameTestHelper test, Interruption event) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO));
        var home = chunk.getBlockAt(8, 245 + event.ordinal() * 12, 8);
        for (var p : BlockPos.betweenClosed(home.offset(-5, -1, -5), home.offset(5, -1, 5)))
            level.setBlockAndUpdate(p, Blocks.SMOOTH_STONE.defaultBlockState());
        var town = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
        town.rememberFootprint(List.of(new BoundingBox(home.getX() - 5, home.getY() - 2, home.getZ() - 5,
                home.getX() + 5, home.getY() + 10, home.getZ() + 5)));
        var worker = resident(test, home);
        worker.setHomeVillage(town.id);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "RoofMiner"));
        player.setGameMode(GameType.CREATIVE);
        var roof = home.west().above(8);
        var floor = home.east(3).below();
        level.setBlockAndUpdate(roof.west(), Blocks.OAK_PLANKS.defaultBlockState());
        level.setBlockAndUpdate(roof, Blocks.OAK_PLANKS.defaultBlockState());
        worker.getInventory().addItem(new ItemStack(Items.OAK_PLANKS));
        test.assertTrue(player.gameMode.destroyBlock(roof), "Could not open the roof");
        var id = worker.getUUID();
        var interrupted = new boolean[1];
        test.onEachTick(() -> {
            if (interrupted[0] && level.isEmptyBlock(roof))
                test.assertTrue(level.isEmptyBlock(floor), "A newer, easier floor job displaced the roof repair");
        });
        test.startSequence().thenWaitUntil(() -> test.assertTrue(
                        worker.getPersistentData().getInt("AstraRescueStone") == 3, "No work stand built"))
                .thenExecute(() -> {
                    test.assertTrue(player.gameMode.destroyBlock(floor), "Could not open the floor");
                    interrupted[0] = true;
                    if (event == Interruption.ANOTHER_BUILDER) {
                        level.setBlockAndUpdate(roof, Blocks.OAK_PLANKS.defaultBlockState());
                    } else if (event == Interruption.DANGER) {
                        // A fuse inside hearing distance but outside the evacuation radius pauses work.
                        var fuse = new PrimedTnt(level, worker.getX() + 16, worker.getY(), worker.getZ(), null);
                        fuse.setFuse(90);
                        fuse.setNoGravity(true);
                        fuse.setDeltaMovement(Vec3.ZERO);
                        level.addFreshEntity(fuse);
                        worker.heardFuse(fuse);
                        test.runAfterDelay(28, () -> {
                            test.assertTrue(level.isEmptyBlock(roof)
                                            && worker.getPersistentData().getInt("AstraRescueStone") == 3,
                                    "Kept building during the alarm");
                            fuse.discard();
                        });
                    } else {
                        var save = worker.saveWithoutId(new net.minecraft.nbt.CompoundTag());
                        worker.discard();
                        // Reload while the previous instance's 40-tick work reservation is still live.
                        test.runAfterDelay(22, () -> {
                            var restored = (HandEntity) EntityType.VILLAGER.create(level);
                            restored.load(save);
                            restored.setPos(Vec3.atBottomCenterOf(home.south(4)));
                            restored.setDeltaMovement(Vec3.ZERO);
                            restored.setHomeVillage(town.id);
                            test.assertTrue(level.addFreshEntity(restored), "Could not restore the builder");
                        });
                    }
                }).thenWaitUntil(() -> {
                    var builder = (HandEntity) level.getEntity(id);
                    test.assertTrue(builder != null && level.getBlockState(roof).is(Blocks.OAK_PLANKS),
                            "Never returned to the unfinished roof");
                    test.assertTrue(builder.getPersistentData().getInt("AstraRescueStone") == 4
                                    && builder.onGround() && builder.getBlockY() == home.getY(),
                            "Abandoned work stand: " + builder.position());
                    test.assertTrue(level.getBlockState(floor).is(Blocks.SMOOTH_STONE), "No follow-up repair");
                    for (var p : BlockPos.betweenClosed(home.offset(-4, 0, -4), home.offset(4, 4, 4)))
                        test.assertTrue(!level.getBlockState(p).is(Blocks.COBBLESTONE), "Abandoned support " + p);
                }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_opening_mid_jump", timeoutTicks = 180)
    public static void escapeStopsWhenAWalkableExitOpens(GameTestHelper test) {
        var level = test.getLevel();
        var bottom = pit(test, 1, 198);
        var worker = resident(test, bottom);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(worker.getY() > bottom.getY() + .1
                        && level.isEmptyBlock(bottom), "The escape jump never started"))
                .thenExecute(() -> {
                    for (int i = 1; i <= 2; i++) {
                        for (int y = 0; y < 3; y++) level.removeBlock(bottom.west(i).above(y), false);
                        level.setBlockAndUpdate(bottom.west(i).below(), Blocks.DIRT_PATH.defaultBlockState());
                    }
                }).thenIdle(55).thenExecute(() -> {
                    test.assertTrue(level.isEmptyBlock(bottom) && !worker.getPersistentData().contains("AstraRescueStone"),
                            "Worker built a pillar despite an open village path");
                }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_escape_redirect", timeoutTicks = 180)
    public static void interruptedRescueDoesNotBuildBesideAnUnrelatedWall(GameTestHelper test) {
        var level = test.getLevel();
        var bottom = pit(test, 3, 207);
        var road = bottom.above(10);
        for (var p : BlockPos.betweenClosed(road.offset(-5, -1, -5), road.offset(5, 1, 5))) {
            if (p.getY() < road.getY() || p.getX() > road.getX())
                level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        }
        var worker = resident(test, bottom);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(!worker.getNavigation().isDone(),
                        "Worker never started for the pit edge"))
                .thenExecute(() -> {
                    worker.getNavigation().stop();
                    worker.moveTo(road, 0, 0);
                    worker.setOnGround(true);
                    worker.setDeltaMovement(Vec3.ZERO);
                }).thenIdle(55).thenExecute(() -> {
                    test.assertTrue(level.isEmptyBlock(road) && !worker.getPersistentData().contains("AstraRescueStone"),
                            "An interrupted escape built a pillar at the new location");
                }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_resume_cargo", timeoutTicks = 320)
    public static void haulerResumesTheSameDeliveryAfterEscaping(GameTestHelper test) {
        var level = test.getLevel();
        var bottom = pit(test, 1, 231);
        var dest = bottom.above(3).west(5);
        for (var p : BlockPos.betweenClosed(dest.below().north(), dest.below().south().east(2)))
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(dest, Blocks.CHEST.defaultBlockState());
        var chest = (Container) level.getBlockEntity(dest);
        var worker = resident(test, dest.east());
        var data = BandData.get(level);
        var band = new BandData.Band(UUID.randomUUID());
        data.add(band);
        var member = new BandData.Member("Porter", BandData.Profession.HAULER, BandData.TradeTheme.GEAR);
        data.addHand(band, worker.getUUID(), member);
        band.order = BandData.Order.WORK;
        band.strongbox = net.minecraft.core.GlobalPos.of(level.dimension(), dest);
        worker.syncBand(band, member);
        worker.jobs.receive(new ItemStack(Items.EMERALD, 7),
                net.minecraft.core.GlobalPos.of(level.dimension(), bottom.east(5)), band.strongbox);
        worker.jobs.work(worker); // Already in range, about to insert, when the floor gives way.
        worker.moveTo(bottom, 0, 0);
        worker.setOnGround(true);
        test.onEachTick(() -> test.assertTrue(worker.jobs.isCarrying() || chest.countItem(Items.EMERALD) == 7,
                "Worker abandoned cargo instead of walking back to the original chest"));
        test.succeedWhen(() -> {
            test.assertTrue(level.getBlockState(bottom.above()).is(Blocks.COBBLESTONE)
                            && worker.getPersistentData().getInt("AstraRescueStone") == 2,
                    "Hauler failed to climb out with exactly two steps at " + worker.position());
            test.assertTrue(!worker.jobs.isCarrying() && chest.countItem(Items.EMERALD) == 7
                            && worker.valuables.countItem(Items.EMERALD) == 0,
                    "Interrupted delivery lost or duplicated cargo at " + worker.position());
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_partial_step_exit")
    public static void raisedSlabIsAnExitNotAPit(GameTestHelper test) {
        var level = test.getLevel();
        var feet = pit(test, 1, 184);
        for (int i = 1; i <= 2; i++) {
            level.setBlockAndUpdate(feet.west(i), Blocks.STONE_SLAB.defaultBlockState());
            level.removeBlock(feet.west(i).above(), false);
            level.removeBlock(feet.west(i).above(2), false);
        }
        var worker = resident(test, feet);
        worker.setOnGround(true);
        var rescue = new cn.minerealms.astracivilization.storage.NpcRescue(worker, List::of, () -> true, pos -> true);
        test.assertTrue(!rescue.tick(level) && !rescue.inJump(), "A half-block step started an escape");
        test.succeed();
    }

    private static BlockPos pit(GameTestHelper test, int radius, int y) {
        var bottom = new ChunkPos(test.absolutePos(BlockPos.ZERO)).getBlockAt(8, y, 8);
        int width = radius + 1;
        for (var p : BlockPos.betweenClosed(bottom.offset(-width, -1, -width), bottom.offset(width, 2, width)))
            if (p.getY() < y || Math.abs(p.getX() - bottom.getX()) >= radius
                    || Math.abs(p.getZ() - bottom.getZ()) >= radius)
                test.getLevel().setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        return bottom;
    }

    private static HandEntity resident(GameTestHelper test, BlockPos pos) {
        var level = test.getLevel();
        var hand = (HandEntity) EntityType.VILLAGER.create(level);
        hand.setPos(Vec3.atBottomCenterOf(pos));
        hand.setProfession(BandData.Profession.HAULER);
        level.addFreshEntity(hand);
        return hand;
    }
}
