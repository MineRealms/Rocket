package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class CommissionTests {
    @GameTest(template="hand_meadow",batch="commission_reactor",timeoutTicks=2800)
    public static void dualReaction(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) CommissionChecks.reaction(t); else t.succeed();
    }
    @GameTest(template="hand_meadow",batch="commission_blueprint")
    public static void fluidBlueprint(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) CommissionChecks.blueprint(t); else t.succeed();
    }
    @GameTest(template="hand_meadow",batch="commission_trial",timeoutTicks=1900)
    public static void trialReceipt(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) CommissionChecks.run(t,false); else t.succeed();
    }
    @GameTest(template="hand_meadow",batch="commission_drum",timeoutTicks=1700)
    public static void fluidReceipt(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) CommissionChecks.run(t,true); else t.succeed();
    }
}
