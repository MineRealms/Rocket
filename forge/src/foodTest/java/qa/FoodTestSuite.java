package qa;

import cn.minerealms.ImmersiveAstra.environment.settlement.ProvisionCounterGameTests;
import cn.minerealms.ImmersiveAstra.frontier.agriculture.AgricultureGameTests;
import java.lang.reflect.InvocationTargetException;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("iafood")
@PrefixGameTestTemplate(false)
public final class FoodTestSuite {
    @GameTest(template="habitat", timeoutTicks=160) public static void autonomousSupplies(GameTestHelper t) {
        cn.minerealms.ImmersiveAstra.civilization.FarmConservationGameTests.autonomousFarmRequiresSeedsAndHoeBeforeHarvest(t);
    }
    @GameTest(template="habitat") public static void nativeHydroponics(GameTestHelper t) {
        AgricultureGameTests.closedBedsConsumeWaterAtMaturity(t);
    }
    @GameTest(template="habitat") public static void fluidConservation(GameTestHelper t) {
        AgricultureGameTests.fluidInputConservesPartialWaterAndReloads(t);
    }
    @GameTest(template="habitat") public static void ordinaryCrops(GameTestHelper t) {
        AgricultureGameTests.ordinaryCropsUseBedWaterAndWaterPlantsStayExcluded(t);
    }
    @GameTest(template="habitat") public static void richSoil(GameTestHelper t) {
        AgricultureGameTests.farmerDelightFarmlandSupportsNativeCrops(t);
    }
    @GameTest(template="habitat") public static void actualMars(GameTestHelper t) {
        AgricultureGameTests.nativeCavesGrowOnActualMarsWhileWheatStillNeedsHabitat(t);
    }
    @GameTest(template="habitat") public static void machineRecipes(GameTestHelper t) {
        AgricultureGameTests.kitchenRoutesRespectInstalledMods(t);
    }
    @GameTest(template="habitat") public static void provisionIngredients(GameTestHelper t) {
        ProvisionCounterGameTests.taggedIngredientsRequireRealStockAndFuel(t);
    }
    @GameTest(template="farm") public static void hiredHarvest(GameTestHelper t) {
        hired(t, "farmhandReplantsOnlyAuthorizedMatureCrop");
    }
    @GameTest(template="farm", timeoutTicks=180) public static void seedTripReload(GameTestHelper t) {
        hired(t, "farmhandCarriesRealSeedAcrossReload");
    }
    @GameTest(template="farm", timeoutTicks=180) public static void revokedSeedTrip(GameTestHelper t) {
        hired(t, "farmhandKeepsSeedWhenFarmPermissionIsRevoked");
    }
    @GameTest(template="farm", timeoutTicks=180) public static void emptySoilAndLock(GameTestHelper t) {
        hired(t, "farmhandPlantsEmptySoilButRespectsChestLock");
    }
    @GameTest(template="farm") public static void compatibleMeals(GameTestHelper t) {
        food(t, "modMealsAndQualityRespectSpecialSafeguards");
    }
    @GameTest(template="farm") public static void foodMetadata(GameTestHelper t) {
        food(t, "foodTransfersPreserveMetadataAndCapacity");
    }
    @GameTest(template="farm") public static void completionAndContainers(GameTestHelper t) {
        food(t, "completedMealsKeepContainersAndRealEffects");
    }
    @GameTest(template="farm") public static void persistentVariety(GameTestHelper t) {
        food(t, "varietyIsBoundedAndSurvivesEntityReload");
    }
    @GameTest(template="farm", timeoutTicks=260) public static void soupAndCookingFuel(GameTestHelper t) {
        food(t, "kitchenPreparesSoupAndRequiresActualCookingFuel");
    }
    @GameTest(template="farm") public static void currentRecipesAndRemainders(GameTestHelper t) {
        food(t, "kitchenUsesCurrentRecipesInputsRemaindersAndPayment");
    }
    private static void hired(GameTestHelper t, String method) {
        invoke(t, "cn.minerealms.astracivilization.bandfolk.HandOccupationGameTests", method);
    }
    private static void food(GameTestHelper t, String method) {
        invoke(t, "cn.minerealms.astracivilization.storage.NpcFoodGameTests", method);
    }
    private static void invoke(GameTestHelper t, String type, String method) {
        try {
            Class.forName(type).getMethod(method, GameTestHelper.class).invoke(null, t);
        } catch (InvocationTargetException error) {
            if (error.getCause() instanceof RuntimeException cause) throw cause;
            if (error.getCause() instanceof Error cause) throw cause;
            throw new IllegalStateException(error.getCause());
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(type + "." + method, error);
        }
    }
}
