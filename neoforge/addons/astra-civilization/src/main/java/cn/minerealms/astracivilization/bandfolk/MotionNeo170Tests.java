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
public final class MotionNeo170Tests {
    private static HandEntity carrier(GameTestHelper t) {
        t.getLevel().setDayTime(3000);
        var actor=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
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

    @GameTest(template="hand_meadow",batch="motion170_training")
    public static void priorPracticeShortensTheHoldWithoutChangingTheTask(GameTestHelper t) {
        var novice=carrier(t);
        var experienced=carrier(t);
        NpcLifeMap.learn(novice,"HAUL",false,24);
        NpcLifeMap.learn(experienced,"HAUL",false,24);
        NpcLifeMap.learn(experienced,"HAUL",true,20);
        t.runAfterDelay(2,()->{
            NpcLifeMap.learn(experienced,"HAUL",false,24);
            var first=ResidentPose.read(novice);
            var trained=ResidentPose.read(experienced);
            var cautious=frame(first,0,20,0);
            var bold=frame(first,2,20,0);
            var practiced=frame(trained,0,20,0);
            t.assertTrue(first.workingThrough() && !first.practiced() && trained.practiced()
                    && cautious.response().press()>bold.response().press()
                    && cautious.response().press()>practiced.response().press()
                    && practiced.x()<-.72f && cautious.x()==0 && trained.age()==0,
                    "The same hold was used for every style and every prior experience "+trained);
            t.succeed();
        });
    }

    @GameTest(template="hand_meadow",batch="motion170_clocks")
    public static void aGreetingCanInterruptWorkWithoutSpeakingForTheListener(GameTestHelper t) {
        var actor=carrier(t);
        actor.setSilent(false);
        NpcLifeMap.learn(actor,"HAUL",false,24);
        ResidentPose.greet(actor);
        var greeted=ResidentPose.read(actor);
        t.assertTrue(greeted.tense() && greeted.speaking() && !greeted.workingThrough()
                && !greeted.hasBearing(),"Gesture epoch mistaken for a task or a bearing "+greeted);
        var memory=actor.getPersistentData().getCompound("AstraLifeMap");
        memory.putLong("ImportantAt",t.getLevel().getGameTime()+1);
        t.assertTrue(!ResidentPose.read(actor).doubtful(),"Displayed a future setback");
        t.succeed();
    }
}
