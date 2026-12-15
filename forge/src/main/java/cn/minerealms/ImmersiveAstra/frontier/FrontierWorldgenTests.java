package cn.minerealms.ImmersiveAstra.frontier;

import cn.minerealms.ImmersiveAstra.IA;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

/** Exercise the actual post-Forge biome settings rather than just checking that our JSON parses. */
@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class FrontierWorldgenTests {
    private FrontierWorldgenTests() {}

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(IA.MODID, name);
    }

    @GameTest(template = "venus_underground_base")
    public static void planetaryPlacementsUseReachableBiomes(GameTestHelper test) {
        if (!ModList.get().isLoaded("gcyr")) { test.succeed(); return; }
        check(test, "mars", List.of("mars_city_redvault"), List.of("martian_seep"), List.of("salt_swarm", "ice_pack_beast"));
        check(test, "luna", List.of("lunar_ancient_city", "lunar_resonance_hall", "lunar_alien_laboratory"),
                List.of(), List.of("seam_mender"));
        check(test, "venus", List.of("venus_glaze_hall"), List.of(), List.of("venus_chime_crawler", "venus_ash_oracle"));
        check(test, "mercury", List.of("mercury_solar_dispatch", "mercury_sorting_yard"),
                List.of(), List.of("mercury_scree_beetle", "mercury_rift_spider"));
        check(test, "proxima_centauri_b", List.of("proxima_seed_court", "proxima_night_lodge", "proxima_ant_nest", "proxima_fungal_colony"),
                List.of("proxima_grove_surface", "proxima_caves"),
                List.of("proxima_suncrest", "proxima_veil_deer", "proxima_ant_scout", "proxima_fungal_guard"));
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void outpostsGenerateTheirSingleTemplate(GameTestHelper test) {
        var overworld = test.getLevel();
        if (ModList.get().isLoaded("bandfolk")) {
            checkInitialPiece(test, overworld, ResourceLocation.fromNamespaceAndPath("bandfolk", "frontier_research_outpost"));
        }
        if (ModList.get().isLoaded("gcyr")) {
            var mercury = overworld.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,
                    ResourceLocation.fromNamespaceAndPath("gcyr", "mercury")));
            test.assertTrue(mercury != null, "Mercury was not loaded");
            checkInitialPiece(test, mercury, id("mercury_solar_dispatch"));
            checkInitialPiece(test, mercury, id("mercury_sorting_yard"));
            var proxima = overworld.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,
                    ResourceLocation.fromNamespaceAndPath("gcyr", "proxima_centauri_b")));
            test.assertTrue(proxima != null, "Proxima b was not loaded");
            checkInitialPiece(test, proxima, id("proxima_ant_nest"));
            checkInitialPiece(test, proxima, id("proxima_fungal_colony"));
        }
        test.succeed();
    }

    private static void checkInitialPiece(GameTestHelper test, ServerLevel level, ResourceLocation id) {
        var registry = level.registryAccess();
        var structure = registry.registryOrThrow(Registries.STRUCTURE).get(id);
        test.assertTrue(structure != null, "Missing outpost structure: " + id);
        var source = level.getChunkSource();
        var generator = source.getGenerator();
        // Exercise the registered Jigsaw configuration, independent of the test world's biome at that chunk.
        var start = structure.generate(registry, generator, generator.getBiomeSource(), source.randomState(),
                level.getStructureManager(), level.getSeed(), new ChunkPos(0, 0), 0, level, biome -> true);
        test.assertTrue(start.isValid() && start.getPieces().size() == 1, "Invalid single-template structure start: " + id);
    }

    private static void check(GameTestHelper test, String planet, List<String> structures,
                              List<String> features, List<String> mobs) {
        var level = test.getLevel().getServer().getLevel(ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.fromNamespaceAndPath("gcyr", planet)));
        test.assertTrue(level != null, "Planet not loaded: " + planet);
        var registry = level.registryAccess();
        var biomes = level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes();
        for (String name : structures) {
            var structure = registry.registryOrThrow(Registries.STRUCTURE).get(id(name));
            var sets = registry.registryOrThrow(Registries.STRUCTURE_SET);
            test.assertTrue(structure != null && sets.stream().anyMatch(set ->
                    set.structures().stream().anyMatch(entry -> entry.structure().value() == structure))
                    && biomes.stream().anyMatch(structure.biomes()::contains), "Unreachable structure: " + name);
        }
        for (String name : features) {
            var feature = registry.registryOrThrow(Registries.PLACED_FEATURE).get(id(name));
            test.assertTrue(feature != null && biomes.stream().anyMatch(b ->
                    b.value().getGenerationSettings().hasFeature(feature)), "Missing planetary feature: " + name);
        }
        for (String name : mobs) {
            var type = ForgeRegistries.ENTITY_TYPES.getValue(id(name));
            test.assertTrue(type != null && biomes.stream().anyMatch(b -> b.value().getMobSettings()
                    .getMobs(type.getCategory()).unwrap().stream().anyMatch(spawn -> spawn.type == type)),
                    "No spawn list on " + planet + " for " + name);
        }
    }
}
