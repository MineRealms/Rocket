package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcGaze;
import cn.minerealms.astracivilization.storage.NpcLifeMap;
import cn.minerealms.astracivilization.storage.NpcNuance;
import cn.minerealms.astracivilization.storage.ResidentPose;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Motion170Tests {
    private static HandEntity carrier(GameTestHelper t) {
        t.getLevel().setDayTime(3000);
        var actor=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        actor.setProfession(BandData.Profession.HAULER);
        actor.setNoAi(true);
        return actor;
    }

    private static NpcGaze frame(ResidentPose pose,int style,int age,float partial) {
        var p=new ResidentPose(pose.mood(),1,age,style,"NONE",255,false,pose.cues(),0,36);
        return NpcGaze.sample(p,1,age+90,partial);
    }

    @GameTest(template="hand_meadow",batch="motion170_check")
    public static void aRealRetryReleasesBeforeTheSmile(GameTestHelper t) {
        var actor=carrier(t);
        NpcLifeMap.learn(actor,"HAUL",false,24);
        var blocked=ResidentPose.read(actor);
        t.assertTrue(blocked.workingThrough() && blocked.doubtful() && blocked.thinking()
                && !blocked.practiced() && !blocked.speaking(),"Missing setback "+blocked);
        var reach=frame(blocked,1,8,0);
        var wait=frame(blocked,1,16,0);
        var other=frame(blocked,1,29,0);
        t.assertTrue(reach.x()>.7f && reach.motion().left()>1 && wait.motion().fold()>.45f
                && wait.response().press()>.68f && wait.tension()>.65f && other.x()<-.62f
                && other.motion().right()>other.motion().left(),"Lost the hesitation or the second check");
        NpcLifeMap.learn(actor,"DELIVER",true,26);
        var memory=actor.getPersistentData().getCompound("AstraLifeMap");
        var before=memory.copy();
        var retry=ResidentPose.read(actor);
        var release=frame(retry,1,18,0);
        var smile=frame(retry,1,31,0);
        t.assertTrue(retry.workingThrough() && retry.mood().equals("PRIDE") && retry.age()==0
                && release.motion().exhale()>.88f && release.motion().lift()<0 && release.lid(0)>.68f
                && smile.lift()>.55f && smile.motion().open()>.17f && smile.motion().exhale()<.15f
                && frame(retry,1,58,0).motion()==NpcNuance.Motion.STILL && memory.equals(before),
                "The retry replayed, smiled first or rewrote a memory "+retry);
        actor.setHealth(1);
        var alarm=ResidentPose.read(actor);
        actor.setHealth(actor.getMaxHealth());
        t.assertTrue(alarm.scanning() && !alarm.workingThrough() && !ResidentPose.read(actor).workingThrough(),
                "Danger replayed a cancelled retry");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion170_interrupt")
    public static void interruptedReachKeepsItsActualOutgoingPose(GameTestHelper t) {
        var actor=carrier(t);
        NpcLifeMap.learn(actor,"HAUL",false,24);
        var blocked=ResidentPose.read(actor);
        var last=frame(blocked,1,16,0);
        for (int dt=0;dt<=4;dt++) {
            var alarm=new ResidentPose("FEAR",1,dt,1,"NONE",255,false,4|8,17,dt,16,last);
            var now=NpcGaze.sample(alarm,1,106+dt,0);
            t.assertTrue((dt!=0 || now.motion().equals(last.motion())) && (dt!=4 || now.motion().fold()==0)
                    && (dt!=3 || now.response().press()==0) && now.voice()==NpcGaze.Voice.SILENT,
                    "The interrupted reach jumped or continued at "+dt);
        }
        for (int i=0;i<55;i++) {
            t.assertTrue(frame(blocked,1,i,1).equals(frame(blocked,1,i+1,0)),
                    "A second draw advanced the pose at "+i);
        }
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion170_reaction")
    public static void aListenerCanHesitateBeforeAcknowledgingSupport(GameTestHelper t) {
        // Bearing 3 occupies the same two upper bits as a work reaction.
        int cues=2|4|256|512|(3<<10);
        var listen=new ResidentPose("DOUBT",1,20,1,"NOD",5,false,cues,0,36);
        var answer=new ResidentPose("DOUBT",1,36,1,"NOD",21,false,cues,0,36);
        var early=NpcGaze.sample(listen,1,55,0);
        var late=NpcGaze.sample(answer,1,71,0);
        t.assertTrue(listen.listening() && listen.hasBearing() && !listen.workingThrough()
                && !listen.practiced() && early.response().press()>.7f && early.response().nod()==0
                && late.response().nod()>.35f && late.response().cheek()>.55f
                && late.motion().fold()<=.42f && late.voice()==NpcGaze.Voice.SILENT,
                "A listening pause became a work gesture or a line");
        t.succeed();
    }
}
