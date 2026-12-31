package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class MotionNeo180Tests {
    @GameTest(template="hand_meadow",batch="motion259_detour",timeoutTicks=170)
    public static void repeatedFailureColoursOnlyItsOwnDetour(GameTestHelper t) {
        Motion160Tests.failedStopAndVerifiedDetour(t);
    }

    @GameTest(template="hand_meadow",batch="motion259_interrupt")
    public static void staggeredExpressionSurvivesInterruption(GameTestHelper t) {
        Motion160Tests.independentEyeJawAndShoulderRecovery(t);
    }

    @GameTest(template="hand_meadow",batch="motion259_care")
    public static void wearyHelperComfortsMourner(GameTestHelper t) {
        Motion180Checks.care(t);
    }

    @GameTest(template="hand_meadow",batch="motion259_afterthought")
    public static void mixedExpressionsTrailTheGesture(GameTestHelper t) {
        Motion180Checks.afterthoughts(t);
    }

    @GameTest(template="hand_meadow",batch="motion180_retry")
    public static void repeatedSetbackTurnsIntoResolve(GameTestHelper t) {
        Motion180Checks.persist(t);
    }

    @GameTest(template="hand_meadow",batch="motion219_empathy")
    public static void listenerRespondsToVisiblePartner(GameTestHelper t) {
        Motion180Checks.empathy(t);
    }

    @GameTest(template="hand_meadow",batch="motion219_interruption")
    public static void mixedFeelingsSurviveTwoInterruptions(GameTestHelper t) {
        Motion180Checks.interruption(t);
    }

    @GameTest(template="hand_meadow",batch="motion229_history")
    public static void pastDoubtsSlowAcceptanceOfHelp(GameTestHelper t) {
        Motion180Checks.history(t);
    }

    @GameTest(template="hand_meadow",batch="motion229_reward")
    public static void favouriteWorkLingersOnlyOnSuccess(GameTestHelper t) {
        Motion180Checks.achievement(t);
    }

    @GameTest(template="hand_meadow",batch="motion229_trust")
    public static void reconciliationDiffersFromEmbarrassment(GameTestHelper t) {
        Motion180Checks.reconciliation(t);
    }

    @GameTest(template="hand_meadow",batch="motion180_help")
    public static void helpReleasesTensionWithoutClaimingSuccess(GameTestHelper t) {
        Motion180Checks.support(t);
    }

    @GameTest(template="hand_meadow",batch="motion180_lesson",timeoutTicks=140)
    public static void relevantAdviceSettlesAfterBothTurns(GameTestHelper t) {
        Motion180Checks.lesson(t);
    }

    @GameTest(template="hand_meadow",batch="motion180_interrupt")
    public static void dangerCancelsTheAcknowledgement(GameTestHelper t) {
        Motion180Checks.interrupt(t);
    }

    @GameTest(template="hand_meadow",batch="motion210_personality")
    public static void confidenceChangesVerificationAndPresentation(GameTestHelper t) {
        Motion180Checks.personality(t);
    }

    @GameTest(template="hand_meadow",batch="motion210_sightline")
    public static void eyesLeadAcrossTurnsAndMixedFeelings(GameTestHelper t) {
        Motion180Checks.sightline(t);
    }

    @GameTest(template="hand_meadow",batch="motion210_advice")
    public static void verifiedAdviceChangesExpression(GameTestHelper t) {
        Motion180Checks.advisor(t,true);
    }
}
