package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class Factory120Tests {
    @GameTest(template="hand_meadow",batch="generator120",timeoutTicks=1500)
    public static void switchFeedersAfterPickup(GameTestHelper t) {
        if (!Response.gt()) { t.succeed(); return; }
        GeneratorChecks.run(t,false,true,true);
    }

    @GameTest(template="hand_meadow",batch="generatorAuth120")
    public static void noAuthorityNoFuel(GameTestHelper t) {
        if (!Response.gt()) { t.succeed(); return; }
        GeneratorChecks.authority(t);
    }

    @GameTest(template="hand_meadow",batch="sharedOutage120")
    public static void sharedOutageOnePickup(GameTestHelper t) {
        if (!Response.gt()) { t.succeed(); return; }
        GeneratorChecks.sharedOutage(t);
    }
}
