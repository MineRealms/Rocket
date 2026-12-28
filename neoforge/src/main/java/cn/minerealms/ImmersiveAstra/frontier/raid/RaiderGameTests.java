package cn.minerealms.ImmersiveAstra.frontier.raid;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.environment.industry.IndustrialSecurity;
import cn.minerealms.ImmersiveAstra.environment.industry.IndustrialSecurityChecks;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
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
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;

@GameTestHolder(Astra.MOD_ID)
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

    @GameTest(template = "drift_empty", batch = "industrial_witness")
    public static void industrialWitness(GameTestHelper t) {
        var owner = visitor(t.getLevel(), t.absolutePos(new BlockPos(5, 2, 3)));
        IndustrialSecurityChecks.witness(t, owner);
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "industrial_patrol")
    public static void industrialPatrol(GameTestHelper t) {
        var level = t.getLevel();
        var pos = t.absolutePos(new BlockPos(3, 2, 3));
        var owner = visitor(level, pos.east(2));
        var neighbor = visitor(level, pos.west(2));
        var mob = Raiders.REGULAR.get().spawn(level, pos, MobSpawnType.EVENT);
        t.assertTrue(mob != null && !Raiders.atOutpost(level, pos), "Unexpected outpost in the empty fixture");
        try {
            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLD_INGOT, 4));
            t.assertTrue(IndustrialSecurity.truce(owner) == 0 && owner.getMainHandItem().getCount() == 4,
                    "A missing patrol consumed gold");
            mob.startIndustrialPatrol(pos, owner.getUUID());
            t.assertTrue(mob.canAttack(owner) && !mob.canAttack(neighbor), "Patrol targeted a bystander");
            t.assertTrue(!mob.doHurtTarget(owner), "A patrol without live authorization dealt damage");
            var restored = Raiders.REGULAR.get().create(level);
            restored.load(mob.saveWithoutId(new CompoundTag()));
            t.assertTrue(!restored.onIndustrialPatrol() && !restored.hasRestriction(), "Reload retained a stale order");
            mob.setTarget(owner);
            mob.endIndustrialPatrol();
            t.assertTrue(!mob.onIndustrialPatrol() && !mob.hasRestriction() && mob.getTarget() == null
                    && !mob.canAttack(owner), "Patrol continued after withdrawal");
        } finally {
            mob.discard();
        }
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "raider_drops")
    public static void drops(GameTestHelper t) {
        int[] counts = new int[4];
        for (int i = 0; i < 100; i++) counts[Raiders.emeralds(i)]++;
        t.assertTrue(java.util.Arrays.equals(counts, new int[]{75, 15, 7, 3}), "Night loot distribution");
        t.assertTrue(Raiders.night(13000) && !Raiders.night(23000) && !Raiders.night(6000)
                && Raiders.weight(100, false) == 10 && Raiders.weight(100, true) == 5, "Night schedule or weights");
        var level = t.getLevel();
        // Keep both the mob and its scattered drops inside the test's ticking chunk.
        var pos = new net.minecraft.world.level.ChunkPos(t.absolutePos(BlockPos.ZERO))
                .getMiddleBlockPosition(level.getMaxBuildHeight() - 38);
        t.assertTrue(level.isPositionEntityTicking(pos), "Raider loot test has no ticking chunk at " + pos);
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
                    Raiders.nightLoot(new LivingDropsEvent(mob, level.damageSources().generic(), drops, true));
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
        // Patrols can land 29 blocks outside this tiny fixture. Loaded terrain alone does
        // not make the spawned raiders visible to ServerLevel entity queries.
        var chunk = new net.minecraft.world.level.ChunkPos(t.absolutePos(BlockPos.ZERO));
        var center = chunk.getMiddleBlockPosition(level.getMaxBuildHeight() - 15);
        var ticket = net.minecraft.server.level.TicketType.create("astra_test_raid",
                java.util.Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong), 120);
        var area = net.minecraft.world.level.ChunkPos.rangeClosed(chunk, 2).toList();
        for (var pos : area) {
            level.getChunkSource().addRegionTicket(ticket, pos, 2, pos, true);
            level.getChunk(pos.x, pos.z);
        }
        t.startSequence().thenWaitUntil(() -> {
            for (var pos : area) t.assertTrue(level.isPositionEntityTicking(pos.getMiddleBlockPosition(center.getY())),
                    "Raid perimeter not ticking at " + pos);
        }).thenExecute(() -> {
            try {
                runWaves(t, center);
            } finally {
                for (var pos : area) level.getChunkSource().removeRegionTicket(ticket, pos, 2, pos, true);
            }
        });
    }

    private static void runWaves(GameTestHelper t, BlockPos center) {
        var level = t.getLevel();
        var player = visitor(level, center);
        var bottle = Raiders.POTION.get().finishUsingItem(new ItemStack(Raiders.POTION.get()), level, player);
        t.assertTrue(bottle.is(Items.GLASS_BOTTLE) && player.hasEffect(Raiders.OMEN), "Outside drink did not wait");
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
                    && !player.hasEffect(Raiders.OMEN), "Bound bed failed to trigger raid");
            var other = visitor(level, center.east(3));
            other.setRespawnPosition(level.dimension(), center, 0, false, false);
            Raiders.POTION.get().finishUsingItem(new ItemStack(Raiders.POTION.get()), level, other);
            var snapshot = data.save(new CompoundTag(), level.registryAccess());
            t.assertTrue(snapshot.getList("Assaults", 10).size() == 1 && Incursions.load(snapshot).nearRaid(center),
                    "Simultaneous drinks duplicated the assault or reload lost it");
            var raid = Incursions.load(snapshot);
            raid.advance(level, 0, List.of(player));
            t.assertTrue(raid.save(new CompoundTag(), level.registryAccess()).getList("Assaults", 10).getCompound(0).getInt("Remaining") == 5,
                    "Raiders spawned over a void");
            for (var p : BlockPos.betweenClosed(center.offset(-31, -1, -31), center.offset(31, -1, 31)))
                level.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
            Incursions.sendPatrol(level, center);
            var patrol = level.getEntitiesOfClass(StarRaider.class, new AABB(center).inflate(32));
            t.assertTrue(patrol.size() >= 3 && patrol.size() <= 5
                    && patrol.stream().allMatch(m -> m.getType() == Raiders.REGULAR.get()
                    && center.equals(m.getRestrictCenter())), "Patrol did not assemble");
            checkPartialWave(t, center, player, snapshot);
            int[] counts = {5, 12, 21};
            int[] maxHp = {165, 240, 315};
            var seen = new HashSet<UUID>();
            for (int i = 0; i < 3; i++) {
                long due = 100L + i * Incursions.WAVE_DELAY;
                raid.advance(level, due - 1, List.of(player));
                if (i > 0) checkBar(t, raid.healthAt(center).bar(), i, maxHp[i-1] - 10, maxHp[i-1], 1);
                raid.advance(level, due, List.of());
                t.assertTrue(level.getEntitiesOfClass(StarRaider.class, new AABB(center).inflate(26)).size()
                        == (i == 0 ? 0 : counts[i-1]), "Raid advanced early or while unattended");
                raid.advance(level, due, List.of(player, other));
                var mobs = level.getEntitiesOfClass(StarRaider.class, new AABB(center).inflate(26));
                t.assertTrue(raid.nearRaid(center) && mobs.size() == counts[i], "Wave " + i + " count " + mobs.size());
                t.assertTrue(mobs.stream().filter(m -> m.getType() == Raiders.ELITE.get()).count() == (i+1)*(i+2)/2,
                        "Incorrect elite count");
                // Leave earlier waves alive. Neither their remaining HP nor patrols belong in this bar.
                var fresh = mobs.stream().filter(m -> seen.add(m.getUUID())).toList();
                var bar = raid.healthAt(center).bar();
                int cap = maxHp[i];
                checkBar(t, bar, i + 1, cap, cap, 2);
                var target = fresh.get(0);
                target.setHealth(target.getHealth() - 10);
                other.setPos(center.east(90).getCenter());
                raid.advance(level, due + 5, List.of(player, other));
                checkBar(t, bar, i + 1, cap - 10, cap, 1);
                t.assertTrue(bar.getPlayers().contains(player), "The wrong player kept the bar");
                raid.advance(level, due + 10, List.of());
                t.assertTrue(bar.getPlayers().isEmpty(), "Unattended bar still visible");

                raid = Incursions.load(raid.save(new CompoundTag(), level.registryAccess()));
                other.setPos(center.getCenter());
                raid.advance(level, due + 15, List.of(player, other));
                bar = raid.healthAt(center).bar();
                checkBar(t, bar, i + 1, cap - 10, cap, 2);
                if (i + 1 == Incursions.WAVES) {
                    target.setHealth(0);
                    raid.advance(level, due + 20, List.of(player, other));
                    checkBar(t, bar, i + 1, cap - (int)target.getMaxHealth(), cap, 2);
                    fresh.forEach(m -> m.setHealth(0));
                    raid.advance(level, due + 25, List.of(player, other));
                    checkBar(t, bar, i + 1, 0, cap, 0);
                    t.assertTrue(!raid.nearRaid(center), "Cleared final wave still blocks another assault");
                }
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

    private static void checkPartialWave(GameTestHelper t, BlockPos center, FakePlayer player, CompoundTag snapshot) {
        var level = t.getLevel();
        var area = new AABB(center).inflate(32);
        // Leave room for just one attacker. The patrol and the other bystanders must not count.
        var bystanders = level.getEntitiesOfClass(StarRaider.class, area);
        for (int i = bystanders.size(); i < Incursions.CAP - 1; i++) {
            var mob = Raiders.REGULAR.get().create(level);
            mob.setPos(center.getCenter());
            level.addFreshEntity(mob);
        }
        var others = level.getEntitiesOfClass(StarRaider.class, area);
        var raid = Incursions.load(snapshot);
        raid.advance(level, 0, List.of(player));
        var bar = raid.healthAt(center).bar();
        checkBar(t, bar, 1, 30, 30, 1);
        others.forEach(Entity::discard);
        var first = level.getEntitiesOfClass(StarRaider.class, area);
        t.assertTrue(first.size() == 1, "Expected just one available raider slot");
        first.get(0).setHealth(0);
        raid.advance(level, 5, List.of(player));
        checkBar(t, bar, 1, 0, 30, 0);
        first.get(0).discard();

        // Reopening the world must not reset the denominator or count the fallen raider twice.
        raid = Incursions.load(raid.save(new CompoundTag(), level.registryAccess()));
        raid.advance(level, 100, List.of(player));
        bar = raid.healthAt(center).bar();
        checkBar(t, bar, 1, 135, 165, 1);
        raid.forget(center);
        t.assertTrue(bar.getPlayers().isEmpty(), "Cancelled raid left a bar behind");
        level.getEntitiesOfClass(StarRaider.class, area).forEach(Entity::discard);
    }

    private static void checkBar(GameTestHelper t, ServerBossEvent bar, int wave, int hp, int max, int viewers) {
        t.assertTrue(bar.getColor() == BossEvent.BossBarColor.PURPLE
                && bar.getOverlay() == BossEvent.BossBarOverlay.PROGRESS, "Expected a solid purple raid bar");
        t.assertTrue(bar.getPlayers().size() == viewers, "Wrong viewer count in wave " + wave);
        t.assertTrue(Math.abs(bar.getProgress() - (float)hp / max) < 0.0001f, "Wrong HP fraction in wave " + wave);
        t.assertTrue(bar.getName().getContents() instanceof TranslatableContents title
                && title.getKey().equals("raid.immersiveastra.health")
                && List.of(title.getArgs()).equals(List.of(wave, Incursions.WAVES, hp, max)),
                "Wrong raid title " + bar.getName());
    }

    public static void checkSanctuary(GameTestHelper t, ServerLevel level, BlockPos edge) {
        var inside = edge.above();
        var outside = inside.east(5);
        var player = visitor(level, inside);
        var bed = Blocks.RED_BED.defaultBlockState();
        level.setBlock(outside.relative(bed.getValue(BedBlock.FACING).getOpposite()), bed, 2);
        level.setBlock(outside, bed.setValue(BedBlock.PART, BedPart.HEAD), 2);
        // Ordinary beds cannot set an offworld spawn. Exercise a command-bound bed.
        player.setRespawnPosition(level.dimension(), outside, 0, true, false);
        t.assertTrue(outside.equals(player.getRespawnPosition()), "Could not set a forced Mars spawn");
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(Raiders.OMEN, 1200));
        t.assertTrue(Incursions.target(player) == null && !Incursions.tryStart(player)
                        && player.hasEffect(Raiders.OMEN) && !RaidHealth.inRange(level, outside, player),
                "An outside bed triggered a raid in the exchange");
        t.assertTrue(!Incursions.safe(level, inside) && Incursions.safe(level, inside.east(2)),
                "Spawn protection did not stop at the exchange boundary");
        var legacy = new CompoundTag();
        legacy.putLong("Center", inside.asLong());
        legacy.putInt("Wave", 2);
        legacy.putInt("Remaining", 7);
        var entries = new net.minecraft.nbt.ListTag();
        entries.add(legacy);
        var save = new CompoundTag();
        save.put("Assaults", entries);
        var pending = Incursions.load(save);
        t.assertTrue(pending.nearRaid(inside), "Legacy raid fixture missing");
        pending.advance(level, level.getGameTime(), List.of(player));
        t.assertTrue(!pending.nearRaid(inside), "Legacy assault continued inside the exchange");
        var guard = cn.minerealms.ImmersiveAstra.frontier.exchange.Exchange.GUARD.get().create(level);
        guard.moveTo(inside.west(), 0, 0);
        for (var type : List.of(Raiders.REGULAR, Raiders.ELITE)) {
            var raider = type.get().create(level);
            raider.moveTo(inside.east(), 0, 0);
            t.assertTrue(!raider.canAttack(guard) && !raider.canAttack(player) && !raider.doHurtTarget(guard)
                            && guard.getHealth() == guard.getMaxHealth(), "Raider attacked across the exchange boundary");
            player.moveTo(outside.south(2), 0, 0);
            t.assertTrue(raider.canAttack(player), "Outside player incorrectly exempt");
            t.assertTrue(outside.equals(Incursions.target(player)), "Outside bed incorrectly exempt");
            player.moveTo(inside, 0, 0);
        }
    }

    @GameTest(template = "drift_empty", batch = "raider_settlement", timeoutTicks = 420)
    public static void settlement(GameTestHelper t) {
        var level = t.getLevel().getServer().getLevel(ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.parse("gcyr:mars")));
        var key = ResourceKey.create(Registries.STRUCTURE, Raiders.id("martian_courtyard_habitat"));
        var site = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(key);
        var spawning = level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING);
        boolean previous = spawning.get();
        try (var guild = GuildFixture.locate(level, site)) {
            // The test server disables natural spawning, including incident triggers.
            spawning.set(true, level.getServer());
            t.assertTrue(Incursions.enabled(level), "Mars raids disabled by the current world settings");
            var start = guild.start;
            var bounds = start.getPieces().get(0).getBoundingBox();
            var center = bounds.getCenter().atY(bounds.minY() + 1);
            level.getChunkAt(center);
            var player = visitor(level, center);
            var data = Incursions.get(level);
            try {
                t.assertTrue(center.equals(Incursions.target(player)), "Mars guild not recognized as NPC territory");
                Raiders.POTION.get().finishUsingItem(new ItemStack(Raiders.POTION.get()), level, player);
                t.assertTrue(data.nearRaid(center) && !player.hasEffect(Raiders.OMEN), "No raid at Mars guild");
            } finally {
                data.forget(center);
            }
        } finally {
            spawning.set(previous, level.getServer());
        }
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "raider_outpost", timeoutTicks = 420)
    public static void outpost(GameTestHelper t) {
        verifyOutpost(t.getLevel().getServer(), t::assertTrue);
        t.succeed();
    }

    public static void verifyOutpost(net.minecraft.server.MinecraftServer server,
                                     java.util.function.BiConsumer<Boolean, String> check) {
        var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("gcyr:mars")));
        check.accept(level != null, "Natural outpost test requires a server with gcyr:mars loaded");
        var key = ResourceKey.create(Registries.STRUCTURE, Raiders.id("interstellar_raider_outpost"));
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(key);
        var nearest = level.getChunkSource().getGenerator().findNearestMapStructure(level,
                HolderSet.direct(structure), BlockPos.ZERO, 48, false);
        check.accept(nearest != null, "No natural Mars outpost");
        var start = level.getChunkAt(nearest.getFirst()).getStartForStructure(structure.value());
        // Terrain adaptation expands the start's bounds below the placed floor.
        var bounds = start.getPieces().get(0).getBoundingBox();
        // Locating loads only the start chunk. A rotated camp can span four chunks.
        // Make the entire test site available before testing the non-loading patrol lookup.
        for(int x=bounds.minX()>>4;x<=bounds.maxX()>>4;x++)
            for(int z=bounds.minZ()>>4;z<=bounds.maxZ()>>4;z++) level.getChunk(x,z);
        check.accept(Raiders.atOutpost(level, bounds.getCenter()), "The natural outpost could not be identified");
        var post = bounds.getCenter().atY(bounds.minY() + 3);
        IndustrialSecurityChecks.outpost(check, visitor(level, post.east(3)), post);
        int chests = 0;
        for (var p : BlockPos.betweenClosed(bounds.minX(), bounds.minY()+4, bounds.minZ(),
                bounds.maxX(), bounds.minY()+4, bounds.maxZ())) {
            if (level.getBlockEntity(p) instanceof ChestBlockEntity chest) {
                chest.unpackLootTable(null);
                check.accept(chest.countItem(Raiders.POTION.get()) == 1 && chest.countItem(Items.EMERALD) >= 6,
                        "Natural supply chest missing potion or loot");
                chests++;
            }
        }
        check.accept(chests == 1, "Expected one supply chest in camp at " + bounds + ", found " + chests);
        var spawns = level.getBiome(bounds.getCenter()).value().getMobSettings().getMobs(MobCategory.MONSTER).unwrap();
        for (var type : java.util.List.of(Raiders.REGULAR, Raiders.ELITE))
            check.accept(spawns.stream().anyMatch(s -> s.type == type.get() && s.getWeight().asInt()
                    == Raiders.weight(0, type == Raiders.ELITE)), "Mars missing night spawns for " + type.getId());
    }
}
