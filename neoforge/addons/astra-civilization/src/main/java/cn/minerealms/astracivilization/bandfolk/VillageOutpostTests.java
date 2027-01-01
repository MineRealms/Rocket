package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcCombat;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class VillageOutpostTests {
    @GameTest(template = "hand_meadow", batch = "bandfolk_village_height")
    public static void villageTerrainProtectionKeepsItsHeightAfterReload(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(new BlockPos(5, 2, 5)));
        var house = chunk.getBlockAt(15, 98, 8);
        var sky = house.atY(220);
        var porch = house.east();
        var outbuilding = house.east(12);
        var openGround = house.east(6);
        var data = VillageTerritories.get(level);
        var village = data.register(chunk.toLong(), Set.of(chunk.toLong()));
        var piece = new BoundingBox(house.getX(), 92, house.getZ(), house.getX(), 104, house.getZ());
        var annex = new BoundingBox(outbuilding.getX(), 97, outbuilding.getZ(), outbuilding.getX(), 101, outbuilding.getZ());
        village.rememberTerrain(piece);
        village.rememberFootprint(java.util.List.of(piece, annex));
        test.assertTrue(VillageTerritories.at(level, porch) == village && VillageTerritories.at(level, outbuilding) == village
                        && VillageTerritories.protectsTerrain(level, house.atY(110))
                        && !VillageTerritories.protectsTerrain(level, sky)
                        && VillageTerritories.at(level, openGround) == null,
                "A house entrance or outbuilding crossed the village boundary, or protection reached vacant terrain");

        var legacySave = data.save(NeoCivilCompat.REGISTRIES);
        for (var entry : legacySave.getList("Villages", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            var storedVillage = (CompoundTag) entry;
            if (storedVillage.getLong("Start") == village.id)
                storedVillage.putLongArray("Chunks", new long[] {chunk.toLong()});
        }
        var restored = VillageTerritories.load(legacySave).byId(village.id);
        test.assertTrue(restored != null && restored.protects(house)
                        && !restored.protects(sky) && restored.contains(porch) && restored.contains(outbuilding)
                        && !restored.contains(openGround),
                "The legacy save did not restore the height limits and reindex every building and entrance");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_village_generation")
    public static void cityStateGeneratesGatesResidentsAndACompleteClaim(GameTestHelper test) {
        var level = test.getLevel();
        var access = level.registryAccess();
        var registry = access.registryOrThrow(Registries.STRUCTURE);
        var ops = RegistryOps.create(JsonOps.INSTANCE, access);
        for (String variant : java.util.List.of("plains", "desert", "savanna", "snowy", "taiga")) {
            var jigsaw = (JigsawStructure) registry.get(ResourceLocation.fromNamespaceAndPath("minecraft", "village_" + variant));
            var json = JigsawStructure.CODEC.codec().encodeStart(ops, jigsaw).result().orElseThrow().getAsJsonObject();
            test.assertTrue(json.get("start_pool").getAsString().equals("bandfolk:citystates/" + variant)
                            && json.get("start_jigsaw_name").getAsString().equals("bandfolk:city_center")
                            && json.get("biomes").getAsString().equals("#minecraft:has_structure/village_" + variant),
                    "The regular village generator is not using the city-state pool for " + variant);
        }
        verifyCityState(test, "plains");
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_desert_city")
    public static void desertCityGeneratesSandstoneDistrictAndOasisCourtyards(GameTestHelper test) {
        verifyCityState(test, "desert");
    }

    private static void verifyCityState(GameTestHelper test, String variant) {
        var level = test.getLevel();
        var access = level.registryAccess();
        var registry = access.registryOrThrow(Registries.STRUCTURE);
        boolean desert = variant.equals("desert");
        var structure = registry.get(ResourceLocation.fromNamespaceAndPath("minecraft", "village_" + variant));
        var chunkSource = level.getChunkSource();
        var generator = chunkSource.getGenerator();
        var structureManager = level.structureManager();
        var start = StructureStart.INVALID_START;
        for (int attempt = 0; attempt < 6; attempt++) {
            var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO).offset(256 + attempt * 160, 0, desert ? 512 : 256));
            var site = structure.generate(access, generator, generator.getBiomeSource(), chunkSource.randomState(),
                    level.getStructureManager(), level.getSeed(), chunk, 0, level, biome -> true);
            if (!site.isValid() || site.getPieces().size() != 1) continue;
            var footprint = site.getPieces().get(0).getBoundingBox();
            // The flat test world can also generate natural villages. Pick a site with its own footprint.
            boolean occupied = chunksOf(footprint).anyMatch(part -> structureManager.startsForStructure(part, other -> true)
                    .stream().anyMatch(other -> other.getBoundingBox().intersects(footprint)));
            if (!occupied) {
                start = site;
                break;
            }
        }
        test.assertTrue(start.isValid() && start.getPieces().size() == 1, "The city-state did not create a valid structure start");
        var startChunk = start.getChunkPos();
        var box = start.getPieces().get(0).getBoundingBox();
        test.assertTrue(box.getXSpan() == 87 && box.getZSpan() == 87, "The city-state footprint has the wrong size");
        var originChunk = level.getChunk(startChunk.x, startChunk.z);
        structureManager.setStartForStructure(SectionPos.bottomOf(originChunk), structure, start, originChunk);
        int ground = box.minY() + 5;
        int gateDoors = 0;
        int buildingDoors = 0;
        int beds = 0;
        int streetBins = 0;
        int fountainSlabs = 0;
        var cityChunks = chunksOf(box).toList();
        // The city extends beyond the GameTest structure's own ticking tickets.
        var forced = cityChunks.stream().filter(chunk -> level.setChunkForced(chunk.x, chunk.z, true)).toList();
        cityChunks.forEach(chunk -> level.getChunk(chunk.x, chunk.z));
        for (var chunk : cityChunks) {
            var loaded = level.getChunk(chunk.x, chunk.z);
            structureManager.addReferenceForStructure(SectionPos.bottomOf(loaded), structure, startChunk.toLong(), loaded);
            var chunkBox = new BoundingBox(chunk.getMinBlockX(), box.minY(), chunk.getMinBlockZ(),
                    chunk.getMaxBlockX(), box.maxY(), chunk.getMaxBlockZ());
            start.placeInChunk(level, structureManager, generator, level.random, chunkBox, chunk);
        }
        for (var pos : BlockPos.betweenClosed(box.minX(), ground + 1, box.minZ(), box.maxX(), ground + 1, box.maxZ())) {
            var block = level.getBlockState(pos);
            if (block.is(BlockTags.BEDS)) beds++;
            if (block.is(Blocks.BARREL) && HandStorage.streetBin(level, pos)) streetBins++;
            if (block.is(Blocks.SMOOTH_SANDSTONE_SLAB) && !block.getFluidState().isEmpty()) fountainSlabs++;
            if (block.is(BlockTags.WOODEN_DOORS)) {
                if (Math.abs(pos.getX() - box.minX() - 43) == 40 || Math.abs(pos.getZ() - box.minZ() - 43) == 40) gateDoors++;
                else buildingDoors++;
            }
        }
        test.assertTrue(gateDoors == 16 && buildingDoors == 32 && beds == 200,
                "Expected four gatehouses, 32 buildings and 100 beds: "
                        + gateDoors + " gate doors, " + buildingDoors + " building doors and " + beds + " bed blocks");
        test.assertTrue(streetBins == 12, "Expected 12 usable street bins, found " + streetBins);

        int panes = 0;
        for (var pos : BlockPos.betweenClosed(box.minX() + 5, ground + 2, box.minZ() + 5,
                box.maxX() - 5, ground + 3, box.maxZ() - 5)) {
            var state = level.getBlockState(pos);
            if (!state.is(Blocks.GLASS_PANE)) continue;
            boolean north = state.getValue(CrossCollisionBlock.NORTH);
            boolean south = state.getValue(CrossCollisionBlock.SOUTH);
            boolean east = state.getValue(CrossCollisionBlock.EAST);
            boolean west = state.getValue(CrossCollisionBlock.WEST);
            test.assertTrue(north == south && east == west && north != east,
                    "The window pane does not run across its wall at " + pos.toShortString());
            var side = north ? Direction.NORTH : Direction.WEST;
            var firstEdge = pos.relative(side);
            var lastEdge = pos.relative(side.getOpposite());
            test.assertTrue(windowEdge(level, firstEdge, side.getOpposite()) && windowEdge(level, lastEdge, side),
                    "The window is missing its neighbor or frame at " + pos.toShortString());
            panes++;
        }
        test.assertTrue(panes == 1024, "Some of the framed windows disappeared during placement");

        if (desert) {
            test.assertTrue(fountainSlabs == 32, "Expected four enclosed oasis fountains, found "
                    + fountainSlabs + " fountain slabs");
            verifyDesertRoofs(test, box, ground);
        } else {
            verifyGabledRoofs(test, box, ground);
        }

        int irrigationCovers = 0;
        int crops = 0;
        for (var pos : BlockPos.betweenClosed(box.minX() + 5, ground, box.minZ() + 5,
                box.maxX() - 5, ground, box.maxZ() - 5)) {
            var state = level.getBlockState(pos);
            var collision = state.getCollisionShape(level, pos);
            test.assertTrue(!collision.isEmpty() && collision.max(Direction.Axis.Y) >= .9375,
                    "The city-state has a surface gap at " + pos.toShortString());
            if (!state.getFluidState().isEmpty()) {
                test.assertTrue(state.hasProperty(SlabBlock.TYPE) && state.getValue(SlabBlock.TYPE) == SlabType.TOP,
                        "Irrigation is exposed at " + pos.toShortString());
                irrigationCovers++;
            }
            if (level.getBlockState(pos.above()).getBlock() instanceof net.minecraft.world.level.block.CropBlock) {
                test.assertTrue(state.is(Blocks.FARMLAND) && level.isEmptyBlock(pos.above(2)),
                        "A crop intersected a building at " + pos.above().toShortString());
                crops++;
            }
        }
        test.assertTrue(irrigationCovers == 100 && crops == 44,
                "Expected a planted cell for every resident and covered irrigation, found " + crops + " crops and " + irrigationCovers + " covers");
        var first = new BlockPos(box.minX() + 3, ground + 1, box.minZ() + 3);
        var last = new BlockPos(box.maxX() - 3, ground + 1, box.maxZ() - 3);
        var center = new BlockPos(box.minX() + 43, ground + 1, box.minZ() + 43);
        test.assertTrue(level.getBlockState(center).is(Blocks.BELL)
                        && level.getBlockState(center.above(5)).is(desert ? Blocks.SMOOTH_SANDSTONE : Blocks.BRICKS),
                "The plaza bell or its roof is missing");
        for (var direction : Direction.Plane.HORIZONTAL) {
            test.assertTrue(level.getBlockState(center.above(9).relative(direction, 3)).is(Blocks.SHROOMLIGHT),
                    "Missing clock face on the " + direction + " side");
            // A gate has two pairs of doors. The outer arch must leave both passages open.
            for (int offset : new int[] {-2, -1, 1, 2}) {
                var arch = center.relative(direction, 42).relative(direction.getClockWise(), offset);
                test.assertTrue(level.isEmptyBlock(arch) && level.isEmptyBlock(arch.above()),
                        "Gate ornament blocked a passage at " + arch);
            }
        }
        var claim = VillageTerritories.at(level, first);
        test.assertTrue(claim != null && claim == VillageTerritories.at(level, last)
                        && claim == VillageTerritories.at(level, center) && claim.protects(last.above(8))
                        && !claim.protects(center.below(22)) && VillageTerritories.at(level, first.west(12)) == null,
                "City walls in different chunks did not share a claim or the claim reached unbuilt terrain");
        test.succeedWhen(() -> {
            var residents = level.getEntitiesOfClass(HandEntity.class, AABB.of(box));
            test.assertTrue(residents.size() == 44, "The city-state did not load its 44 adult residents: " + residents.size()
                    + ", entity-ticking centre=" + level.isPositionEntityTicking(center) + " corner=" + level.isPositionEntityTicking(first)
                    + ", loaded=" + level.areEntitiesLoaded(new ChunkPos(center).toLong()));
            long sentries = residents.stream().filter(hand -> hand.cityGuardPost() != null && hand.getOffhandItem().is(Items.BOW)).count();
            test.assertTrue(sentries == 4, "The city-state did not place four equipped gate wardens: " + sentries);
            forced.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
        });
    }

    private static java.util.stream.Stream<ChunkPos> chunksOf(BoundingBox box) {
        return ChunkPos.rangeClosed(new ChunkPos(new BlockPos(box.minX(), box.minY(), box.minZ())),
                new ChunkPos(new BlockPos(box.maxX(), box.maxY(), box.maxZ())));
    }

    private static void verifyDesertRoofs(GameTestHelper test, BoundingBox box, int ground) {
        var level = test.getLevel();
        int civicCaps = 0;
        for (var pos : BlockPos.betweenClosed(box.minX() + 6, ground + 11, box.minZ() + 6,
                box.maxX() - 6, ground + 12, box.maxZ() - 6)) {
            if (level.getBlockState(pos).is(Blocks.SMOOTH_SANDSTONE)) civicCaps++;
        }
        test.assertTrue(civicCaps == 72, "Expected eight 3-by-3 sandstone roof caps, found " + civicCaps + " blocks");
    }

    private static void verifyGabledRoofs(GameTestHelper test, BoundingBox box, int ground) {
        var level = test.getLevel();
        var roofAxes = java.util.EnumSet.noneOf(Direction.Axis.class);
        var roofMaterials = new HashSet<net.minecraft.world.level.block.Block>();
        for (var pos : BlockPos.betweenClosed(box.minX() + 6, ground + 7, box.minZ() + 6,
                box.maxX() - 6, ground + 12, box.maxZ() - 6)) {
            var roof = level.getBlockState(pos);
            if (roof.getBlock() instanceof StairBlock) {
                roofAxes.add(roof.getValue(StairBlock.FACING).getAxis());
                roofMaterials.add(roof.getBlock());
            }
        }
        test.assertTrue(roofAxes.size() == 2 && roofMaterials.size() >= 3,
                "Expected pitched roofs facing both ways with several materials: " + roofAxes + ", " + roofMaterials);
    }

    private static boolean windowEdge(net.minecraft.server.level.ServerLevel level, BlockPos pos, Direction face) {
        var state = level.getBlockState(pos);
        return state.is(Blocks.GLASS_PANE) || state.isFaceSturdy(level, pos, face);
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_city_sanitation", timeoutTicks = 220)
    public static void residentsClearPlayerObstructionsAndSweepOldLitter(GameTestHelper test) {
        var level = test.getLevel();
        long previousTime = level.getDayTime();
        level.setDayTime(4000);
        test.runAfterDelay(220, () -> level.setDayTime(previousTime));
        var chunk = new ChunkPos(test.absolutePos(new BlockPos(4, 2, 5)));
        var center = chunk.getBlockAt(8, 221, 8);
        for (var pos : BlockPos.betweenClosed(center.offset(-5, -1, -5), center.offset(5, -1, 5)))
            level.setBlockAndUpdate(pos, Blocks.POLISHED_ANDESITE.defaultBlockState());
        var territory = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
        territory.rememberFootprint(java.util.List.of(new BoundingBox(center.getX() - 5, 220, center.getZ() - 5,
                center.getX() + 5, 225, center.getZ() + 5)));
        var resident = (HandEntity)EntityType.VILLAGER.create(level);
        resident.setPos(Vec3.atBottomCenterOf(center));
        resident.setHomeVillage(territory.id);
        var binPos = center.north(2);
        level.setBlockAndUpdate(binPos, Blocks.BARREL.defaultBlockState());
        var bin = (BarrelBlockEntity) level.getBlockEntity(binPos);
        NeoCivilCompat.named(bin, net.minecraft.network.chat.Component.translatable("container.bandfolk.street_bin"));
        var oldBench = center.west(3);
        level.setBlockAndUpdate(oldBench, Blocks.OAK_PLANKS.defaultBlockState());
        var unusedLot = center.east(4);
        level.setBlockAndUpdate(unusedLot.below(), Blocks.GRASS_BLOCK.defaultBlockState());
        var roadblock = center.south(2);
        level.setBlockAndUpdate(roadblock, Blocks.SNOW.defaultBlockState());
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "RoadBlockBuilder"));
        var stairBlock = center.east(2);
        level.setBlockAndUpdate(stairBlock.below(), Blocks.ACACIA_STAIRS.defaultBlockState());
        var hardBlock = center.west(2);
        for (var pos : java.util.List.of(roadblock, unusedLot, stairBlock, hardBlock)) {
            if (pos.equals(stairBlock) || pos.equals(hardBlock)) player.setGameMode(GameType.CREATIVE);
            var snapshot = BlockSnapshot.create(level.dimension(), level, pos);
            var obstacle = pos.equals(roadblock) ? Blocks.STONE : pos.equals(stairBlock) ? Blocks.OAK_FENCE
                    : pos.equals(hardBlock) ? Blocks.IRON_BLOCK : Blocks.OAK_PLANKS;
            level.setBlockAndUpdate(pos, obstacle.defaultBlockState());
            VillageRules.noteObstruction(new BlockEvent.EntityPlaceEvent(snapshot, level.getBlockState(pos.below()), player));
        }
        level.setBlockAndUpdate(stairBlock, Blocks.OAK_FENCE.defaultBlockState().setValue(CrossCollisionBlock.NORTH, true));
        var litterPos = center.north().getCenter();
        var litter = new ItemEntity(level, litterPos.x, litterPos.y, litterPos.z, new ItemStack(Items.ROTTEN_FLESH, 2));
        var itemData = litter.saveWithoutId(new CompoundTag());
        itemData.putShort("Age", (short) 240);
        litter.load(itemData);
        level.addFreshEntity(litter);
        test.startSequence().thenIdle(45).thenExecute(() -> level.addFreshEntity(resident))
                .thenWaitUntil(() -> test.assertTrue(level.getBlockState(roadblock).is(Blocks.SNOW),
                        "The resident did not clear the new obstruction and restore the snow layer"))
                .thenWaitUntil(() -> test.assertTrue(level.getBlockState(stairBlock).isAir(),
                        "The newly connected fence placed in creative on a public stair was ignored"))
                .thenWaitUntil(() -> test.assertTrue(litter.isRemoved() && bin.countItem(Items.ROTTEN_FLESH) == 2,
                        "The resident did not sort the old litter into the refuse barrel. Resident: " + resident.position()
                                + ", litter: " + litter.position() + "/" + litter.isRemoved()
                                + ", carried: " + resident.valuables.countItem(Items.ROTTEN_FLESH)))
                .thenWaitUntil(() -> test.assertTrue(level.isEmptyBlock(unusedLot),
                        "A new obstruction placed on grass inside the town was ignored"))
                .thenExecute(() -> test.assertTrue(level.getBlockState(oldBench).is(Blocks.OAK_PLANKS)
                                && level.getBlockState(hardBlock).is(Blocks.IRON_BLOCK),
                        "Sanitation removed an existing structure or an iron block"))
                .thenExecute(() -> level.setDayTime(previousTime))
                .thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_population_farm", timeoutTicks = 115)
    public static void aFarmerTillsOnePlotPerResident(GameTestHelper test) {
        var level = test.getLevel();
        var center = test.absolutePos(BlockPos.ZERO).offset(7, 171, 7);
        for (var floor : BlockPos.betweenClosed(center.offset(-3, -1, -3), center.offset(3, -1, 3)))
            level.setBlockAndUpdate(floor, Blocks.DIRT.defaultBlockState());
        // A neighbouring fixture may have built through this airspace.
        for (var space : BlockPos.betweenClosed(center.offset(-3, 0, -3), center.offset(3, 2, 3)))
            level.setBlockAndUpdate(space, Blocks.AIR.defaultBlockState());
        var cells = List.of(center.north(), center.east(), center.south());
        for (var pos : cells) level.setBlockAndUpdate(pos.below(2), Blocks.COARSE_DIRT.defaultBlockState());
        var farmer = (HandEntity) EntityType.VILLAGER.create(level);
        farmer.setNoAi(true);
        farmer.setPos(Vec3.atBottomCenterOf(center));
        level.addFreshEntity(farmer);
        var other = (HandEntity) EntityType.VILLAGER.create(level);
        var worker = new cn.minerealms.astracivilization.storage.NpcFarm(farmer);
        var profile = new cn.minerealms.astracivilization.storage.NpcFarm.Profile(List.of(Blocks.WHEAT),
                Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7),
                state -> state.is(Blocks.FARMLAND));
        cn.minerealms.astracivilization.storage.NpcFarm.census(level, center.asLong(), () -> List.of(farmer, other),
                actor -> actor == farmer, actor -> false, actor -> {}, actor -> false, actor -> {});
        worker.work(level, center.asLong(), () -> cells, profile);
        test.assertTrue(cells.stream().allMatch(pos -> level.isEmptyBlock(pos)
                        && level.getBlockState(pos.below()).is(Blocks.DIRT)),
                "A farmer without supplies created farmland or crops");
        farmer.getInventory().addItem(new ItemStack(Items.WHEAT_SEEDS, 3));
        farmer.getInventory().addItem(new ItemStack(Items.IRON_HOE));
        test.onEachTick(() -> worker.work(level, center.asLong(), () -> cells, profile));
        test.succeedWhen(() -> test.assertTrue(cells.stream().filter(pos -> level.getBlockState(pos).is(Blocks.WHEAT)).count() == 2
                        && cells.stream().filter(pos -> level.getBlockState(pos.below()).is(Blocks.FARMLAND)).count() == 2
                        && farmer.getInventory().countItem(Items.WHEAT_SEEDS) == 1,
                "The farmer did not cultivate exactly one tile per resident"));
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_held_hazards")
    public static void villageDetectsOnlyVisibleHeldHazardsAndBlocksIgnition(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(new BlockPos(4, 3, 5)));
        var pos = chunk.getBlockAt(8, 188, 8);
        var territory = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
        territory.rememberFootprint(java.util.List.of(new BoundingBox(pos.getX() - 3, pos.getY() - 1, pos.getZ() - 2,
                pos.getX() + 3, pos.getY() + 2, pos.getZ() + 2)));
        for (var cell : BlockPos.betweenClosed(pos.offset(-3, -1, -2), pos.offset(3, 2, 2)))
            level.setBlockAndUpdate(cell, (cell.getY() < pos.getY() ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        var witness = (HandEntity) EntityType.VILLAGER.create(level);
        witness.setPos(Vec3.atBottomCenterOf(pos.west(2)));
        witness.setNoAi(true);
        witness.setHomeVillage(territory.id);
        level.addFreshEntity(witness);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "HazardTester"));
        player.setPos(Vec3.atBottomCenterOf(pos.east(2)));
        player.getInventory().setItem(1, new ItemStack(Items.TNT));
        VillageRules.observeHeldHazard(player);
        test.assertTrue(!territory.wanted.containsKey(player.getUUID()), "A packed explosive triggered an alert");
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TNT));
        witness.setYHeadRot(90);
        VillageRules.observeHeldHazard(player);
        test.assertTrue(!territory.wanted.containsKey(player.getUUID()), "A carried explosive was noticed behind the witness");
        witness.setYHeadRot(-90);
        VillageRules.observeHeldHazard(player);
        test.assertTrue(territory.wanted.containsKey(player.getUUID()), "A visible explosive in the offhand went unnoticed");
        territory.wanted.remove(player.getUUID());
        level.setBlockAndUpdate(pos.above(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        VillageRules.observeHeldHazard(player);
        test.assertTrue(!territory.wanted.containsKey(player.getUUID()), "The villager saw through an existing wall");

        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        player.setYRot(90);
        player.setXRot(30);
        var bucket = new PlayerInteractEvent.RightClickItem(player, InteractionHand.MAIN_HAND);
        VillageRules.useBucket(bucket);
        test.assertTrue(bucket.isCanceled() && !territory.wanted.containsKey(player.getUUID()),
                "An unseen liquid placement was allowed or issued a warrant through the wall");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.FLINT_AND_STEEL));
        var ignition = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, pos, hit);
        VillageRules.useIgniter(ignition);
        test.assertTrue(ignition.getUseItem() == net.neoforged.neoforge.common.util.TriState.FALSE,
                "Ignition was allowed inside the village");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_emergency_work", timeoutTicks = 185)
    public static void residentsExtinguishAndContainNewHazards(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(new BlockPos(4, 3, 5)));
        var center = chunk.getBlockAt(8, 203, 8);
        for (var pos : BlockPos.betweenClosed(center.offset(-7, -1, -6), center.offset(6, -1, 6)))
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());

        var irrigation = center.west(5).below();
        level.setBlockAndUpdate(irrigation.below(), Blocks.STONE.defaultBlockState());
        level.getChunkAt(irrigation).setBlockState(irrigation, Blocks.WATER.defaultBlockState(), false);
        var oldBlock = center.north(3);
        level.setBlockAndUpdate(oldBlock, Blocks.STONE.defaultBlockState());
        var village = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
        village.rememberFootprint(java.util.List.of(new BoundingBox(center.getX() - 7, center.getY() - 1, center.getZ() - 6,
                center.getX() + 6, center.getY() + 3, center.getZ() + 6)));
        var resident = (HandEntity) EntityType.VILLAGER.create(level);
        resident.setPos(Vec3.atBottomCenterOf(center));
        resident.setHomeVillage(village.id);
        test.assertTrue(level.addFreshEntity(resident), "The emergency fixture did not spawn a resident");

        var fire = center.east(1);
        var addedWater = center.south(1).below();
        var addedLava = center.west(1).below();
        for (var pos : java.util.List.of(addedWater, addedLava)) {
            level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
        var clutter = center.north(1);
        level.setBlockAndUpdate(fire.below(), Blocks.NETHERRACK.defaultBlockState());
        level.setBlockAndUpdate(fire, Blocks.FIRE.defaultBlockState());

        test.startSequence().thenWaitUntil(() -> test.assertTrue(level.isEmptyBlock(fire),
                "Fire was not extinguished. Current block: " + level.getBlockState(fire)
                        + ", responder: " + resident.position() + ", health: " + resident.getHealth()))
                .thenExecute(() -> level.setBlockAndUpdate(addedWater, Blocks.WATER.defaultBlockState()))
                .thenWaitUntil(() -> test.assertTrue(level.getBlockState(addedWater).is(Blocks.COBBLESTONE),
                        "The added water was not capped: " + level.getBlockState(addedWater)))
                .thenExecute(() -> level.setBlockAndUpdate(addedLava, Blocks.LAVA.defaultBlockState()))
                .thenWaitUntil(() -> test.assertTrue(level.getBlockState(addedLava).is(Blocks.COBBLESTONE),
                        "The added lava was not capped: " + level.getBlockState(addedLava)))
                .thenExecute(() -> {
                    level.setBlockAndUpdate(clutter.below(), Blocks.DIRT_PATH.defaultBlockState());
                    var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "TestBuilder"));
                    var replaced = BlockSnapshot.create(level.dimension(), level, clutter);
                    level.setBlockAndUpdate(clutter, Blocks.OAK_PLANKS.defaultBlockState());
                    VillageRules.noteObstruction(new BlockEvent.EntityPlaceEvent(replaced, Blocks.DIRT_PATH.defaultBlockState(), player));
                })
                .thenWaitUntil(() -> test.assertTrue(level.isEmptyBlock(clutter),
                        "The new obstruction on the village path was not cleared"))
                .thenExecute(() -> test.assertTrue(level.getBlockState(irrigation).is(Blocks.WATER)
                                && level.getBlockState(oldBlock).is(Blocks.STONE),
                        "The resident altered water or blocks already in the village"))
                .thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_explosion_sense")
    public static void residentsHearExplosionsAtThirtyBlocks(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(new BlockPos(4, 3, 5)));
        var center = chunk.getBlockAt(1, 239, 1);
        var ear = center.offset(18, 0, 24);
        var mobChunk = new ChunkPos(ear);
        boolean forced = level.setChunkForced(mobChunk.x, mobChunk.z, true);
        var near = (HandEntity) EntityType.VILLAGER.create(level);
        near.setPos(Vec3.atBottomCenterOf(ear));
        near.setNoAi(true);
        near.setNoGravity(true);
        var far = (HandEntity) EntityType.VILLAGER.create(level);
        far.setPos(Vec3.atBottomCenterOf(ear.east()));
        far.setNoAi(true);
        far.setNoGravity(true);
        test.assertTrue(level.addFreshEntity(near) && level.addFreshEntity(far), "The explosion fixture did not spawn its residents");
        level.setBlockAndUpdate(center.offset(6, 1, 8), Blocks.STONE.defaultBlockState());
        var origin = Vec3.atBottomCenterOf(center);
        Runnable releaseChunk = () -> {
            if (forced) level.setChunkForced(mobChunk.x, mobChunk.z, false);
        };
        test.runAfterDelay(95, releaseChunk);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(
                        level.getEntitiesOfClass(HandEntity.class, near.getBoundingBox().inflate(2)).contains(near),
                        "The resident at the hearing boundary was not loaded"))
                .thenExecute(() -> {
                    level.explode(null, origin.x, origin.y, origin.z, .5f, Level.ExplosionInteraction.NONE);
                    test.assertTrue(near.getLookControl().isLookingAtTarget() && Math.abs(near.getLookControl().getWantedX() - origin.x) < .01,
                            "A villager did not register the explosion 30 blocks away through an obstacle");
                    test.assertTrue(!far.getLookControl().isLookingAtTarget(), "A villager heard an explosion beyond 30 blocks");
                }).thenExecute(releaseChunk).thenSucceed();
    }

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
        // The test drives the routine itself. Their own AI would eat the bread or start other work first.
        for (var resident : new HandEntity[]{donor, neighbor, visitor}) resident.setNoAi(true);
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
        var chunk = new ChunkPos(test.absolutePos(new BlockPos(4, 3, 5)));
        var cache = chunk.getBlockAt(8, 193, 8);
        var territory = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
        territory.rememberTerrain(new BoundingBox(cache.getX() - 2, cache.getY() + 9, cache.getZ() - 2,
                cache.getX() + 2, cache.getY() + 12, cache.getZ() + 2));
        var ceiling = cache.above(3);
        for (var pos : BlockPos.betweenClosed(cache.offset(-2, -1, -2), cache.offset(2, 7, 2))) {
            var block = pos.getY() == ceiling.getY() || pos.getY() == cache.getY() - 1 ? Blocks.STONE : Blocks.AIR;
            level.setBlockAndUpdate(pos, block.defaultBlockState());
        }
        level.setBlockAndUpdate(cache, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(cache.east(), Blocks.DIRT.defaultBlockState());
        var villager = (HandEntity) EntityType.VILLAGER.create(level);
        villager.setPos(Vec3.atBottomCenterOf(cache.north().above(4)));
        villager.setYHeadRot(0);
        villager.setXRot(60);
        villager.setNoAi(true);
        villager.setHomeVillage(territory.id);
        test.assertTrue(level.addFreshEntity(villager), "The underground fixture could not create its witness");
        var miner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "UnseenMiner"));
        miner.setPos(Vec3.atBottomCenterOf(cache.north()));
        var placed = new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(level.dimension(), level, cache.above()),
                Blocks.STONE.defaultBlockState(), miner);
        test.assertTrue(miner.gameMode.destroyBlock(cache.east()) && level.isEmptyBlock(cache.east()),
                "An unseen player could not break the test block underground");
        VillageRules.placeBlock(placed);
        for (var liquid : new ItemStack[]{new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.LAVA_BUCKET)}) {
            test.assertTrue(!VillageRules.denyBucket(miner, liquid, new BlockHitResult(cache.getCenter(), Direction.UP, cache, false)), "An unseen bucket use was blocked underground");
        }
        VillageRules.opened(level, cache, miner);
        test.assertTrue(!placed.isCanceled() && !territory.wanted.containsKey(miner.getUUID()),
                "Unseen underground activity was blocked or reported");

        for (var pos : BlockPos.betweenClosed(ceiling.offset(-2, 0, -2), ceiling.offset(2, 0, 2)))
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        test.assertTrue(VillageRules.canWitness(villager, miner, cache), "The witness could not see the exposed barrel and miner");
        VillageRules.opened(level, cache, miner);
        test.assertTrue(territory.wanted.containsKey(miner.getUUID()) && VillageRules.canPursue(villager, miner),
                "A witnessed chest opening did not raise an alert");
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_witnessed_placement")
    public static void placedWallCannotHideItsOwnBuilder(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(new BlockPos(4, 3, 5)));
        var wall = chunk.getBlockAt(8, 199, 8);
        var witnessPos = wall.west(2).below();
        var builderPos = wall.east(2).below();
        var territory = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
        for (var pos : BlockPos.betweenClosed(witnessPos.below(), builderPos.above(2)))
            level.setBlockAndUpdate(pos, (pos.getY() < witnessPos.getY() ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        var witness = (HandEntity) EntityType.VILLAGER.create(level);
        witness.setPos(Vec3.atBottomCenterOf(witnessPos));
        witness.setYHeadRot(-90);
        witness.setNoAi(true);
        witness.setHomeVillage(territory.id);
        test.assertTrue(level.addFreshEntity(witness), "The witness did not spawn");
        var builder = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "WallBuilder"));
        builder.setPos(Vec3.atBottomCenterOf(builderPos));
        var corrections = new ArrayList<ClientboundBlockUpdatePacket>();
        builder.connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), builder,
                net.minecraft.server.network.CommonListenerCookie.createInitial(builder.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet) {
                if (packet instanceof ClientboundBlockUpdatePacket update) corrections.add(update);
            }
        };
        var support = wall.below();
        level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
        test.assertTrue(VillageRules.witnessed(level, territory, wall, builder), "The builder was never visible");
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        test.assertTrue(!VillageRules.witnessed(level, territory, wall, builder), "The new wall did not block sight");
        level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());

        var blocks = new ItemStack(Items.STONE, 2);
        builder.setItemInHand(InteractionHand.MAIN_HAND, blocks);
        var hit = new BlockHitResult(Vec3.atCenterOf(support).add(0, .5, 0), Direction.UP, support, false);
        var result = blocks.useOn(new UseOnContext(builder, InteractionHand.MAIN_HAND, hit));
        test.assertTrue(result.consumesAction() && level.getBlockState(wall).is(Blocks.STONE) && blocks.getCount() == 1
                        && territory.wanted.containsKey(builder.getUUID()),
                "A witnessed wall was rolled back or its builder was not reported");
        builder.setPos(Vec3.atBottomCenterOf(witnessPos.east()));
        test.assertTrue(!builder.gameMode.destroyBlock(support) && level.getBlockState(support).is(Blocks.STONE),
                "The existing block was removed despite the witness");
        corrections.clear();
        test.runAfterDelay(2, () -> {
            test.assertTrue(level.getBlockState(wall).is(Blocks.STONE)
                            && corrections.stream().noneMatch(update -> update.getPos().equals(wall) && update.getBlockState().isAir()),
                    "The village sent a correction that removed the witnessed placement");
            test.assertTrue(corrections.stream().anyMatch(update -> update.getPos().equals(support)
                            && update.getBlockState().is(Blocks.STONE)),
                    "The client did not receive the retained block after the mining attempt");

            var door = wall.west().south(2).below();
            var floor = door.below();
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(door, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(door.above(), Blocks.AIR.defaultBlockState());
            builder.setPos(Vec3.atBottomCenterOf(door.north()));
            witness.setYHeadRot(-30);
            territory.wanted.remove(builder.getUUID());
            var doorItem = new ItemStack(Items.OAK_DOOR);
            builder.setItemInHand(InteractionHand.MAIN_HAND, doorItem);
            var doorHit = new BlockHitResult(Vec3.atCenterOf(floor).add(0, .5, 0), Direction.UP, floor, false);
            test.assertTrue(doorItem.useOn(new UseOnContext(builder, InteractionHand.MAIN_HAND, doorHit)).consumesAction()
                            && level.getBlockState(door).is(Blocks.OAK_DOOR)
                            && level.getBlockState(door.above()).is(Blocks.OAK_DOOR)
                            && territory.wanted.containsKey(builder.getUUID()),
                    "The village did not keep both halves of a witnessed door and report its placement");
            test.succeed();
        });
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
            var menu = ChestMenu.threeRows(103, visitor.getInventory(), barrel);
            try {
                // The visitor is east of the sentry. Compare identical openings behind
                // its back and in front, then look away before its next threat scan.
                guard.setYHeadRot(90);
                HandGuard.opened(new PlayerContainerEvent.Open(visitor, menu));
                test.assertTrue(!village.wanted.containsKey(visitor.getUUID()), "An unseen opening raised an alarm");
                guard.setYHeadRot(-90);
                HandGuard.opened(new PlayerContainerEvent.Open(visitor, menu));
                test.assertTrue(VillageRules.canPursue(guard, visitor), "A witnessed opening did not raise an alarm");
                guard.setYHeadRot(0);
            } catch (RuntimeException failure) {
                restore.run();
                throw failure;
            }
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
        var bands = BandData.get(level);
        var crew = bands.owned(buyer.getUUID());
        crew.order = BandData.Order.FOLLOW;
        crew.followCombat = true;
        worker.syncBand(crew, crew.hands.get(worker.getUUID()));
        var formerWorker = resident(test, store.south(2));
        var formerMember = new BandData.Member("Former worker", BandData.Profession.FARMHAND, BandData.TradeTheme.FIELD);
        bands.addHand(crew, formerWorker.getUUID(), formerMember);
        formerWorker.syncBand(crew, formerMember);
        bands.removeHand(crew, formerWorker.getUUID());
        formerWorker.syncBand(null, null);
        test.assertTrue(formerWorker.wasHired() && formerWorker.commander() == null,
                "The test villager must be a dismissed former hire");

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
                var restoredVillage = VillageTerritories.load(data.save(NeoCivilCompat.REGISTRIES)).byId(village.id);
                test.assertTrue(restoredVillage.permits(buyer.getUUID()) && restoredVillage.wanted.containsKey(buyer.getUUID()),
                        "Village license or alarm did not survive a save/load");

                var mining = store.offset(1, 0, 1);
                var miner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "WitnessedMiner"));
                miner.setGameMode(GameType.SURVIVAL);
                miner.setPos(buyer.position());
                level.setBlockAndUpdate(mining, Blocks.OAK_PLANKS.defaultBlockState());
                VillageRules.beginMining(miner, mining).finish(mining, false);
                test.assertTrue(!village.wanted.containsKey(miner.getUUID()) && level.getBlockState(mining).is(Blocks.OAK_PLANKS),
                        "An interrupted mining attempt put the player on the wanted list");
                test.assertTrue(!miner.gameMode.destroyBlock(mining) && level.getBlockState(mining).is(Blocks.OAK_PLANKS)
                                && village.wanted.containsKey(miner.getUUID()),
                        "A witnessed mining attempt removed the block or failed to create a village warrant");
                level.removeBlock(mining, false);
                var placed = new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(level.dimension(), level, store.above()),
                        Blocks.STONE.defaultBlockState(), buyer);
                VillageRules.placeBlock(placed);
                for (var liquid : new ItemStack[]{new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.LAVA_BUCKET)}) {
                    test.assertTrue(VillageRules.denyBucket(buyer, liquid, new BlockHitResult(store.getCenter(), Direction.UP, store, false)), "A player poured liquid in a protected village");
                }
                test.assertTrue(!placed.isCanceled(), "The village canceled a player's witnessed placement");
                var outside = store.offset(16, 0, 0);

                lord.die(level.damageSources().playerAttack(buyer));
                test.assertTrue(local.isVillageLord() && local.getUUID().equals(village.lord)
                        && !formerWorker.isVillageLord() && !worker.isVillageLord()
                        && !village.permits(buyer.getUUID()) && village.wanted.get(buyer.getUUID()) == Long.MAX_VALUE
                        && VillageRules.avengesLord(local, buyer),
                        "Killing the lord did not revoke rights and set the village warrant");
                test.assertTrue(buyer.getUUID().equals(worker.commander()) && crew.followCombat
                        && !VillageRules.canPursue(worker, buyer) && !VillageRules.canRecruit(buyer, local),
                        "The lord's death affected an existing crew or left the village hireable");
                var inside = buyer.position();
                level.addNewPlayer(buyer);
                try {
                    buyer.setPos(outside.getCenter());
                    test.assertTrue(VillageRules.vengeanceEnemy(local) == null, "Vengeance followed the player outside the village");
                    buyer.setPos(inside.x, local.getY() + NpcCombat.MAX_RAISED_HEIGHT + 2, inside.z);
                    test.assertTrue(!VillageRules.canSeeSuspect(local, buyer) && VillageRules.vengeanceEnemy(local) == buyer,
                            "A resident failed to pursue the lord's killer at a distance inside the village");
                } finally {
                    level.removePlayerImmediately(buyer, Entity.RemovalReason.DISCARDED);
                }
                neighbor.wanted.put(buyer.getUUID(), level.getGameTime() + 1200);
                VillageRules.playerDied(new LivingDeathEvent(buyer, level.damageSources().generic()));
                var restored = VillageTerritories.load(data.save(NeoCivilCompat.REGISTRIES));
                test.assertTrue(!village.wanted.containsKey(buyer.getUUID()) && !neighbor.wanted.containsKey(buyer.getUUID())
                                && restored.deathCount(buyer.getUUID()) == 1 && village.wanted.containsKey(attacker.getUUID()),
                        "Player death did not clear only that player's warrants across the villages");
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
