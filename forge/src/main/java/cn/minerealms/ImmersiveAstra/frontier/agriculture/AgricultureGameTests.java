package cn.minerealms.ImmersiveAstra.frontier.agriculture;

import cn.minerealms.ImmersiveAstra.IA;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class AgricultureGameTests {
    @GameTest(template = "venus_underground_base")
    public static void closedBedsConsumeWaterAtMaturity(GameTestHelper test) {
        var level = test.getLevel();
        var bed = test.absolutePos(new BlockPos(4, 2, 4));
        var crop = bed.above();
        var vine = (CavernCrop) MartianAgriculture.LANTERN.get();
        var farmer = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "Agronomist"));
        farmer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        var hit = new BlockHitResult(Vec3.atCenterOf(bed), Direction.NORTH, bed, false);
        level.setBlockAndUpdate(bed, MartianAgriculture.BED.get().defaultBlockState());
        level.setBlockAndUpdate(crop, vine.getStateForAge(6));
        level.setBlockAndUpdate(crop.above(2), Blocks.GLOWSTONE.defaultBlockState());
        test.assertTrue(level.getBlockState(crop).is(vine), "Planting did not survive initial updates");
        test.runAfterDelay(8, () -> {
            test.assertTrue(level.getBlockState(crop).is(vine), "Unwatered vine disappeared during growth tick");
            vine.growCrops(level, crop, level.getBlockState(crop));
            test.assertTrue(vine.getAge(level.getBlockState(crop)) == 6, "Dry hydroponics accepted bonemeal");
            level.getBlockState(bed).use(level, farmer, InteractionHand.MAIN_HAND, hit);
            test.assertTrue(farmer.getMainHandItem().is(Items.BUCKET) && level.getBlockState(bed)
                    .getAnalogOutputSignal(level, bed) == 15, "Water refill didn't return a bucket and fill the gauge");
            test.assertTrue(level.getBlockState(crop).is(vine), "Changing water level uprooted vine");
            vine.growCrops(level, crop, level.getBlockState(crop));
            test.assertTrue(level.getBlockState(crop).is(vine), "Maturation uprooted vine");
            test.assertTrue(vine.isMaxAge(level.getBlockState(crop))
                    && level.getBlockState(bed).getValue(HydroponicBed.MOISTURE) == 3, "Crop did not charge one measure");
            farmer.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            var harvest = new BlockHitResult(Vec3.atCenterOf(crop), Direction.UP, crop, false);
            level.getBlockState(crop).use(level, farmer, InteractionHand.MAIN_HAND, harvest);
            test.assertTrue(level.getBlockState(crop).is(vine) && level.getBlockState(bed).is(MartianAgriculture.BED.get()),
                    "Harvest removed the plant or its substrate");
            test.assertTrue(vine.getAge(level.getBlockState(crop)) == 2, "Harvest failed to leave a live vine");
            test.succeed();
        });
    }

    @GameTest(template = "venus_underground_base")
    public static void kitchenRoutesRespectInstalledMods(GameTestHelper test) {
        var level = test.getLevel();
        var recipes = level.getRecipeManager();
        boolean installed = ModList.get().isLoaded("gtmfo");
        if (System.getProperty("astra.p0.food") != null) {
            test.assertTrue(installed == Boolean.getBoolean("astra.p0.food"), "Wrong GTMFO profile");
        }
        for (String item : List.of("martian_stew", "martian_pita", "dusk_fruit_leather", "martian_lantern_seeds")) {
            test.assertTrue(recipes.byKey(ResourceLocation.parse("immersiveastra:frontier/" + item)).isPresent(),
                    "Missing independent recipe " + item);
        }
        if (!ModList.get().isLoaded("gtceu")) { test.succeed(); return; }
        KitchenRecipes.check(test, installed);
    }

    private static final class KitchenRecipes {
        static void check(GameTestHelper test, boolean installed) {
            var recipes = test.getLevel().getRecipeManager();
            for (String path : List.of("assembler/frontier/hydroponic_beds", "greenhouse/frontier/lantern_harvest",
                    "greenhouse/frontier/tuber_harvest", "slicer/frontier/tuber_slices",
                    "multicooker/frontier/cavern_stew", "multicooker/frontier/dusk_preserve", "cuisine_assembler/frontier/lantern_pita")) {
                var entry = recipes.byKey(ResourceLocation.parse("immersiveastra:" + path));
                test.assertTrue(entry.isPresent() == (installed || path.startsWith("assembler/")), "Unexpected registration " + path);
                if (entry.isEmpty()) continue;
                var recipe = (GTRecipe) entry.get();
                var cap = ItemRecipeCapability.CAP;
                test.assertTrue(!recipe.getInputContents(cap).isEmpty() && !recipe.getOutputContents(cap).isEmpty()
                        && java.util.stream.Stream.concat(recipe.getInputContents(cap).stream(), recipe.getOutputContents(cap).stream())
                            .allMatch(c -> c.content instanceof Ingredient ingredient && ingredient.getItems().length > 0),
                        "Unresolved kitchen ingredient " + path);
            }
            test.succeed();
        }
    }

    private AgricultureGameTests() {}
}
