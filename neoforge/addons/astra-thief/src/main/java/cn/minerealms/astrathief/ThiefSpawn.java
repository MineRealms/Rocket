package cn.minerealms.astrathief;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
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
    private static final ResourceLocation MARS = ResourceLocation.fromNamespaceAndPath("gcyr", "mars");
    private static final ResourceLocation VENUS = ResourceLocation.fromNamespaceAndPath("gcyr", "venus");
    private static final TagKey<Biome> MARS_BIOMES = TagKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath("gcyr", "is_mars"));
    private static final TagKey<Biome> VENUS_BIOMES = TagKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath("gcyr", "is_venus"));

    static boolean canSpawn(EntityType<ThiefEntity> type, ServerLevelAccessor level, MobSpawnType reason,
                            BlockPos pos, RandomSource random) {
        var dimension = level.getLevel().dimension().location();
        if (!dimension.equals(home(type)) || level.getDifficulty() == Difficulty.PEACEFUL
                || level.getBrightness(LightLayer.BLOCK, pos) != 0) return false;
        boolean surface = pos.getY() == level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
        boolean dark = level.getLevel().isNight() && surface;
        if (VENUS.equals(dimension)) dark |= !level.canSeeSky(pos);
        return dark && Mob.checkMobSpawnRules(type, level, reason, pos, random);
    }

    static ResourceLocation home(EntityType<?> type) {
        if (type == AstraThief.MARTIAN_THIEF.get()) return MARS;
        if (type == AstraThief.VENUSIAN_THIEF.get()) return VENUS;
        return Level.OVERWORLD.location();
    }

    record Modifier() implements BiomeModifier {
        @Override public void modify(Holder<Biome> biome, Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder builder) {
            if (phase != Phase.AFTER_EVERYTHING) return;
            var spawns = builder.getMobSpawnSettings().getSpawner(MobCategory.MONSTER);
            if (biome.is(MARS_BIOMES)) {
                spawns.add(new MobSpawnSettings.SpawnerData(AstraThief.MARTIAN_THIEF.get(), 6, 1, 1));
                return;
            }
            if (biome.is(VENUS_BIOMES)) {
                spawns.add(new MobSpawnSettings.SpawnerData(AstraThief.VENUSIAN_THIEF.get(), 6, 1, 1));
                return;
            }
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
