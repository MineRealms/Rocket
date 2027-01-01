package cn.minerealms.ImmersiveAstra.civilization;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("immersiveastra")
@PrefixGameTestTemplate(false)
public final class ResidentMotion210Tests {
    @GameTest(template="drift_empty",batch="resident289_motion",timeoutTicks=140)
    public static void residentsCheckTheirEarlierPatient(GameTestHelper t) {
        ResidentMotionChecks.twoPatients(t);
    }

    @GameTest(template="drift_empty",batch="resident279_motion")
    public static void residentsHesitateWhenTrustStartsToReturn(GameTestHelper t) {
        ResidentMotionChecks.guardedThanks(t);
    }

    @GameTest(template="drift_empty",batch="resident210_motion")
    public static void residentsVerifyResultsBeforeRelaxing(GameTestHelper t) {
        ResidentMotionChecks.retry(t);
    }
}
