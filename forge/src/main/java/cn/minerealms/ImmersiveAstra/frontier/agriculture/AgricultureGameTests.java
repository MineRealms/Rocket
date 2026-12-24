package cn.minerealms.ImmersiveAstra.frontier.agriculture;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.environment.HabitatEcology;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.IPlantable;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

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
    public static void fluidInputConservesPartialWaterAndReloads(GameTestHelper test) {
        afterLighting(test, AgricultureGameTests::verifyFluidInput);
    }

    private static void verifyFluidInput(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(4, 2, 4));
        level.setBlockAndUpdate(pos, MartianAgriculture.BED.get().defaultBlockState());
        var bed = (HydroponicBedEntity) level.getBlockEntity(pos);
        test.assertTrue(bed != null, "Bed has no fluid block entity");
        var input = bed.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.DOWN).resolve().orElseThrow();
        test.assertTrue(input.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.SIMULATE) == 1000
                && bed.waterStored() == 0, "Simulation created water");
        test.assertTrue(input.fill(new FluidStack(Fluids.WATER, 125), IFluidHandler.FluidAction.EXECUTE) == 125
                && level.getBlockState(pos).getValue(HydroponicBed.MOISTURE) == 0, "Partial input became a full charge");
        var vine = (CavernCrop) MartianAgriculture.LANTERN.get();
        level.setBlockAndUpdate(pos.above(3), Blocks.GLOWSTONE.defaultBlockState());
        level.setBlockAndUpdate(pos.above(), vine.getStateForAge(6));
        vine.growCrops(level, pos.above(), level.getBlockState(pos.above()));
        test.assertTrue(vine.getAge(level.getBlockState(pos.above())) == 6 && bed.waterStored() == 125,
                "A partial charge allowed growth");
        test.assertTrue(input.fill(new FluidStack(Fluids.WATER, 250), IFluidHandler.FluidAction.EXECUTE) == 250
                && bed.waterStored() == 375, "Partial fill was lost");
        var saved = bed.saveWithoutMetadata();
        var reloaded = new HydroponicBedEntity(pos, level.getBlockState(pos));
        reloaded.load(saved);
        test.assertTrue(reloaded.waterStored() == 375, "Reload rounded away partial water");
        var legacy = new HydroponicBedEntity(pos, MartianAgriculture.BED.get().defaultBlockState()
                .setValue(HydroponicBed.MOISTURE, 3));
        legacy.load(new CompoundTag());
        test.assertTrue(legacy.waterStored() == 750, "Old charge state did not migrate");
        var snapshot = input.getFluidInTank(0);
        snapshot.setAmount(1000);
        test.assertTrue(bed.waterStored() == 375, "A tank snapshot mutated storage");
        test.assertTrue(input.drain(1000, IFluidHandler.FluidAction.EXECUTE).isEmpty()
                && input.fill(new FluidStack(Fluids.LAVA, 1000), IFluidHandler.FluidAction.EXECUTE) == 0,
                "Input tank drained water or accepted lava");
        vine.growCrops(level, pos.above(), level.getBlockState(pos.above()));
        MartianAgriculture.cropGrown(level, pos.above());
        test.assertTrue(vine.isMaxAge(level.getBlockState(pos.above())) && bed.waterStored() == 125
                && level.getBlockState(pos).getValue(HydroponicBed.MOISTURE) == 0, "Maturity did not debit exactly 250 mB");
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void ordinaryCropsUseBedWaterAndWaterPlantsStayExcluded(GameTestHelper test) {
        afterLighting(test, AgricultureGameTests::verifyOrdinaryCrops);
    }

    private static void verifyOrdinaryCrops(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(4, 2, 4));
        var soil = MartianAgriculture.BED.get().defaultBlockState();
        var wheat = (CropBlock) Blocks.WHEAT;
        level.setBlockAndUpdate(pos, soil);
        level.setBlockAndUpdate(pos.above(3), Blocks.GLOWSTONE.defaultBlockState());
        test.assertTrue(soil.canSustainPlant(level, pos, Direction.UP, wheat)
                && !soil.canSustainPlant(level, pos, Direction.UP, (IPlantable) Blocks.LILY_PAD)
                && !HydroponicCrops.supports(Blocks.PITCHER_CROP.defaultBlockState()),
                "Soil support confused ordinary crops and water or double plants");
        level.setBlockAndUpdate(pos.above(), wheat.getStateForAge(6));
        test.assertTrue(wheat.canSurvive(level.getBlockState(pos.above()), level, pos.above()), "Ordinary crop could not stay planted");
        test.assertTrue(!ForgeHooks.onCropsGrowPre(level, pos.above(), level.getBlockState(pos.above()), true),
                "Dry bed permitted ordinary crop growth");
        test.assertTrue(MartianAgriculture.irrigateBed(level, pos, 250) == 250, "Irrigation did not account for stored water");
        wheat.randomTick(level.getBlockState(pos.above()), level, pos.above(), alwaysGrow());
        var bed = (HydroponicBedEntity) level.getBlockEntity(pos);
        test.assertTrue(wheat.isMaxAge(level.getBlockState(pos.above())) && bed.waterStored() == 0,
                "Ordinary crop matured without paying one charge");
        level.setBlockAndUpdate(pos.above(), wheat.getStateForAge(6));
        var meal = new ItemStack(Items.BONE_MEAL, 2);
        var farmer = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "BedFarmer"));
        test.assertTrue(!BoneMealItem.applyBonemeal(meal, level, pos.above(), farmer) && meal.getCount() == 2,
                "Dry ordinary crop consumed bonemeal");
        MartianAgriculture.irrigateBed(level, pos, 250);
        test.assertTrue(BoneMealItem.applyBonemeal(meal, level, pos.above(), farmer) && meal.getCount() == 1
                && wheat.isMaxAge(level.getBlockState(pos.above())) && bed.waterStored() == 0,
                "Bonemeal maturation was not billed before same-tick harvest");
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void farmerDelightFarmlandSupportsNativeCrops(GameTestHelper test) {
        afterLighting(test, AgricultureGameTests::verifyRichSoil);
    }

    private static void verifyRichSoil(GameTestHelper test) {
        if (!ModList.get().isLoaded("farmersdelight")) {
            test.assertTrue(!Boolean.getBoolean("astra.agriculture.fd"), "Farmer's Delight profile is missing");
            test.succeed();
            return;
        }
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(4, 2, 4));
        var rich = ForgeRegistries.BLOCKS.getValue(ResourceLocation.parse("farmersdelight:rich_soil_farmland"));
        test.assertTrue(rich instanceof FarmBlock && rich != Blocks.FARMLAND, "Missing rich farmland subclass");
        var rice = ForgeRegistries.BLOCKS.getValue(ResourceLocation.parse("farmersdelight:rice"));
        if (rice == null) rice = ForgeRegistries.BLOCKS.getValue(ResourceLocation.parse("farmersdelight:rice_crop"));
        test.assertTrue(rice != null && !HydroponicCrops.supports(rice.defaultBlockState()), "Water rice was treated as a dry crop");
        level.setBlockAndUpdate(pos, rich.defaultBlockState().setValue(FarmBlock.MOISTURE, 7));
        level.setBlockAndUpdate(pos.above(3), Blocks.GLOWSTONE.defaultBlockState());
        var vine = (CavernCrop) MartianAgriculture.LANTERN.get();
        level.setBlockAndUpdate(pos.above(), vine.getStateForAge(6));
        test.assertTrue(vine.canSurvive(level.getBlockState(pos.above()), level, pos.above()), "Native crop refused rich soil");
        vine.growCrops(level, pos.above(), level.getBlockState(pos.above()));
        test.assertTrue(vine.isMaxAge(level.getBlockState(pos.above())), "Native crop did not grow on hydrated rich soil");
        test.succeed();
    }

    @GameTest(template = "venus_underground_base", batch = "agriculture_actual_mars")
    public static void nativeCavesGrowOnActualMarsWhileWheatStillNeedsHabitat(GameTestHelper test) {
        var mars = test.getLevel().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("gcyr:mars")));
        test.assertTrue(mars != null, "This test requires an actual gcyr:mars server level");
        var pos = test.absolutePos(new BlockPos(4, 2, 4)).atY(80);
        var wheatPos = pos.east(3);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) mars.getChunkAt(pos.offset(x, 0, z));
        mars.getChunkAt(wheatPos);
        var saved = new LinkedHashMap<BlockPos, BlockState>();
        for (var cell : List.of(pos.below(), pos, pos.above(2), wheatPos.below(), wheatPos, wheatPos.above(2)))
            saved.put(cell, mars.getBlockState(cell));
        try {
            var vine = (CavernCrop) MartianAgriculture.LANTERN.get();
            mars.setBlockAndUpdate(pos.below(), MartianAgriculture.MARL.get().defaultBlockState());
            mars.setBlockAndUpdate(pos.above(2), Blocks.STONE.defaultBlockState());
            mars.setBlockAndUpdate(pos, vine.getStateForAge(6));
            test.assertTrue(MartianAgriculture.nativeCavePlant(mars, pos) && !HabitatEcology.canGrow(mars, pos),
                    "Fixture did not isolate native Mars growth from an artificial habitat");
            vine.randomTick(mars.getBlockState(pos), mars, pos, alwaysGrow());
            test.assertTrue(vine.isMaxAge(mars.getBlockState(pos)), "Native cave growth was denied by the environment event");
            mars.setBlockAndUpdate(wheatPos.below(), Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7));
            mars.setBlockAndUpdate(wheatPos.above(2), Blocks.GLOWSTONE.defaultBlockState());
            mars.setBlockAndUpdate(wheatPos, ((CropBlock) Blocks.WHEAT).getStateForAge(6));
            test.assertTrue(!ForgeHooks.onCropsGrowPre(mars, wheatPos, mars.getBlockState(wheatPos), true),
                    "Ordinary Mars crops bypassed the habitat requirement");
        } finally {
            saved.forEach(mars::setBlockAndUpdate);
        }
        test.succeed();
    }

    private static LegacyRandomSource alwaysGrow() {
        return new LegacyRandomSource(0) { @Override public int nextInt(int bound) { return 0; } };
    }

    private static void afterLighting(GameTestHelper test, java.util.function.Consumer<GameTestHelper> assertions) {
        test.getLevel().setBlockAndUpdate(test.absolutePos(new BlockPos(4, 5, 4)), Blocks.GLOWSTONE.defaultBlockState());
        test.runAfterDelay(8, () -> assertions.accept(test));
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
