package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class RebelGameTests {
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
        t.succeed();
    }
}
