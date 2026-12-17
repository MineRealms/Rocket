package cn.minerealms.ImmersiveAstra.frontier.raid;

import cn.minerealms.ImmersiveAstra.IA;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class RaiderGameTests {
    private static FakePlayer visitor(ServerLevel level, BlockPos pos) {
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "RaidVisitor"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(pos.getCenter());
        return player;
    }

    @GameTest(template = "drift_empty", batch = "raider_ratings")
    public static void ratings(GameTestHelper t) {
        var level = t.getLevel();
        var pos = t.absolutePos(new BlockPos(3, 2, 3));
        var normal = Raiders.REGULAR.get().spawn(level, pos, MobSpawnType.SPAWN_EGG);
        var elite = Raiders.ELITE.get().spawn(level, pos.east(3), MobSpawnType.SPAWN_EGG);
        t.assertTrue(normal != null && elite != null && !normal.canAttack(elite), "Squad members attacked one another");
        normal.setNoAi(true);
        elite.setNoAi(true);
        t.runAfterDelay(5, () -> {
            for (var mob : new StarRaider[]{normal, elite}) {
                boolean high = mob == elite;
                var armor = mob.getArmorValue();
                double damage = mob.getAttributeValue(Attributes.ATTACK_DAMAGE);
                t.assertTrue(mob.getMaxHealth() == (high ? 45 : 30) && armor >= (high ? 20 : 15)
                        && armor <= (high ? 35 : 25) && damage >= (high ? 8 : 5) && damage <= (high ? 15 : 9),
                        "Invalid equipped attributes " + armor + "/" + damage);
                mob.marchTo(pos);
                var data = mob.saveWithoutId(new CompoundTag());
                var restored = (StarRaider)mob.getType().create(level);
                restored.load(data);
                t.assertTrue(restored.getArmorValue() == armor && restored.getRestrictCenter().equals(pos)
                        && restored.getAttributeValue(Attributes.ATTACK_DAMAGE) == damage, "Reload rerolled the raider");
                mob.discard();
            }
            t.succeed();
        });
    }

    @GameTest(template = "drift_empty", batch = "raider_drops")
    public static void drops(GameTestHelper t) {
        int[] counts = new int[4];
        for (int i = 0; i < 100; i++) counts[Raiders.emeralds(i)]++;
        t.assertTrue(java.util.Arrays.equals(counts, new int[]{75, 15, 7, 3}), "Night loot distribution");
        t.assertTrue(Raiders.night(13000) && !Raiders.night(23000) && !Raiders.night(6000)
                && Raiders.weight(100, false) == 10 && Raiders.weight(100, true) == 5, "Night schedule or weights");
        var level = t.getLevel();
        var pos = t.absolutePos(new BlockPos(3, 2, 3));
        for (boolean elite : new boolean[]{false, true}) {
            var type = (elite ? Raiders.ELITE : Raiders.REGULAR).get();
            var mob = type.spawn(level, pos, MobSpawnType.EVENT);
            mob.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
            var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2),
                    item -> item.getItem().is(Items.EMERALD));
            int total = drops.stream().mapToInt(e -> e.getItem().getCount()).sum();
            t.assertTrue(total >= (elite ? 5 : 2) && total <= (elite ? 7 : 4), "Emerald drops " + total);
            drops.forEach(Entity::discard);
            mob.discard();
        }
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "raider_night")
    public static void night(GameTestHelper t) {
        var level = t.getLevel();
        var pos = t.absolutePos(BlockPos.ZERO).atY(level.getMaxBuildHeight() - 8);
        var oldTime = level.getDayTime();
        var oldFloor = level.getBlockState(pos.below());
        try {
            level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
            level.setDayTime(6000);
            t.assertTrue(!Raiders.nightSpawn(Raiders.REGULAR.get(), level, MobSpawnType.NATURAL, pos, level.random),
                    "Daytime natural spawn");
            level.setDayTime(18000);
            t.assertTrue(Raiders.nightSpawn(Raiders.REGULAR.get(), level, MobSpawnType.NATURAL, pos, level.random)
                    && Raiders.nightSpawn(Raiders.ELITE.get(), level, MobSpawnType.NATURAL, pos, level.random),
                    "Night spawn on a dark surface failed");
            for (var type : List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.CREEPER, EntityType.COW)) {
                var mob = type.create(level);
                var drops = new java.util.ArrayList<ItemEntity>();
                for (int i = 0; i < 100; i++) {
                    mob.getRandom().setSeed(3457L + i);
                    Raiders.nightLoot(new LivingDropsEvent(mob, level.damageSources().generic(), drops, 3, true));
                }
                t.assertTrue(drops.isEmpty() == (type == EntityType.COW)
                        && drops.stream().allMatch(d -> d.getItem().is(Items.EMERALD)
                        && d.getItem().getCount() >= 1 && d.getItem().getCount() <= 3), "Unexpected loot for " + type);
            }
        } finally {
            level.setDayTime(oldTime);
            level.setBlockAndUpdate(pos.below(), oldFloor);
        }
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "raider_waves")
    public static void waves(GameTestHelper t) {
        var level = t.getLevel();
        var center = t.absolutePos(BlockPos.ZERO).atY(level.getMaxBuildHeight() - 15);
        var player = visitor(level, center);
        var bottle = Raiders.POTION.get().finishUsingItem(new ItemStack(Raiders.POTION.get()), level, player);
        t.assertTrue(bottle.is(Items.GLASS_BOTTLE) && player.hasEffect(Raiders.OMEN.get()), "Outside drink did not wait");
        var bed = Blocks.RED_BED.defaultBlockState();
        var foot = center.relative(bed.getValue(BedBlock.FACING).getOpposite());
        level.setBlockAndUpdate(foot.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(center.below(), Blocks.STONE.defaultBlockState());
        level.setBlock(foot, bed, 2);
        level.setBlock(center, bed.setValue(BedBlock.PART, BedPart.HEAD), 2);
        player.setRespawnPosition(level.dimension(), center, 0, false, false);
        var data = Incursions.get(level);
        try {
            t.assertTrue(center.equals(Incursions.target(player)) && Incursions.tryStart(player)
                    && !player.hasEffect(Raiders.OMEN.get()), "Bound bed failed to trigger raid");
            var other = visitor(level, center.east(3));
            other.setRespawnPosition(level.dimension(), center, 0, false, false);
            Raiders.POTION.get().finishUsingItem(new ItemStack(Raiders.POTION.get()), level, other);
            var snapshot = data.save(new CompoundTag());
            t.assertTrue(snapshot.getList("Assaults", 10).size() == 1 && Incursions.load(snapshot).nearRaid(center),
                    "Simultaneous drinks duplicated the assault or reload lost it");
            var raid = Incursions.load(snapshot);
            raid.advance(level, 0, List.of(player));
            t.assertTrue(raid.save(new CompoundTag()).getList("Assaults", 10).getCompound(0).getInt("Remaining") == 5,
                    "Raiders spawned over a void");
            for (var p : BlockPos.betweenClosed(center.offset(-31, -1, -31), center.offset(31, -1, 31)))
                level.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
            Incursions.sendPatrol(level, center);
            var patrol = level.getEntitiesOfClass(StarRaider.class, new AABB(center).inflate(32));
            t.assertTrue(patrol.size() >= 3 && patrol.size() <= 5
                    && patrol.stream().allMatch(m -> m.getType() == Raiders.REGULAR.get()
                    && center.equals(m.getRestrictCenter())), "Patrol did not assemble");
            patrol.forEach(Entity::discard);
            int[] counts = {5, 12, 21};
            for (int i = 0; i < 3; i++) {
                long due = 100L + i * Incursions.WAVE_DELAY;
                raid = Incursions.load(raid.save(new CompoundTag()));
                raid.advance(level, due - 1, List.of(player));
                raid.advance(level, due, List.of());
                t.assertTrue(level.getEntitiesOfClass(StarRaider.class, new AABB(center).inflate(26)).size()
                        == (i == 0 ? 0 : counts[i-1]), "Raid advanced early or while unattended");
                raid.advance(level, due, List.of(player, other));
                boolean done = !raid.nearRaid(center);
                var mobs = level.getEntitiesOfClass(StarRaider.class, new AABB(center).inflate(26));
                t.assertTrue(done == (i == 2) && mobs.size() == counts[i], "Wave " + i + " count " + mobs.size());
                t.assertTrue(mobs.stream().filter(m -> m.getType() == Raiders.ELITE.get()).count() == (i+1)*(i+2)/2,
                        "Incorrect elite count");
            }
            level.removeBlock(center, false);
            t.assertTrue(Incursions.target(player) == null, "A missing bed was used as a raid beacon");
        } finally {
            level.getEntitiesOfClass(StarRaider.class, new AABB(center).inflate(32)).forEach(Entity::discard);
            for (var p : BlockPos.betweenClosed(center.offset(-31, -1, -31), center.offset(31, 0, 31)))
                if (level.getBlockState(p).is(Blocks.STONE) || level.getBlockState(p).is(Blocks.RED_BED))
                    level.removeBlock(p, false);
            data.forget(center);
        }
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "raider_settlement", timeoutTicks = 420)
    public static void settlement(GameTestHelper t) {
        var level = t.getLevel().getServer().getLevel(ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.parse("gcyr:mars")));
        var key = ResourceKey.create(Registries.STRUCTURE, Raiders.id("martian_courtyard_habitat"));
        var site = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(key);
        var result = level.getChunkSource().getGenerator().findNearestMapStructure(level,
                HolderSet.direct(site), BlockPos.ZERO, 48, false);
        t.assertTrue(result != null, "Missing guild settlement");
        var start = level.getChunkAt(result.getFirst()).getStartForStructure(site.value());
        var bounds = start.getPieces().get(0).getBoundingBox();
        var center = bounds.getCenter().atY(bounds.minY() + 1);
        level.getChunkAt(center);
        var player = visitor(level, center);
        var data = Incursions.get(level);
        try {
            t.assertTrue(center.equals(Incursions.target(player)), "Mars guild not recognized as NPC territory");
            Raiders.POTION.get().finishUsingItem(new ItemStack(Raiders.POTION.get()), level, player);
            t.assertTrue(data.nearRaid(center) && !player.hasEffect(Raiders.OMEN.get()), "No raid at Mars guild");
        } finally {
            data.forget(center);
        }
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "raider_outpost", timeoutTicks = 420)
    public static void outpost(GameTestHelper t) {
        var level = t.getLevel().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("gcyr:mars")));
        var key = ResourceKey.create(Registries.STRUCTURE, Raiders.id("interstellar_raider_outpost"));
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(key);
        var nearest = level.getChunkSource().getGenerator().findNearestMapStructure(level,
                HolderSet.direct(structure), BlockPos.ZERO, 48, false);
        t.assertTrue(nearest != null, "No natural Mars outpost");
        var start = level.getChunkAt(nearest.getFirst()).getStartForStructure(structure.value());
        // Terrain adaptation expands the start's bounds below the placed floor.
        var bounds = start.getPieces().get(0).getBoundingBox();
        int chests = 0;
        for (var p : BlockPos.betweenClosed(bounds.minX(), bounds.minY()+4, bounds.minZ(),
                bounds.maxX(), bounds.minY()+4, bounds.maxZ())) {
            if (level.getBlockEntity(p) instanceof ChestBlockEntity chest) {
                chest.unpackLootTable(null);
                t.assertTrue(chest.countItem(Raiders.POTION.get()) == 1 && chest.countItem(Items.EMERALD) >= 6,
                        "Natural supply chest missing potion or loot");
                chests++;
            }
        }
        t.assertTrue(chests == 1, "Expected one supply chest in camp at " + bounds + ", found " + chests);
        var spawns = level.getBiome(bounds.getCenter()).value().getMobSettings().getMobs(MobCategory.MONSTER).unwrap();
        for (var type : java.util.List.of(Raiders.REGULAR, Raiders.ELITE))
            t.assertTrue(spawns.stream().anyMatch(s -> s.type == type.get() && s.getWeight().asInt()
                    == Raiders.weight(0, type == Raiders.ELITE)), "Mars missing night spawns for " + type.getId());
        t.succeed();
    }
}
