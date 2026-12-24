package qa;

import cn.minerealms.ImmersiveAstra.civilization.ResidentGameTests;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("iafood")
@PrefixGameTestTemplate(false)
public final class ResidentFoodIntegrationTests {
    @GameTest(template = "habitat", timeoutTicks = 160)
    public static void residentCommissionUsesRealMaterials(GameTestHelper test) {
        ResidentGameTests.localProductionOnDemand(test);
    }

    @GameTest(template = "habitat", timeoutTicks = 160)
    public static void residentBarterPreservesBothPockets(GameTestHelper test) {
        ResidentGameTests.barterUsesLocalPocketsAndMechanicalSpares(test);
    }

    @GameTest(template = "farm", timeoutTicks = 160)
    public static void promisedMealsRequireActualDelivery(GameTestHelper test) {
        socialTest(test, "promiseAndRestitution");
    }

    @GameTest(template = "farm", timeoutTicks = 160)
    public static void foreignMealSaleKeepsPaymentAndSuspension(GameTestHelper test) {
        socialTest(test, "marketPause");
    }

    @GameTest(template = "farm", timeoutTicks = 160)
    public static void paidMealCommissionPreservesInventoryAndLedger(GameTestHelper test) {
        socialTest(test, "paidCommissionUsesFinalInventoryCapacity");
    }

    @GameTest(template = "farm", timeoutTicks = 160)
    public static void delayedMealPromiseUsesCurrentRecipe(GameTestHelper test) {
        socialTest(test, "cookedMealPromisePreparesWithoutBuyerAndDelivers");
    }

    private static void socialTest(GameTestHelper test, String method) {
        try {
            Class.forName("cn.minerealms.astracivilization.bandfolk.CallingTests")
                    .getMethod(method, GameTestHelper.class).invoke(null, test);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Resident food integration: " + method, error);
        }
    }

    private ResidentFoodIntegrationTests() {}
}
