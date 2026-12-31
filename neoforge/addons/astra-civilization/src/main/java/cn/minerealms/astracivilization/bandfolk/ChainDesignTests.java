package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class ChainDesignTests {
    @GameTest(template="hand_meadow",batch="chain_planning")
    public static void planFromStock(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) ChainDesignChecks.stock(t); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="chain_production",timeoutTicks=2300)
    public static void buildFromRaw(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) ChainDesignChecks.build(t,false); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="chain_branch",timeoutTicks=3000)
    public static void buildAlloy(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) ChainDesignChecks.build(t,true); else t.succeed();
    }
}
