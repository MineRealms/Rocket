package cn.minerealms.ImmersiveAstra.civilization;

import net.minecraft.world.entity.PathfinderMob;

/** Post-sampling exercise. The scripted outcomes do not contribute to the throughput figures. */
public final class PracticeTrial {
    private PracticeTrial() {}

    private static void practice(PathfinderMob actor, boolean success) {
        var book=actor.getPersistentData().getCompound("AstraResidentLessons");
        book.getCompound("Interests").getCompound("MAKE").putLong("At",actor.level().getGameTime()-620);
        ResidentBehavior.social(actor).practiced("MAKE",success);
    }

    public static void prepare(PathfinderMob actor) {
        practice(actor,false);
        practice(actor,false);
        practice(actor,true);
        var data=actor.getPersistentData();
        var chapter=data.getCompound("AstraResidentLessons").getCompound("Breakthroughs").getCompound("MAKE");
        if (!chapter.contains("First") || chapter.getInt("Recovered")<1 || chapter.getBoolean("Reconsider"))
            throw new AssertionError("No recovery "+actor.getUUID());
        data.putLong("TrialMastery150",chapter.getLong("First"));
    }

    public static void verify(PathfinderMob actor) {
        var data=actor.getPersistentData();
        var chapter=data.getCompound("AstraResidentLessons").getCompound("Breakthroughs").getCompound("MAKE");
        long first=data.getLong("TrialMastery150");
        if (!chapter.contains("First") || chapter.getLong("First")!=first || chapter.getInt("Recovered")<1)
            throw new AssertionError("Missing first breakthrough "+actor.getUUID());
        // The first new setback starts a streak, the second changes the long-term judgement.
        practice(actor,false);
        practice(actor,false);
        if (chapter.getLong("First")!=first || !chapter.getBoolean("Reconsider"))
            throw new AssertionError("Ignored new counterexample "+actor.getUUID());
        data.remove("TrialMastery150");
    }
}
