package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcEmergency;
import cn.minerealms.astracivilization.storage.NpcTask;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class HandWorkshopTests {
    private static final class Site {
        final ServerLevel level;
        final BlockPos center, hole;
        final BlockState original = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST);
        final VillageTerritories.Territory town;
        final HandEntity builder;

        Site(GameTestHelper test, int height) {
            this(test, height, true);
        }

        Site(GameTestHelper test, int height, boolean damagedStair) {
            this(test,height,damagedStair,null);
        }

        Site(GameTestHelper test,int height,boolean damagedStair,Direction isolation) {
            level = test.getLevel();
            var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO));
            center = chunk.getBlockAt(8, height, 8);
            hole = center.east(4).above();
            for (var pos : BlockPos.betweenClosed(center.offset(-7, -1, -7), center.offset(7, -1, 7)))
                level.setBlockAndUpdate(pos, Blocks.STONE_BRICKS.defaultBlockState());
            // Make the obstacle before recording the town. It must not become
            // another repair task. The new approach planner can reach diagonally
            // and from the second ring, so a one-block moat is no longer sealed.
            if (isolation!=null) {
                var island=center.east(2).relative(isolation,4).below();
                for (var p:BlockPos.betweenClosed(island.offset(-2,0,-2),island.offset(2,0,2)))
                    if (!p.equals(island)) level.removeBlock(p,false);
            }
            town = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
            town.rememberFootprint(List.of(new BoundingBox(center.getX() - 7, height - 2, center.getZ() - 7,
                    center.getX() + 7, height + 5, center.getZ() + 7)));
            level.setBlockAndUpdate(hole.below(), Blocks.STONE_BRICKS.defaultBlockState());
            if (damagedStair) {
                level.setBlockAndUpdate(hole, original);
                NpcEmergency.trackRepair(level, hole, original);
                level.removeBlock(hole, false);
            }
            builder = worker(center.east(2), BandData.Profession.FARMHAND);
        }

        HandEntity worker(BlockPos at, BandData.Profession job) {
            var worker = (HandEntity) EntityType.VILLAGER.create(level);
            worker.setPos(Vec3.atBottomCenterOf(at));
            worker.setHomeVillage(town.id);
            worker.setProfession(job);
            level.addFreshEntity(worker);
            return worker;
        }

        Container store(BlockPos pos, ItemStack... stacks) {
            level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
            var box = (Container) level.getBlockEntity(pos);
            for (int i = 0; i < stacks.length; i++) box.setItem(i, stacks[i]);
            return box;
        }

        void repaired(GameTestHelper test) {
            test.assertTrue(level.getBlockState(hole).equals(original),
                    "Expected west-facing oak stair, found " + level.getBlockState(hole) + ", builder " + builder.position());
        }
    }

    @GameTest(template = "hand_meadow", batch = "wood_roles", timeoutTicks = 200)
    public static void aTownFillsOneVacancyAtATime(GameTestHelper test) {
        var site = new Site(test, 259, false);
        var residents = new java.util.ArrayList<HandEntity>();
        for (int i = 0; i < 6; i++) {
            var member = site.worker(site.center.offset(i - 3, 0, 3), BandData.Profession.TRADER);
            member.setNoAi(true);
            residents.add(member);
        }
        site.builder.setNoAi(true);
        Runnable census = () -> cn.minerealms.astracivilization.storage.NpcFarm.census(
                site.level, site.center.asLong(), () -> residents, VillageFarming::balance);
        census.run();
        test.startSequence().thenIdle(125).thenExecute(() -> {
            census.run();
            test.assertTrue(residents.stream().filter(h -> h.profession() == BandData.Profession.FARMHAND).count() == 1
                    && residents.stream().filter(h -> h.profession() == BandData.Profession.TRADER).count() == 5,
                    "One missing farmer triggered multiple job changes");
            for (int i = 0; i < 5; i++) VillageFarming.balance(residents);
            test.assertTrue(residents.stream().map(HandEntity::profession).distinct().count() == 4,
                    "A missing trade was never staffed");
            test.assertTrue(residents.stream().filter(h -> h.profession() == BandData.Profession.TRADER).count() == 2
                    && VillageFarming.balance(residents) == null, "An uneven trade split or endless retraining");
        }).thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="ladder_alternative",timeoutTicks=480)
    public static void scarceOakDoesNotHideSpruce(GameTestHelper test) {
        var site=new Site(test,220,false);
        var pos=site.hole;
        var store=site.store(site.center.west(),new ItemStack(Items.OAK_PLANKS),new ItemStack(Items.SPRUCE_LOG));
        site.level.setBlockAndUpdate(pos.east(),Blocks.STONE_BRICKS.defaultBlockState());
        var ladder=Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING,Direction.WEST);
        site.level.setBlockAndUpdate(pos,ladder);
        NpcEmergency.trackRepair(site.level,pos,ladder);
        site.level.removeBlock(pos,false);
        test.succeedWhen(()->{
            var bag=site.builder.getInventory();
            test.assertTrue(site.level.getBlockState(pos).equals(ladder),"Didn't repair ladder "+site.builder.getPersistentData().getCompound(NpcTask.KEY));
            test.assertTrue(store.countItem(Items.OAK_PLANKS)==1 && store.countItem(Items.SPRUCE_LOG)==0
                && bag.countItem(Items.STICK)==1 && bag.countItem(Items.LADDER)==2,"Incorrect timber accounting "+bag);
        });
    }

    @GameTest(template = "hand_meadow", batch = "wood_chain", timeoutTicks = 640)
    public static void directAreaMiningRestoresEveryPart(GameTestHelper test) {
        var site = new Site(test, 234, false);
        var level = site.level;
        site.builder.setProfession(BandData.Profession.TRADER);
        var pos = site.center.east(4);
        var stock = site.store(site.center.west(2), new ItemStack(Items.STRIPPED_SPRUCE_LOG),
                new ItemStack(Items.SPRUCE_LOG, 2), new ItemStack(Items.BIRCH_LOG, 5));
        var door = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST)
                .setValue(DoorBlock.HINGE, DoorHingeSide.RIGHT);
        var upper = door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        level.setBlock(pos, door, 18);
        level.setBlock(pos.above(), upper, 18);
        level.setBlockAndUpdate(pos.north(), Blocks.SPRUCE_TRAPDOOR.defaultBlockState());
        level.setBlockAndUpdate(pos.south(), Blocks.DIRT.defaultBlockState());
        level.setBlockAndUpdate(pos.south(2), Blocks.COBBLESTONE.defaultBlockState());
        level.setBlockAndUpdate(pos.south(3), Blocks.BLUE_WOOL.defaultBlockState());
        // A chained tool can remove the other positions with no secondary BreakEvent.
        var player = new net.neoforged.neoforge.common.util.FakePlayer(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "AreaMiner"));
        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        test.assertTrue(player.gameMode.destroyBlock(pos.above()), "Door break failed");
        level.removeBlock(pos.north(), false);
        level.setBlockAndUpdate(pos.south(), Blocks.AIR.defaultBlockState());
        level.removeBlock(pos.south(2), false);
        level.removeBlock(pos.south(3), false);
        test.succeedWhen(() -> {
            test.assertTrue(level.getBlockState(pos).equals(door) && level.getBlockState(pos.above()).equals(upper)
                    && level.getBlockState(pos.north()).is(Blocks.SPRUCE_TRAPDOOR) && level.getBlockState(pos.south()).is(Blocks.DIRT)
                    && level.getBlockState(pos.south(2)).is(Blocks.COBBLESTONE) && level.getBlockState(pos.south(3)).is(Blocks.BLUE_WOOL),
                    "Area damage only partially repaired " + site.builder.getPersistentData().getCompound(NpcTask.KEY));
            var inventory = site.builder.getInventory();
            test.assertTrue(stock.countItem(Items.BIRCH_LOG) == 5 && stock.countItem(Items.SPRUCE_LOG) == 0
                    && stock.countItem(Items.STRIPPED_SPRUCE_LOG) == 0 && inventory.countItem(Items.SPRUCE_DOOR) == 2
                    && inventory.countItem(Items.SPRUCE_TRAPDOOR) == 1, "Wrong timber or duplicate door charge");
        });
    }

    @GameTest(template = "hand_meadow", batch = "wood_fence", timeoutTicks = 550)
    public static void guardMakesFenceAndGateWithoutAHauler(GameTestHelper test) {
        var site = new Site(test, 236, false);
        site.builder.setProfession(BandData.Profession.WARDEN);
        var pos = site.center.east(4);
        var gate = Blocks.DARK_OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.WEST);
        var stock = site.store(site.center.west(2), new ItemStack(Items.DARK_OAK_PLANKS, 10));
        site.level.setBlockAndUpdate(pos, gate);
        site.level.setBlockAndUpdate(pos.north(), Blocks.DARK_OAK_FENCE.defaultBlockState());
        site.level.removeBlock(pos.north(), false);
        site.level.removeBlock(pos, false);
        test.succeedWhen(() -> {
            test.assertTrue(site.level.getBlockState(pos).equals(gate)
                    && site.level.getBlockState(pos.north()).is(Blocks.DARK_OAK_FENCE),
                    "Guard failed to rebuild joinery " + site.builder.getPersistentData().getCompound(NpcTask.KEY));
            var inventory = site.builder.getInventory();
            test.assertTrue(stock.isEmpty() && inventory.countItem(Items.DARK_OAK_FENCE) == 2
                    && inventory.countItem(Items.STICK) == 2, "Fence/gate recipe did not conserve planks and sticks");
        });
    }

    @GameTest(template = "hand_meadow", batch = "wood_blast", timeoutTicks = 560)
    public static void repairTimberAfterTntDetonation(GameTestHelper test) {
        var site = new Site(test, 272, false);
        var level = site.level;
        var wall = site.center.east(4);
        site.builder.setPos(Vec3.atBottomCenterOf(site.center.west(4)));
        site.builder.getInventory().addItem(new ItemStack(Items.OAK_PLANKS, 2));
        level.setBlockAndUpdate(wall, Blocks.OAK_PLANKS.defaultBlockState());
        level.setBlockAndUpdate(wall.above(), Blocks.OAK_PLANKS.defaultBlockState());
        var tnt = new net.minecraft.world.entity.item.PrimedTnt(level,
                wall.getX() + .5, wall.getY() + .5, wall.getZ() + .5, null);
        tnt.setFuse(3);
        tnt.setNoGravity(true);
        tnt.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(tnt);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(tnt.isRemoved() && level.isEmptyBlock(wall)
                && level.isEmptyBlock(wall.above()), "TNT did not breach both planks"))
                .thenWaitUntil(() -> test.assertTrue(level.getBlockState(wall).is(Blocks.OAK_PLANKS)
                        && level.getBlockState(wall.above()).is(Blocks.OAK_PLANKS),
                        "Missing post-blast repair " + site.builder.getPersistentData().getCompound(NpcTask.KEY)))
                .thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "wood_debris", timeoutTicks = 420)
    public static void debrisAndTntDoNotEraseRepairs(GameTestHelper test) {
        var site = new Site(test, 238, false);
        var level = site.level;
        var hole = site.center.east(4);
        var other = hole.north(2);
        var junk = hole.south(2);
        site.builder.getInventory().addItem(new ItemStack(Items.ACACIA_PLANKS, 2));
        for (var pos : List.of(hole, other)) {
            level.setBlockAndUpdate(pos, Blocks.ACACIA_PLANKS.defaultBlockState());
            level.removeBlock(pos, false);
        }
        level.setBlockAndUpdate(junk.below(), Blocks.DIRT.defaultBlockState());
        for (var pos : List.of(hole, junk)) {
            level.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState());
            NpcEmergency.trackObstruction(level, pos, Blocks.AIR.defaultBlockState(), level.getBlockState(pos));
        }
        level.setBlockAndUpdate(other, Blocks.TNT.defaultBlockState());
        test.startSequence().thenWaitUntil(() -> test.assertTrue(!level.getBlockState(other).is(Blocks.TNT), "TNT ignored"))
                .thenWaitUntil(() -> test.assertTrue(level.getBlockState(hole).is(Blocks.ACACIA_PLANKS)
                        && level.getBlockState(other).is(Blocks.ACACIA_PLANKS) && level.isEmptyBlock(junk)
                        && level.getBlockState(junk.below()).is(Blocks.DIRT), "Cleanup lost the original repair order"))
                .thenIdle(45).thenExecute(() -> test.assertTrue(level.isEmptyBlock(junk)
                        && site.builder.getInventory().countItem(Items.ACACIA_PLANKS) == 0, "Rebuilt player debris"))
                .thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "work_snow_team", timeoutTicks = 300)
    public static void neighborsSweepAndSupplyASnowedInRepair(GameTestHelper test) {
        var site = new Site(test, 204);
        var snow = Blocks.SNOW.defaultBlockState();
        site.level.setBlockAndUpdate(site.hole, snow);
        var street = site.center.south(3);
        site.level.setBlockAndUpdate(street, snow);
        var store = site.store(site.center.west(5), new ItemStack(Items.OAK_LOG, 3));
        // The builder claims the repair first. The carpenter and sweeper then
        // share a work site without consuming two sets of materials.
        test.runAfterDelay(38, () -> {
            test.assertTrue(site.level.getBlockState(site.hole).is(Blocks.SNOW), "Repair lost its snow cover too early");
            var carpenter = site.worker(site.center.south(1), BandData.Profession.HAULER);
            var helper = site.worker(site.center.east(3).south(), BandData.Profession.FARMHAND);
            test.startSequence().thenWaitUntil(() -> {
                test.assertTrue(site.level.isEmptyBlock(site.hole)
                        && helper.getPersistentData().getCompound(NpcTask.KEY).getLong("SUCCESS") > 0,
                        "No helper cleared the repair site while waiting for the carpenter");
            }).thenWaitUntil(() -> {
                site.repaired(test);
                test.assertTrue(site.level.isEmptyBlock(street) && store.countItem(Items.OAK_LOG) == 1
                                && carpenter.getInventory().countItem(Items.OAK_STAIRS) == 3,
                        "Duplicate material withdrawal, blocked street or no delivery");
            }).thenSucceed();
        });
    }

    @GameTest(template = "hand_meadow", batch = "work_snow_priority", timeoutTicks = 120)
    public static void snowWorkersRespectClaimsAndRecheckTheGround(GameTestHelper test) {
        var site = new Site(test, 211);
        var a = site.builder;
        var b = site.worker(site.center.west(), BandData.Profession.FARMHAND);
        a.setNoAi(true);
        b.setNoAi(true);
        var level = site.level;
        var road = site.center.north();
        var entry = site.center.south();
        var drift = Blocks.SNOW.defaultBlockState().setValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS, 5);
        var garden = site.center.west(2);
        var outside = site.center.west(3);
        var solid = site.center.north(2);
        level.setBlockAndUpdate(road, drift);
        level.setBlockAndUpdate(garden.below(), Blocks.GRASS_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(garden, drift);
        level.setBlockAndUpdate(outside, drift);
        level.setBlockAndUpdate(solid, Blocks.SNOW_BLOCK.defaultBlockState());
        level.setBlock(site.center.south(2), Blocks.OAK_DOOR.defaultBlockState(), 18);
        level.setBlockAndUpdate(entry, Blocks.SNOW.defaultBlockState());
        var first = new NpcEmergency(a);
        var second = new NpcEmergency(b);
        java.util.function.Predicate<BlockPos> boundary = p -> !p.equals(outside) && !p.equals(site.hole);
        test.assertTrue(first.begin(level, boundary, site.town.id), "Did not notice the snow");
        test.assertTrue(a.getPersistentData().getCompound(NpcTask.KEY).getLong("Site") == entry.asLong(),
                "Clear entrances before open street");
        test.assertTrue(!second.begin(level, boundary, site.town.id), "Duplicate crew at one doorway");
        first.stop();
        test.startSequence().thenIdle(42).thenExecute(() -> {
            test.assertTrue(second.begin(level, boundary, site.town.id), "Vacated snow job was not reclaimed");
            second.advance(level, boundary);
            test.assertTrue(level.isEmptyBlock(entry), "Entrance still blocked");
            test.assertTrue(first.begin(level, boundary, site.town.id), "Street not reclaimed");
            level.setBlockAndUpdate(road, Blocks.BARREL.defaultBlockState());
            first.advance(level, boundary);
            test.assertTrue(level.getBlockState(road).is(Blocks.BARREL) && level.getBlockState(garden).equals(drift)
                    && level.getBlockState(outside).equals(drift) && level.getBlockState(solid).is(Blocks.SNOW_BLOCK),
                    "Digging outside the work order");
        }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "work_snow_solo", timeoutTicks = 190)
    public static void loneWorkerKeepsRepairThroughSnowAndPruning(GameTestHelper test) {
        var site = new Site(test, 217);
        site.builder.getInventory().addItem(new ItemStack(Items.OAK_STAIRS));
        site.level.setBlockAndUpdate(site.hole, Blocks.SNOW.defaultBlockState());
        test.runAfterDelay(4, () -> NpcEmergency.prune(site.level));
        test.succeedWhen(() -> {
            site.repaired(test);
            test.assertTrue(site.builder.getInventory().countItem(Items.OAK_STAIRS) == 0,
                    "Snow replaced without a real part");
        });
    }

    @GameTest(template = "hand_meadow", batch = "work_route_learning_north", timeoutTicks = 350)
    public static void learnsWhichNorthernStoreIsReachable(GameTestHelper test) {
        compareRoutes(test, 137, Direction.NORTH);
    }

    @GameTest(template = "hand_meadow", batch = "work_route_learning_south", timeoutTicks = 350)
    public static void learnsWhichSouthernStoreIsReachable(GameTestHelper test) {
        compareRoutes(test, 124, Direction.SOUTH);
    }

    private static void compareRoutes(GameTestHelper test, int height, Direction direction) {
        var site = new Site(test, height,true,direction);
        var worker = site.builder;
        var start = site.center.east(2);
        var near = start.relative(direction, 4);
        var far = start.relative(direction.getOpposite(), 6);
        var island = site.store(near, new ItemStack(Items.OAK_STAIRS));
        var usable = site.store(far, new ItemStack(Items.OAK_STAIRS));
        var data = new net.minecraft.nbt.CompoundTag();
        worker.getPersistentData().put(NpcTask.KEY, data);
        worker.setNoAi(true);
        long[] baseline = new long[4];
        test.startSequence().thenIdle(27).thenExecute(() -> {
            data.putBoolean("IgnoreExperience", true);
            worker.setNoAi(false);
        }).thenWaitUntil(() -> site.repaired(test)).thenExecute(() -> {
            worker.setNoAi(true);
            baseline[0] = data.getLong("ActionFailures");
            baseline[1] = data.getLong("WorkTicks");
            baseline[2] = data.getLong("DecisionNanos");
            baseline[3] = data.getLong("Decisions");
            test.assertTrue(baseline[0] == 1 && island.countItem(Items.OAK_STAIRS) == 1 && usable.isEmpty(),
                    "No real path failure in the control run " + data);
            data.remove("IgnoreExperience");
            // Replay with the same actor, world, goal, start, stock and clock delays.
            worker.getNavigation().stop();
            worker.setPos(Vec3.atBottomCenterOf(start));
            worker.setDeltaMovement(Vec3.ZERO);
            usable.setItem(0, new ItemStack(Items.OAK_STAIRS));
            NpcEmergency.trackRepair(site.level, site.hole, site.original);
            site.level.removeBlock(site.hole, false);
        }).thenIdle(27).thenExecute(() -> worker.setNoAi(false))
                .thenWaitUntil(() -> site.repaired(test)).thenExecute(() -> {
                    long after = data.getLong("ActionFailures") - baseline[0];
                    test.assertTrue(data.getLong("SUCCESS") == 2 && island.countItem(Items.OAK_STAIRS) == 1
                                    && usable.isEmpty() && after == 0,
                            "Learned costs failed to avoid the broken route " + data);
                    org.slf4j.LoggerFactory.getLogger(HandWorkshopTests.class).info(
                            "Workshop comparison {} failures {}/{} workTicks {}/{} decisionNs {}/{} decisions {}/{}",
                            direction, baseline[0], after, baseline[1], data.getLong("WorkTicks") - baseline[1],
                            baseline[2], data.getLong("DecisionNanos") - baseline[2],
                            baseline[3], data.getLong("Decisions") - baseline[3]);
                    var saved = worker.saveWithoutId(new net.minecraft.nbt.CompoundTag());
                    var copy = (HandEntity) EntityType.VILLAGER.create(site.level);
                    copy.load(saved);
                    var learned = copy.getPersistentData().getCompound(NpcTask.KEY).getCompound("Experience");
                    test.assertTrue(learned.size() >= 2 && learned.equals(data.getCompound("Experience")),
                            "Individual action statistics did not survive the entity save/load cycle");
                    // A previously unsuccessful store is now the only supplier. Its path is fixed.
                    worker.setNoAi(true);
                    worker.getNavigation().stop();
                    worker.setPos(Vec3.atBottomCenterOf(start));
                    worker.setDeltaMovement(Vec3.ZERO);
                    for (var p:BlockPos.betweenClosed(near.offset(-2,-1,-2),near.offset(2,-1,2)))
                        site.level.setBlockAndUpdate(p, Blocks.STONE_BRICKS.defaultBlockState());
                    NpcEmergency.trackRepair(site.level, site.hole, site.original);
                    site.level.removeBlock(site.hole, false);
                }).thenIdle(27).thenExecute(() -> worker.setNoAi(false))
                .thenWaitUntil(() -> {
                    site.repaired(test);
                    test.assertTrue(data.getLong("SUCCESS") == 3 && island.isEmpty(),
                            "The actor still avoided a usable source after the route changed " + data);
                }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "work_local_cleanup", timeoutTicks = 95)
    public static void onDutyTraderCanTidyWithoutLeavingThePost(GameTestHelper test) {
        var site = new Site(test, 113);
        site.level.setBlockAndUpdate(site.hole, site.original);
        var worker = site.builder;
        worker.setProfession(BandData.Profession.TRADER);
        worker.setNoAi(true);
        var bin = (net.minecraft.world.level.block.entity.BarrelBlockEntity) site.store(site.center.east(3));
        NeoCivilCompat.named(bin, net.minecraft.network.chat.Component.translatable("container.bandfolk.street_bin"));
        var p = worker.blockPosition().north(2);
        site.level.setBlockAndUpdate(p.below(), Blocks.POLISHED_ANDESITE.defaultBlockState());
        var litter = new ItemEntity(site.level, p.getX() + .5, p.getY(), p.getZ() + .5, new ItemStack(Items.ROTTEN_FLESH, 2));
        var tag = litter.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        tag.putShort("Age", (short) 240);
        litter.load(tag);
        litter.setDeltaMovement(Vec3.ZERO);
        site.level.addFreshEntity(litter);
        var start = worker.position();
        test.runAfterDelay(5, () -> {
            test.assertTrue(worker.brain.tidyWithinReach() && !litter.isAlive(), "Nearby garbage was ignored");
            test.assertTrue(worker.jobs.storeSupplies(site.level, worker, null, false)
                            && bin.countItem(Items.ROTTEN_FLESH) == 2 && worker.position().distanceToSqr(start) < .1
                            && worker.getNavigation().isDone(), "A local cleanup should not require a trip");
            test.succeed();
        });
    }

    @GameTest(template = "hand_meadow", batch = "work_split_supplies", timeoutTicks = 280)
    public static void twoPartialOffersFulfilOneCarpenterOrder(GameTestHelper test) {
        var site = new Site(test, 152);
        test.runAfterDelay(40, () -> {
            var carpenter = site.worker(site.center.south(2), BandData.Profession.HAULER);
            test.runAfterDelay(16, () -> {
                var first = site.worker(site.center.west(3), BandData.Profession.TRADER);
                var second = site.worker(site.center.west(2).south(4), BandData.Profession.TRADER);
                for (var supplier : List.of(first, second)) supplier.getInventory().addItem(new ItemStack(Items.OAK_LOG));
                test.succeedWhen(() -> {
                    site.repaired(test);
                    for (var supplier : List.of(first, second)) {
                        var data = supplier.getPersistentData().getCompound(NpcTask.KEY);
                        test.assertTrue(supplier.getInventory().countItem(Items.OAK_LOG) == 0
                                && data.getCompound("ByGoal").getCompound("SUPPLY").getLong("SUCCESS") == 1,
                                "A supplier was skipped or debited twice " + data);
                    }
                    test.assertTrue(carpenter.getInventory().countItem(Items.OAK_STAIRS) == 3
                            && carpenter.getInventory().countItem(Items.OAK_PLANKS) == 2,
                            "Partial delivery did not produce exactly one batch");
                });
            });
        });
    }

    @GameTest(template = "hand_meadow", batch = "work_missing_stock", timeoutTicks = 490)
    public static void missingStockStopsThenReplansAfterRestock(GameTestHelper test) {
        var site = new Site(test, 182);
        var barrel = site.store(site.center.south(4), new ItemStack(Items.BIRCH_LOG, 5));
        test.startSequence().thenWaitUntil(() -> {
            var data = site.builder.getPersistentData().getCompound(NpcTask.KEY);
            test.assertTrue(data.getLong("FAILED") == 1 && !data.getBoolean("Active")
                    && data.getString("Reason").equals("MISSING") && data.getInt("Missing") == 2
                    && data.getString("Need").equals("minecraft:oak_log"), "Missing material not explained: " + data);
        }).thenIdle(60).thenExecute(() -> {
            var data = site.builder.getPersistentData().getCompound(NpcTask.KEY);
            test.assertTrue(data.getLong("StartedCount") == 1 && site.level.isEmptyBlock(site.hole),
                    "Unchanged work continued spinning");
            barrel.setItem(1, new ItemStack(Items.OAK_PLANKS, 2));
            barrel.setItem(2, new ItemStack(Items.OAK_LOG));
        }).thenWaitUntil(() -> {
            site.repaired(test);
            var data = site.builder.getPersistentData().getCompound(NpcTask.KEY);
            test.assertTrue(data.getLong("SUCCESS") == 1 && data.getLong("FAILED") == 1
                            && data.getLong("DecisionNanos") > 0 && data.getLong("INTERVENED") == 0
                            && barrel.countItem(Items.BIRCH_LOG) == 5 && !data.contains("Need"),
                    "Progress or metrics incorrect: " + data);
        }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "work_perception", timeoutTicks = 260)
    public static void aHiddenStoreBecomesVisibleAfterRemovingAWall(GameTestHelper test) {
        var site = new Site(test, 193);
        var store = site.store(site.center.west(5), new ItemStack(Items.OAK_STAIRS));
        for (var pos : BlockPos.betweenClosed(site.center.west(2).south(7), site.center.west(2).north(7).above(3)))
            site.level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        test.startSequence().thenIdle(62).thenExecute(() -> {
            var data = site.builder.getPersistentData().getCompound(NpcTask.KEY);
            test.assertTrue(data.getString("Action").equals("REQUEST") && data.getLong("ActionFailures") == 0
                    && !store.isEmpty(), "The builder tried to use an unseen store: " + data);
            for (var pos : BlockPos.betweenClosed(site.center.west(2).south(7), site.center.west(2).north(7).above(3)))
                site.level.removeBlock(pos, false);
        }).thenWaitUntil(() -> {
            site.repaired(test);
            test.assertTrue(store.isEmpty(), "The new observation never changed the plan");
        }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_wood_delivery", timeoutTicks = 300)
    public static void carpenterFetchesLogsAndDeliversStairs(GameTestHelper test) {
        var site = new Site(test, 210);
        var store = site.store(site.center.west(6), new ItemStack(Items.OAK_LOG, 3));
        test.runAfterDelay(39, () -> {
            test.assertTrue(site.level.isEmptyBlock(site.hole), "A stock token replaced a missing stair");
            var carpenter = site.worker(site.center.south(2), BandData.Profession.HAULER);
            test.startSequence().thenWaitUntil(() -> {
                test.assertTrue(carpenter.getInventory().countItem(Items.OAK_PLANKS) > 0,
                        "The carpenter never converted the logs to planks, worker " + carpenter.position());
                test.assertTrue(site.level.isEmptyBlock(site.hole), "The builder worked before delivery");
            }).thenWaitUntil(() -> {
                site.repaired(test);
                test.assertTrue(store.countItem(Items.OAK_LOG) == 1 && carpenter.getInventory().countItem(Items.OAK_PLANKS) == 2
                        && carpenter.getInventory().countItem(Items.OAK_STAIRS) == 3
                        && site.builder.getInventory().countItem(Items.OAK_STAIRS) == 0,
                        "Logs, offcuts, delivered stair or spare stairs were not conserved");
            }).thenSucceed();
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_wood_request", timeoutTicks = 310)
    public static void carpenterRequestsMissingLogsFromANeighbor(GameTestHelper test) {
        var site = new Site(test, 222);
        var marked = site.store(site.center.north(3), new ItemStack(Items.OAK_LOG, 4));
        var band = new BandData.Band(java.util.UUID.randomUUID());
        BandData.get(site.level).add(band);
        band.strongbox = BandService.canonical(site.level, site.center.north(3));
        test.runAfterDelay(40, () -> {
            var carpenter = site.worker(site.center.south(3), BandData.Profession.HAULER);
            test.runAfterDelay(32, () -> {
                test.assertTrue(site.level.isEmptyBlock(site.hole) && marked.countItem(Items.OAK_LOG) == 4,
                        "A protected store or virtual material was used");
                var supplier = site.worker(site.center.west(4), BandData.Profession.TRADER);
                supplier.getInventory().addItem(new ItemStack(Items.OAK_LOG, 3));
                test.succeedWhen(() -> {
                    site.repaired(test);
                    test.assertTrue(supplier.getInventory().countItem(Items.OAK_LOG) == 1
                                    && marked.countItem(Items.OAK_LOG) == 4
                                    && carpenter.getInventory().countItem(Items.OAK_STAIRS) == 3,
                            "The material request was not fulfilled by the third resident");
                });
            });
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_wood_replace", timeoutTicks = 250)
    public static void missingDropReplansToWarehouse(GameTestHelper test) {
        var site = new Site(test, 234);
        var p = site.center.west(6);
        var drop = new ItemEntity(site.level, p.getX() + .5, p.getY(), p.getZ() + .5, new ItemStack(Items.OAK_STAIRS));
        drop.setNoPickUpDelay();
        drop.setDeltaMovement(Vec3.ZERO);
        site.level.addFreshEntity(drop);
        var backup = site.store(site.center.north(4), new ItemStack(Items.BIRCH_STAIRS, 3));
        test.startSequence().thenWaitUntil(() ->
                test.assertTrue(drop.getPersistentData().hasUUID("AstraLootWorker"), "The loose stair was never targeted"))
                .thenExecute(() -> {
                    drop.discard();
                    backup.setItem(1, new ItemStack(Items.OAK_STAIRS, 2));
                }).thenWaitUntil(() -> {
                    site.repaired(test);
                    test.assertTrue(backup.countItem(Items.OAK_STAIRS) == 1 && backup.countItem(Items.BIRCH_STAIRS) == 3
                            && !drop.getPersistentData().hasUUID("AstraLootWorker"), "Stale claim or wrong species consumed");
                }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_wood_preempt", timeoutTicks = 290)
    public static void urgentJobInterruptsFetchingAndReleasesItsClaim(GameTestHelper test) {
        var site = new Site(test, 246);
        var p = site.center.west(6);
        var drop = new ItemEntity(site.level, p.getX() + .5, p.getY(), p.getZ() + .5, new ItemStack(Items.OAK_STAIRS));
        drop.setNoPickUpDelay();
        drop.setDeltaMovement(Vec3.ZERO);
        site.level.addFreshEntity(drop);
        var hazard = site.center.south(2);
        test.startSequence().thenWaitUntil(() ->
                test.assertTrue(drop.getPersistentData().hasUUID("AstraLootWorker"), "No pending pickup"))
                .thenExecute(() -> site.level.setBlockAndUpdate(hazard, Blocks.TNT.defaultBlockState()))
                .thenWaitUntil(() -> {
                    test.assertTrue(site.level.isEmptyBlock(hazard) && !drop.getPersistentData().hasUUID("AstraLootWorker"),
                            "Hazard did not preempt the route and release the reservation");
                    test.assertTrue(drop.isAlive() && site.level.isEmptyBlock(site.hole), "Repair won over an emergency");
                }).thenWaitUntil(() -> site.repaired(test)).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "work_player_intervention", timeoutTicks = 180)
    public static void onlyPlayerPlacementsCountAsInterventions(GameTestHelper test) {
        var site = new Site(test, 167);
        test.startSequence().thenWaitUntil(() -> {
            var data = site.builder.getPersistentData().getCompound(NpcTask.KEY);
            test.assertTrue(data.getBoolean("Active"), "No repair order");
        }).thenExecute(() -> {
            var player = new net.neoforged.neoforge.common.util.FakePlayer(site.level,
                    new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "RepairNeighbor"));
            player.setPos(site.hole.south(2).getCenter());
            var stack = new ItemStack(Items.STONE);
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
            var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atBottomCenterOf(site.hole),
                    Direction.UP, site.hole.below(), false);
            test.assertTrue(stack.useOn(new net.minecraft.world.item.context.UseOnContext(player,
                    net.minecraft.world.InteractionHand.MAIN_HAND, hit)).consumesAction(), "Could not fill the hole");
        }).thenWaitUntil(() -> {
            var data = site.builder.getPersistentData().getCompound(NpcTask.KEY);
            test.assertTrue(data.getLong("INTERVENED") == 1 && data.getLong("SUCCESS") == 0
                    && data.getLong("FAILED") == 0, "Player intervention was misattributed " + data);
        }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_wood_cancel", timeoutTicks = 170)
    public static void manualRepairCancelsTheSupplyRun(GameTestHelper test) {
        var site = new Site(test, 270);
        var p = site.center.west(6);
        var drop = new ItemEntity(site.level, p.getX() + .5, p.getY(), p.getZ() + .5, new ItemStack(Items.OAK_STAIRS));
        drop.setNoPickUpDelay();
        drop.setDeltaMovement(Vec3.ZERO);
        site.level.addFreshEntity(drop);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(drop.getPersistentData().hasUUID("AstraLootWorker"),
                "The builder never selected a stair"))
                .thenExecute(() -> site.level.setBlockAndUpdate(site.hole, Blocks.STONE.defaultBlockState()))
                .thenIdle(30).thenExecute(() -> {
                    test.assertTrue(site.builder.getPersistentData().getCompound(NpcTask.KEY).getLong("INTERVENED") == 0,
                            "An ordinary block change was counted as player input");
                    test.assertTrue(site.level.getBlockState(site.hole).is(Blocks.STONE)
                                    && drop.isAlive() && !drop.getPersistentData().hasUUID("AstraLootWorker"),
                            "A canceled order overwrote a player block or kept its reservation");
                }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_wood_landing", timeoutTicks = 200)
    public static void landingAfterWithdrawalKeepsTheRepairOrder(GameTestHelper test) {
        var site = new Site(test, 274);
        var builder = site.builder;
        var store = site.store(site.center.west(5), new ItemStack(Items.OAK_STAIRS, 2),
                new ItemStack(Items.OAK_LOG, 2), new ItemStack(Items.OAK_PLANKS, 6));
        test.startSequence().thenWaitUntil(() -> {
            test.assertTrue(store.countItem(Items.OAK_STAIRS) == 1
                    && builder.getInventory().countItem(Items.OAK_STAIRS) == 1, "Waiting for one real withdrawal");
        }).thenExecute(() -> {
            // Reproduce the step down from a one-block ledge just as the return route is requested.
            builder.setPos(builder.getX(), site.center.getY() + .8, builder.getZ());
            builder.setDeltaMovement(0, -.1, 0);
            builder.setOnGround(false);
        }).thenWaitUntil(() -> site.repaired(test)).thenExecute(() -> {
            var task = builder.getPersistentData().getCompound(NpcTask.KEY);
            test.assertTrue(task.getLong("FAILED") == 0 && task.getLong("StartedCount") == 1
                            && task.getLong("SUCCESS") == 1 && store.countItem(Items.OAK_STAIRS) == 1
                            && builder.getInventory().countItem(Items.OAK_STAIRS) == 0
                            && store.countItem(Items.OAK_LOG) == 2 && store.countItem(Items.OAK_PLANKS) == 6,
                    "A brief landing must keep the same job and consume only the reserved stair " + task);
        }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_wood_stock", timeoutTicks = 200)
    public static void existingStairsTakePrecedenceOverManufacturing(GameTestHelper test) {
        var site = new Site(test, 282);
        var store = site.store(site.center.west(4), new ItemStack(Items.OAK_STAIRS, 2),
                new ItemStack(Items.OAK_LOG, 2), new ItemStack(Items.OAK_PLANKS, 6));
        var named = new ItemStack(Items.OAK_STAIRS);
        NeoCivilCompat.named(named, net.minecraft.network.chat.Component.literal("Display sample"));
        var display = site.store(site.center.south(), named);
        test.succeedWhen(() -> {
            site.repaired(test);
            test.assertTrue(store.countItem(Items.OAK_STAIRS) == 1 && store.countItem(Items.OAK_LOG) == 2
                            && store.countItem(Items.OAK_PLANKS) == 6 && display.getItem(0).has(net.minecraft.core.component.DataComponents.CUSTOM_NAME),
                    "The builder should fetch a plain finished stair and preserve special items and ingredients");
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_wood_cost", timeoutTicks = 270)
    public static void nearbyLogsBeatADistantPlankTrip(GameTestHelper test) {
        var site = new Site(test, 258);
        var near = site.store(site.center.south(3), new ItemStack(Items.OAK_LOG, 2));
        var far = site.store(site.center.north(6).west(6), new ItemStack(Items.OAK_PLANKS, 6));
        test.runAfterDelay(40, () -> {
            var carpenter = site.worker(site.center.south(2), BandData.Profession.HAULER);
            test.succeedWhen(() -> {
                site.repaired(test);
                test.assertTrue(far.countItem(Items.OAK_PLANKS) == 6 && near.isEmpty()
                                && carpenter.getInventory().countItem(Items.OAK_PLANKS) == 2,
                        "Workshop did not compare distance against the two extra log conversions");
            });
        });
    }
}
