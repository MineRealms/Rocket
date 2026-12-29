package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class VillageOutpostTests {
    @GameTest(template = "hand_meadow", batch = "bandfolk_village_meal", timeoutTicks = 180)
    public static void villagersKeepTheirTradeAndShareMealsAtTheMeetingPlace(GameTestHelper test) {
        var level = test.getLevel();
        int siteY = level.getMaxBuildHeight() - test.absolutePos(BlockPos.ZERO).getY() - 12;
        var meeting = new BlockPos(6, siteY, 6);
        var chunk = ChunkPos.asLong(test.absolutePos(meeting));
        var chunks = new HashSet<Long>();
        for (BlockPos place : new BlockPos[]{meeting, meeting.east(), meeting.south()}) {
            chunks.add(ChunkPos.asLong(test.absolutePos(place)));
        }
        var village = VillageTerritories.get(level).register(chunk, chunks);
        for (BlockPos pos : BlockPos.betweenClosed(meeting.offset(-2, -1, -2), meeting.offset(2, -1, 2))) {
            test.setBlock(pos, Blocks.STONE);
            test.setBlock(pos.above(), Blocks.AIR);
            test.setBlock(pos.above(2), Blocks.AIR);
        }
        var donor = (HandEntity)test.spawnWithNoFreeWill(EntityType.VILLAGER, meeting);
        var neighbor = (HandEntity)test.spawnWithNoFreeWill(EntityType.VILLAGER, meeting.east());
        var visitor = (HandEntity)test.spawnWithNoFreeWill(EntityType.VILLAGER, meeting.south());
        donor.setHomeVillage(village.id);
        neighbor.setHomeVillage(village.id);
        visitor.setHomeVillage(chunk + 1);
        donor.setProfession(BandData.Profession.TRADER);
        donor.setVillagerData(donor.getVillagerData().setProfession(VillagerProfession.FARMER));
        donor.provisions.setItem(0, new ItemStack(Items.BREAD, 2));
        donor.provisions.setItem(1, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
        test.startSequence().thenIdle(5).thenExecute(() -> {
            donor.setHealth(donor.getMaxHealth());
            neighbor.setHealth(9);
            visitor.setHealth(9);
            neighbor.getInventory().clearContent();
            neighbor.provisions.clearContent();
            visitor.provisions.clearContent();
            donor.getBrain().setMemory(MemoryModuleType.MEETING_POINT, GlobalPos.of(level.dimension(), test.absolutePos(meeting)));
        }).thenWaitUntil(() -> {
            donor.getBrain().setActiveActivityIfPossible(Activity.MEET);
            test.assertTrue(donor.getBrain().isActive(Activity.MEET) && !donor.brain.villageCanRunErrands(),
                    "A meeting villager still left for supplies");
            test.assertTrue(donor.hasLineOfSight(neighbor), "The meeting fixture blocked the resident's line of sight");
            test.assertTrue(level.getEntitiesOfClass(HandEntity.class, donor.getBoundingBox().inflate(3)).contains(neighbor),
                    "The intended neighbor was outside the meeting or was not tracked by the world");
            test.assertTrue(neighbor.isAlive() && !neighbor.isSleeping() && neighbor.commander() == null && !neighbor.wasHired()
                            && VillageRules.home(neighbor) == village && village.contains(neighbor.blockPosition())
                            && neighbor.distanceToSqr(donor) <= 9 && neighbor.getTarget() == null,
                    "The intended neighbor was not an awake local resident. Position " + neighbor.position()
                            + ", health " + neighbor.getHealth() + ", village " + neighbor.homeVillage()
                            + ", distance squared " + neighbor.distanceToSqr(donor));
            donor.brain.villageRoutine(level);
            test.assertTrue(donor.profession() == BandData.Profession.FARMHAND,
                    "A villager with a farming workstation did not show the farmhand role");
            test.assertTrue(donor.provisions.countItem(Items.BREAD) == 1 && neighbor.provisions.countItem(Items.BREAD) == 1
                    && visitor.provisions.isEmpty() && donor.provisions.countItem(Items.ENCHANTED_GOLDEN_APPLE) == 1,
                    "The meeting did not transfer one meal to the injured local resident. Donor bread "
                            + donor.provisions.countItem(Items.BREAD) + ", resident bread " + neighbor.provisions.countItem(Items.BREAD));
        }).thenSucceed();
    }

    @GameTest(template = "hand_meadow")
    public static void undergroundVillageActionsRequireAnAwakeWitnessWithLineOfSight(GameTestHelper test) {
        var level = test.getLevel();
        var cache = new BlockPos(5, 4, 5);
        var abs = test.absolutePos(cache);
        long chunk = ChunkPos.asLong(abs);
        // The miner and the witness stand north of the barrel, sometimes across a chunk edge.
        long north = ChunkPos.asLong(abs.north());
        var territory = VillageTerritories.get(level).register(chunk,
                north == chunk ? Set.of(chunk) : Set.of(chunk, north));
        for (int x = 3; x <= 7; x++) {
            for (int z = 3; z <= 7; z++) {
                for (int y = 4; y <= 11; y++) test.setBlock(x, y, z, y == 7 ? Blocks.STONE : Blocks.AIR);
            }
        }
        test.setBlock(cache, Blocks.BARREL);
        var villager = (HandEntity)test.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(5, 8, 4));
        villager.setHomeVillage(territory.id);
        var miner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "UnseenMiner"));
        miner.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(abs.north()));
        var broken = new BlockEvent.BreakEvent(level, abs, level.getBlockState(abs), miner);
        var placed = new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(level.dimension(), level, abs.above()),
                Blocks.STONE.defaultBlockState(), miner);
        VillageRules.breakBlock(broken);
        VillageRules.placeBlock(placed);
        for (var liquid : new ItemStack[]{new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.LAVA_BUCKET)}) {
            boolean bucket = VillageRules.denyBucket(miner, new BlockHitResult(abs.getCenter(), Direction.UP, abs, false));
            test.assertTrue(!bucket, "An unseen bucket use was blocked underground");
        }
        VillageRules.opened(level, abs, miner);
        test.assertTrue(!broken.isCanceled() && !placed.isCanceled() && !territory.wanted.containsKey(miner.getUUID()),
                "Unseen underground activity was blocked or reported");
        for (int x = 3; x <= 7; x++) {
            for (int z = 3; z <= 7; z++) test.setBlock(x, 7, z, Blocks.AIR);
        }
        VillageRules.opened(level, abs, miner);
        test.assertTrue(territory.wanted.containsKey(miner.getUUID()) && VillageRules.canPursue(villager, miner),
                "A witnessed chest opening did not raise an alert");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_village_alarm", timeoutTicks = 150)
    public static void awakeGuardPursuesAndHitsAReportedPlayerAtNight(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(new BlockPos(5, 3, 5)));
        long key = chunk.toLong();
        var village = VillageTerritories.get(level).register(key, Set.of(key));
        var chest = chunk.getBlockAt(8, 90, 8);
        var station = chest.west(5);
        for (var floor : BlockPos.betweenClosed(station.offset(-1, -1, -2), chest.offset(2, -1, 2))) {
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            for (int height = 1; height <= 3; height++) level.setBlockAndUpdate(floor.above(height), Blocks.AIR.defaultBlockState());
        }
        level.setBlockAndUpdate(chest, Blocks.BARREL.defaultBlockState());
        var guard = resident(test, station);
        guard.setHomeVillage(village.id);
        guard.setProfession(BandData.Profession.WARDEN);
        guard.setPersistenceRequired();
        guard.setNoAi(false);

        var strikes = new AtomicInteger();
        var visitor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "NightIntruder")) {
            @Override public boolean hurt(DamageSource source, float damage) {
                if (source.getEntity() == guard && damage > 0 && level.isNight()) strikes.incrementAndGet();
                return source.getEntity() == guard;
            }
        };
        visitor.setGameMode(GameType.SURVIVAL);
        visitor.setPos(Vec3.atBottomCenterOf(chest.north()));
        level.addNewPlayer(visitor);
        long oldTime = level.getDayTime();
        level.setDayTime(14000);
        Runnable restore = () -> {
            if (visitor.isRemoved()) return;
            level.removePlayerImmediately(visitor, Entity.RemovalReason.DISCARDED);
            level.setDayTime(oldTime);
        };
        test.runAfterDelay(145, restore);
        test.onEachTick(() -> {
            if (!visitor.isRemoved()) level.setDayTime(14000);
        });
        test.startSequence().thenIdle(8).thenExecute(() -> {
            test.assertTrue(level.isNight() && guard.getTarget() == null && strikes.get() == 0,
                    "A guard attacked a neutral visitor before the alarm");
            var barrel = (Container) level.getBlockEntity(chest);
            HandGuard.opened(new PlayerContainerEvent.Open(visitor, ChestMenu.threeRows(103, visitor.getInventory(), barrel)));
            test.assertTrue(VillageRules.canPursue(guard, visitor), "The witnessed night trespass did not raise an alarm");
        }).thenWaitUntil(() -> test.assertTrue(strikes.get() > 0, "The awake guard did not reach and hit the reported player at night"))
                .thenExecute(() -> visitor.setPos(Vec3.atBottomCenterOf(chest.east(16))))
                .thenWaitUntil(() -> test.assertTrue(guard.getTarget() != visitor, "The guard kept chasing outside the village"))
                .thenExecute(restore).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_village_license")
    public static void villageRightsProtectionAndVengeance(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(new BlockPos(7, 2, 4)));
        boolean forceChunk = !level.getForcedChunks().contains(chunk.toLong());
        if (forceChunk) level.setChunkForced(chunk.x, chunk.z, true);
        var store = chunk.getBlockAt(8, 90, 8);
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                level.setBlockAndUpdate(store.offset(x, -1, z), Blocks.STONE.defaultBlockState());
                for (int y = 0; y <= 3; y++) level.setBlockAndUpdate(store.offset(x, y, z), Blocks.AIR.defaultBlockState());
            }
        }
        level.setBlockAndUpdate(store, Blocks.BARREL.defaultBlockState());
        var data = VillageTerritories.get(level);
        var village = data.register(chunk.toLong(), Set.of(chunk.toLong()));
        var neighbor = data.register(ChunkPos.asLong(chunk.x + 2, chunk.z),
                Set.of(ChunkPos.asLong(chunk.x + 2, chunk.z)));

        var lord = resident(test, store.north());
        var worker = resident(test, store.east());
        var local = resident(test, store.south());
        var otherLord = resident(test, store.offset(32, 0, 0));
        var buyer = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "VillageBuyer"));
        buyer.setGameMode(GameType.SURVIVAL);
        buyer.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(store.west()));
        var visitor = (HandEntity)EntityType.VILLAGER.create(level);
        level.getChunkAt(store.offset(16, 0, 0));
        visitor.setPos(store.offset(16, 0, 0).getCenter());
        visitor.identifyVillage();
        visitor.setPos(store.getCenter());
        test.assertTrue(!VillageRules.canRecruit(buyer, visitor) && visitor.homeVillage() == null,
                "An outsider became a village hand just by crossing the boundary");
        test.assertTrue(lord.isVillageLord() && otherLord.isVillageLord() && !worker.isVillageLord()
                && !local.isVillageLord() && lord.getUUID().equals(village.lord), "Expected exactly one lord per village");
        test.assertTrue(!VillageRules.canRecruit(buyer, lord) && !VillageRules.canRecruit(buyer, worker),
                "Unlicensed player hired a resident or could recruit the lord");
        buyer.getInventory().setItem(1, new ItemStack(Items.EMERALD, 32));
        buyer.getInventory().setItem(2, new ItemStack(Items.EMERALD, 31));
        test.assertTrue(!VillageRules.buyPermit(buyer, lord) && buyer.getInventory().countItem(Items.EMERALD) == 63,
                "Incomplete payment debited the player");
        buyer.getInventory().setItem(2, new ItemStack(Items.EMERALD, 32));
        test.assertTrue(VillageRules.buyPermit(buyer, lord) && buyer.getInventory().countItem(Items.EMERALD) == 0
                && buyer.hasEffect(Bandfolk.HIRING_RIGHT) && !neighbor.permits(buyer.getUUID()),
                "Hiring rights were not charged and scoped to a single village");
        test.assertTrue(!VillageRules.buyPermit(buyer, lord) && !VillageRules.canRecruit(buyer, lord),
                "A paid permit could be bought twice or used to hire the lord");
        buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 16));
        test.assertTrue(BandService.hire(buyer, worker, InteractionHand.MAIN_HAND) && worker.wasHired(),
                "A permitted player could not hire an eligible villager");
        var crew = BandData.get(level).owned(buyer.getUUID());
        crew.order = BandData.Order.FOLLOW;
        crew.followCombat = true;
        worker.syncBand(crew, crew.hands.get(worker.getUUID()));

        test.runAfterDelay(10, () -> {
            try {
                var barrel = (Container)level.getBlockEntity(store);
                test.assertTrue(VillageTerritories.at(level, store) == village, "The store was assigned to a different village");
                test.assertTrue(level.getEntitiesOfClass(HandEntity.class, new AABB(store).inflate(16)).contains(local),
                        "The resident was not tracked in the test village");
                var attacker = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "VillageAttacker"));
                attacker.setGameMode(GameType.SURVIVAL);
                attacker.setPos(buyer.position());
                for (var witness : new HandEntity[]{lord, local}) {
                    witness.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                            attacker.getEyePosition().lerp(store.getCenter(), .35));
                }
                test.assertTrue(VillageRules.canSeeSuspect(lord, attacker) && VillageRules.canSeeSuspect(local, attacker),
                        "The lord and local witness must see the visitor before the assault");
                test.assertTrue(!VillageRules.canPursue(lord, attacker) && !VillageRules.canPursue(local, attacker),
                        "Neutral residents targeted a visitor before any attack");
                test.assertTrue(local.hurt(level.damageSources().playerAttack(attacker), 1),
                        "The visitor did not land the test hit");
                test.assertTrue(VillageRules.canPursue(local, attacker) && VillageRules.canPursue(lord, attacker)
                        && !VillageRules.canPursue(worker, attacker) && !VillageRules.canPursue(otherLord, attacker),
                        "Only unaffiliated residents of the attacked village should join its defense");
                test.assertTrue(VillageRules.witnessed(level, village, store, buyer), "The test village has no eyewitness");
                HandGuard.opened(new PlayerContainerEvent.Open(buyer, ChestMenu.threeRows(101, buyer.getInventory(), barrel)));
                test.assertTrue(VillageRules.canPursue(local, buyer) && !VillageRules.canPursue(worker, buyer)
                        && !VillageRules.canPursue(otherLord, buyer) && barrel.isEmpty(),
                        "Opening an empty village cabinet should alert only its unaffiliated residents");
                var restoredVillage = VillageTerritories.load(data.save(new CompoundTag())).byId(village.id);
                test.assertTrue(restoredVillage.permits(buyer.getUUID()) && restoredVillage.wanted.containsKey(buyer.getUUID()),
                        "Village license or alarm did not survive a save/load");

                var broken = new BlockEvent.BreakEvent(level, store, level.getBlockState(store), buyer);
                VillageRules.breakBlock(broken);
                var placed = new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(level.dimension(), level, store.above()),
                        Blocks.STONE.defaultBlockState(), buyer);
                VillageRules.placeBlock(placed);
                for (var liquid : new ItemStack[]{new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.LAVA_BUCKET)}) {
                    boolean bucket = VillageRules.denyBucket(buyer, new BlockHitResult(store.getCenter(), Direction.UP, store, false));
                            test.assertTrue(bucket, "A player poured liquid in a protected village");
                }
                test.assertTrue(broken.isCanceled() && placed.isCanceled(), "A paid permit allowed block changes");
                var outside = store.offset(16, 0, 0);
                var outsideBreak = new BlockEvent.BreakEvent(level, outside, Blocks.STONE.defaultBlockState(), buyer);
                VillageRules.breakBlock(outsideBreak);
                test.assertTrue(!outsideBreak.isCanceled(), "Village protection extended beyond its registered chunks");

                lord.die(level.damageSources().playerAttack(buyer));
                test.assertTrue(village.lordDead && !village.permits(buyer.getUUID())
                        && village.wanted.get(buyer.getUUID()) == Long.MAX_VALUE && VillageRules.canPursue(local, buyer),
                        "Killing the lord did not revoke rights and set the village warrant");
                test.assertTrue(buyer.getUUID().equals(worker.commander()) && crew.followCombat
                        && !VillageRules.canPursue(worker, buyer) && !VillageRules.canRecruit(buyer, local),
                        "The lord's death affected an existing crew or left the village hireable");
                test.succeed();
            } finally {
                if (forceChunk) level.setChunkForced(chunk.x, chunk.z, false);
            }
        });
    }

    @GameTest(template = "frontier_research_outpost", batch = "bandfolk_research_outpost")
    public static void researchOutpostSpawnsIndependentRebels(GameTestHelper test) {
        var level = test.getLevel();
        var worldgen = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var id = ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "frontier_research_outpost");
        test.assertTrue(worldgen.getOptional(id).isPresent()
                && level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).getOptional(id).isPresent(),
                "Research outpost was not registered for world generation");
        // The template spans several chunks. Wait for its entities to enter the level's lookup.
        var bounds = new AABB(test.absolutePos(BlockPos.ZERO.above())).expandTowards(29, 14, 23);
        test.assertTrue(EntityType.VILLAGER.create(level) instanceof HandEntity, "Rebels replaced the vanilla villager type");
        test.assertBlockPresent(Blocks.LADDER, new BlockPos(14, 6, 16));
        test.assertBlockPresent(Blocks.LADDER, new BlockPos(2, 6, 18));
        var archivePosition = new BlockPos(23, 2, 7);
        var archive = test.absolutePos(archivePosition);
        var raider = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "OutpostRaider"));
        raider.setGameMode(GameType.SURVIVAL);
        raider.setPos(archive.getCenter());
        test.succeedWhen(() -> {
            var rebels = level.getEntitiesOfClass(RebelEntity.class, bounds);
            test.assertTrue(rebels.size() == 4 && rebels.stream().allMatch(RebelEntity::isPersistenceRequired),
                    "Expected four persistent independent rebels from the placed outpost template, found "
                            + rebels.stream().map(rebel -> rebel.position() + " persistent=" + rebel.isPersistenceRequired()).toList());
            test.assertBlockPresent(Blocks.BARREL, archivePosition);
            var cabinet = level.getBlockEntity(archive);
            test.assertTrue(cabinet instanceof Container, "Archive cabinet has not loaded its inventory");
            HandGuard.opened(new PlayerContainerEvent.Open(raider, ChestMenu.threeRows(102, raider.getInventory(), (Container)cabinet)));
            test.assertTrue(rebels.stream().anyMatch(rebel -> rebel.getTarget() == raider),
                    "Nearby rebels did not react to the archive opening");
        });
    }

    private static HandEntity resident(GameTestHelper test, BlockPos position) {
        var resident = (HandEntity)EntityType.VILLAGER.create(test.getLevel());
        resident.setPos(position.getCenter());
        resident.setNoAi(true);
        VillageRules.assignHome(resident);
        test.getLevel().addFreshEntity(resident);
        return resident;
    }
}
