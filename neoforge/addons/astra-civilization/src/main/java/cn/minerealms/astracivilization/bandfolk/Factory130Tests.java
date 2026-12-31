package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class Factory130Tests {
    @GameTest(template="hand_meadow",batch="drum130",timeoutTicks=1600)
    public static void drumToWire(GameTestHelper t) {
        if (!Response.gt()) { t.succeed(); return; }
        GeneratorChecks.drumOrder(t);
    }

    @GameTest(template="hand_meadow",batch="drumAccess130")
    public static void drumReserveAndRevocation(GameTestHelper t) {
        if (!Response.gt()) { t.succeed(); return; }
        DrumChecks.powerEvidence(t);
        DrumChecks.revoke(t);
    }

    @GameTest(template="hand_meadow",batch="waterFirst130")
    public static void oxygenBeforeDiesel(GameTestHelper t) {
        if (!Response.gt() || !ModList.get().isLoaded("immersiveastra")) { t.succeed(); return; }
        DrumChecks.oxygen(t);
    }

    @GameTest(template="hand_meadow",batch="bucketRelay130")
    public static void relayWithSpentBucket(GameTestHelper t) {
        if (!Response.gt() || !ModList.get().isLoaded("immersiveastra")) { t.succeed(); return; }
        DrumChecks.relay(t);
    }
}
