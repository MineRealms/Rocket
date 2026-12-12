package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class VenusUndergroundGameTests {
    @GameTest(template = "venus_underground_base")
    public static void venusCavesFollowDepthAndKeepSurface(GameTestHelper test) {
        var biomes = test.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        var surface = biomes.getHolderOrThrow(Biomes.PLAINS);
        var sulfur = cave(test, "venus_sulfur_caverns");
        var basalt = cave(test, "venus_basalt_rifts");
        var nickel = cave(test, "venus_nickel_galleries");
        var source = new VenusStrataBiomeSource(new FixedBiomeSource(surface), sulfur, basalt, nickel);
        var warm = climate(0.5, 0.45);
        var cool = climate(-0.5, 0.45);
        test.assertTrue(source.getNoiseBiome(0, QuartPos.fromBlock(96), 0, warm).equals(surface)
                        && source.getNoiseBiome(0, QuartPos.fromBlock(60), 0, climate(0.5, 0.05)).equals(surface),
                "The cave biome source replaced the surface");
        test.assertTrue(source.getNoiseBiome(0, QuartPos.fromBlock(60), 0, warm).equals(sulfur)
                        && source.getNoiseBiome(0, QuartPos.fromBlock(60), 0, cool).equals(basalt)
                        && source.getNoiseBiome(0, QuartPos.fromBlock(28), 0, cool).equals(nickel),
                "Venus strata failed to select the matching cave biome");
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void venusRelicCachesSupplyIronGradeGear(GameTestHelper test) {
        var level = test.getLevel();
        var params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN,
                Vec3.atCenterOf(test.absolutePos(BlockPos.ZERO))).create(LootContextParamSets.CHEST);
        var styles = List.of("sulfur", "basalt", "nickel");
        var relics = List.of(VenusUnderground.LENS.get(), VenusUnderground.PLATE.get(), VenusUnderground.CALIBRATOR.get());
        var gear = List.of(VenusUnderground.SURVEY_HELMET.get(), VenusUnderground.CAVE_BLADE.get(), VenusUnderground.SURVEY_PICK.get());
        for (int index = 0; index < styles.size(); index++) {
            var cacheId = VenusContent.id("chests/venus_" + styles.get(index) + "_relic_cache");
            var relic = relics.get(index);
            var drops = level.getServer().getLootData().getLootTable(cacheId).getRandomItems(params);
            test.assertTrue(drops.stream().filter(stack -> stack.is(relic)).mapToInt(stack -> stack.getCount()).sum() == 1,
                    "A Venus cache failed to give exactly one relic");
            var item = gear.get(index);
            var recipe = level.getRecipeManager().byKey(ForgeRegistries.ITEMS.getKey(item)).orElseThrow();
            test.assertTrue(recipe.getResultItem(level.registryAccess()).is(item)
                            && recipe.getIngredients().stream().anyMatch(ingredient -> ingredient.test(relic.getDefaultInstance())),
                    "Venus relic gear did not use its matching relic");
        }
        test.assertTrue(VenusUnderground.SURVEY_PICK.get().getTier() == Tiers.IRON
                        && VenusUnderground.CAVE_BLADE.get().getDamage() < ((SwordItem) Items.IRON_SWORD).getDamage()
                        && VenusUnderground.SURVEY_HELMET.get().getDefense() == 2
                        && VenusUnderground.SURVEY_PICK.get().getMaxDamage() == 190
                        && VenusUnderground.CAVE_BLADE.get().getMaxDamage() == 180
                        && VenusUnderground.SURVEY_HELMET.get().getMaxDamage() == 132,
                "Venus gear exceeded its intended iron-grade combat and mining stats");
        test.succeed();
    }

    private static Holder<Biome> cave(GameTestHelper test, String id) {
        var key = ResourceKey.create(Registries.BIOME, VenusContent.id(id));
        return test.getLevel().registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(key);
    }

    private static Climate.Sampler climate(double warmth, double depth) {
        var neutral = DensityFunctions.constant(0);
        return new Climate.Sampler(DensityFunctions.constant(warmth), neutral, neutral, neutral,
                DensityFunctions.constant(depth), neutral, List.of());
    }

    private VenusUndergroundGameTests() {}
}
