package cn.minerealms.astrathief;

import cn.minerealms.astrathief.storage.NpcSight;
import com.mojang.authlib.GameProfile;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.fml.ModList;
import net.minecraft.core.registries.BuiltInRegistries;

@GameTestHolder(AstraThief.ID)
@PrefixGameTestTemplate(false)
public final class ThiefGameTests {
    private static final TicketType<ChunkPos> TEST_ROUTE =
            TicketType.create("astrathief_test_route", Comparator.comparingLong(ChunkPos::toLong), 700);
    private static BlockPos nextRaidStart;
    @GameTest(template = "thief_field", batch = "thief_indoor_chest", timeoutTicks = 230)
    public static void thiefEntersAHouseAndRechecksAnEmptiedThenRestockedChest(GameTestHelper test) {
        var start = raidPlatform(test);
        var level = test.getLevel();
        var door = start.east(4);
        var back = door.east(6);
        for (var pos : BlockPos.betweenClosed(door.north(2), back.south(2).above(3))) {
            if (pos.getX() == door.getX() || pos.getX() == back.getX() || pos.getY() == door.getY() + 3
                    || Math.abs(pos.getZ() - door.getZ()) == 2) level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        var doorState = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        level.setBlockAndUpdate(door, doorState);
        level.setBlockAndUpdate(door.above(), doorState.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        var box = back.west().north();
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState());
        var storage = (ChestBlockEntity)level.getBlockEntity(box);
        var thief = spawnRaider(test, start);
        var entered = new java.util.concurrent.atomic.AtomicBoolean();
        test.onEachTick(() -> {
            if (thief.getX() > door.getX() + 1) entered.set(true);
        });
        test.startSequence().thenIdle(22).thenExecute(() -> {
            storage.setItem(0, new ItemStack(Items.DIAMOND));
            storage.setItem(1, new ItemStack(Items.DIRT));
        }).thenWaitUntil(() -> test.assertTrue(entered.get() && storage.getItem(0).isEmpty()
                        && storage.getItem(1).is(Items.DIRT) && thief.getMainHandItem().is(Items.DIAMOND)
                        && level.getBlockState(door).is(Blocks.OAK_DOOR),
                "The thief did not enter the house and take the restocked valuables: " + thief.position()))
                .thenSucceed();
    }

    @GameTest(template = "thief_field", batch = "offworld_thief_variants")
    public static void offworldThievesWearTheCorrectSuitsAndKeepThiefRules(GameTestHelper test) {
        var level = test.getLevel();
        var mars = AstraThief.MARTIAN_THIEF.get().create(level);
        var venus = AstraThief.VENUSIAN_THIEF.get().create(level);
        mars.finalizeSpawn(level, level.getCurrentDifficultyAt(test.absolutePos(BlockPos.ZERO)),
                MobSpawnType.SPAWN_EGG, null);
        venus.finalizeSpawn(level, level.getCurrentDifficultyAt(test.absolutePos(BlockPos.ZERO)),
                MobSpawnType.SPAWN_EGG, null);
        test.assertTrue(ThiefSpawn.home(mars.getType()).getPath().equals("mars")
                        && ThiefSpawn.home(venus.getType()).getPath().equals("venus")
                        && !naturalSpawn(test, AstraThief.MARTIAN_THIEF.get(), test.absolutePos(BlockPos.ZERO))
                        && !naturalSpawn(test, AstraThief.VENUSIAN_THIEF.get(), test.absolutePos(BlockPos.ZERO)),
                "A planetary thief could spawn naturally in the wrong dimension");
        test.assertTrue(venus.fireImmune() && mars.getMaxHealth() == 20 && venus.getMaxHealth() == 20,
                "A planetary thief lost its adaptation or base health");
        if (ModList.get().isLoaded("immersiveastra")) {
            test.assertTrue(mars.getItemBySlot(EquipmentSlot.CHEST).is(BuiltInRegistries.ITEM.get(
                            ResourceLocation.fromNamespaceAndPath("immersiveastra", "hv_eva_kit")))
                            && venus.getItemBySlot(EquipmentSlot.CHEST).is(BuiltInRegistries.ITEM.get(
                            ResourceLocation.fromNamespaceAndPath("immersiveastra", "heat_eva_suit"))),
                    "Planet-specific thieves spawned without their matching EVA suits");
        }
        test.succeed();
    }

    @GameTest(template = "thief_field", batch = "thief_surface")
    public static void thiefSpawnsOnlyOnDarkNightSurface(GameTestHelper test) {
        var level = test.getLevel();
        long oldTime = level.getDayTime();
        // Keep this check outside the GameTest status beacon's block-light range.
        BlockPos base = test.absolutePos(new BlockPos(15, 2, 11));
        BlockPos surface = base.atY(level.getHeight(Heightmap.Types.MOTION_BLOCKING, base.getX(), base.getZ()));
        level.setBlockAndUpdate(surface.below(), Blocks.STONE.defaultBlockState());
        try {
            level.setDayTime(6000);
            level.updateSkyBrightness();
            test.assertTrue(!naturalSpawn(test, surface), "A thief spawned in daylight");
            level.setDayTime(18000);
            level.updateSkyBrightness();
            test.assertTrue(naturalSpawn(test, surface), "A thief failed to spawn on a night surface: "
                    + surface + ", night=" + level.isNight() + ", block light=" + level.getBrightness(LightLayer.BLOCK, surface)
                    + ", floor=" + level.getBlockState(surface.below())
                                    + ", support=" + Mob.checkMobSpawnRules(
                            AstraThief.THIEF.get(), level, MobSpawnType.NATURAL, surface, level.getRandom()));
            level.setBlockAndUpdate(surface.above(2), Blocks.STONE.defaultBlockState());
            test.assertTrue(!naturalSpawn(test, surface), "A thief spawned underneath an enclosed ceiling");
        } finally {
            level.setDayTime(oldTime);
            level.updateSkyBrightness();
        }
        var spawnEntries = level.getBiome(surface).value().getMobSettings().getMobs(MobCategory.MONSTER).unwrap();
        int creeperWeight = spawnEntries.stream().filter(entry -> entry.type == EntityType.CREEPER)
                .mapToInt(entry -> entry.getWeight().asInt()).sum();
        test.assertTrue(creeperWeight > 0 && spawnEntries.stream().anyMatch(entry ->
                        entry.type == AstraThief.THIEF.get() && entry.minCount == 1 && entry.maxCount == 1
                                && entry.getWeight().asInt() == Math.max(1, Math.round(creeperWeight / 2.0f))),
                "The thief was not added with half the creeper spawn weight");
        test.succeed();
    }

    @GameTest(template = "thief_field", batch = "thief_sleeping_villager", timeoutTicks = 650)
    public static void thiefIgnoresSleepingVillagerAndEscapesWithOneStack(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(7, 2, 7)).south(192).atY(level.getMinBuildHeight() + 88);
        keepRouteTicking(level, start.offset(-64, -1, -4), start.offset(64, 0, 4));
        for (var air : BlockPos.betweenClosed(start.offset(-62, 0, -4), start.offset(62, 3, 4))) {
            level.setBlock(air, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (var floor : BlockPos.betweenClosed(start.offset(-62, -1, -4), start.offset(62, -1, 4))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        var head = start.north(2);
        var bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        level.setBlock(head, bed.setValue(BedBlock.PART, BedPart.HEAD), Block.UPDATE_CLIENTS);
        level.setBlockAndUpdate(head.south(), bed.setValue(BedBlock.PART, BedPart.FOOT));
        var box = start.east(2);
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(box);
        chest.setItem(0, new ItemStack(Items.EMERALD, 3));
        chest.setItem(1, new ItemStack(Items.COBBLESTONE, 5));

        var villager = EntityType.VILLAGER.create(level);
        villager.setNoAi(true);
        villager.setPos(Vec3.atBottomCenterOf(head));
        level.addFreshEntity(villager);
        var thief = AstraThief.THIEF.get().create(level);
        thief.setPersistenceRequired();
        thief.setPos(Vec3.atBottomCenterOf(start));
        level.addFreshEntity(thief);
        if (ModList.get().isLoaded("bandfolk")) {
            villager.setYHeadRot(180);
            test.assertTrue(!NpcSight.spotsThief(villager, thief), "A villager noticed quiet movement behind it");
            villager.setYHeadRot(0);
            test.assertTrue(thief.notices(villager), "The thief could not see an awake Bandfolk villager");
        }
        test.assertTrue(thief.hurt(level.damageSources().mobAttack(villager), 1),
                "The test villager could not hit the thief before sleeping");
        villager.startSleeping(head);
        test.assertTrue(villager.isSleeping(), "The villager did not fall asleep in the test bed");
        test.assertTrue(!NpcSight.spotsThief(villager, thief), "The sleeping villager noticed the thief");
        test.assertTrue(thief.danger() == null, "The thief recorded a pursuer beside the sleeping villager");
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(chest.getItem(0).isEmpty() && thief.lootEscapeOrigin() != null,
                        "The thief did not take the valuables and start its retreat beside the sleeping villager"))
                .thenWaitUntil(() -> test.assertTrue(villager.isSleeping() && chest.getItem(1).getCount() == 5
                                && thief.hasFreeSlot() && thief.getMainHandItem().is(Items.EMERALD)
                                && thief.lootEscapeOrigin() == null
                                && thief.distanceToSqr(villager) >= 2500,
                        "The thief did not escape with the stolen stack while the villager slept: "
                                + thief.position() + ", retreat=" + thief.lootEscapeOrigin()
                                + ", path=" + thief.getNavigation().getTargetPos() + ", danger=" + thief.danger()))
                .thenExecute(() -> {
                    // The encounter is above the template volume and is not cleaned up by the test runner.
                    villager.stopSleeping();
                    villager.discard();
                    thief.discard();
                })
                .thenSucceed();
    }

    @GameTest(template = "thief_field", batch = "thief_peripheral_sight")
    public static void thiefSeesBehindItThroughOneWallButNotTwo(GameTestHelper test) {
        var level = test.getLevel();
        var start = raidPlatform(test);
        var thief = AstraThief.THIEF.get().create(level);
        thief.moveTo(start, -90, 0);
        thief.setYHeadRot(-90);
        var guard = EntityType.IRON_GOLEM.create(level);
        guard.setPos(Vec3.atBottomCenterOf(start.west(4)));
        test.assertTrue(thief.notices(guard), "The thief had a blind spot directly behind it");
        for (int height = 0; height < 3; height++)
            level.setBlockAndUpdate(start.west(2).above(height), Blocks.STONE.defaultBlockState());
        test.assertTrue(thief.notices(guard), "A single wall hid the pursuer");
        for (int height = 0; height < 3; height++)
            level.setBlockAndUpdate(start.west(3).above(height), Blocks.STONE.defaultBlockState());
        test.assertTrue(!thief.notices(guard), "Two walls did not hide the pursuer");
        test.succeed();
    }

    @GameTest(template = "thief_field", batch = "thief_injury_refuge", timeoutTicks = 650)
    public static void woundedThiefLeavesNearbyCiviliansAndDoesNotStartAnotherTheft(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(7, 2, 7)).south(384).atY(level.getMaxBuildHeight() - 91);
        keepRouteTicking(level, start.offset(-64, -1, -4), start.offset(16, 0, 4));
        for (var floor : BlockPos.betweenClosed(start.offset(-64, -1, -3), start.offset(15, -1, 3)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var civilian = EntityType.VILLAGER.create(level);
        civilian.setNoAi(true);
        civilian.setPos(Vec3.atBottomCenterOf(start.east(9)));
        level.addFreshEntity(civilian);
        var box = start.east(2);
        level.setBlockAndUpdate(box, Blocks.BARREL.defaultBlockState());
        var barrel = (BarrelBlockEntity) level.getBlockEntity(box);
        barrel.setItem(0, Items.EMERALD.getDefaultInstance());
        var thief = spawnRaider(test, start);
        thief.setHealth(7);
        test.succeedWhen(() -> {
            test.assertTrue(thief.distanceToSqr(civilian) >= 2500,
                    "The injured thief stopped at " + thief.position() + " with a civilian at " + civilian.position());
            test.assertTrue(barrel.getItem(0).is(Items.EMERALD), "The injured thief opened another raid");
            thief.discard();
            civilian.discard();
        });
    }

    @GameTest(template = "thief_field")
    public static void thiefLeavesNaturalLootAndTakesOnlyValuables(GameTestHelper test) {
        var level = test.getLevel();
        BlockPos owned = new BlockPos(5, 2, 5);
        BlockPos generated = new BlockPos(8, 2, 5);
        test.setBlock(owned, Blocks.CHEST);
        test.setBlock(generated, Blocks.CHEST);
        BlockPos ownedWorld = test.absolutePos(owned);
        BlockPos generatedWorld = test.absolutePos(generated);
        ChestBlockEntity ownerChest = (ChestBlockEntity) test.getBlockEntity(owned);
        ChestBlockEntity treasure = (ChestBlockEntity) test.getBlockEntity(generated);
        var player = test.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        test.assertTrue(ThiefStorage.available(level, ownedWorld) != null,
                "An ordinary storage chest should be detectable before any player opens it");
        var locked = ownerChest.saveWithoutMetadata(level.registryAccess());
        locked.putString("Lock", "warehouse key");
        ownerChest.loadWithComponents(locked, level.registryAccess());
        test.assertTrue(ThiefStorage.available(level, ownedWorld) == null, "A locked used chest could be stolen from");
        locked.remove("Lock");
        ownerChest.loadWithComponents(locked, level.registryAccess());
        ownerChest.setItem(0, new ItemStack(Items.DIAMOND, 3));
        ownerChest.setItem(1, new ItemStack(Items.COBBLESTONE, 5));
        treasure.setLootTable(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE,
                ResourceLocation.parse("minecraft:chests/simple_dungeon")), 123);
        test.assertTrue(ThiefStorage.available(level, generatedWorld) == null, "An unopened loot table could be stolen from");
        treasure.unpackLootTable(player);
        treasure.setItem(0, new ItemStack(Items.DIAMOND, 5));
        test.assertTrue(ThiefStorage.available(level, generatedWorld) == null, "An opened dungeon chest lost its provenance");
        var thief = test.spawn(AstraThief.THIEF.get(), new BlockPos(4, 2, 5));
        var observer = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "CreativeObserver")) {
            @Override public boolean isCreative() { return true; }
        };
        observer.setPos(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(4, 2, 3))));
        level.addNewPlayer(observer);
        test.assertTrue(thief.distanceToSqr(observer) < 25, "The observer is too far away to test the fear range");
        test.runAfterDelay(38, () -> {
            try {
                test.assertTrue(thief.danger() == null, "A creative observer scared the thief away");
                test.assertTrue(ownerChest.getItem(0).isEmpty() && ownerChest.getItem(1).getCount() == 5
                                && treasure.getItem(0).getCount() == 5,
                        "The thief did not restrict theft to valuable contents of the ordinary chest");
                test.assertTrue(thief.saveWithoutId(new CompoundTag()).getList("StolenItems", Tag.TAG_COMPOUND).size() == 1,
                        "Transferred items were not recorded in the thief's stash");
                test.assertTrue(thief.hurt(level.damageSources().playerAttack(observer), 1) && thief.danger() != null,
                        "A direct attack by a creative player did not frighten the thief");
                test.succeed();
            } finally {
                level.removePlayerImmediately(observer, Entity.RemovalReason.DISCARDED);
            }
        });
    }

    @GameTest(template = "thief_field")
    public static void thiefStillFleesNearbySurvivalPlayers(GameTestHelper test) {
        var level = test.getLevel();
        var survivor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SurvivalObserver"));
        survivor.setPos(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 2, 6))));
        level.addNewPlayer(survivor);
        try {
            var thief = test.spawn(AstraThief.THIEF.get(), new BlockPos(6, 2, 6));
            test.assertTrue(thief.distanceToSqr(survivor) < 25 && thief.danger() != null,
                    "The thief disregarded a survival player approaching within five blocks");
        } finally {
            level.removePlayerImmediately(survivor, Entity.RemovalReason.DISCARDED);
        }
        test.succeed();
    }

    @GameTest(template = "thief_field")
    public static void thiefFleesIronGolemAndRespectsMiningLimits(GameTestHelper test) {
        var thief = test.spawn(AstraThief.THIEF.get(), new BlockPos(6, 2, 6));
        var golem = test.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(3, 2, 6));
        double initial = thief.distanceToSqr(golem);
        var pos = test.absolutePos(new BlockPos(0, 2, 0));
        var level = test.getLevel();
        var expectedTools = java.util.Map.ofEntries(
                java.util.Map.entry(Blocks.IRON_ORE, Items.IRON_PICKAXE),
                java.util.Map.entry(Blocks.OAK_LOG, Items.IRON_AXE),
                java.util.Map.entry(Blocks.DIRT, Items.IRON_SHOVEL),
                java.util.Map.entry(Blocks.SAND, Items.IRON_SHOVEL),
                java.util.Map.entry(Blocks.RED_SAND, Items.IRON_SHOVEL),
                java.util.Map.entry(Blocks.IRON_DOOR, Items.IRON_PICKAXE),
                java.util.Map.entry(Blocks.HAY_BLOCK, Items.IRON_HOE),
                java.util.Map.entry(Blocks.COBWEB, Items.SHEARS),
                java.util.Map.entry(Blocks.WHITE_WOOL, Items.SHEARS),
                java.util.Map.entry(Blocks.OAK_LEAVES, Items.SHEARS));
        expectedTools.forEach((block, tool) -> {
            var actual = ThiefMining.tool(level, pos, block.defaultBlockState());
            test.assertTrue(actual.is(tool), "Wrong tool for " + block + ": " + actual);
        });
        for (var block : java.util.List.of(Blocks.ANVIL, Blocks.OBSIDIAN, Blocks.BEDROCK, Blocks.CHEST))
            test.assertTrue(ThiefMining.tool(level, pos, block.defaultBlockState()).isEmpty(),
                    "The thief bypassed a protected or blast-resistant block: " + block);
        test.assertTrue(!ThiefMining.tool(level, pos, Blocks.CACTUS.defaultBlockState()).isEmpty()
                        && !thief.doHurtTarget(golem), "The thief fought or could not cut a cactus");
        test.runAfterDelay(55, () -> {
            test.assertTrue(thief.distanceToSqr(golem) > initial + 8, "The thief failed to follow an escape route away from the golem: " + thief.position()
                            + ", golem " + golem.position() + ", initial squared distance " + initial);
            test.succeed();
        });
    }

    @GameTest(template = "thief_field")
    public static void thiefClimbsWhenGroundRoutesAreBlocked(GameTestHelper test) {
        for (int y = 2; y <= 4; y++) {
            for (int x = 5; x <= 9; x++) {
                test.setBlock(x, y, 5, Blocks.STONE);
                test.setBlock(x, y, 9, Blocks.STONE);
            }
            for (int z = 6; z <= 8; z++) {
                test.setBlock(5, y, z, Blocks.STONE);
                test.setBlock(9, y, z, Blocks.STONE);
            }
        }
        for (int x = 9; x <= 14; x++) {
            for (int z = 5; z <= 9; z++) test.setBlock(x, 4, z, Blocks.STONE);
        }
        var thief = test.spawn(AstraThief.THIEF.get(), new BlockPos(8, 2, 7));
        test.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(6, 2, 7));
        double startY = thief.getY();
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(thief.climbing() && thief.getY() >= startY + 1.0,
                        "The cornered thief did not grip the ledge wall: " + thief.position()))
                .thenIdle(6)
                .thenExecute(() -> test.assertTrue(thief.getY() >= startY + 2.9,
                        "The thief did not climb the remaining ledge faster than a spider: " + thief.position()))
                .thenWaitUntil(() -> test.assertTrue(!thief.climbing() && thief.getY() >= startY + 2.9,
                        "The thief failed to finish mounting the ledge: " + thief.position()))
                .thenSucceed();
    }

    @GameTest(template = "thief_field", timeoutTicks = 150)
    public static void thiefClimbsToValuablesInsteadOfSearchingAJunkChest(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(7, 2, 7)).atY(level.getMaxBuildHeight() - 55);
        for (var pos : BlockPos.betweenClosed(start.offset(-4, -1, -4), start.offset(10, -1, 4))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        for (var pos : BlockPos.betweenClosed(start.offset(3, 0, -3), start.offset(8, 3, 3))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        var junkPos = start.north(2);
        level.setBlockAndUpdate(junkPos, Blocks.BARREL.defaultBlockState());
        var junk = (BarrelBlockEntity) level.getBlockEntity(junkPos);
        junk.setItem(0, new ItemStack(Items.COBBLESTONE, 5));

        var target = start.offset(5, 4, 0);
        level.setBlockAndUpdate(target, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(target);
        chest.setItem(0, new ItemStack(Items.EMERALD, 3));
        var dropPos = Vec3.atBottomCenterOf(start.south(2));
        var droppedDiamond = new ItemEntity(level, dropPos.x, dropPos.y, dropPos.z, new ItemStack(Items.DIAMOND));
        level.addFreshEntity(droppedDiamond);

        var thief = AstraThief.THIEF.get().create(level);
        thief.setPersistenceRequired();
        thief.setPos(Vec3.atBottomCenterOf(start));
        level.addFreshEntity(thief);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(thief.climbing() && thief.getY() >= start.getY() + 1,
                        "The thief did not climb toward the valuables: " + thief.position()))
                .thenWaitUntil(() -> test.assertTrue(chest.getItem(0).isEmpty() && thief.getMainHandItem().is(Items.EMERALD)
                                && droppedDiamond.isAlive() && junk.getItem(0).getCount() == 5
                                && !level.getBlockState(junkPos).getValue(BarrelBlock.OPEN),
                        "The thief did not stay focused on the elevated chest: " + thief.position()))
                .thenSucceed();
    }

    @GameTest(template = "thief_field", batch = "thief_diagonal_wall", timeoutTicks = 125)
    public static void thiefLinesUpWithTheFaceOfADiagonalTower(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(7, 2, 7)).atY(level.getMaxBuildHeight() - 61);
        for (var pos : BlockPos.betweenClosed(start.offset(-3, -1, -3), start.offset(9, -1, 9))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        for (var pos : BlockPos.betweenClosed(start.offset(3, 0, 3), start.offset(6, 3, 6))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        var target = start.offset(4, 4, 4);
        level.setBlockAndUpdate(target, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(target);
        chest.setItem(0, new ItemStack(Items.EMERALD, 3));

        var thief = AstraThief.THIEF.get().create(level);
        thief.setPersistenceRequired();
        thief.setPos(Vec3.atBottomCenterOf(start).add(0.22, 0, -0.24));
        level.addFreshEntity(thief);
        test.startSequence()
                .thenIdle(8)
                .thenExecute(() -> {
                    var foot = thief.getNavigation().getTargetPos();
                    test.assertTrue(foot != null && foot.getY() == start.getY()
                                    && (foot.getX() == start.getX() + 2 && foot.getZ() >= start.getZ() + 3
                                            || foot.getZ() == start.getZ() + 2 && foot.getX() >= start.getX() + 3),
                            "The thief did not choose a wall foot on the diagonal tower: " + foot);
                })
                .thenWaitUntil(() -> test.assertTrue(thief.climbing() && thief.getY() >= start.getY() + 1,
                        "The thief could not line up and climb after reaching the wall: " + thief.position()))
                .thenWaitUntil(() -> test.assertTrue(chest.getItem(0).isEmpty() && thief.getMainHandItem().is(Items.EMERALD),
                        "The thief failed to reach the chest after mounting the tower: " + thief.position()))
                .thenSucceed();
    }

    @GameTest(template = "thief_field", batch = "thief_boundary_five", timeoutTicks = 410)
    public static void thiefLocksBarrelAtTheSearchBoundaryAndKeepsFiveValuableStacks(GameTestHelper test) {
        var level = test.getLevel();
        int radius = ThiefConfig.chestRadius();
        // Keep both sides of the search boundary clear regardless of the test world's seed.
        var start = test.absolutePos(new BlockPos(2, 2, 5)).atY(level.getMaxBuildHeight() - 24);
        keepRouteTicking(level, start.offset(-1, 0, -2), start.offset(radius + 3, 0, 2));
        for (var floor : BlockPos.betweenClosed(start.offset(-1, -1, -2), start.offset(radius + 3, -1, 2))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        var worldPos = start.east(radius);
        var outsidePos = start.east(radius + 1);
        level.setBlockAndUpdate(worldPos, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(outsidePos, Blocks.BARREL.defaultBlockState());
        var barrel = (BarrelBlockEntity) level.getBlockEntity(worldPos);
        var outside = (BarrelBlockEntity) level.getBlockEntity(outsidePos);
        outside.setItem(0, new ItemStack(Items.NETHER_STAR));
        var held = new ItemStack(Items.GOLDEN_AXE);
        barrel.setItem(0, new ItemStack(Items.COBBLESTONE, 7));
        barrel.setItem(1, held.copy());
        barrel.setItem(2, new ItemStack(Items.EMERALD, 3));
        barrel.setItem(3, new ItemStack(Items.DIAMOND, 4));
        barrel.setItem(4, new ItemStack(Items.GOLD_INGOT, 5));
        barrel.setItem(5, new ItemStack(Items.IRON_SWORD));
        barrel.setItem(6, new ItemStack(Items.NETHERITE_INGOT, 2));
        var thief = AstraThief.THIEF.get().create(level);
        thief.setPersistenceRequired();
        thief.setPos(Vec3.atBottomCenterOf(start));
        level.addFreshEntity(thief);
        var nearby = ThiefStorage.nearby(level, thief, radius);
        test.assertTrue(nearby.contains(worldPos) && !nearby.contains(outsidePos),
                "Chest detection did not respect its configured distance");
        test.runAfterDelay(375, () -> test.assertTrue(barrel.getItem(1).isEmpty(),
                "The thief could not reach the barrel at its search limit. Position: " + thief.position()
                        + ", destination: " + thief.getNavigation().getTargetPos() + ", box: " + worldPos
                        + ", age: " + thief.tickCount + ", on ground: " + thief.onGround()
                        + ", next to threat: " + (thief.danger() != null)));
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(level.getBlockState(worldPos).getValue(BarrelBlock.OPEN),
                        "The thief did not seek and open the barrel at its search limit"))
                .thenIdle(10)
                .thenExecute(() -> {
                    test.assertTrue(barrel.getItem(0).getCount() == 7 && barrel.getItem(6).getCount() == 2
                                    && barrel.getItem(1).isEmpty() && barrel.getItem(5).isEmpty()
                                    && outside.getItem(0).is(Items.NETHER_STAR),
                            "The thief changed its locked chest or did not take exactly five valuable slots");
                    test.assertTrue(ItemStack.matches(held, thief.getMainHandItem())
                                    && thief.saveWithoutId(new CompoundTag()).getList("StolenItems", Tag.TAG_COMPOUND).size() == 5,
                            "The thief failed to display its first stolen item or exceeded its five-slot stash");
                })
                .thenIdle(12)
                .thenExecute(() -> test.assertTrue(!level.getBlockState(worldPos).getValue(BarrelBlock.OPEN),
                        "The barrel stayed open after the thief left"))
                .thenExecute(() -> {
                    // This platform extends far beyond its test structure, within range of later runs.
                    thief.discard();
                    barrel.clearContent();
                    outside.clearContent();
                })
                .thenSucceed();
    }

    @GameTest(template = "thief_field", batch = "thief_storage_cube")
    public static void thiefSensesStorageAtTheThreeAxisBoundary(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(3, 2, 5)).atY(level.getMaxBuildHeight() - 80);
        int radius = ThiefConfig.chestRadius();
        var corner = start.offset(radius, radius, radius);
        var beyondX = corner.east();
        var beyondY = corner.above();
        var beyondZ = corner.south();
        var testBoxes = List.of(corner, beyondX, beyondY, beyondZ);
        for (var pos : testBoxes) level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());

        var thief = AstraThief.THIEF.get().create(level);
        thief.setPos(Vec3.atBottomCenterOf(start));
        var sensed = ThiefStorage.nearby(level, thief, radius);
        for (var pos : testBoxes) level.removeBlock(pos, false);
        test.assertTrue(sensed.contains(corner) && !sensed.contains(beyondX)
                        && !sensed.contains(beyondY) && !sensed.contains(beyondZ),
                "Storage detection did not apply the same independent limit on all three axes");
        test.succeed();
    }

    @GameTest(template = "thief_field", batch = "thief_storage_maze", timeoutTicks = 520)
    public static void thiefFindsAChestAtTheSearchLimitAndTakesTheMazeRoute(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(3, 2, 5)).atY(level.getMaxBuildHeight() - 89);
        var target = start.east(ThiefConfig.DEFAULT_CHEST_RADIUS);
        keepRouteTicking(level, start.offset(-1, 0, -5), target.offset(2, 0, 5));
        for (var floor : BlockPos.betweenClosed(start.offset(-1, -1, -5), target.offset(2, -1, 5))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        for (int z : new int[]{-5, 5}) {
            for (var block : BlockPos.betweenClosed(start.offset(-1, 0, z), target.offset(2, 2, z))) {
                level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
            }
        }
        int[] corners = {8, 27, 47};
        int[] passages = {4, -4, 4};
        for (int wall = 0; wall < corners.length; wall++) {
            for (int z = -4; z <= 4; z++) {
                if (z == passages[wall]) continue;
                for (int y = 0; y <= 2; y++) {
                    level.setBlockAndUpdate(start.offset(corners[wall], y, z), Blocks.STONE.defaultBlockState());
                }
            }
        }
        var doorway = start.offset(corners[1], 0, passages[1]);
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        level.setBlockAndUpdate(doorway, door);
        level.setBlockAndUpdate(doorway.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        level.setBlockAndUpdate(target, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(target);
        chest.setItem(0, new ItemStack(Items.DIAMOND));
        chest.setItem(1, new ItemStack(Items.COBBLESTONE));

        var thief = AstraThief.THIEF.get().create(level);
        thief.setPersistenceRequired();
        thief.setPos(Vec3.atBottomCenterOf(start));
        level.addFreshEntity(thief);
        test.assertTrue(!ThiefStorage.visible(thief, level, target)
                        && ThiefStorage.nearby(level, thief, ThiefConfig.chestRadius()).contains(target),
                "The thief did not sense a chest at the search boundary through the maze walls");
        var crossed = new boolean[corners.length];
        test.onEachTick(() -> {
            for (int wall = 0; wall < corners.length; wall++) {
                if (thief.blockPosition().equals(start.offset(corners[wall], 0, passages[wall]))) crossed[wall] = true;
            }
        });
        test.startSequence().thenWaitUntil(() -> {
            var path = thief.getNavigation().getPath();
            test.assertTrue(thief.isSprinting() && path != null && path.canReach() && path.getTarget().distSqr(target) <= 2,
                    "The thief did not lock on to a reachable route to the unseen chest");
        }).thenWaitUntil(() -> test.assertTrue(chest.getItem(0).isEmpty(), "The thief did not finish the maze route: " + thief.position()))
                .thenExecute(() -> {
                    for (int wall = 0; wall < corners.length; wall++) {
                        test.assertTrue(crossed[wall] && level.getBlockState(start.east(corners[wall])).is(Blocks.STONE),
                                "The thief did not use the opening in maze wall " + wall);
                    }
                    test.assertTrue(chest.getItem(1).is(Items.COBBLESTONE) && thief.getMainHandItem().is(Items.DIAMOND),
                            "The maze theft changed the valuable-only or held-loot rules");
                }).thenSucceed();
    }

    private static void keepRouteTicking(ServerLevel level, BlockPos min, BlockPos max) {
        for (int x = SectionPos.blockToSectionCoord(min.getX()); x <= SectionPos.blockToSectionCoord(max.getX()); x++) {
            for (int z = SectionPos.blockToSectionCoord(min.getZ()); z <= SectionPos.blockToSectionCoord(max.getZ()); z++) {
                var chunk = new ChunkPos(x, z);
                level.getChunkSource().addRegionTicket(TEST_ROUTE, chunk, 2, chunk, true);
            }
        }
    }

    @GameTest(template = "thief_field", batch = "thief_wall_crossing", timeoutTicks = 385)
    public static void thiefClimbsOverAnOpaqueWallToAChestAtTheSameHeight(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(3, 2, 6)).atY(level.getMaxBuildHeight() - 125);
        var target = start.east(39);
        keepRouteTicking(level, start.offset(-2, 0, -4), target.offset(3, 0, 4));
        int wallDistance = 3;
        for (var floor : BlockPos.betweenClosed(start.offset(-1, -1, -3), target.offset(2, -1, 3))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        for (var wall : BlockPos.betweenClosed(start.offset(wallDistance, 0, -3), start.offset(wallDistance + 31, 6, 3))) {
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(target, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(target);
        chest.setItem(0, new ItemStack(Items.DIAMOND));
        var thief = AstraThief.THIEF.get().create(level);
        thief.setPersistenceRequired();
        thief.setPos(Vec3.atBottomCenterOf(start));
        level.addFreshEntity(thief);
        test.assertTrue(!ThiefStorage.visible(thief, level, target)
                        && ThiefStorage.nearby(level, thief, ThiefConfig.chestRadius()).contains(target),
                "The wall hid the chest from sight but also blocked detection");
        test.startSequence().thenWaitUntil(() -> test.assertTrue(thief.climbing()
                        && thief.getY() > start.getY() + 2 && thief.getBlockX() <= start.getX() + wallDistance,
                "The thief did not find the outside face of the wall: " + thief.position()))
                .thenWaitUntil(() -> test.assertTrue(chest.getItem(0).isEmpty() && thief.getMainHandItem().is(Items.DIAMOND),
                        "The thief did not climb down inside and steal the diamond: " + raidStatus(thief)))
                .thenExecute(() -> test.assertTrue(level.getBlockState(start.east(wallDistance)).is(Blocks.STONE),
                        "The thief tried to mine the wall instead of climbing over it"))
                .thenSucceed();
    }

    @GameTest(template = "thief_field", batch = "thief_route_blocked", timeoutTicks = 195)
    public static void thiefAbandonsAChestWhenTheOnlyRouteIsSealed(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(4, 2, 6)).atY(level.getMaxBuildHeight() - 166);
        for (var floor : BlockPos.betweenClosed(start.offset(-4, -1, -2), start.offset(18, -1, 2))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        var first = start.east(15);
        var alternate = start.west(3);
        level.setBlockAndUpdate(first, Blocks.BARREL.defaultBlockState());
        var inaccessible = (BarrelBlockEntity) level.getBlockEntity(first);
        inaccessible.setItem(0, new ItemStack(Items.NETHERITE_INGOT));
        var thief = AstraThief.THIEF.get().create(level);
        thief.setPersistenceRequired();
        thief.setPos(Vec3.atBottomCenterOf(start));
        level.addFreshEntity(thief);
        test.startSequence().thenWaitUntil(() -> {
            var path = thief.getNavigation().getPath();
            test.assertTrue(path != null && path.canReach() && path.getTarget().distSqr(first) <= 2,
                    "The thief did not commit to the first barrel");
        }).thenExecute(() -> {
            for (var block : BlockPos.betweenClosed(start.offset(6, 0, -2), start.offset(7, 17, 2))) {
                level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
            }
            level.setBlockAndUpdate(alternate, Blocks.BARREL.defaultBlockState());
            ((BarrelBlockEntity)level.getBlockEntity(alternate)).setItem(0, new ItemStack(Items.EMERALD));
        }).thenWaitUntil(() -> test.assertTrue(thief.getMainHandItem().is(Items.EMERALD)
                        && inaccessible.getItem(0).is(Items.NETHERITE_INGOT) && thief.tickCount < 125,
                "The thief kept trying the sealed route instead of selecting another box: " + thief.position()))
                .thenSucceed();
    }

    @GameTest(template = "thief_field", batch = "thief_fall_immunity", timeoutTicks = 100)
    public static void thiefTakesNoDamageFromAnUncontrolledFall(GameTestHelper test) {
        var level = test.getLevel();
        var ground = test.absolutePos(new BlockPos(4, 2, 6)).atY(level.getMaxBuildHeight() - 98);
        for (var floor : BlockPos.betweenClosed(ground.offset(-2, -1, -2), ground.offset(2, -1, 2))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        var thief = AstraThief.THIEF.get().create(level);
        thief.setPersistenceRequired();
        thief.setPos(Vec3.atBottomCenterOf(ground.above(26)));
        level.addFreshEntity(thief);
        test.succeedWhen(() -> test.assertTrue(thief.onGround() && thief.blockPosition().distSqr(ground) <= 8
                        && thief.getHealth() == thief.getMaxHealth(),
                "The thief did not land from a 26-block fall at full health: " + thief.position()
                        + ", health " + thief.getHealth()));
    }

    @GameTest(template = "thief_field", batch = "thief_ten_block_jump", timeoutTicks = 145)
    public static void thiefJumpsDirectlyDownTenBlocksForLoot(GameTestHelper test) {
        verifyDescentToLoot(test, 10);
    }

    @GameTest(template = "thief_field", batch = "thief_tall_wall_descent", timeoutTicks = 160)
    public static void thiefSlidesDownATallerWallForLootWithoutHesitating(GameTestHelper test) {
        verifyDescentToLoot(test, 14);
    }

    private static void verifyDescentToLoot(GameTestHelper test, int height) {
        var level = test.getLevel();
        var ground = test.absolutePos(new BlockPos(4, 2, 6)).atY(level.getMaxBuildHeight() - 121);
        for (var floor : BlockPos.betweenClosed(ground.offset(1, -1, -2), ground.offset(8, -1, 2))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        for (var wall : BlockPos.betweenClosed(ground.offset(0, 0, -2), ground.offset(0, height - 1, 2))) {
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        }
        for (var roof : BlockPos.betweenClosed(ground.offset(-2, height - 1, -2), ground.offset(-1, height - 1, 2))) {
            level.setBlockAndUpdate(roof, Blocks.STONE.defaultBlockState());
        }
        var target = ground.east(5);
        level.setBlockAndUpdate(target, Blocks.CHEST.defaultBlockState());
        var box = (ChestBlockEntity) level.getBlockEntity(target);
        box.setItem(0, new ItemStack(Items.DIAMOND));
        var start = ground.offset(-1, height, 0);
        var thief = AstraThief.THIEF.get().create(level);
        thief.setPersistenceRequired();
        thief.setPos(Vec3.atBottomCenterOf(start));
        level.addFreshEntity(thief);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(thief.getY() < start.getY() - 2
                        && thief.getY() > ground.getY() + 2 && thief.tickCount < 65
                        && thief.getDeltaMovement().y < -.31 && thief.climbing() == (height > 10),
                "The thief did not promptly use the correct descent at height " + height + ": " + thief.position()))
                .thenWaitUntil(() -> test.assertTrue(box.getItem(0).isEmpty() && thief.getHealth() == thief.getMaxHealth(),
                        "The thief did not land safely and complete the theft: " + thief.position()))
                .thenSucceed();
    }

    @GameTest(template = "thief_field", batch = "thief_bait_chests", timeoutTicks = 190)
    public static void thiefIgnoresFreshPlayerBaitAndPrefersEstablishedValuables(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(4, 2, 6)).atY(level.getMaxBuildHeight() - 150);
        for (var floor : BlockPos.betweenClosed(start.offset(-1, -1, -3), start.offset(16, -1, 3))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        var fresh = start.east(2);
        var cheap = start.offset(3, 0, 2);
        var established = start.east(11);
        var extra = fresh.above(4);
        var extraSnapshot = BlockSnapshot.create(level.dimension(), level, extra);
        var placed = BlockSnapshot.create(level.dimension(), level, fresh);
        level.setBlockAndUpdate(extra, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(fresh, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(cheap, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(established, Blocks.BARREL.defaultBlockState());
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "BaitPlacer"));
        NeoForge.EVENT_BUS.post(new BlockEvent.EntityMultiPlaceEvent(
                List.of(extraSnapshot, placed), Blocks.STONE.defaultBlockState(), player));
        var bait = (BarrelBlockEntity) level.getBlockEntity(fresh);
        var decoy = (BarrelBlockEntity) level.getBlockEntity(cheap);
        var store = (BarrelBlockEntity) level.getBlockEntity(established);
        for (int i = 0; i < 5; i++) bait.setItem(i, new ItemStack(Items.NETHERITE_INGOT));
        decoy.setItem(0, new ItemStack(Items.EMERALD));
        store.setItem(0, new ItemStack(Items.DIAMOND));
        store.setItem(1, new ItemStack(Items.IRON_SWORD));
        var thief = AstraThief.THIEF.get().create(level);
        thief.setPersistenceRequired();
        thief.setPos(Vec3.atBottomCenterOf(start));
        level.addFreshEntity(thief);
        var detected = ThiefStorage.nearby(level, thief, ThiefConfig.chestRadius());
        test.assertTrue(!detected.contains(fresh) && ThiefStorage.available(level, fresh) == null,
                "A recently player-placed barrel could still attract the thief");
        test.succeedWhen(() -> test.assertTrue(store.getItem(0).isEmpty() && bait.getItem(0).is(Items.NETHERITE_INGOT)
                        && decoy.getItem(0).is(Items.EMERALD) && thief.getMainHandItem().is(Items.DIAMOND),
                "The thief did not choose the established box with more useful loot first"));
    }

    @GameTest(template = "thief_field", batch = "thief_bait_flood", timeoutTicks = 425)
    public static void thiefKeepsSearchingPastDenseRowsOfEmptyBarrels(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(3, 2, 6)).atY(level.getMaxBuildHeight() - 55);
        keepRouteTicking(level, start.offset(-2, 0, -4), start.offset(26, 0, 4));
        for (var floor : BlockPos.betweenClosed(start.offset(-2, -1, -3), start.offset(24, -1, 3))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        for (var empty : BlockPos.betweenClosed(start.offset(-2, 5, -3), start.offset(16, 5, 3))) {
            level.setBlockAndUpdate(empty, Blocks.BARREL.defaultBlockState());
        }
        var target = start.east(22);
        level.setBlockAndUpdate(target, Blocks.BARREL.defaultBlockState());
        var barrel = (BarrelBlockEntity) level.getBlockEntity(target);
        barrel.setItem(0, new ItemStack(Items.DIAMOND));
        var thief = AstraThief.THIEF.get().create(level);
        thief.setPersistenceRequired();
        thief.setPos(Vec3.atBottomCenterOf(start));
        level.addFreshEntity(thief);
        test.succeedWhen(() -> test.assertTrue(barrel.getItem(0).isEmpty() && thief.getMainHandItem().is(Items.DIAMOND),
                "Repeatedly scanning the empty barrels prevented reaching the real storage: " + thief.position()));
    }

    @GameTest(template = "thief_field", batch = "thief_consecutive_chests", timeoutTicks = 200)
    public static void thiefChecksAnotherChestBeforeRetreating(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(7, 2, 7)).atY(level.getMaxBuildHeight() - 67);
        keepRouteTicking(level, start.offset(-5, 0, -6), start.offset(28, 0, 6));
        for (var floor : BlockPos.betweenClosed(start.offset(-5, -1, -5), start.offset(26, -1, 5))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        var firstPos = start.east(3);
        var nextPos = start.east(10);
        level.setBlockAndUpdate(firstPos, Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(nextPos, Blocks.BARREL.defaultBlockState());
        var first = (ChestBlockEntity) level.getBlockEntity(firstPos);
        var next = (BarrelBlockEntity) level.getBlockEntity(nextPos);
        first.setItem(0, new ItemStack(Items.EMERALD));
        next.setItem(0, new ItemStack(Items.DIAMOND));
        next.setItem(1, new ItemStack(Items.COBBLESTONE));
        var bystander = EntityType.VILLAGER.create(level);
        bystander.setNoAi(true);
        bystander.moveTo(start.south(4), 0, 0);
        level.addFreshEntity(bystander);
        var thief = AstraThief.THIEF.get().create(level);
        thief.setPersistenceRequired();
        thief.moveTo(start, 0, 0);
        level.addFreshEntity(thief);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(first.getItem(0).isEmpty(), "The thief never opened the first chest"))
                .thenExecute(() -> test.assertTrue(thief.lootEscapeOrigin() == null,
                        "The thief retreated before checking the second chest"))
                .thenWaitUntil(() -> test.assertTrue(next.getItem(0).isEmpty() && next.getItem(1).is(Items.COBBLESTONE)
                                && thief.getMainHandItem().is(Items.EMERALD),
                        "The thief failed to take further valuables while retaining the first item in its hand"))
                .thenSucceed();
    }

    @GameTest(template = "thief_field", batch = "thief_mixed_storage", timeoutTicks = 380)
    public static void thiefRaidsFiveDifferentBoxesInOneTrip(GameTestHelper test) {
        var level = test.getLevel();
        var anchor = test.absolutePos(BlockPos.ZERO);
        var start = new BlockPos((anchor.getX() & ~15) + 7, level.getMaxBuildHeight() - 110, (anchor.getZ() & ~15) + 7);
        var regular = start.east(2);
        var trapped = start.east(4).north(2);
        var shulker = start.west(4).north(2);
        var barrel = start.west(2).south(4);
        var left = start.east(3).south(4);
        var leftState = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH)
                .setValue(ChestBlock.TYPE, ChestType.LEFT);
        var right = left.relative(ChestBlock.getConnectedDirection(leftState));

        for (var floor : BlockPos.betweenClosed(start.offset(-7, -1, -7), start.offset(7, -1, 7)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(regular, Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(trapped, Blocks.TRAPPED_CHEST.defaultBlockState());
        level.setBlockAndUpdate(shulker, Blocks.BLUE_SHULKER_BOX.defaultBlockState());
        level.setBlockAndUpdate(shulker.above(), Blocks.OAK_PLANKS.defaultBlockState());
        level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
        level.setBlock(left, leftState, Block.UPDATE_CLIENTS);
        level.setBlock(right, leftState.setValue(ChestBlock.TYPE, ChestType.RIGHT), Block.UPDATE_CLIENTS);

        var boxes = List.of(regular, trapped, shulker, barrel, right);
        var valuables = List.of(Items.EMERALD, Items.DIAMOND, Items.GOLD_INGOT, Items.IRON_SWORD, Items.NETHERITE_INGOT);
        var storage = boxes.stream().map(pos -> (Container) level.getBlockEntity(pos)).toList();
        for (int i = 0; i < boxes.size(); i++) {
            test.assertTrue(ThiefStorage.available(level, boxes.get(i)) != null, "Storage was skipped: " + boxes.get(i));
            storage.get(i).setItem(0, new ItemStack(valuables.get(i)));
            storage.get(i).setItem(1, new ItemStack(Items.COBBLESTONE));
        }

        var thief = spawnRaider(test, start);
        test.succeedWhen(() -> {
            var missed = boxes.stream().filter(pos -> !((Container)level.getBlockEntity(pos)).getItem(0).isEmpty()).toList();
            test.assertTrue(missed.isEmpty() && !thief.hasFreeSlot(),
                    "The thief missed storage " + missed + " at " + thief.position());
            test.assertTrue(storage.stream().allMatch(box -> box.getItem(1).is(Items.COBBLESTONE))
                            && level.isEmptyBlock(shulker.above()) && level.getBlockState(shulker).is(Blocks.BLUE_SHULKER_BOX),
                    "The thief took ordinary items or failed to clear the shulker lid");
        });
    }

    @GameTest(template = "thief_field", timeoutTicks = 170)
    public static void thiefSprintsAroundWallToUnopenedElevatedChest(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(3, 2, 5)).atY(level.getMaxBuildHeight() - 31);
        for (var floor : BlockPos.betweenClosed(start.offset(-2, -1, -4), start.offset(10, -1, 4))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        for (var wall : BlockPos.betweenClosed(start.offset(3, 0, -2), start.offset(3, 2, 2))) {
            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        }
        var target = start.offset(7, 1, 0);
        level.setBlockAndUpdate(target.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(target, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(target);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 3));
        chest.setItem(1, new ItemStack(Items.COBBLESTONE, 4));

        var thief = AstraThief.THIEF.get().create(level);
        thief.setPersistenceRequired();
        thief.setPos(Vec3.atBottomCenterOf(start));
        level.addFreshEntity(thief);
        test.assertTrue(!ThiefStorage.visible(thief, level, target),
                "The wall did not hide the chest from the thief's starting position");
        test.runAfterDelay(150, () -> test.assertTrue(chest.getItem(0).isEmpty(),
                "The hidden chest kept its diamonds. Position: " + thief.position() + ", destination: "
                        + thief.getNavigation().getTargetPos() + ", box: " + target + ", held: " + thief.getMainHandItem()));
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(thief.isSprinting() && !thief.getNavigation().isDone()
                                && thief.getNavigation().getTargetPos().distSqr(target) <= 2
                                && thief.position().distanceToSqr(Vec3.atBottomCenterOf(start)) > 1,
                        "The thief did not start running toward the hidden chest: " + thief.position()
                                + " target=" + thief.getNavigation().getTargetPos() + " box=" + target
                                + " held=" + thief.getMainHandItem()))
                .thenWaitUntil(() -> test.assertTrue(chest.getItem(0).isEmpty() && chest.getItem(1).getCount() == 4
                                && thief.getMainHandItem().is(Items.DIAMOND),
                        "The thief failed to go around the wall and take only the valuable stack"))
                .thenSucceed();
    }

    @GameTest(template = "thief_field")
    public static void thiefRecognizesValuablesAcrossTheModpack(GameTestHelper test) {
        for (var item : List.of(Items.IRON_INGOT, Items.HEART_OF_THE_SEA, Items.BEACON,
                Items.DIAMOND_PICKAXE, Items.ENCHANTED_GOLDEN_APPLE, Items.DIAMOND, Items.EMERALD,
                Items.LAPIS_LAZULI, Items.AMETHYST_SHARD, Items.QUARTZ)) {
            test.assertTrue(ThiefValues.valuable(new ItemStack(item)), "A vanilla valuable was overlooked: " + item);
        }
        for (var item : List.of(Items.FERMENTED_SPIDER_EYE, Items.COBBLESTONE, Items.DIRT, Items.APPLE,
                Items.WHEAT_SEEDS, Items.COAL, Items.CHARCOAL, Items.FLINT, Items.GLASS, Items.SUGAR)) {
            test.assertTrue(!ThiefValues.valuable(new ItemStack(item)), "The thief would steal common supplies: " + item);
        }
        for (String example : List.of("immersiveastra:venus_inscribed_plate", "immersiveastra:gravity_chip",
                "immersiveastra:solar_fire_laser", "immersiveastra:wall_pass_device", "immersiveastra:cloning_machine",
                "immersiveastra:cloning_cell_sample", "immersiveastra:high_energy_biofat", "immersiveastra:proxima_mind_controller",
                "gtceu:chipped_ruby_gem", "gtceu:flawed_emerald_gem", "gtceu:sapphire_gem",
                "gtceu:flawless_diamond_gem", "gtceu:exquisite_opal_gem", "gtca:flawless_red_zircon_gem",
                "pollution:flawless_infused_cold_gem", "astralsorcery:aquamarine", "thaumcraft:amber",
                "astralsorcery:attuned_rock_crystal", "thaumcraft:primordial_pearl", "thaumictinkerer:ichor",
                "forbidden_magic:mob_crystal", "tainted_magic:primordial_mote", "botania:odin_ring",
                "ae2:engineering_processor", "gtceu:micro_processor", "gtca:optical_processor",
                "gtnn:cosmic_processor", "gcyr:id_chip", "pollution:astral_blood_catalyst")) {
            var id = ResourceLocation.parse(example);
            if (!ModList.get().isLoaded(id.getNamespace())) continue;
            var item = BuiltInRegistries.ITEM.get(id);
            test.assertTrue(item != null && ThiefValues.valuable(new ItemStack(item)),
                    "A valuable from a loaded integration was overlooked: " + example);
        }
        test.succeed();
    }

    @GameTest(template = "thief_field", batch = "thief_gems", timeoutTicks = 140)
    public static void thiefRaidsGemChestAndReturnsAllFiveStacks(GameTestHelper test) {
        var level = test.getLevel();
        var start = raidPlatform(test);
        var pos = start.east(5);
        level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(pos);
        chest.setItem(0, new ItemStack(Items.COAL, 32));
        var ids = ModList.get().isLoaded("gtceu")
                ? List.of("gtceu:chipped_ruby_gem", "gtceu:flawed_emerald_gem", "gtceu:flawless_diamond_gem",
                        "gtceu:exquisite_opal_gem", ModList.get().isLoaded("astralsorcery") ? "astralsorcery:aquamarine" : "gtceu:sapphire_gem")
                : List.of("minecraft:diamond", "minecraft:emerald", "minecraft:lapis_lazuli", "minecraft:amethyst_shard", "minecraft:quartz");
        var stacks = new java.util.ArrayList<ItemStack>();
        for (String id : ids) {
            var stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)), stacks.size() + 2);
            test.assertFalse(stack.isEmpty(), "Missing gem " + id);
            stacks.add(stack);
            chest.setItem(stacks.size(), stack.copy());
        }
        var thief = spawnRaider(test, start);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(!thief.hasFreeSlot(), "Gem chest not emptied: "
                        + raidStatus(thief) + ", remaining=" + stacks.stream().filter(stack -> !ThiefValues.valuable(stack)).toList()))
                .thenExecute(() -> {
                    test.assertTrue(thief.getMainHandItem().is(stacks.get(0).getItem())
                            && chest.getItem(0).is(Items.COAL) && chest.getItem(0).getCount() == 32,
                            "Thief took bulk supplies or held the wrong gem");
                    var bounds = thief.getBoundingBox().inflate(2);
                    thief.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
                    var drops = level.getEntitiesOfClass(ItemEntity.class, bounds);
                    for (int i = 0; i < stacks.size(); i++) {
                        var stack = stacks.get(i);
                        int count = drops.stream().map(ItemEntity::getItem).filter(s -> ItemStack.isSameItemSameComponents(s, stack))
                                .mapToInt(ItemStack::getCount).sum();
                        test.assertTrue(chest.getItem(i+1).isEmpty() && count == stack.getCount(),
                                "Missing or duplicated loot " + stack + ", dropped " + count);
                    }
                    drops.forEach(Entity::discard);
                }).thenSucceed();
    }

    @GameTest(template = "thief_field", timeoutTicks = 225)
    public static void fullThiefLeavesArtificialLightForADistantShelter(GameTestHelper test) {
        var level = test.getLevel();
        var theft = test.absolutePos(new BlockPos(7, 2, 7)).atY(level.getMaxBuildHeight() - 9);
        keepRouteTicking(level, theft.offset(-24, 0, -4), theft.offset(24, 0, 4));
        for (var floor : BlockPos.betweenClosed(theft.offset(-22, -1, -2), theft.offset(22, -1, 2))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(theft.south(2), Blocks.TORCH.defaultBlockState());
        level.setBlockAndUpdate(theft.offset(12, 0, 2), Blocks.GLOWSTONE.defaultBlockState());
        level.setBlockAndUpdate(theft.offset(20, 0, 2), Blocks.TORCH.defaultBlockState());
        var thief = AstraThief.THIEF.get().create(level);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(level.getBrightness(LightLayer.BLOCK, theft) > 0
                                && level.getBrightness(LightLayer.BLOCK, theft.east(12)) > 0,
                        "The thief's start and the eastern route must be artificially lit"))
                .thenExecute(() -> {
                    thief.setPos(Vec3.atBottomCenterOf(theft));
                    level.addFreshEntity(thief);
                    for (var item : List.of(Items.EMERALD, Items.DIAMOND, Items.GOLD_INGOT,
                            Items.IRON_SWORD, Items.GOLDEN_AXE)) thief.keep(new ItemStack(item));
                    test.assertTrue(theft.equals(thief.lootEscapeOrigin()),
                            "A five-slot stash did not start a retreat from the theft position");
                    var saved = thief.saveWithoutId(new CompoundTag());
                    var reloaded = AstraThief.THIEF.get().create(level);
                    reloaded.load(saved);
                    test.assertTrue(theft.equals(reloaded.lootEscapeOrigin()), "The retreat origin was lost in a save");
                })
                .thenWaitUntil(() -> {
                    var pos = thief.blockPosition();
                    test.assertTrue(thief.lootEscapeOrigin() == null && pos.getX() <= theft.getX() - 10
                                    && level.getBrightness(LightLayer.BLOCK, pos) == 0
                                    && level.getBrightness(LightLayer.BLOCK, pos.above()) == 0,
                            "Full thief did not reach an unlit place at least ten blocks away: " + pos);
                })
                .thenExecute(() -> {
                    var settled = AstraThief.THIEF.get().create(level);
                    settled.load(thief.saveWithoutId(new CompoundTag()));
                    test.assertTrue(settled.lootEscapeOrigin() == null,
                            "Loading a thief that had reached shelter started another forced retreat");
                })
                .thenSucceed();
    }

    @GameTest(template = "thief_field", timeoutTicks = 120)
    public static void thiefClearsAChestLidAndLeavesTheBoxIntact(GameTestHelper test) {
        var target = new BlockPos(5, 2, 5);
        test.setBlock(target, Blocks.CHEST);
        test.setBlock(target.above(), Blocks.STONE);
        var box = (ChestBlockEntity) test.getBlockEntity(target);
        box.setItem(0, new ItemStack(Items.EMERALD));
        box.setItem(1, new ItemStack(Items.COBBLESTONE, 2));
        var thief = test.spawn(AstraThief.THIEF.get(), new BlockPos(3, 2, 5));
        test.succeedWhen(() -> {
            test.assertBlockPresent(Blocks.AIR, target.above());
            test.assertBlockPresent(Blocks.CHEST, target);
            test.assertTrue(box.getItem(0).isEmpty() && box.getItem(1).getCount() == 2
                    && thief.getMainHandItem().is(Items.EMERALD), "The cleared lid did not lead to selective theft");
        });
    }

    @GameTest(template = "thief_field", timeoutTicks = 120)
    public static void thiefBreaksTheBoxIfItCannotClearItsLid(GameTestHelper test) {
        var level = test.getLevel();
        var target = new BlockPos(5, 2, 5);
        var worldPos = test.absolutePos(target);
        test.setBlock(target, Blocks.CHEST);
        test.setBlock(target.above(), Blocks.OBSIDIAN);
        var chest = (ChestBlockEntity) test.getBlockEntity(target);
        chest.setItem(0, new ItemStack(Items.EMERALD, 3));
        chest.setItem(1, new ItemStack(Items.COBBLESTONE, 2));
        var thief = test.spawn(AstraThief.THIEF.get(), new BlockPos(3, 2, 5));
        test.succeedWhen(() -> {
            test.assertTrue(level.getBlockState(worldPos).isAir() && level.getBlockState(worldPos.above()).is(Blocks.OBSIDIAN)
                            && thief.getMainHandItem().is(Items.EMERALD),
                    "The thief could not break the blocked chest and take its valuables");
            var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(worldPos).inflate(2));
            test.assertTrue(drops.stream().anyMatch(item -> item.getItem().is(Items.CHEST))
                            && drops.stream().filter(item -> item.getItem().is(Items.COBBLESTONE))
                                    .mapToInt(item -> item.getItem().getCount()).sum() == 2,
                    "Breaking a chest failed to drop the box and leave the ordinary contents");
        });
    }

    @GameTest(template = "thief_field", batch = "thief_storage_breach", timeoutTicks = 145)
    public static void thiefOpensAShortBreachToAScreenedBarrel(GameTestHelper test) {
        var start = raidPlatform(test);
        var level = test.getLevel();
        var box = start.east(3);
        level.setBlockAndUpdate(box, Blocks.BARREL.defaultBlockState());
        for (var pos : new BlockPos[]{box.north(), box.south(), box.east(), box.above(), box.west().above()})
            level.setBlockAndUpdate(pos, Blocks.BEDROCK.defaultBlockState());
        level.setBlockAndUpdate(box.west(), Blocks.OAK_PLANKS.defaultBlockState());
        var storage = (BarrelBlockEntity)level.getBlockEntity(box);
        storage.setItem(0, new ItemStack(Items.DIAMOND));
        var thief = spawnRaider(test, start);
        test.succeedWhen(() -> test.assertTrue(storage.getItem(0).isEmpty() && thief.getMainHandItem().is(Items.DIAMOND)
                        && level.isEmptyBlock(box.west()) && level.getBlockState(box.west().above()).is(Blocks.BEDROCK),
                "The thief did not clear the wooden screen, or damaged the hard enclosure: " + thief.position()));
    }

    @GameTest(template = "thief_field", batch = "thief_storage_floating", timeoutTicks = 550)
    public static void thiefBuildsAColumnUnderAnUnsupportedChest(GameTestHelper test) {
        var level = test.getLevel();
        // Keep other raid fixtures' chests outside this thief's three-axis storage search.
        var start = raidPlatform(test, level.getMaxBuildHeight() - 60);
        keepRouteTicking(level, start.offset(-4, 0, -6), start.offset(48, 0, 6));
        for (var floor : BlockPos.betweenClosed(start.offset(12, -1, -4), start.offset(46, -1, 4)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var box = start.east(41).above(13);
        test.assertTrue(box.distSqr(start) > 42 * 42, "The fixture did not extend beyond the former 3D search sphere");
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState());
        var storage = (ChestBlockEntity)level.getBlockEntity(box);
        storage.setItem(0, new ItemStack(Items.EMERALD));
        var thief = spawnRaider(test, start);
        test.succeedWhen(() -> {
            test.assertTrue(storage.getItem(0).isEmpty() && thief.getMainHandItem().is(Items.EMERALD),
                    "The thief never reached the floating box: " + raidStatus(thief) + ", supply=" + thief.scaffoldBlocks());
            test.assertTrue(level.isEmptyBlock(box.below()) && ThiefScaffold.CAPACITY - thief.scaffoldBlocks() > 8,
                    "The elevated chest lost its air gap or the thief did not build past its former limit");
            var restored = AstraThief.THIEF.get().create(level);
            restored.load(thief.saveWithoutId(new CompoundTag()));
            test.assertTrue(restored.scaffoldBlocks() == thief.scaffoldBlocks(), "The scaffold supply renewed on reload");
            var legacy = thief.saveWithoutId(new CompoundTag());
            legacy.remove("ScaffoldBlocksUsed");
            legacy.putInt("ScaffoldBlocks", 5);
            restored.load(legacy);
            test.assertTrue(restored.scaffoldBlocks() == ThiefScaffold.CAPACITY - 3,
                    "An old thief's spent scaffold was not carried forward");
        });
    }

    @GameTest(template = "thief_field", batch = "thief_mushroom_chest", timeoutTicks = 380)
    public static void thiefPillarsBesideAMushroomCapAndCrossesTheLedge(GameTestHelper test) {
        var start = raidPlatform(test);
        var level = test.getLevel();
        var cap = start.east(6).above(11);
        for (var pos : BlockPos.betweenClosed(cap.north(4).west(4), cap.south(4).east(4)))
            level.setBlockAndUpdate(pos, Blocks.BROWN_MUSHROOM_BLOCK.defaultBlockState());
        for (int y = 1; y <= 11; y++)
            level.setBlockAndUpdate(cap.below(y), Blocks.MUSHROOM_STEM.defaultBlockState());
        var box = cap.above();
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState());
        var storage = (ChestBlockEntity)level.getBlockEntity(box);
        storage.setItem(0, new ItemStack(Items.DIAMOND));
        var thief = spawnRaider(test, start);
        test.succeedWhen(() -> test.assertTrue(storage.getItem(0).isEmpty()
                        && thief.getMainHandItem().is(Items.DIAMOND)
                        && level.getBlockState(cap.west(4)).is(Blocks.BROWN_MUSHROOM_BLOCK)
                        && thief.scaffoldBlocks() < ThiefScaffold.CAPACITY,
                "The thief did not build to the mushroom's edge and cross the cap: " + thief.position()
                        + ", supply=" + thief.scaffoldBlocks()));
    }

    @GameTest(template = "thief_field", batch = "thief_storage_buried", timeoutTicks = 440)
    public static void thiefDigsStepsToBuriedChest(GameTestHelper test) {
        var level = test.getLevel();
        var start = raidPlatform(test, 194);
        var box = start.east(6).below(4);
        for (var p : BlockPos.betweenClosed(box.offset(-6, -1, -5), box.offset(6, 3, 5)))
            level.setBlockAndUpdate(p, Blocks.DIRT.defaultBlockState());
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity)level.getBlockEntity(box);
        chest.setItem(0, new ItemStack(Items.EMERALD, 4));
        var thief = spawnRaider(test, start);
        test.succeedWhen(() -> test.assertTrue(thief.getMainHandItem().is(Items.EMERALD)
                        && chest.isEmpty() && ItemStack.parse(level.registryAccess(), thief.saveWithoutId(new CompoundTag())
                                .getList("StolenItems", Tag.TAG_COMPOUND).getCompound(0)).orElse(ItemStack.EMPTY).getCount() == 4
                        && level.getBlockState(box).is(Blocks.CHEST) && level.isEmptyBlock(box.above())
                        && level.getBlockState(box.below()).is(Blocks.DIRT),
                "Did not clear a safe stair and lid to the buried chest: " + thief.position()));
    }

    @GameTest(template = "thief_field", batch = "thief_storage_entombed", timeoutTicks = 350)
    public static void thiefFindsTheOnlyDiggableExit(GameTestHelper test) {
        var level = test.getLevel();
        var start = raidPlatform(test, 284);
        for (var p : BlockPos.betweenClosed(start.offset(-2, 0, -2), start.offset(2, 2, 2))) {
            if (p.equals(start) || p.equals(start.above())) continue;
            boolean exit = p.getX() == start.getX() && p.getZ() < start.getZ() && p.getY() <= start.getY() + 1;
            level.setBlockAndUpdate(p, (exit ? Blocks.OAK_PLANKS : Blocks.BEDROCK).defaultBlockState());
        }
        var box = start.east(9);
        level.setBlockAndUpdate(box, Blocks.BARREL.defaultBlockState());
        var barrel = (BarrelBlockEntity)level.getBlockEntity(box);
        barrel.setItem(0, new ItemStack(Items.DIAMOND));
        var thief = spawnRaider(test, start);
        test.succeedWhen(() -> test.assertTrue(thief.getMainHandItem().is(Items.DIAMOND)
                        && barrel.isEmpty() && level.isEmptyBlock(start.north(2)) && level.isEmptyBlock(start.north(2).above())
                        && level.getBlockState(start.east()).is(Blocks.BEDROCK),
                "Did not dig the side exit and resume the same theft: " + thief.position()));
    }

    @GameTest(template = "thief_field", batch = "thief_storage_dense_limit", timeoutTicks = 420)
    public static void thiefSpotsTheSixtyFourthBarrelPastEmptyStorage(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(2, 2, 5)).atY(111);
        var box = start.east(64);
        keepRouteTicking(level, start.offset(-1, 0, -4), box.offset(3, 0, 4));
        for (var p : BlockPos.betweenClosed(start.offset(-1, -1, -4), box.offset(3, -1, 4)))
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        for (var p : BlockPos.betweenClosed(start.offset(1, 4, -3), start.offset(28, 4, 3)))
            level.setBlockAndUpdate(p, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(box, Blocks.BARREL.defaultBlockState());
        var stock = (BarrelBlockEntity)level.getBlockEntity(box);
        stock.setItem(0, new ItemStack(Items.EMERALD));
        level.setBlockAndUpdate(box.east(), Blocks.BARREL.defaultBlockState());
        var outside = (BarrelBlockEntity)level.getBlockEntity(box.east());
        outside.setItem(0, new ItemStack(Items.DIAMOND));
        var thief = spawnRaider(test, start);
        thief.setPos(start.getX() + .12, start.getY(), start.getZ() + .6);
        var seen = ThiefStorage.nearby(level, thief, ThiefConfig.chestRadius());
        test.assertTrue(seen.contains(box) && !seen.contains(box.east()), "Off-center 64-block detection failed");
        test.runAfterDelay(85, () -> test.assertTrue(thief.getX() > start.getX() + 3, "Empty containers stalled the sweep"));
        test.succeedWhen(() -> test.assertTrue(stock.isEmpty() && !outside.isEmpty() && thief.getMainHandItem().is(Items.EMERALD),
                "Lost the boundary barrel among 196 empty barrels: " + thief.position()));
    }

    @GameTest(template = "thief_field", batch = "thief_buried_alone", timeoutTicks = 260)
    public static void thiefEscapesBurialEvenWithoutLoot(GameTestHelper test) {
        var level = test.getLevel();
        var start = raidPlatform(test, 302);
        for (var p : BlockPos.betweenClosed(start.offset(-1, 0, -1), start.offset(1, 2, 1))) {
            if (p.equals(start) || p.equals(start.above())) continue;
            var exit = p.equals(start.south()) || p.equals(start.south().above());
            level.setBlockAndUpdate(p, (exit ? Blocks.DIRT : Blocks.OBSIDIAN).defaultBlockState());
        }
        var thief = spawnRaider(test, start);
        test.succeedWhen(() -> test.assertTrue(thief.blockPosition().getZ() >= start.getZ() + 2
                        && level.isEmptyBlock(start.south()) && level.isEmptyBlock(start.south().above())
                        && level.getBlockState(start.east()).is(Blocks.OBSIDIAN)
                        && level.getBlockState(start.above(2)).is(Blocks.OBSIDIAN),
                "Trapped without a target or ignored mining limits: " + thief.position()));
    }

    @GameTest(template = "thief_field", batch = "thief_hook", timeoutTicks = 85)
    public static void thiefHooksTheCornerButNotAThirdBlock(GameTestHelper test) {
        var level = test.getLevel();
        var start = raidPlatform(test, 91);
        var corner = start.offset(2, 2, -2);
        var beyond = start.offset(3, 0, 0);
        level.setBlockAndUpdate(corner, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity)level.getBlockEntity(corner);
        chest.setItem(0, new ItemStack(Items.DIAMOND));
        var thief = spawnRaider(test, start);
        test.assertTrue(ThiefTheftGoal.inHookRange(start, corner) && !ThiefTheftGoal.inHookRange(start, beyond)
                        && !ThiefTheftGoal.inHookRange(start, start.below(3))
                        && !ThiefTheftGoal.inHookRange(start, start.south(3)), "Hook box is not five blocks across");
        test.succeedWhen(() -> test.assertTrue(thief.blockPosition().equals(start)
                        && chest.isEmpty() && thief.getMainHandItem().is(Items.DIAMOND),
                "Could not hook a visible corner without walking: " + thief.position()));
    }

    @GameTest(template = "thief_field", batch = "thief_long_wall", timeoutTicks = 220)
    public static void thiefSensesValuablesBehindThickObsidianAndRetriesAnOpening(GameTestHelper test) {
        var level = test.getLevel();
        var start = raidPlatform(test, 113);
        var box = start.east(27);
        keepRouteTicking(level, start.west(), box.east());
        for (var p : BlockPos.betweenClosed(start.offset(-1, -1, -1), box.offset(1, 2, 1))) {
            if (p.getZ() == start.getZ() && p.getY() >= start.getY() && p.getY() <= start.getY() + 1
                    && (p.getX() == start.getX() || p.getX() >= box.getX() - 2 && p.getX() <= box.getX())) continue;
            level.setBlockAndUpdate(p, Blocks.OBSIDIAN.defaultBlockState());
        }
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity)level.getBlockEntity(box);
        chest.setItem(0, new ItemStack(Items.EMERALD, 4));
        var thief = spawnRaider(test, start);
        var sensed = ThiefStorage.available(level, box);
        test.assertTrue(ThiefStorage.nearby(level, thief, ThiefConfig.chestRadius()).contains(box)
                        && sensed != null && sensed.extract(0, 1, true).is(Items.EMERALD)
                        && !ThiefStorage.visibleForTheft(thief, level, thief.position(), box),
                "Could not sense the contents through 24 solid layers");
        test.runAfterDelay(32, () -> {
            test.assertTrue(chest.getItem(0).getCount() == 4 && thief.getMainHandItem().isEmpty(),
                    "A sealed chest was looted remotely");
            for (var p : BlockPos.betweenClosed(start.east(), start.east(24).above())) {
                test.assertTrue(level.getBlockState(p).is(Blocks.OBSIDIAN), "Protected wall was breached");
                level.removeBlock(p, false);
            }
        });
        test.succeedWhen(() -> test.assertTrue(chest.isEmpty() && thief.getMainHandItem().is(Items.EMERALD),
                "Did not recheck the opening: " + thief.position()));
    }

    @GameTest(template = "thief_field", batch = "thief_iron_barrier", timeoutTicks = 465)
    public static void thiefCutsWoolAndMinesIronThroughADistantBarrier(GameTestHelper test) {
        var level = test.getLevel();
        var start = raidPlatform(test, 140);
        var box = start.east(22);
        keepRouteTicking(level, start.west(), box.east());
        for (var p : BlockPos.betweenClosed(start.offset(-1, -1, -1), box.offset(1, 2, 1))) {
            int x = p.getX() - start.getX();
            boolean inside = p.getZ() == start.getZ() && p.getY() >= start.getY()
                    && p.getY() <= start.getY() + 1 && x >= 0 && x <= 22;
            if (inside && (x < 5 || x > 12)) continue;
            var block = !inside ? Blocks.OBSIDIAN : x == 6 ? Blocks.COBWEB
                    : p.getY() == start.getY() ? Blocks.IRON_ORE : Blocks.WHITE_WOOL;
            level.setBlockAndUpdate(p, block.defaultBlockState());
        }
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity)level.getBlockEntity(box);
        chest.setItem(0, new ItemStack(Items.DIAMOND));
        var thief = spawnRaider(test, start);
        test.succeedWhen(() -> {
            test.assertTrue(chest.isEmpty() && thief.getMainHandItem().is(Items.DIAMOND),
                    "Eight-layer barrier stalled theft: " + thief.position() + " age=" + thief.tickCount);
            for (var p : BlockPos.betweenClosed(start.east(5), start.east(12).above()))
                test.assertTrue(level.isEmptyBlock(p), "Uncut obstacle at " + p);
            test.assertTrue(level.getBlockState(start.east(5).above(2)).is(Blocks.OBSIDIAN),
                    "The thief excavated the roof");
        });
    }

    @GameTest(template = "thief_field", batch = "thief_desert_screen", timeoutTicks = 325)
    public static void thiefClearsCactusWoolSandAndDirtToReachLoot(GameTestHelper test) {
        var level = test.getLevel();
        var start = raidPlatform(test, 80);
        var box = start.east(11);
        var cactus = start.east(4);
        // A cactus must have air on all four sides or it will break before the thief arrives.
        for (var p : BlockPos.betweenClosed(start.offset(-1, 0, -2), box.offset(1, 2, 2))) {
            int dx = p.getX() - start.getX();
            int dz = Math.abs(p.getZ() - start.getZ());
            if (dx >= 0 && dx <= 11 && p.getY() < start.getY() + 2 && (dz == 0 || dx == 4 && dz == 1))
                continue;
            level.setBlockAndUpdate(p, Blocks.OBSIDIAN.defaultBlockState());
        }
        level.setBlockAndUpdate(cactus.below(2), Blocks.OBSIDIAN.defaultBlockState());
        level.setBlockAndUpdate(cactus.below(), Blocks.SAND.defaultBlockState());
        for (int y = 0; y <= 1; y++) {
            level.setBlockAndUpdate(cactus.above(y), Blocks.CACTUS.defaultBlockState());
            level.setBlockAndUpdate(start.east(6).above(y), Blocks.RED_WOOL.defaultBlockState());
            level.setBlockAndUpdate(start.east(7).above(y), Blocks.SAND.defaultBlockState());
            level.setBlockAndUpdate(start.east(8).above(y), Blocks.DIRT.defaultBlockState());
        }
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity)level.getBlockEntity(box);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 2));
        chest.setItem(1, new ItemStack(Items.DIRT, 7));
        var thief = spawnRaider(test, start);
        test.runAfterDelay(4, () -> test.assertTrue(level.getBlockState(cactus).is(Blocks.CACTUS)
                        && level.getBlockState(cactus.above()).is(Blocks.CACTUS), "Cactus broke by itself"));
        test.succeedWhen(() -> {
            test.assertTrue(chest.getItem(0).isEmpty() && chest.getItem(1).getCount() == 7
                            && thief.getMainHandItem().is(Items.DIAMOND),
                    "Mixed obstacles stalled theft at " + thief.position() + " target=" + thief.getNavigation().getTargetPos());
            for (int x : new int[]{4, 6, 7, 8}) {
                test.assertTrue(level.isEmptyBlock(start.east(x)) && level.isEmptyBlock(start.east(x).above()),
                        "Failed to cut both blocks at offset " + x);
            }
            test.assertTrue(level.getBlockState(cactus.below()).is(Blocks.SAND)
                            && level.getBlockState(cactus.above(2)).is(Blocks.OBSIDIAN),
                    "The thief removed the floor or ceiling");
        });
    }

    @GameTest(template = "thief_field", batch = "thief_shortcut", timeoutTicks = 170)
    public static void thiefCutsAThinWoolScreenInsteadOfALongDetour(GameTestHelper test) {
        var level = test.getLevel();
        var start = raidPlatform(test, 125);
        for (var p : BlockPos.betweenClosed(start.offset(-1, -1, -14), start.offset(11, -1, 14)))
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        var screen = start.east(4);
        for (var p : BlockPos.betweenClosed(screen.north(12), screen.south(12).above(3)))
            level.setBlockAndUpdate(p, Blocks.WHITE_WOOL.defaultBlockState());
        var box = start.east(10);
        level.setBlockAndUpdate(box, Blocks.BARREL.defaultBlockState());
        var barrel = (BarrelBlockEntity)level.getBlockEntity(box);
        barrel.setItem(0, new ItemStack(Items.EMERALD));
        var thief = spawnRaider(test, start);
        test.succeedWhen(() -> test.assertTrue(barrel.isEmpty() && thief.getMainHandItem().is(Items.EMERALD)
                        && level.isEmptyBlock(screen) && level.isEmptyBlock(screen.above())
                        && level.getBlockState(screen.above(2)).is(Blocks.WHITE_WOOL),
                "The thief missed the short route through wool: " + thief.position()));
    }

    @GameTest(template = "thief_field", batch = "thief_plan_cache", timeoutTicks = 120)
    public static void thiefRetainsWinningPathAfterComparingTwoRoutes(GameTestHelper test) {
        var level = test.getLevel();
        var start = raidPlatform(test, 34);
        var near = start.east(7);
        var far = start.east(8).south(4);
        level.setBlockAndUpdate(near, Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(far, Blocks.BARREL.defaultBlockState());
        var first = (Container)level.getBlockEntity(near);
        var second = (Container)level.getBlockEntity(far);
        first.setItem(0, new ItemStack(Items.EMERALD));
        second.setItem(0, new ItemStack(Items.DIAMOND));
        var thief = spawnRaider(test, start);
        test.startSequence().thenWaitUntil(() -> {
            var path = thief.getNavigation().getPath();
            test.assertTrue(path != null && path.getTarget().distSqr(near) <= 2
                            && path.getTarget().equals(thief.getNavigation().getTargetPos()),
                    "Navigation retained the discarded candidate");
        }).thenWaitUntil(() -> test.assertTrue(first.isEmpty() && !second.isEmpty()
                        && thief.getMainHandItem().is(Items.EMERALD),
                "Thief changed its mind: " + thief.position())).thenSucceed();
    }

    @GameTest(template = "thief_field", batch = "thief_choice", timeoutTicks = 110)
    public static void thiefPrefersFastOpenRouteToNearbyExcavation(GameTestHelper test) {
        var level = test.getLevel();
        var start = raidPlatform(test, 45);
        var slow = start.east(4);
        var fast = start.west(3).north(3);
        for (var p : BlockPos.betweenClosed(slow.offset(-2, 0, -1), slow.offset(1, 2, 1)))
            level.setBlockAndUpdate(p, Blocks.IRON_ORE.defaultBlockState());
        level.setBlockAndUpdate(slow, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(fast, Blocks.BARREL.defaultBlockState());
        var sealed = (BarrelBlockEntity)level.getBlockEntity(slow);
        var open = (BarrelBlockEntity)level.getBlockEntity(fast);
        sealed.setItem(0, new ItemStack(Items.DIAMOND));
        open.setItem(0, new ItemStack(Items.EMERALD));
        var thief = spawnRaider(test, start);
        test.succeedWhen(() -> test.assertTrue(open.isEmpty() && !sealed.isEmpty()
                        && thief.getMainHandItem().is(Items.EMERALD) && level.getBlockState(slow.west()).is(Blocks.IRON_ORE),
                "Did not choose the quicker route to equal loot: " + thief.position()));
    }

    // A 25-block river four blocks below two dry banks. No route around the ends.
    private static BlockPos river(GameTestHelper test, int y, boolean shelf) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(4,2,6)).atY(y);
        keepRouteTicking(level, start.offset(-2,0,-5), start.offset(44,0,5));
        for (var p : BlockPos.betweenClosed(start.offset(-2,-20,-5),start.offset(44,4,5))) {
            int x = p.getX() - start.getX(), dy = p.getY() - start.getY();
            boolean end = Math.abs(p.getZ()-start.getZ()) == 5 || x == -2 || x == 44;
            boolean bank = x <= 6 || x >= 32;
            boolean roof = shelf && x >= 21 && x <= 31 && dy == -10;
            var block = end || dy == -20 || bank && dy < 0 || roof ? Blocks.OBSIDIAN
                    : dy < -4 ? Blocks.WATER : Blocks.AIR;
            level.setBlock(p, block.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        return start;
    }

    @GameTest(template = "thief_field", batch = "thief_high_river", timeoutTicks = 380)
    public static void thiefCrossesRiverBelowDryBanks(GameTestHelper test) {
        var level = test.getLevel();
        var start = river(test, 146, false);
        var box = start.east(41);
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity)level.getBlockEntity(box);
        chest.setItem(0, new ItemStack(Items.EMERALD, 4));
        var thief = spawnRaider(test, start);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(thief.isInWater() && thief.isVisuallySwimming() && thief.getBlockX() > start.getX() + 16,
                        "Did not swim across the river: " + thief.position() + " start=" + start))
                .thenWaitUntil(() -> test.assertTrue(chest.isEmpty() && thief.onGround() && !thief.isInWater()
                                && thief.getMainHandItem().is(Items.EMERALD) && thief.getBlockX() >= box.getX() - 2,
                        "Did not climb out and loot the opposite bank: " + thief.position() + " start=" + start))
                .thenSucceed();
    }

    @GameTest(template = "thief_field", batch = "thief_river_steps", timeoutTicks = 430)
    public static void thiefHandlesTerracedBanks(GameTestHelper test) {
        var level = test.getLevel();
        var start = river(test, 48, false);
        for (int x = 3; x <= 37; x++) {
            int cut = x <= 6 ? (x - 1) / 2 : x >= 32 ? (39 - x) / 2 : 0;
            for (int z = -4; z <= 4; z++) for (int step = 1; step <= cut; step++)
                level.setBlock(start.offset(x,-step,z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        var box = start.east(42).south(3);
        level.setBlockAndUpdate(box, Blocks.BARREL.defaultBlockState());
        var barrel = (BarrelBlockEntity)level.getBlockEntity(box);
        barrel.setItem(0, new ItemStack(Items.GOLD_INGOT, 2));
        var thief = spawnRaider(test, start);
        test.assertTrue(ThiefSwim.approach(level, thief, box) != null,
                "No direct river plan from the initial bank, before wandering");
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(thief.isInWater() && thief.getBlockX() > start.getX() + 19,
                        "Failed to descend the terraced riverbank: " + thief.position() + " start=" + start))
                .thenWaitUntil(() -> test.assertTrue(barrel.isEmpty() && thief.onGround() && !thief.isInWater()
                                && thief.getMainHandItem().is(Items.GOLD_INGOT) && thief.getBlockY() == box.getY(),
                        "Failed to follow the stepped shore to the barrel: " + thief.position() + " start=" + start))
                .thenSucceed();
    }

    @GameTest(template = "thief_field", batch = "thief_high_dive", timeoutTicks = 480)
    public static void thiefDivesFromHighShoreUnderShelf(GameTestHelper test) {
        diveUnderShelf(test, 272, 4);
    }

    @GameTest(template = "thief_field", batch = "thief_ten_block_dive", timeoutTicks = 480)
    public static void thiefJumpsTenBlocksIntoDeepWater(GameTestHelper test) {
        diveUnderShelf(test, 190, 10);
    }

    private static void diveUnderShelf(GameTestHelper test, int y, int drop) {
        var level = test.getLevel();
        var bank = river(test, y, true);
        var start = bank.above(drop - 4);
        if (drop > 4) {
            for (var p : BlockPos.betweenClosed(bank.offset(-2,0,-5),start.offset(6,-1,5)))
                level.setBlock(p, Blocks.OBSIDIAN.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        var box = bank.east(28).below(19);
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true));
        var chest = (ChestBlockEntity)level.getBlockEntity(box);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 3));
        chest.setItem(1, new ItemStack(Items.DIRT));
        var thief = spawnRaider(test, start);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(thief.isInWater() && thief.getBlockY() <= box.getY()+2
                                && chest.getItem(0).isEmpty() && chest.getItem(1).is(Items.DIRT)
                                && thief.getMainHandItem().is(Items.DIAMOND),
                        "Failed to dive under the shelf: " + thief.position() + " start=" + start))
                .thenWaitUntil(() -> test.assertTrue(!thief.isInWater() && thief.onGround() && thief.getY() >= bank.getY()
                                && thief.getHealth() == thief.getMaxHealth() && thief.getMainHandItem().is(Items.DIAMOND),
                        "Failed to surface and climb out: " + thief.position() + " start=" + start))
                .thenSucceed();
    }

    @GameTest(template = "thief_field", batch = "thief_culvert", timeoutTicks = 200)
    public static void thiefCrossesSubmergedPassageBetweenDryBanks(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(4, 2, 6)).atY(215);
        keepRouteTicking(level, start.west(2), start.east(21));
        // A dry entrance and vault. The only connection is a flooded tunnel under the wall.
        for (var p : BlockPos.betweenClosed(start.offset(-2,-6,-1), start.offset(21,2,1))) {
            int x = p.getX() - start.getX(), y = p.getY() - start.getY();
            boolean solid = p.getZ() != start.getZ() || x == -2 || x == 21 || y == -6 || y == 2
                    || (x <= 3 || x >= 14) && y < 0 || x >= 7 && x <= 10 && y >= -2;
            level.setBlock(p, (solid ? Blocks.OBSIDIAN : y < 0 ? Blocks.WATER : Blocks.AIR)
                    .defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        var box = start.east(19);
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity)level.getBlockEntity(box);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 3));
        chest.setItem(1, new ItemStack(Items.DIRT));
        var thief = spawnRaider(test, start);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(thief.isInWater() && thief.getBlockX() >= start.getX() + 8
                                && thief.getBlockY() <= start.getY() - 4,
                        "Did not dive below the wall from dry ground: " + thief.position() + " start=" + start))
                .thenWaitUntil(() -> test.assertTrue(thief.onGround() && !thief.isInWater()
                                && thief.getMainHandItem().is(Items.DIAMOND) && chest.getItem(0).isEmpty()
                                && chest.getItem(1).is(Items.DIRT) && level.getBlockState(start.east(8)).is(Blocks.OBSIDIAN),
                        "Could not exit onto the opposite bank and loot the dry chest: " + thief.position()))
                .thenSucceed();
    }

    @GameTest(template = "thief_field", batch = "thief_current", timeoutTicks = 185)
    public static void thiefSwimsUpstreamAndClimbsOntoHighBank(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(4, 2, 6)).atY(250);
        keepRouteTicking(level, start.west(2), start.east(15));
        for (var p : BlockPos.betweenClosed(start.offset(-2,-1,-1), start.offset(15,4,1))) {
            int x = p.getX() - start.getX(), y = p.getY() - start.getY();
            if (p.getZ() != start.getZ() || x == -2 || x == 15 || y == -1 || y == 4 || x >= 7 && y < 2)
                level.setBlock(p, Blocks.OBSIDIAN.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        // A single source feeds seven blocks of real flowing water away from a two-block lip.
        level.setBlockAndUpdate(start.east(6), Blocks.WATER.defaultBlockState());
        var box = start.east(13).above(2);
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity)level.getBlockEntity(box);
        chest.setItem(0, new ItemStack(Items.EMERALD));
        test.runAfterDelay(42, () -> {
            var fluid = level.getFluidState(start.east(2));
            test.assertTrue(fluid.getFlow(level, start.east(2)).x < 0, "Missing opposing current");
            var thief = spawnRaider(test, start.east(2));
            test.succeedWhen(() -> test.assertTrue(chest.isEmpty() && thief.getMainHandItem().is(Items.EMERALD)
                            && thief.getY() >= start.getY() + 2 && !thief.isInWater(),
                    "Trapped upstream below the lip: " + thief.position() + " start=" + start));
        });
    }

    @GameTest(template = "thief_field", batch = "thief_open_water", timeoutTicks = 250)
    public static void thiefEscapesAtTheSurfaceWithoutADryBank(GameTestHelper test) {
        var level = test.getLevel();
        var surface = test.absolutePos(new BlockPos(4, 2, 6)).atY(16);
        keepRouteTicking(level, surface.offset(-14, 0, -14), surface.offset(14, 0, 14));
        for (var p : BlockPos.betweenClosed(surface.offset(-14, -4, -14), surface.offset(14, 2, 14))) {
            boolean wall = Math.abs(p.getX() - surface.getX()) == 14 || Math.abs(p.getZ() - surface.getZ()) == 14;
            if (!wall && p.getY() > surface.getY()) continue;
            var block = wall || p.getY() == surface.getY() - 4 ? Blocks.OBSIDIAN : Blocks.WATER;
            level.setBlock(p, block.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        var start = surface.below(3);
        var box = start.east(2);
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true));
        var chest = (ChestBlockEntity)level.getBlockEntity(box);
        chest.setItem(0, new ItemStack(Items.EMERALD, 3));
        var thief = spawnRaider(test, start);
        test.succeedWhen(() -> test.assertTrue(chest.isEmpty() && thief.getMainHandItem().is(Items.EMERALD)
                        && thief.position().subtract(Vec3.atBottomCenterOf(start)).horizontalDistanceSqr() >= 100
                        && thief.getBlockY() >= surface.getY() && thief.lootEscapeOrigin() == null,
                "Did not leave the underwater theft site for a safe surface: " + thief.position()
                        + " start=" + start + " lootOrigin=" + thief.lootEscapeOrigin() + " hand=" + thief.getMainHandItem()));
    }

    @GameTest(template = "thief_field", batch = "thief_dive_limit", timeoutTicks = 535)
    public static void thiefTracksASubmergedChestAtSixtyFourAcrossARaisedBank(GameTestHelper test) {
        var level = test.getLevel();
        var start = test.absolutePos(new BlockPos(3, 2, 5)).atY(105).south(96);
        var box = start.east(64).below(9);
        keepRouteTicking(level, start.offset(-3, 0, -4), start.offset(68, 0, 4));
        for (var p : BlockPos.betweenClosed(start.offset(-2, -1, -3), start.offset(38, -1, 3))) {
            level.setBlock(p, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            if (p.getX() - start.getX() >= 10 && p.getX() - start.getX() <= 14)
                level.setBlock(p.above(), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (var p : BlockPos.betweenClosed(start.offset(38, -10, -3), start.offset(67, -1, 3))) {
            int dx = p.getX() - start.getX();
            boolean wall = dx == 38 || dx == 67 || Math.abs(p.getZ() - start.getZ()) == 3
                    || p.getY() == start.getY() - 10;
            level.setBlock(p, (wall ? Blocks.OBSIDIAN : Blocks.WATER).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        var wetChest = Blocks.CHEST.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true)
                .setValue(ChestBlock.TYPE, ChestType.SINGLE);
        level.setBlock(box, wetChest, Block.UPDATE_CLIENTS);
        var outside = box.east().north(2);
        level.setBlock(outside, wetChest, Block.UPDATE_CLIENTS);
        var cargo = (ChestBlockEntity)level.getBlockEntity(box);
        var extra = (ChestBlockEntity)level.getBlockEntity(outside);
        cargo.setItem(0, new ItemStack(Items.EMERALD, 3));
        extra.setItem(0, new ItemStack(Items.DIAMOND));
        extra.setItem(1, new ItemStack(Items.GOLD_INGOT));
        var thief = spawnRaider(test, start);
        var sensed = ThiefStorage.nearby(level, thief, ThiefConfig.chestRadius());
        test.assertTrue(sensed.contains(box) && !sensed.contains(outside) && !ThiefStorage.visible(thief, level, box),
                "Failed to sense the submerged chest at +64 while excluding +65");
        test.succeedWhen(() -> test.assertTrue(cargo.isEmpty() && !extra.isEmpty()
                        && thief.getMainHandItem().is(Items.EMERALD) && thief.isInWater(),
                "Sensed but never reached submerged target at 64: " + thief.position() + " from " + start
                        + " held=" + thief.getMainHandItem() + " nav=" + thief.getNavigation().getTargetPos()));
    }

    @GameTest(template = "thief_field", batch = "thief_dive", timeoutTicks = 390)
    public static void thiefDivesAroundAnOverhangAndReturnsWithLoot(GameTestHelper test) {
        var level = test.getLevel();
        var bank = raidPlatform(test, 72);
        for (var p : BlockPos.betweenClosed(bank.offset(0, -15, -4), bank.offset(11, -1, 4))) {
            int x = p.getX() - bank.getX();
            boolean wall = x == 0 || x == 11 || Math.abs(p.getZ() - bank.getZ()) == 4
                    || p.getY() == bank.getY() - 15 || p.getY() == bank.getY() - 6 && x >= 5;
            level.setBlock(p, (wall ? Blocks.OBSIDIAN : Blocks.WATER).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        var box = bank.offset(9, -14, 0);
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true));
        var chest = (ChestBlockEntity)level.getBlockEntity(box);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 3));
        chest.setItem(1, new ItemStack(Items.COBBLESTONE));
        var thief = spawnRaider(test, bank);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(thief.isInWater() && thief.getY() < bank.getY() - 10
                                && chest.getItem(0).isEmpty() && chest.getItem(1).is(Items.COBBLESTONE)
                                && thief.getMainHandItem().is(Items.DIAMOND),
                        "Failed to swim to the deep chest: " + thief.position() + ", age=" + thief.tickCount))
                .thenWaitUntil(() -> test.assertTrue(!thief.isInWater() && thief.onGround()
                                && thief.getY() >= bank.getY() && thief.getHealth() == thief.getMaxHealth()
                                && thief.getMainHandItem().is(Items.DIAMOND),
                        "Did not return to shore with loot: " + thief.position() + ", age=" + thief.tickCount))
                .thenSucceed();
    }

    private static String raidStatus(ThiefEntity thief) {
        var path = thief.getNavigation().getPath();
        return thief.position() + ", age=" + thief.tickCount + ", grounded=" + thief.onGround()
                + ", path=" + (path == null ? "none" : path.getNextNodeIndex() + "/" + path.getNodeCount()
                + " to " + path.getTarget() + " reachable=" + path.canReach());
    }

    private static BlockPos raidPlatform(GameTestHelper test) {
        return raidPlatform(test, test.getLevel().getMaxBuildHeight() - 150);
    }

    private static BlockPos raidPlatform(GameTestHelper test, int elevation) {
        var level = test.getLevel();
        // These fixtures extend beyond the template and its cleanup box. Keep their
        // 64-block storage searches from seeing a previous batch's unattended chests.
        if (nextRaidStart == null) nextRaidStart = test.absolutePos(new BlockPos(4, 2, 6)).offset(512, 0, 512);
        var start = nextRaidStart.atY(elevation);
        nextRaidStart = nextRaidStart.east(192);
        keepRouteTicking(level, start.offset(-32, 0, -32), start.offset(32, 0, 32));
        for (var floor : BlockPos.betweenClosed(start.offset(-4, -1, -6), start.offset(12, -1, 6)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        return start;
    }

    private static ThiefEntity spawnRaider(GameTestHelper test, BlockPos start) {
        var level = test.getLevel();
        var thief = AstraThief.THIEF.get().create(level);
        thief.setPersistenceRequired();
        thief.setPos(Vec3.atBottomCenterOf(start));
        level.addFreshEntity(thief);
        return thief;
    }

    @GameTest(template = "thief_field")
    public static void thiefPersistsLootAndDropsEveryStack(GameTestHelper test) {
        var level = test.getLevel();
        var position = new BlockPos(4, 2, 7);
        var original = AstraThief.THIEF.get().create(level);
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.setDamageValue(19);
        sword.enchant(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.SHARPNESS), 2);
        original.keep(sword);
        original.keep(new ItemStack(Items.EMERALD, 7));
        var restored = test.spawnWithNoFreeWill(AstraThief.THIEF.get(), position);
        restored.readAdditionalSaveData(original.saveWithoutId(new CompoundTag()));
        var mobLoot = level.getGameRules().getRule(GameRules.RULE_DOMOBLOOT);
        boolean previous = mobLoot.get();
        test.assertTrue(ItemStack.matches(restored.getMainHandItem(), sword), "The saved thief lost its first held item");
        restored.setDropChance(EquipmentSlot.MAINHAND, 2.0f);
        try {
            mobLoot.set(true, level.getServer());
            restored.hurt(level.damageSources().generic(), 100);
        } finally {
            mobLoot.set(previous, level.getServer());
        }
        var bounds = new AABB(test.absolutePos(position)).inflate(4);
        var drops = level.getEntitiesOfClass(ItemEntity.class, bounds);
        test.assertTrue(drops.stream().filter(item -> ItemStack.matches(sword, item.getItem())).count() == 1
                        && drops.stream().filter(item -> item.getItem().is(Items.EMERALD))
                                .mapToInt(item -> item.getItem().getCount()).sum() == 7,
                "The thief lost or duplicated saved valuables on death");
        test.succeed();
    }

    private static boolean naturalSpawn(GameTestHelper test, BlockPos pos) {
        return naturalSpawn(test, AstraThief.THIEF.get(), pos);
    }

    private static boolean naturalSpawn(GameTestHelper test, EntityType<ThiefEntity> type, BlockPos pos) {
        var level = test.getLevel();
        return ThiefSpawn.canSpawn(type, level, MobSpawnType.NATURAL, pos, level.getRandom());
    }

    private ThiefGameTests() {}
}
