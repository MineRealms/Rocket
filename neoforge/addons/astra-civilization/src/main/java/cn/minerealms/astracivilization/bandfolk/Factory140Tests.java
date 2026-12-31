package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class Factory140Tests {
    @GameTest(template="hand_meadow",batch="load140",timeoutTicks=1600)
    public static void loadShedsToDiesel(GameTestHelper t) {
        if (!Response.gt()) { t.succeed(); return; }
        GeneratorChecks.powerLoad(t);
    }

    @GameTest(template="hand_meadow",batch="meter140")
    public static void risingGridThenStall(GameTestHelper t) {
        if (!Response.gt() || !ModList.get().isLoaded("immersiveastra")) { t.succeed(); return; }
        PowerChecks.recheck(t);
    }

    @GameTest(template="hand_meadow",batch="gap140")
    public static void meterIgnoresOfflineGap(GameTestHelper t) {
        if (!Response.gt()) { t.succeed(); return; }
        PowerChecks.interruptions(t);
    }

    @GameTest(template="hand_meadow",batch="spare140")
    public static void chooseFuelOverLastCharge(GameTestHelper t) {
        if (!Response.gt()) { t.succeed(); return; }
        PowerChecks.lastCharge(t);
    }

    @GameTest(template="hand_meadow",batch="reserve140")
    public static void preserveUniqueOxygenCarrier(GameTestHelper t) {
        if (!Response.gt()) { t.succeed(); return; }
        PowerChecks.coverage(t);
    }
}
