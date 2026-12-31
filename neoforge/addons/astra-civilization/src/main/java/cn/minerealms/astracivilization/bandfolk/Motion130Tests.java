package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcGaze;
import cn.minerealms.astracivilization.storage.NpcNuance;
import cn.minerealms.astracivilization.storage.ResidentPose;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Public pose clocks shared by both renderers. No client model on a dedicated server. */
@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Motion130Tests {
    // Published pose flags. The new motion must work with the original payload.
    private static final int GRIEF=1, ALARM=4|8, TIRED=32, TALK=256;

    private static ResidentPose pose(String mood,int age,int cues) {
        return new ResidentPose(mood,1,age,1,"NONE",255,false,cues,0,36);
    }

    private static NpcGaze at(String mood,int age,int cues) {
        return NpcGaze.sample(pose(mood,age,cues),1,age+30,0);
    }

    @GameTest(template="hand_meadow",batch="motion130_thought")
    public static void eyesLeadAComparisonAndHandsAlternate(GameTestHelper t) {
        var recall=at("THINKING",3,0);
        var confirm=at("THINKING",18,0);
        t.assertTrue(recall.x()>.6f && recall.y()<0 && recall.follow()==0
                && confirm.x()<-.6f && confirm.y()>0 && confirm.convergence()>recall.convergence()
                && at("THINKING",10,0).motion().pitch()<0 && at("THINKING",20,0).motion().pitch()>0,
                "Recall and rechecking did not precede the nod");
        var first=at("DOUBT",12,0).motion();
        var next=at("DOUBT",28,0).motion();
        var mirror=NpcGaze.sample(pose("DOUBT",12,0),0,42,0).motion();
        t.assertTrue(first.left()>first.right() && next.left()<next.right() && first.roll()*next.roll()<0
                && first.left()==mirror.right() && first.roll()==-mirror.roll()
                && at("DOUBT",50,0).motion()==NpcNuance.Motion.STILL,"Comparison held the same hand "+first+" / "+next);
        var boundary=NpcGaze.sample(pose("DOUBT",22,0),1,52,1);
        t.assertTrue(boundary.equals(at("DOUBT",23,0)) && at("DOUBT",23,0).equals(boundary),
                "Sampling a second pass or crossing a tick advanced the motion");
        t.succeed();
    }

    private static NpcGaze recover(NpcGaze last,int dt) {
        var p=new ResidentPose("CALM",0,dt,1,"NONE",255,false,0,ALARM<<15,dt,10,last);
        return NpcGaze.sample(p,1,40+dt,0);
    }

    @GameTest(template="hand_meadow",batch="motion130_alarm")
    public static void searchThenReleaseOnlyAfterWitnessedDanger(GameTestHelper t) {
        var actor=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        actor.setProfession(BandData.Profession.TRADER);
        actor.setHealth(1);
        var alarm=ResidentPose.read(actor);
        t.assertTrue(alarm.scanning() && alarm.tense() && alarm.mood().equals("FEAR"),
                "Critical injury did not supply a search cue "+alarm);
        var eyes=pose(alarm.mood(),18,alarm.cues());
        t.assertTrue(NpcNuance.lookout(eyes,1,0,true)>.9f && NpcNuance.lookout(eyes,1,0,false)==0
                && NpcNuance.lookout(pose("FEAR",26,ALARM),1,0,false)>.9f
                && NpcNuance.lookout(pose("FEAR",44,ALARM),1,0,true)<-.7f
                && NpcNuance.lookout(pose("ANGER",26,ALARM),1,0,true)==0
                && at("ANGER",19,ALARM).motion().lean()>0 && at("ANGER",19,ALARM).convergence()>.25f,
                "Alarm sweep failed to lead the turn or displaced a defender's aim");
        var brace=at("FEAR",10,ALARM);
        var ease=recover(brace,15);
        t.assertTrue(brace.motion().usesArms() && recover(brace,0).motion().equals(brace.motion())
                && !ease.motion().usesArms() && ease.motion().lift()<0 && ease.motion().exhale()>.9f
                && recover(brace,35).motion()==NpcNuance.Motion.STILL
                && recover(null,15).motion()==NpcNuance.Motion.STILL,
                "The release was lost, repeated, or invented for a new viewer "+ease);
        var again=new ResidentPose("FEAR",1,5,1,"NONE",255,false,ALARM,0,5,15,ease);
        t.assertTrue(NpcGaze.sample(again,1,60,0).motion().exhale()==0 && actor.getTarget()==null,
                "A renewed emergency inherited the release or changed the target");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion130_emotion")
    public static void griefAndDrowsinessFollowDifferentClocks(GameTestHelper t) {
        var catchBreath=at("LOSS",14,GRIEF);
        var bow=at("LOSS",35,GRIEF);
        t.assertTrue(catchBreath.jaw()>.5f && catchBreath.motion().lift()>0
                && bow.motion().pitch()>.1f && bow.motion().lift()<0 && bow.lift()<0
                && at("LOSS",140,GRIEF).motion()==NpcNuance.Motion.STILL,
                "A loss never settled into a quiet posture");
        t.assertTrue(at("JOY",11,0).motion().usesArms() && at("JOY",11,0).lift()>0
                && !at("JOY",11,GRIEF).motion().usesArms() && at("JOY",11,GRIEF).lift()==0,
                "A greeting replaced mourning with a celebration");
        var tired=at("TIRED",111,TIRED);
        t.assertTrue(tired.lid(0)>.9f && tired.motion().pitch()>.2f
                && at("TIRED",122,TIRED).motion().pitch()<0 && at("TIRED",111+218,TIRED).motion().equals(tired.motion())
                && at("TIRED",25,TIRED).motion()==NpcNuance.Motion.STILL,
                "The head drop ran into the yawn or drifted off the fatigue clock");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion130_conversation")
    public static void speakerYieldsToListenerAndToDanger(GameTestHelper t) {
        var speaker=new ResidentPose("CALM",0,200,1,"NOD",9,true,TALK,0,36);
        var listener=new ResidentPose("CALM",0,200,1,"NOD",9,false,TALK,0,36);
        var end=new ResidentPose("CALM",0,200,1,"NOD",30,true,TALK,0,36);
        var urgent=new ResidentPose("FEAR",1,9,1,"NOD",9,true,TALK|ALARM,0,36);
        var reply=NpcGaze.sample(speaker,1,50,0).motion();
        var attend=NpcGaze.sample(listener,1,50,0).motion();
        t.assertTrue(reply.usesArms() && !attend.usesArms() && attend.lean()>reply.lean()
                && !NpcGaze.sample(end,1,71,0).motion().usesArms()
                && NpcGaze.sample(urgent,1,50,0).motion().equals(at("FEAR",9,ALARM).motion()),
                "The listener mimicked the speaker or a social gesture overrode danger");
        t.assertTrue(NpcGaze.sample(ResidentPose.CALM,1,35,0)==NpcGaze.STILL,
                "A quiet resident allocated another expression");
        t.succeed();
    }
}
