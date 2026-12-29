package cn.minerealms.astracivilization.bandfolk;

import com.google.common.math.IntMath;
import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.InterModProcessEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

final class RebelSpawns {
    private static final int CHICKEN_WEIGHT_PER_SQUAD = 10;
    private static final DeferredRegister<MapCodec<? extends BiomeModifier>> MODIFIERS =
            DeferredRegister.create(net.neoforged.neoforge.registries.NeoForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, Bandfolk.ID);
    private static final DeferredHolder<MapCodec<? extends BiomeModifier>, MapCodec<Scouts>> SCOUTS =
            MODIFIERS.register("rebel_scouts", () -> MapCodec.unit(new Scouts()));

    static void register(IEventBus bus) {
        MODIFIERS.register(bus);
        bus.addListener((RegisterSpawnPlacementsEvent event) -> event.register(Bandfolk.REBEL.get(),
                SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                (type, world, reason, pos, random) -> world.getLevel().dimension().equals(Level.OVERWORLD)
                        && Monster.checkAnyLightMonsterSpawnRules(type, world, reason, pos, random)
                        && world.canSeeSky(pos)
                        && (!(world instanceof ServerLevel server) || outsideSettlement(server, pos)),
                RegisterSpawnPlacementsEvent.Operation.REPLACE));
        NeoForge.EVENT_BUS.addListener(RebelSpawns::bowHit);
    }

    private static void bowHit(LivingIncomingDamageEvent event) {
        if (!(event.getSource().getDirectEntity() instanceof Arrow arrow)) return;
        int power = arrow.getPersistentData().getInt("BandfolkBow");
        if (power >= 4 && power <= 7) {
            if (event.getEntity() instanceof RebelEntity) event.setCanceled(true);
            else event.setAmount(power);
        }
    }

    record Scouts() implements BiomeModifier {
        @Override public void modify(Holder<Biome> biome, Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder info) {
            if (phase != Phase.AFTER_EVERYTHING || !biome.is(BiomeTags.IS_OVERWORLD)) return;
            var spawns = info.getMobSpawnSettings();
            addScouts(spawns.getSpawner(MobCategory.CREATURE), spawns.getSpawner(MobCategory.MONSTER));
        }

        @Override public MapCodec<? extends BiomeModifier> codec() { return SCOUTS.get(); }
    }

    static void addScouts(List<MobSpawnSettings.SpawnerData> creatures, List<MobSpawnSettings.SpawnerData> monsters) {
        int chickens = creatures.stream().filter(spawn -> spawn.type == EntityType.CHICKEN)
                .mapToInt(spawn -> spawn.getWeight().asInt()).sum();
        if (chickens == 0 || monsters.stream().anyMatch(spawn -> spawn.type == Bandfolk.REBEL.get())) return;
        // Chicken weight is the reference only. Scouts draw against the hostile cap like their registered type.
        // Scale both lists equally when one tenth cannot be represented as an integer.
        int scale = CHICKEN_WEIGHT_PER_SQUAD / IntMath.gcd(chickens, CHICKEN_WEIGHT_PER_SQUAD);
        if (scale != 1) {
            for (var pool : List.of(creatures, monsters)) {
                pool.replaceAll(spawn -> new MobSpawnSettings.SpawnerData(spawn.type,
                        spawn.getWeight().asInt() * scale, spawn.minCount, spawn.maxCount));
            }
        }
        monsters.add(new MobSpawnSettings.SpawnerData(Bandfolk.REBEL.get(),
                chickens * scale / CHICKEN_WEIGHT_PER_SQUAD, 1, 1));
    }

    static boolean outsideSettlement(ServerLevel level, BlockPos at) {
        return level.dimension().equals(Level.OVERWORLD) && level.hasChunkAt(at)
                && VillageTerritories.at(level, at) == null && !level.isVillage(at)
                && level.getEntitiesOfClass(HandEntity.class, new AABB(at).inflate(16, 8, 16),
                        hand -> hand.isAlive() && !hand.isPassenger()).isEmpty();
    }

    static boolean formSquad(ServerLevel level, RebelEntity scout) {
        var center = scout.blockPosition();
        if (level.getDifficulty() == Difficulty.PEACEFUL || !outsideSettlement(level, center)) return false;
        int wanted = 3 + scout.getRandom().nextInt(3);
        var cells = new HashSet<BlockPos>();
        var squad = new ArrayList<RebelEntity>();
        cells.add(center);
        for (int i = 0; i < 36 && cells.size() < wanted; i++) {
            var column = center.offset(scout.getRandom().nextInt(11) - 5, 0, scout.getRandom().nextInt(11) - 5);
            if (!level.hasChunkAt(column)) continue;
            var at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            if (Math.abs(center.getY() - at.getY()) > 3 || cells.contains(at) || !outsideSettlement(level, at)
                    || !level.getBlockState(at.below()).isValidSpawn(level, at.below(), Bandfolk.REBEL.get())) continue;
            var rebel = Bandfolk.REBEL.get().create(level);
            if (rebel == null) continue;
            rebel.moveTo(at, scout.getYRot(), 0);
            if (!level.noCollision(rebel) || !rebel.checkSpawnObstruction(level)
                    || level.containsAnyLiquid(rebel.getBoundingBox())) continue;
            cells.add(at);
            squad.add(rebel);
        }
        if (squad.size() < 2) return false;
        for (var member : squad) {
            if (!level.addFreshEntity(member)) {
                squad.forEach(Entity::discard);
                return false;
            }
        }
        return true;
    }

    private RebelSpawns() {}
}
