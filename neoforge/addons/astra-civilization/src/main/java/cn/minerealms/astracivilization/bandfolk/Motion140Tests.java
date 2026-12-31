package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcGaze;
import cn.minerealms.astracivilization.storage.NpcNuance;
import cn.minerealms.astracivilization.storage.ResidentPose;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Sample the actual public expression clocks without loading a renderer. */
@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Motion140Tests {
    private static final int GRIEF=1, WARM=2, TENSE=4, SCAN=8, THINK=16, TIRED=32, TALK=256;

    private static NpcGaze at(String key,int age,int style,int cues) {
        var p=new ResidentPose(key,1,age,style,"NONE",255,false,cues,0,36);
        return NpcGaze.sample(p,1,age,0);
    }

    private static HandEntity worker(GameTestHelper t) {
        var hand=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        hand.setProfession(BandData.Profession.HAULER);
        hand.setNoAi(true);
        return hand;
    }

    @GameTest(template="hand_meadow",batch="motion140_pride")
    public static void achievementUsesItsRealClockAndYieldsToDanger(GameTestHelper t) {
        // Off-duty residents correctly show fatigue at night.
        t.getLevel().setDayTime(3000);
        var courier=worker(t);
        var client=worker(t);
        client.mind.social.receipt(courier.mind.social,true);
        var feelings=courier.getPersistentData().getCompound("AstraFeelings");
        var before=feelings.copy();
        var expression=ResidentPose.read(courier);
        t.assertTrue(expression.mood().equals("PRIDE") && expression.age()==0 && expression.grateful()
                && before.equals(feelings),"The courier did not own the achievement or reading it wrote a new one "+expression);
        var loaded=worker(t);
        loaded.load(courier.saveWithoutId(new CompoundTag()));
        var restored=ResidentPose.read(loaded);
        t.assertTrue(restored.mood().equals("PRIDE") && !restored.speaking(),"Reload turned an achievement into a greeting");
        long now=t.getLevel().getGameTime();
        feelings.putLong("PrideAt",now+1);
        t.assertFalse(ResidentPose.read(courier).mood().equals("PRIDE"),"A future achievement was performed");
        feelings.putLong("PrideAt",now-80);
        t.assertFalse(ResidentPose.read(courier).mood().equals("PRIDE"),"The achievement did not settle");
        loaded.setHealth(1);
        t.assertTrue(ResidentPose.read(loaded).mood().equals("FEAR") && !ResidentPose.read(loaded).grateful(),
                "Pride displaced a critical injury");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion140_expression")
    public static void discoveryDiffersFromThinkingAndBoasting(GameTestHelper t) {
        var inspect=at("LEARNED",5,1,THINK);
        var insight=at("LEARNED",14,1,THINK);
        var show=at("LEARNED",24,1,THINK);
        var think=at("THINKING",10,1,THINK);
        t.assertTrue(inspect.y()>.6f && insight.y()<-.7f && insight.brow()>.9f && insight.jaw()>.8f
                && !inspect.motion().usesArms() && show.motion().left()>1 && show.motion().turn()>.1f
                && think.motion().fold()>.5f && think.motion().left()>1.5f && show.motion().fold()==0,
                "The demonstration, discovery and chin rest shared one motion");
        var modest=at("PRIDE",24,0,WARM);
        var bold=at("PRIDE",24,2,WARM);
        t.assertTrue(modest.y()>.5f && bold.y()<0 && modest.motion().lift()<bold.motion().lift()
                && modest.motion().left()<bold.motion().left() && bold.corner(1)>bold.corner(-1)
                && at("PRIDE",60,2,WARM).motion()==NpcNuance.Motion.STILL,
                "Personality did not affect the expression or the flourish repeated");
        t.succeed();
    }

    private static NpcGaze line(int tick,int style,boolean speaking) {
        var p=new ResidentPose("CALM",0,180,style,"NOD",tick,speaking,TALK,0,36);
        return NpcGaze.sample(p,1,240+tick,0);
    }

    @GameTest(template="hand_meadow",batch="motion140_voice")
    public static void articulationAccentsAndListeningStayInStep(GameTestHelper t) {
        var first=line(2,2,true);
        var round=line(7,2,true);
        var pause=line(12,2,true);
        var listener=line(7,2,false);
        t.assertTrue(first.voice().open()>round.voice().open() && first.voice().round()<0
                && round.voice().round()>.7f && round.motion().usesArms() && pause.voice().open()==0
                && pause.voice().emphasis()>0 && listener.voice()==NpcGaze.Voice.SILENT
                && listener.motion().lean()>round.motion().lean(),"Speech, pause or listening lost its timing");
        t.assertTrue(line(23,0,true).voice()==NpcGaze.Voice.SILENT && line(23,2,true).voice().open()>.8f
                && line(30,2,true).voice()==NpcGaze.Voice.SILENT && first.equals(line(2,2,true)),
                "A reserved speaker ran on, failed to yield, or a second pass advanced the mouth");
        t.succeed();
    }

    private static NpcGaze interrupt(NpcGaze old,int dt,boolean urgent) {
        var p=new ResidentPose(urgent?"FEAR":"CALM",urgent?1:0,dt,1,"NONE",255,false,
                urgent?SCAN|TENSE:0,0,dt,23,old);
        return NpcGaze.sample(p,1,45+dt,0);
    }

    @GameTest(template="hand_meadow",batch="motion140_interruption")
    public static void interruptedGestureLowersOnceFromItsVisiblePose(GameTestHelper t) {
        var rub=at("EMBARRASSED",23,1,0);
        var midway=interrupt(rub,4,false);
        t.assertTrue(rub.motion().left()>2 && rub.motion().turn()<0 && rub.y()>.7f
                && interrupt(rub,0,false).motion().equals(rub.motion()) && midway.motion().left()>0
                && midway.motion().left()<rub.motion().left() && interrupt(rub,9,false).motion()==NpcNuance.Motion.STILL,
                "The withdrawing hand snapped or lingered");
        t.assertTrue(interrupt(midway,0,true).motion().equals(midway.motion())
                && interrupt(midway,4,true).motion().fold()==0 && interrupt(null,3,false).motion()==NpcNuance.Motion.STILL,
                "A rapid change reused the wrong pose or invented an unseen motion");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion140_care")
    public static void concernReturnsToThePatientAndCompanySoftensAnxiety(GameTestHelper t) {
        var check=at("HELP",8,1,0);
        var meet=at("HELP",22,1,0);
        var anxious=at("CALM",12,1,TENSE);
        var company=at("CALM",12,1,TENSE|WARM);
        t.assertTrue(check.y()>.7f && meet.y()<-.5f && meet.motion().lean()>.1f && meet.motion().right()>.6f
                && anxious.motion().fold()>.5f && company.motion().fold()<anxious.motion().fold()
                && anxious.lift()<0 && anxious.motion().exhale()==0,"A check became a panic or ignored company");
        t.assertTrue(at("LOSS",35,1,GRIEF).motion().fold()>.5f && at("LOSS",35,1,GRIEF).motion().open()<0
                && at("RELIEVED",30,1,0).motion().open()>.15f && at("TIRED",132,1,TIRED).motion().usesArms(),
                "Grief, relief and recovering from a nod-off used the same body language");
        t.succeed();
    }
}
