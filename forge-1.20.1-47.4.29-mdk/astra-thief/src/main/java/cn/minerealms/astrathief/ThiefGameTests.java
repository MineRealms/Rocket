package cn.minerealms.astrathief;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(AstraThief.ID)
@PrefixGameTestTemplate(false)
public final class ThiefGameTests {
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
        int skeletonWeight = spawnEntries.stream().filter(entry -> entry.type == EntityType.SKELETON)
                .mapToInt(entry -> entry.getWeight().asInt()).sum();
        test.assertTrue(skeletonWeight > 0 && spawnEntries.stream().anyMatch(entry ->
                        entry.type == AstraThief.THIEF.get() && entry.minCount == 1 && entry.maxCount == 1
                                && entry.getWeight().asInt() == Math.max(1, Math.round(skeletonWeight / 5.0f))),
                "The thief was not added with one fifth of the skeleton spawn weight");
        test.succeed();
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
        var player = test.makeMockSurvivalPlayer();
        ThiefStorage.onPlaced(new BlockEvent.EntityPlaceEvent(
                BlockSnapshot.create(level.dimension(), level, ownedWorld), Blocks.STONE.defaultBlockState(), player));
        test.assertTrue(ThiefStorage.available(level, ownedWorld) == null, "An unopened chest was classified as used");
        ThiefStorage.rememberOpened(ownerChest);
        var locked = ownerChest.saveWithoutMetadata();
        locked.putString("Lock", "warehouse key");
        ownerChest.load(locked);
        test.assertTrue(ThiefStorage.available(level, ownedWorld) == null, "A locked used chest could be stolen from");
        locked.remove("Lock");
        ownerChest.load(locked);
        ownerChest.setItem(0, new ItemStack(Items.DIAMOND, 3));
        ownerChest.setItem(1, new ItemStack(Items.COBBLESTONE, 5));
        treasure.setLootTable(ResourceLocation.parse("minecraft:chests/simple_dungeon"), 123);
        test.assertTrue(ThiefStorage.available(level, generatedWorld) == null, "An unopened loot table could be stolen from");
        treasure.unpackLootTable(player);
        ThiefStorage.rememberOpened(treasure);
        treasure.setItem(0, new ItemStack(Items.DIAMOND, 5));
        test.assertTrue(ThiefStorage.available(level, generatedWorld) == null, "An opened dungeon chest lost its provenance");
        var thief = test.spawn(AstraThief.THIEF.get(), new BlockPos(4, 2, 5));
        var observer = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "CreativeObserver")) {
            @Override public boolean isCreative() { return true; }
        };
        observer.setPos(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(4, 2, 3))));
        level.addNewPlayer(observer);
        test.runAfterDelay(38, () -> {
            try {
                test.assertTrue(thief.distanceToSqr(observer) < 25 && thief.danger() == null,
                        "A nearby creative observer scared the thief away");
                test.assertTrue(ownerChest.getItem(0).isEmpty() && ownerChest.getItem(1).getCount() == 5
                                && treasure.getItem(0).getCount() == 5,
                        "The thief did not restrict theft to valuable contents of the used chest");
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
    public static void thiefFleesIronGolemAndKeepsWoodToolLimits(GameTestHelper test) {
        var thief = test.spawn(AstraThief.THIEF.get(), new BlockPos(6, 2, 6));
        var golem = test.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(3, 2, 6));
        double initial = thief.distanceToSqr(golem);
        var pos = test.absolutePos(new BlockPos(0, 2, 0));
        var level = test.getLevel();
        test.assertTrue(!ThiefEscapeGoal.woodTool(level, pos, Blocks.STONE.defaultBlockState()).isEmpty()
                        && ThiefEscapeGoal.woodTool(level, pos, Blocks.IRON_ORE.defaultBlockState()).isEmpty()
                        && ThiefEscapeGoal.woodTool(level, pos, Blocks.CHEST.defaultBlockState()).isEmpty()
                        && !thief.doHurtTarget(golem),
                "The thief fought or bypassed its wooden-tool restrictions");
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
        test.succeedWhen(() -> test.assertTrue(thief.getY() >= startY + 2.0,
                "The thief did not climb the reachable ledge while cornered: " + thief.position()));
    }

    @GameTest(template = "thief_field", timeoutTicks = 200)
    public static void thiefLocksBarrelWithinEightBlocksAndKeepsFiveValuableStacks(GameTestHelper test) {
        var level = test.getLevel();
        // Keep both sides of the search boundary clear regardless of the test world's seed.
        var start = test.absolutePos(new BlockPos(2, 2, 5)).atY(level.getMaxBuildHeight() - 24);
        for (var floor : BlockPos.betweenClosed(start.offset(-1, -1, -2), start.offset(11, -1, 2))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        var worldPos = start.east(8);
        var outsidePos = start.east(9);
        level.setBlockAndUpdate(worldPos, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(outsidePos, Blocks.BARREL.defaultBlockState());
        var barrel = (BarrelBlockEntity) level.getBlockEntity(worldPos);
        var outside = (BarrelBlockEntity) level.getBlockEntity(outsidePos);
        rememberPlayerStorage(test, barrel);
        rememberPlayerStorage(test, outside);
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
        var nearby = ThiefStorage.nearby(level, thief, 8);
        test.assertTrue(nearby.contains(worldPos) && !nearby.contains(outsidePos),
                "Chest detection did not include exactly eight blocks and exclude nine");
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(level.getBlockState(worldPos).getValue(BarrelBlock.OPEN),
                        "The thief did not seek and open the barrel eight blocks away"))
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
                .thenSucceed();
    }

    @GameTest(template = "thief_field")
    public static void thiefRecognizesValuablesAcrossTheModpack(GameTestHelper test) {
        for (var item : List.of(Items.IRON_INGOT, Items.HEART_OF_THE_SEA, Items.BEACON,
                Items.DIAMOND_PICKAXE, Items.ENCHANTED_GOLDEN_APPLE)) {
            test.assertTrue(ThiefValues.valuable(new ItemStack(item)), "A vanilla valuable was overlooked: " + item);
        }
        for (var item : List.of(Items.FERMENTED_SPIDER_EYE, Items.COBBLESTONE, Items.DIRT, Items.APPLE, Items.WHEAT_SEEDS)) {
            test.assertTrue(!ThiefValues.valuable(new ItemStack(item)), "The thief would steal common supplies: " + item);
        }
        for (String example : List.of("immersiveastra:venus_inscribed_plate", "immersiveastra:gravity_chip",
                "astralsorcery:attuned_rock_crystal", "thaumcraft:primordial_pearl", "thaumictinkerer:ichor",
                "forbidden_magic:mob_crystal", "tainted_magic:primordial_mote", "botania:odin_ring",
                "ae2:engineering_processor", "gtceu:micro_processor", "gtca:optical_processor",
                "gtnn:cosmic_processor", "gcyr:id_chip", "pollution:astral_blood_catalyst")) {
            var id = ResourceLocation.parse(example);
            if (!ModList.get().isLoaded(id.getNamespace())) continue;
            var item = ForgeRegistries.ITEMS.getValue(id);
            test.assertTrue(item != null && ThiefValues.valuable(new ItemStack(item)),
                    "A valuable from a loaded integration was overlooked: " + example);
        }
        test.succeed();
    }

    @GameTest(template = "thief_field", timeoutTicks = 225)
    public static void fullThiefLeavesArtificialLightForADistantShelter(GameTestHelper test) {
        var level = test.getLevel();
        var theft = test.absolutePos(new BlockPos(7, 2, 7)).atY(level.getMaxBuildHeight() - 9);
        for (var floor : BlockPos.betweenClosed(theft.offset(-22, -1, -2), theft.offset(22, -1, 2))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(theft.south(2), Blocks.TORCH.defaultBlockState());
        level.setBlockAndUpdate(theft.offset(12, 0, 2), Blocks.GLOWSTONE.defaultBlockState());
        level.setBlockAndUpdate(theft.offset(20, 0, 2), Blocks.TORCH.defaultBlockState());
        var thief = AstraThief.THIEF.get().create(level);
        test.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    test.assertTrue(level.getBrightness(LightLayer.BLOCK, theft) > 0
                                    && level.getBrightness(LightLayer.BLOCK, theft.east(12)) > 0,
                            "The thief's start and the eastern route must be artificially lit");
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
    public static void thiefBreaksABlockedUsedChestForItsValuables(GameTestHelper test) {
        var level = test.getLevel();
        var target = new BlockPos(5, 2, 5);
        var worldPos = test.absolutePos(target);
        test.setBlock(target, Blocks.CHEST);
        test.setBlock(target.above(), Blocks.STONE);
        var chest = (ChestBlockEntity) test.getBlockEntity(target);
        rememberPlayerStorage(test, chest);
        chest.setItem(0, new ItemStack(Items.EMERALD, 3));
        chest.setItem(1, new ItemStack(Items.COBBLESTONE, 2));
        var thief = test.spawn(AstraThief.THIEF.get(), new BlockPos(3, 2, 5));
        test.succeedWhen(() -> {
            test.assertTrue(level.getBlockState(worldPos).isAir() && level.getBlockState(worldPos.above()).is(Blocks.STONE)
                            && thief.getMainHandItem().is(Items.EMERALD),
                    "The thief could not break the blocked chest and take its valuables");
            var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(worldPos).inflate(2));
            test.assertTrue(drops.stream().anyMatch(item -> item.getItem().is(Items.CHEST))
                            && drops.stream().filter(item -> item.getItem().is(Items.COBBLESTONE))
                                    .mapToInt(item -> item.getItem().getCount()).sum() == 2,
                    "Breaking a chest failed to drop the box and leave the ordinary contents");
        });
    }

    private static void rememberPlayerStorage(GameTestHelper test, RandomizableContainerBlockEntity box) {
        var level = test.getLevel();
        ThiefStorage.onPlaced(new BlockEvent.EntityPlaceEvent(
                BlockSnapshot.create(level.dimension(), level, box.getBlockPos()),
                Blocks.STONE.defaultBlockState(), test.makeMockSurvivalPlayer()));
        ThiefStorage.rememberOpened(box);
    }

    @GameTest(template = "thief_field")
    public static void thiefPersistsLootAndDropsEveryStack(GameTestHelper test) {
        var level = test.getLevel();
        var position = new BlockPos(4, 2, 7);
        var original = AstraThief.THIEF.get().create(level);
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.setDamageValue(19);
        sword.enchant(Enchantments.SHARPNESS, 2);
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
        var level = test.getLevel();
        return ThiefSpawn.canSpawn(AstraThief.THIEF.get(), level, MobSpawnType.NATURAL, pos, level.getRandom());
    }

    private ThiefGameTests() {}
}
