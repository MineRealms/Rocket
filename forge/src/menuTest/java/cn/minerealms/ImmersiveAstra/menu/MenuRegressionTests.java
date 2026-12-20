package cn.minerealms.ImmersiveAstra.menu;

import cn.minerealms.ImmersiveAstra.expedition.ExpeditionMenuGameTests;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeGameTests;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("iamenu")
@PrefixGameTestTemplate(false)
public final class MenuRegressionTests {
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void expeditionAuthorityAndSnapshot(GameTestHelper test) {
        ExpeditionMenuGameTests.authorityAndSnapshot(test);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void exchangeStorageTransfersAndRevokedAccess(GameTestHelper test) {
        ExchangeGameTests.storageTransfersAndRevokedAccess(test);
    }
}
