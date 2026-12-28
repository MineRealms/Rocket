package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcLifeMap;
import cn.minerealms.astracivilization.storage.ResidentPose;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class MotionNeo160Tests {
    private static HandEntity hand(GameTestHelper t,int x) {
        var actor = (HandEntity)t.spawnWithNoFreeWill(EntityType.VILLAGER,new BlockPos(x,1,4));
        // removeFreeWill only clears vanilla goals. The hand's independent
        // village routine could walk out of range during the 31-tick lesson.
        actor.setNoAi(true);
        actor.setSilent(false);
        return actor;
    }

    @GameTest(template="hand_meadow",batch="motion160_neo_greeting")
    public static void dangerCancelsTheGreetingAndDoesNotReplayIt(GameTestHelper t) {
        var actor = hand(t,3);
        ResidentPose.greet(actor);
        t.assertTrue(ResidentPose.read(actor).speaking(),"A real interaction did not open the mouth clock");
        actor.setHealth(1);
        var panic = ResidentPose.read(actor);
        t.assertTrue(panic.scanning() && !panic.speaking() && panic.gesture().equals("NONE"),"Greeting survived danger");
        actor.setHealth(actor.getMaxHealth());
        var safe = ResidentPose.read(actor);
        t.assertTrue(safe.relieved() && !safe.speaking() && !safe.scanning(),"Recovery replayed a cancelled greeting");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion160_neo_lesson")
    public static void realLessonHasTwoTurnsAndCancelsOnBothSides(GameTestHelper t) {
        var mentor = hand(t,3);
        var pupil = hand(t,5);
        NpcLifeMap.learn(mentor,"GATHER",true,25);
        t.runAfterDelay(2,()->{
            NpcLifeMap.learn(mentor,"GATHER",true,22);
            t.assertTrue(NpcLifeMap.consult(pupil,mentor),"The demonstration did not reach the nearby pupil");
            var first = ResidentPose.read(mentor);
            var second = ResidentPose.read(pupil);
            t.assertTrue(first.inConversation() && first.speaking() && !first.respondent()
                    && second.listening() && second.respondent() && first.hasBearing() && second.hasBearing()
                    && Math.abs(first.partnerYaw()-second.partnerYaw())==180,"Missing speaker, listener or bearing");
            t.runAfterDelay(32,()->{
                var answer = ResidentPose.read(pupil);
                var listening = ResidentPose.read(mentor);
                t.assertTrue(answer.speaking() && answer.respondent() && listening.listening()
                                && answer.conversationAge()==listening.conversationAge(),
                        "Second speaker missed their turn: pupil="+answer+", mentor="+listening
                                +", separation²="+pupil.distanceToSqr(mentor)+", elapsed="
                                +(t.getLevel().getGameTime()-pupil.getPersistentData().getCompound("AstraLifeMap").getLong("Talked")));
                pupil.setHealth(1);
                t.assertTrue(!ResidentPose.read(mentor).inConversation() && ResidentPose.read(pupil).scanning(),
                        "Partner ignored danger");
                pupil.setHealth(pupil.getMaxHealth());
                t.assertTrue(!ResidentPose.read(pupil).inConversation() && !ResidentPose.read(mentor).inConversation(),
                        "An interrupted lesson replayed");
                t.succeed();
            });
        });
    }

    @GameTest(template="hand_meadow",batch="motion160_neo_achievement")
    public static void aRealSetbackAndRecoveryUseTheChapterClock(GameTestHelper t) {
        var actor = hand(t,3);
        NpcLifeMap.learn(actor,"GATHER",false,24);
        var doubt = ResidentPose.read(actor);
        t.assertTrue(doubt.doubtful() && doubt.thinking(),"The resident did not consider the failed attempt");
        NpcLifeMap.learn(actor,"GATHER",true,26);
        t.assertTrue(ResidentPose.read(actor).mood().equals("PRIDE"),"The successful retry was not acknowledged");
        t.runAfterDelay(5,()->{
            NpcLifeMap.learn(actor,"GATHER",true,21);
            var later = ResidentPose.read(actor);
            t.assertTrue(later.mood().equals("PRIDE") && later.age()>=5 && !later.speaking(),
                    "An ordinary repetition restarted the achievement");
            var data = actor.getPersistentData().getCompound("AstraLifeMap");
            data.putLong("ImportantAt",t.getLevel().getGameTime()+1);
            t.assertTrue(!ResidentPose.read(actor).mood().equals("PRIDE"),"Displayed a future achievement");
            t.succeed();
        });
    }
}
