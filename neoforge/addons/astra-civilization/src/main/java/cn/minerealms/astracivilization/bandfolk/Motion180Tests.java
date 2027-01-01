package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Motion180Tests {
    @GameTest(template="hand_meadow",batch="motion289_focus")
    public static void newSpeakerChangesTheFirstSyllable(GameTestHelper t) {
        Motion180Checks.redirectSpeech(t);
    }

    @GameTest(template="hand_meadow",batch="motion289_care",timeoutTicks=140)
    public static void medicChecksBothVisiblePatients(GameTestHelper t) {
        Motion180Checks.twoPatients(t);
    }

    @GameTest(template="hand_meadow",batch="motion289_rhythm")
    public static void eyesLeadTheTurnBetweenPatients(GameTestHelper t) {
        Motion180Checks.careRhythm(t);
    }

    @GameTest(template="hand_meadow",batch="motion279_repair")
    public static void onlyTheOriginalHelperCanPromptGuardedThanks(GameTestHelper t) {
        Motion180Checks.guardedThanks(t);
    }

    @GameTest(template="hand_meadow",batch="motion279_reaction")
    public static void guardedSmileCatchesBeforeTheHandOpens(GameTestHelper t) {
        Motion180Checks.dividedReaction(t);
    }

    @GameTest(template="hand_meadow",batch="motion279_reply")
    public static void visibleConcernChangesTheReply(GameTestHelper t) {
        Motion180Checks.answering(t);
    }

    @GameTest(template="hand_meadow",batch="motion269_apology")
    public static void missedHandoverHesitatesBeforeMakingAmends(GameTestHelper t) {
        Motion180Checks.apology(t);
    }

    @GameTest(template="hand_meadow",batch="motion269_restraint")
    public static void heldSmileBreaksBeforeDelayedRelease(GameTestHelper t) {
        Motion180Checks.restraint(t);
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
        Motion180Checks.advisor(t,false);
    }
}
