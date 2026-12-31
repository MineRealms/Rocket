package cn.minerealms.ImmersiveAstra.frontier.raid;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.civilization.AlienTerritory;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeLaw;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class Incursions extends SavedData {
    static final int WAVES = 3;
    static final int WAVE_DELAY = 30 * 20;
    static final int CAP = 24;
    static final int BED_RADIUS = 32;
    private static final int[] FLOORS = {0, -1, 1, -2, 2, -3, 3, -4, 4, -5, 5};
    private final List<Assault> assaults = new ArrayList<>();
    private long nextPatrol;

    static Incursions get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Incursions::new, Incursions::load), "astra_incursions");
    }

    // Keep the unfinished part of a wave when an entrance is blocked or a chunk unloads.
    static final class Assault {
        final BlockPos center;
        final RaidHealth health = new RaidHealth();
        int wave = 1;
        int remaining = size(1);
        long next;
        Assault(BlockPos center) { this.center = center.immutable(); }
        static int size(int wave) { return 3 + 2 * wave; }
    }

    static boolean enabled(ServerLevel level) {
        return Raiders.surfaceWorld(level) && level.getDifficulty() != Difficulty.PEACEFUL
                && level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING);
    }

    @Nullable static BlockPos target(ServerPlayer player) {
        var level = player.serverLevel();
        var pos = player.blockPosition();
        // Check the sanctuary before nearby beds or overlapping settlement claims.
        if (ExchangeLaw.protectedBlock(level, pos)) return null;
        var bed = player.getRespawnPosition();
        if (bed != null && level.dimension().equals(player.getRespawnDimension())
                && bed.distSqr(pos) <= BED_RADIUS * BED_RADIUS && level.hasChunkAt(bed)
                && !ExchangeLaw.protectedBlock(level, bed) && level.getBlockState(bed).is(BlockTags.BEDS)) return bed;
        if (!level.hasChunkAt(pos)) return null;
        if (level.dimension() == Level.OVERWORLD)
            return level.structureManager().getStructureWithPieceAt(pos, StructureTags.VILLAGE).isValid() ? pos : null;
        return AlienTerritory.isSettlement(level, pos) ? pos : null;
    }

    static boolean tryStart(ServerPlayer player) {
        var level = player.serverLevel();
        if (!player.isAlive() || player.isSpectator() || !player.hasEffect(Raiders.OMEN) || !enabled(level)) return false;
        var center = target(player);
        if (center == null) return false;
        var data = get(level);
        player.removeEffect(Raiders.OMEN);
        if (data.nearRaid(center)) {
            player.displayClientMessage(Component.translatable("raid.immersiveastra.active"), false);
            return true;
        }
        data.assaults.add(new Assault(center));
        data.setDirty();
        announce(level, center, "raid.immersiveastra.start", center.getX(), center.getY(), center.getZ());
        return true;
    }

    void forget(BlockPos center) {
        if (assaults.removeIf(a -> {
            if (!a.center.equals(center)) return false;
            a.health.hide();
            return true;
        })) setDirty();
    }

    @Nullable RaidHealth healthAt(BlockPos center) {
        for (var a : assaults) if (a.center.equals(center)) return a.health;
        return null;
    }

    boolean nearRaid(BlockPos center) {
        return assaults.stream().anyMatch(a -> a.center.closerThan(center, 96));
    }

    private static void announce(ServerLevel level, BlockPos center, String key, Object... args) {
        for (var player : level.players()) if (player.blockPosition().closerThan(center, 96)
                && !ExchangeLaw.protectedBlock(level, player.blockPosition()))
            player.displayClientMessage(Component.translatable(key, args), false);
    }

    @SubscribeEvent public static void tick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || level.getGameTime() % 5 != 0 || !Raiders.surfaceWorld(level)) return;
        var data = get(level);
        if (level.players().isEmpty()) {
            for (var assault : data.assaults) assault.health.hide();
            return;
        }
        long now = level.getGameTime();
        boolean checkSpawns = now % 20 == 0 && enabled(level);
        if (checkSpawns) {
            for (var player : level.players()) if (player.hasEffect(Raiders.OMEN)) tryStart(player);
        }
        data.advance(level, now, level.players());
        if (checkSpawns) data.patrol(level);
    }

    void advance(ServerLevel level, long now, List<ServerPlayer> witnesses) {
        var it = assaults.iterator();
        while (it.hasNext()) {
            var assault = it.next();
            // Retire old saved exchange raids before dispatching another wave.
            if (ExchangeLaw.protectedBlock(level, assault.center)) {
                assault.health.hide();
                it.remove();
                setDirty();
                continue;
            }
            if (assault.remaining > 0 && now >= assault.next && enabled(level) && level.hasChunkAt(assault.center)
                    && witnesses.stream().anyMatch(p -> RaidHealth.inRange(level, assault.center, p))) {
                sendWave(level, assault, now);
                setDirty();
            }
            if (assault.health.update(level, assault.center, witnesses)) setDirty();
            if (assault.remaining == 0 && assault.health.empty()) {
                it.remove();
                setDirty();
            }
        }
    }

    private static void sendWave(ServerLevel level, Assault assault, long now) {
        int room = CAP - nearby(level, assault.center);
        int before = assault.remaining;
        for (int i = 0; i < room && assault.remaining > 0; i++) {
            boolean elite = assault.remaining <= assault.wave;
            var member = spawn(level, assault.center, elite, false, 0);
            if (member == null) break;
            assault.health.add(assault.wave, member);
            assault.remaining--;
        }
        if (before == Assault.size(assault.wave) && before > assault.remaining)
            announce(level, assault.center, "raid.immersiveastra.wave", assault.wave, WAVES);
        if (assault.remaining > 0) {
            assault.next = now + 100;
        } else if (assault.wave == WAVES) {
            announce(level, assault.center, "raid.immersiveastra.last");
        } else {
            assault.remaining = Assault.size(++assault.wave);
            assault.next = now + WAVE_DELAY;
        }
    }

    private void patrol(ServerLevel level) {
        var rules = level.getGameRules();
        long now = level.getGameTime();
        if (!rules.getBoolean(GameRules.RULE_DO_PATROL_SPAWNING) || now < nextPatrol) return;
        nextPatrol = now + 12000 + level.random.nextInt(1200);
        setDirty();
        if (level.getServer().overworld().getDayTime() < 5 * 24000L || Raiders.night(level.getDayTime())) return;
        var checked = new ArrayList<BlockPos>();
        for (var player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            var center = target(player);
            if (center == null || nearRaid(center) || checked.stream().anyMatch(p -> p.closerThan(center, 96))) continue;
            checked.add(center);
            if (level.random.nextInt(4) != 0 || nearby(level, center) >= 5) continue;
            sendPatrol(level, center);
        }
    }

    static void sendPatrol(ServerLevel level, BlockPos center) {
        if (ExchangeLaw.protectedBlock(level, center)) return;
        int size = 3 + level.random.nextInt(3);
        double bearing = level.random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < size; i++) if (spawn(level, center, false, true, bearing) == null) break;
    }

    private static int nearby(ServerLevel level, BlockPos center) {
        return level.getEntitiesOfClass(StarRaider.class, new AABB(center).inflate(64), StarRaider::isAlive).size();
    }

    @Nullable private static StarRaider spawn(ServerLevel level, BlockPos center, boolean elite, boolean patrol, double bearing) {
        var random = level.random;
        var type = (elite ? Raiders.ELITE : Raiders.REGULAR).get();
        // Search around this floor, including underground habitats. Never generate a chunk
        // or cut a wall to land a raider, and avoid the players' immediate surroundings.
        for (int attempt = 0; attempt < 32; attempt++) {
            double angle = patrol ? bearing + (random.nextDouble() - .5) * .45 : random.nextDouble() * Math.PI * 2;
            int radius = patrol ? 24 + random.nextInt(6) : 10 + random.nextInt(13);
            // Small rooms on the Moon and Venus may have no walkable floor outside this ring.
            if (!patrol && attempt >= 24) radius = 7 + random.nextInt(4);
            var column = center.offset((int)Math.round(radius * Math.cos(angle)), 0, (int)Math.round(radius * Math.sin(angle)));
            if (!level.hasChunkAt(column) || !level.getWorldBorder().isWithinBounds(column)) continue;
            for (int dy : FLOORS) {
                var pos = column.above(dy);
                if (!safe(level, pos)) continue;
                var bounds = type.getDimensions().makeBoundingBox(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
                if (!level.noCollision(bounds) || !level.getEntitiesOfClass(LivingEntity.class, bounds, LivingEntity::isAlive).isEmpty()
                        || level.players().stream().anyMatch(p -> !p.isSpectator() && p.distanceToSqr(pos.getCenter()) < 36)) continue;
                var mob = type.spawn(level, pos, patrol ? MobSpawnType.PATROL : MobSpawnType.EVENT);
                if (mob == null || mob.isRemoved()) return null;
                mob.marchTo(center);
                return mob;
            }
        }
        return null;
    }

    static boolean safe(ServerLevel level, BlockPos pos) {
        if (ExchangeLaw.protectedBlock(level, pos)) return false;
        var floor = level.getBlockState(pos.below());
        return floor.isFaceSturdy(level, pos.below(), Direction.UP) && !floor.is(Blocks.MAGMA_BLOCK)
                && !floor.is(Blocks.CACTUS) && !floor.is(BlockTags.CAMPFIRES) && floor.getFluidState().isEmpty()
                && level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir();
    }

    @Override public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registry) {
        tag.putLong("NextPatrol", nextPatrol);
        var list = new ListTag();
        for (var a : assaults) {
            var entry = new CompoundTag();
            entry.putLong("Center", a.center.asLong());
            entry.putInt("Wave", a.wave);
            entry.putInt("Remaining", a.remaining);
            entry.putLong("Next", a.next);
            entry.put("WaveHealth", a.health.save());
            list.add(entry);
        }
        tag.put("Assaults", list);
        return tag;
    }

    static Incursions load(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registry) {
        var result = new Incursions();
        result.nextPatrol = tag.getLong("NextPatrol");
        for (var value : tag.getList("Assaults", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag)value;
            var a = new Assault(BlockPos.of(entry.getLong("Center")));
            a.wave = entry.getInt("Wave");
            a.remaining = entry.getInt("Remaining");
            a.next = entry.getLong("Next");
            a.health.load(entry.getCompound("WaveHealth"));
            boolean pending = a.remaining > 0 && a.remaining <= Assault.size(a.wave);
            boolean finalWave = a.wave == WAVES && a.remaining == 0 && !a.health.empty();
            if (a.wave >= 1 && a.wave <= WAVES && (pending || finalWave))
                result.assaults.add(a);
        }
        return result;
    }
}
