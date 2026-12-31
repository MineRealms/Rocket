package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class RebelGameTests {
    @GameTest(template = "hand_meadow", batch = "rebel_ratings", timeoutTicks = 240)
    public static void equipmentAndLoot(GameTestHelper t) {
        var level = t.getLevel();
        var pos = new ChunkPos(t.absolutePos(BlockPos.ZERO)).getMiddleBlockPosition(level.getMaxBuildHeight() - 30);
        var chunk = new ChunkPos(pos);
        boolean forced = level.setChunkForced(chunk.x, chunk.z, true);
        level.getChunkAt(pos);
        var rebels = new java.util.ArrayList<RebelEntity>();
        for (int i = 0; i < 32; i++) {
            // Do not trigger vanilla cramming while waiting for weapon modifiers.
            var cell = pos.offset((i % 6) * 2 - 5, 0, (i / 6) * 2 - 5);
            var rebel = Bandfolk.REBEL.get().spawn(level, cell, MobSpawnType.EVENT);
            rebel.setPersistenceRequired();
            rebel.setNoGravity(true);
            rebel.setNoAi(true);
            rebels.add(rebel);
        }
        t.startSequence().thenWaitUntil(() -> t.assertTrue(rebels.stream().allMatch(r -> r.tickCount >= 3),
                "Waiting for the equipment tick: " + rebels.stream().filter(r -> r.tickCount < 3)
                        .map(r -> r.tickCount + "/" + r.getRemovalReason()).toList())).thenExecute(() -> {
            int bows = 0;
            var restored = new java.util.ArrayList<RebelEntity>();
            for (var rebel : rebels) {
                int armor = rebel.getArmorValue();
                double damage = rebel.getAttributeValue(Attributes.ATTACK_DAMAGE);
                if (rebel.isHolding(Items.BOW)) bows++;
                t.assertTrue(rebel.getMaxHealth() == 20 && rebel.getHealth() == 20 && armor >= 5 && armor <= 18
                        && damage >= 4 && damage <= 7 && !rebel.getMainHandItem().isEmpty(), "Ratings " + armor + "/" + damage + " health " + rebel.getHealth() + "/" + rebel.getMaxHealth() + " weapon " + rebel.getMainHandItem());
                var saved = rebel.saveWithoutId(new CompoundTag());
                var copy = Bandfolk.REBEL.get().create(level);
                copy.load(saved);
                // Vanilla reapplies transient main-hand modifiers on the first living tick.
                copy.setUUID(java.util.UUID.randomUUID());
                t.assertTrue(level.addFreshEntity(copy), "Could not add reloaded rebel");
                restored.add(copy);
                var at = rebel.getBoundingBox().inflate(2);
                rebel.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
                var drops = level.getEntitiesOfClass(ItemEntity.class, at, e -> e.getItem().is(Items.EMERALD));
                int n = drops.stream().mapToInt(i -> i.getItem().getCount()).sum();
                t.assertTrue(n == 1 || n == 2, "Emeralds " + n);
                drops.forEach(Entity::discard);
                rebel.discard();
            }
            t.assertTrue(bows > 0 && bows < rebels.size(), "No weapon variety");
            t.startSequence().thenWaitUntil(() -> t.assertTrue(restored.stream().allMatch(r -> r.tickCount >= 3),
                    "Waiting for restored rebels to tick")).thenExecute(() -> {
                for (int i = 0; i < restored.size(); i++) {
                    var original = rebels.get(i);
                    var copy = restored.get(i);
                    t.assertTrue(copy.getArmorValue() == original.getArmorValue()
                            && copy.getAttributeValue(Attributes.ATTACK_DAMAGE) == original.getAttributeValue(Attributes.ATTACK_DAMAGE)
                            && copy.getMainHandItem().is(original.getMainHandItem().getItem()),
                            "Rerolled rebel " + original.getMainHandItem() + " -> " + copy.getMainHandItem()
                                    + " atk " + original.getAttributeValue(Attributes.ATTACK_DAMAGE)
                                    + "/" + copy.getAttributeValue(Attributes.ATTACK_DAMAGE));
                    copy.discard();
                }
                if (forced) level.setChunkForced(chunk.x, chunk.z, false);
                t.succeed();
            });
        });
    }

    @GameTest(template = "hand_meadow", batch = "rebel_wilderness")
    public static void wilderness(GameTestHelper t) {
        var level = t.getLevel();
        var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        biomes.holders().forEach(biome -> {
            var spawns = biome.value().getMobSettings();
            var creatures = spawns.getMobs(MobCategory.CREATURE).unwrap();
            var monsters = spawns.getMobs(MobCategory.MONSTER).unwrap();
            int chickens = creatures.stream().filter(p -> p.type == EntityType.CHICKEN).mapToInt(p -> p.getWeight().asInt()).sum();
            int squads = monsters.stream().filter(p -> p.type == Bandfolk.REBEL.get()).mapToInt(p -> p.getWeight().asInt()).sum();
            t.assertTrue(creatures.stream().noneMatch(p -> p.type == Bandfolk.REBEL.get()), "Rebel in passive creature pool");
            if (biome.is(Biomes.PLAINS)) t.assertTrue(squads > 0, "No plains scouts");
            t.assertTrue(biome.is(BiomeTags.IS_OVERWORLD) ? squads * 10 == chickens : squads == 0,
                    biome.key().location() + " chicken/scout weights " + chickens + "/" + squads);
        });
        var custom = new java.util.ArrayList<MobSpawnSettings.SpawnerData>();
        var hostile = new java.util.ArrayList<MobSpawnSettings.SpawnerData>();
        custom.add(new MobSpawnSettings.SpawnerData(EntityType.CHICKEN, 3, 2, 4));
        custom.add(new MobSpawnSettings.SpawnerData(EntityType.PIG, 8, 1, 3));
        hostile.add(new MobSpawnSettings.SpawnerData(EntityType.ZOMBIE, 15, 1, 4));
        RebelSpawns.addScouts(custom, hostile);
        RebelSpawns.addScouts(custom, hostile);
        t.assertTrue(custom.size() == 2 && hostile.size() == 2 && hostile.get(1).type == Bandfolk.REBEL.get()
                && hostile.get(1).minCount == 1 && hostile.get(1).maxCount == 1
                && hostile.get(1).getWeight().asInt() * 10 == custom.get(0).getWeight().asInt()
                && custom.get(1).getWeight().asInt() * 3 == custom.get(0).getWeight().asInt() * 8
                && hostile.get(0).getWeight().asInt() == custom.get(0).getWeight().asInt() * 5,
                "Modded chicken weight rounded, duplicated, or relative spawn weights changed");
        var pos = new ChunkPos(t.absolutePos(BlockPos.ZERO)).getMiddleBlockPosition(level.getMaxBuildHeight() - 22);
        level.getChunkAt(pos);
        var time = level.getDayTime();
        try {
            for (var floor : BlockPos.betweenClosed(pos.offset(-5,-1,-5), pos.offset(5,-1,5)))
                level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            for (long hour : new long[]{6000, 18000}) {
                level.setDayTime(hour);
                t.assertTrue(SpawnPlacements.checkSpawnRules(Bandfolk.REBEL.get(), level, MobSpawnType.NATURAL, pos, level.random),
                        "Failed surface spawn " + hour + " at " + pos + ", sky=" + level.canSeeSky(pos)
                                + ", outside=" + RebelSpawns.outsideSettlement(level, pos)
                                + ", floor=" + level.getBlockState(pos.below()) + ", difficulty=" + level.getDifficulty());
                var rebel = Bandfolk.REBEL.get().spawn(level, pos, MobSpawnType.EVENT);
                t.assertTrue(RebelSpawns.formSquad(level, rebel), "Could not assemble");
                var group = level.getEntitiesOfClass(RebelEntity.class, new AABB(pos).inflate(7));
                t.assertTrue(group.size() >= 3 && group.size() <= 5, "Wrong group size " + group.size());
                group.forEach(Entity::discard);
            }
            var hand = EntityType.VILLAGER.spawn(level, pos, MobSpawnType.EVENT);
            t.assertFalse(RebelSpawns.outsideSettlement(level, pos), "Spawned in a resident camp");
            hand.discard();
        } finally {
            level.setDayTime(time);
            for (var floor : BlockPos.betweenClosed(pos.offset(-5,-1,-5), pos.offset(5,-1,5)))
                level.removeBlock(floor, false);
        }
        t.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "rebel_ambush")
    public static void ambush(GameTestHelper t) {
        var hand = (HandEntity)t.spawn(EntityType.VILLAGER, new BlockPos(6, 2, 6));
        var rebel = t.spawn(Bandfolk.REBEL.get(), new BlockPos(6, 2, 4));
        hand.setYRot(0);
        hand.setYHeadRot(0);
        hand.setXRot(0);
        t.assertFalse(hand.brain.canAcquire(rebel), "Resident had eyes in the back of its head");
        hand.hurt(t.getLevel().damageSources().mobAttack(rebel), 4);
        t.assertTrue(hand.brain.canAcquire(rebel) && hand.brain.retainTarget() == rebel,
                "A rear hit did not interrupt walking and turn the defender");
        t.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "rebel_fort", timeoutTicks = 400)
    public static void prison(GameTestHelper t) { base(t, false); }

    @GameTest(template = "hand_meadow", batch = "rebel_mountain", timeoutTicks = 400)
    public static void mountain(GameTestHelper t) { base(t, true); }

    @GameTest(template = "hand_meadow", batch = "rebel_gunnery", timeoutTicks = 180)
    public static void gunnery(GameTestHelper t) {
        if (!ModList.get().isLoaded("immersiveastra")) {
            t.succeed();
            return;
        }
        var level = t.getLevel();
        var center = new ChunkPos(t.absolutePos(BlockPos.ZERO)).getMiddleBlockPosition(level.getMaxBuildHeight() - 36);
        var crew = new java.util.ArrayList<RebelEntity>();
        var dummies = new java.util.ArrayList<LivingEntity>();
        for (var floor : BlockPos.betweenClosed(center.offset(-6, -1, -6), center.offset(6, -1, 6)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        for (int x : new int[]{-4, 4}) {
            var pos = center.offset(x, 0, -4);
            var operator = Bandfolk.REBEL.get().spawn(level, pos, MobSpawnType.EVENT);
            operator.setPersistenceRequired();
            operator.setNoAi(true);
            RebelSites.deploy(level, operator, x < 0 ? "gun" : "yard");
            t.assertTrue(operator.isPassenger(), "Could not mount at " + pos);
            // First retain a known target behind cover. Then let the crew find
            // the same villagers themselves when the two parallel lanes open up.
            var dummy = EntityType.VILLAGER.spawn(level, pos.south(9), MobSpawnType.EVENT);
            dummy.setNoAi(true);
            dummy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
            dummy.setHealth(200);
            operator.setTarget(dummy);
            for (int y = 0; y <= 3; y++) level.setBlockAndUpdate(center.offset(x, y, 0), Blocks.STONE.defaultBlockState());
            crew.add(operator);
            dummies.add(dummy);
        }
        t.runAfterDelay(15, () -> {
            t.assertTrue(dummies.stream().allMatch(d -> d.getHealth() == d.getMaxHealth()), "Shot through wall");
            for (var operator : crew) {
                operator.setTarget(null);
                operator.setNoAi(false);
            }
            for (int x : new int[]{-4, 4})
                for (int y = 0; y <= 3; y++) level.removeBlock(center.offset(x, y, 0), false);
            t.succeedWhen(() -> {
                for (int i = 0; i < 2; i++) {
                    var dummy = dummies.get(i);
                    t.assertTrue(dummy.getHealth() < dummy.getMaxHealth() && dummy.getLastHurtByMob() == crew.get(i),
                            "Crew " + i + " did not hit target after wall removed");
                }
                for (var operator : crew) {
                    operator.getVehicle().discard();
                    operator.discard();
                }
                dummies.forEach(Entity::discard);
                for (var floor : BlockPos.betweenClosed(center.offset(-6, -1, -6), center.offset(6, -1, 6)))
                    level.removeBlock(floor, false);
            });
        });
    }

    @GameTest(template = "hand_meadow", batch = "rebel_bow", timeoutTicks = 160)
    public static void bow(GameTestHelper t) {
        var level = t.getLevel();
        var center = new ChunkPos(t.absolutePos(BlockPos.ZERO)).getMiddleBlockPosition(level.getMaxBuildHeight() - 18);
        for (var floor : BlockPos.betweenClosed(center.offset(-6, -1, -6), center.offset(6, -1, 6)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var archer = Bandfolk.REBEL.get().spawn(level, center.north(4), MobSpawnType.EVENT);
        archer.setPersistenceRequired();
        archer.setItemSlot(EquipmentSlot.MAINHAND, Items.BOW.getDefaultInstance());
        archer.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(6);
        var dummy = EntityType.IRON_GOLEM.spawn(level, center.south(4), MobSpawnType.EVENT);
        dummy.setNoAi(true);
        archer.setTarget(dummy);
        t.succeedWhen(() -> {
            t.assertTrue(dummy.getLastHurtByMob() == archer && dummy.getHealth() == dummy.getMaxHealth() - 6,
                    "Archer failed to draw or deal six damage: " + dummy.getHealth());
            archer.discard();
            dummy.discard();
            for (var floor : BlockPos.betweenClosed(center.offset(-6, -1, -6), center.offset(6, -1, 6)))
                level.removeBlock(floor, false);
        });
    }

    private static void checkSupplies(GameTestHelper t, ServerLevel level, BoundingBox box, boolean mountain) {
        String table = mountain ? "bandfolk:chests/rebel_supplies" : "bandfolk:chests/rebel_prison_supplies";
        var barrels = BlockPos.betweenClosedStream(box).filter(pos -> level.getBlockState(pos).is(Blocks.BARREL))
                .map(BlockPos::immutable).toList();
        t.assertTrue(barrels.size() == (mountain ? 32 : 12), table + " barrel count " + barrels.size());
        for (var pos : barrels) {
            var barrel = (BarrelBlockEntity) level.getBlockEntity(pos);
            t.assertTrue(barrel != null && table.equals(barrel.saveWithoutMetadata(level.registryAccess()).getString("LootTable")),
                    "Missing " + table + " at " + pos);
            barrel.unpackLootTable(null);
            int total = 0;
            for (int slot = 0; slot < barrel.getContainerSize(); slot++) total += barrel.getItem(slot).getCount();
            t.assertTrue(total >= (mountain ? 1 : 2) && total <= (mountain ? 5 : 15),
                    "Unexpected supply count " + total + " at " + pos);
            barrel.clearContent();
            barrel.unpackLootTable(null);
            t.assertTrue(barrel.isEmpty(), "Loot regenerated at " + pos);
        }
    }

    private static void base(GameTestHelper t, boolean mountain) {
        var level = t.getLevel();
        var access = level.registryAccess();
        var key = ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, mountain ? "mountain_base" : "rebel_prison");
        var structure = access.registryOrThrow(Registries.STRUCTURE).get(key);
        t.assertTrue(structure != null && access.registryOrThrow(Registries.STRUCTURE_SET).containsKey(key), "Missing " + key);
        var generator = (NoiseBasedChunkGenerator)access.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)
                .createWorldDimensions().overworld();
        var state = RandomState.create(generator.generatorSettings().value(), access.lookupOrThrow(Registries.NOISE), 7823L);
        var source = generator.getBiomeSource();
        var world = ChunkGeneratorStructureState.createForNormal(state, 7823L, source, access.lookupOrThrow(Registries.STRUCTURE_SET));
        var placement = (RandomSpreadStructurePlacement)access.registryOrThrow(Registries.STRUCTURE_SET).get(key).placement();
        StructureStart start = StructureStart.INVALID_START;
        // Exercise the actual biome filters, random-spread candidates and village exclusion
        // against a normal Overworld, even when GameTestServer itself uses a flat map.
        for (int i = 0; i < 1024 && !start.isValid(); i++) {
            var chunk = placement.getPotentialStructureChunk(7823L, (2 + i % 32) * placement.spacing(),
                    (mountain ? -1 : 1) * (2 + i / 32) * placement.spacing());
            if (!placement.isStructureChunk(world, chunk.x, chunk.z)) continue;
            if (!structure.biomes().contains(source.getNoiseBiome(QuartPos.fromBlock(chunk.getMiddleBlockX()),
                    QuartPos.fromBlock(96), QuartPos.fromBlock(chunk.getMiddleBlockZ()), state.sampler()))) continue;
            start = structure.generate(access, generator, source, state,
                    level.getStructureManager(), 7823L, chunk, 0, level, structure.biomes()::contains);
        }
        t.assertTrue(start.isValid(), "No terrain fit for " + key);
        var box = start.getPieces().get(0).getBoundingBox();
        int width = mountain ? 41 : 63;
        t.assertTrue(box.getXSpan() == width && box.getZSpan() == width, "Site bounds " + box);
        var min = new ChunkPos(new BlockPos(box.minX(), 0, box.minZ()));
        var max = new ChunkPos(new BlockPos(box.maxX(), 0, box.maxZ()));
        var chunks = ChunkPos.rangeClosed(min, max).toList();
        var forced = chunks.stream().filter(c -> level.setChunkForced(c.x, c.z, true)).toList();
        ChunkPos.rangeClosed(new ChunkPos(min.x-2,min.z-2), new ChunkPos(max.x+2,max.z+2))
                .forEach(c -> level.getChunk(c.x,c.z));
        for (var c : chunks) {
            var clip = new BoundingBox(c.getMinBlockX(), box.minY(), c.getMinBlockZ(), c.getMaxBlockX(), box.maxY(), c.getMaxBlockZ());
            start.placeInChunk(level, level.structureManager(), generator, level.random, clip, c);
        }
        var bounds = AABB.of(box);
        checkSupplies(t, level, box, mountain);
        t.assertTrue(RebelSites.BRICK.get().defaultDestroyTime() == Blocks.OBSIDIAN.defaultDestroyTime(), "Wall hardness");
        if (ModList.get().isLoaded("gtceu")) {
            // Terrain within the bounding box can contain GTCEu rubber trees.
            // Count the registered workshop replacements, including rare casings.
            var machines = java.util.List.of(RebelSites.Workshop.MACHINES);
            var replacements = new java.util.HashSet<>(machines);
            replacements.addAll(java.util.List.of(RebelSites.Workshop.COMMON));
            replacements.addAll(java.util.List.of(RebelSites.Workshop.RARE));
            var workshop = BlockPos.betweenClosedStream(box)
                    .map(pos -> BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()))
                    .filter(id -> id.getNamespace().equals("gtceu")).map(ResourceLocation::getPath)
                    .filter(replacements::contains).toList();
            t.assertTrue(workshop.size() == 84 && workshop.stream().filter(machines::contains).count() == 8,
                    key + " expected 8 machines and 76 technical blocks, found " + workshop);
        } else {
            for (var marker : java.util.Map.of(Blocks.CHISELED_STONE_BRICKS, 72, Blocks.BLAST_FURNACE, 8,
                    Blocks.LODESTONE, 4).entrySet()) {
                long count = BlockPos.betweenClosedStream(box).filter(pos -> level.getBlockState(pos).is(marker.getKey())).count();
                t.assertTrue(count == marker.getValue(), key + " fallback " + marker.getKey() + " count " + count);
            }
        }
        boolean vehicles = ModList.get().isLoaded("immersiveastra");
        var car = new Entity[1];
        var origin = new BlockPos[1];
        t.startSequence().thenWaitUntil(() -> {
            var group = level.getEntitiesOfClass(RebelEntity.class, bounds);
            t.assertTrue(group.size() == (mountain ? 8 : 12), "Rebels " + group.size());
            if (!vehicles) return;
            int guns = 0;
            for (var rebel : group) {
                if (!rebel.isPassenger()) continue;
                var mount = rebel.getVehicle();
                var name = BuiltInRegistries.ENTITY_TYPE.getKey(mount.getType()).getPath();
                if (name.equals("ground_machine_gun")) guns++;
                if (name.equals("armored_vehicle")) car[0] = mount;
            }
            t.assertTrue(guns == (mountain ? 3 : 1) && car[0] != null, "Gun count " + guns + " car " + car[0]);
            origin[0] = car[0].blockPosition();
        }).thenExecuteAfter(50, () -> {
            if (vehicles) {
                double travel = Math.sqrt(origin[0].distSqr(car[0].blockPosition()));
                t.assertTrue(mountain ? travel > 3 : travel == 0, "Vehicle travel " + travel);
            }
        }).thenExecuteAfter(mountain && vehicles ? 150 : 1, () -> {
            if (mountain && vehicles) {
                t.assertTrue(car[0].isVehicle() && origin[0].distSqr(car[0].blockPosition()) <= 16,
                        "Patrol never returned to the apron centre: " + car[0].blockPosition());
            }
            forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
        }).thenSucceed();
    }
}
