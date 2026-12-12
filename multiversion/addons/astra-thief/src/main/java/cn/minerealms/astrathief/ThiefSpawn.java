package cn.minerealms.astrathief;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;

final class ThiefSpawn {
    static boolean canSpawn(EntityType<ThiefEntity> type, ServerLevelAccessor level, MobSpawnType reason,
                            BlockPos pos, RandomSource random) {
        return level.getLevel().dimension().equals(Level.OVERWORLD)
                && level.getDifficulty() != Difficulty.PEACEFUL && level.getLevel().isNight()
                && level.getBrightness(LightLayer.BLOCK, pos) == 0
                && pos.getY() == level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ())
                && Mob.checkMobSpawnRules(type, level, reason, pos, random);
    }

    record Modifier() implements BiomeModifier {
        @Override public void modify(Holder<Biome> biome, Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder builder) {
            if (phase != Phase.AFTER_EVERYTHING) return;
            var spawns = builder.getMobSpawnSettings().getSpawner(MobCategory.MONSTER);
            int creeperWeight = spawns.stream().filter(entry -> entry.type == EntityType.CREEPER)
                    .mapToInt(entry -> entry.getWeight().asInt()).sum();
            if (creeperWeight > 0) {
                spawns.add(new MobSpawnSettings.SpawnerData(AstraThief.THIEF.get(),
                        Math.max(1, Math.round(creeperWeight / 2.0f)), 1, 1));
            }
        }

        @Override public MapCodec<? extends BiomeModifier> codec() {
            return AstraThief.SPAWN_MODIFIER.get();
        }
    }

    private ThiefSpawn() {}
}
