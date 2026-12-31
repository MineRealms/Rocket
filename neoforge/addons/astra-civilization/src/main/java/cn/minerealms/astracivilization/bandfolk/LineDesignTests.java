package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class LineDesignTests {
    @GameTest(template="hand_meadow",batch="line_design")
    public static void targetRateAndLimits(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) LineDesignChecks.limits(t); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="line_design_build",timeoutTicks=1800)
    public static void buildParallelWire(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) LineDesignChecks.build(t); else t.succeed();
    }
}
