package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcGaze;
import cn.minerealms.astracivilization.storage.NpcLifeMap;
import cn.minerealms.astracivilization.storage.NpcNuance;
import cn.minerealms.astracivilization.storage.ResidentPose;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;

/** Both clients use these public clocks. No renderer is loaded on a dedicated server. */
final class Motion180Checks {
    private static HandEntity worker(GameTestHelper t,int x) {
        t.getLevel().setDayTime(3000);
        var actor=(HandEntity)t.spawnWithNoFreeWill(EntityType.VILLAGER,new BlockPos(x,1,4));
        actor.setNoAi(true);
        actor.setSilent(false);
        return actor;
    }

    private static NpcGaze frame(ResidentPose pose,int age,int style,int seed,float partial) {
        var p=new ResidentPose(pose.mood(),1,age,style,"NONE",255,false,pose.cues(),0,36);
        return NpcGaze.sample(p,seed,100+age,partial);
    }

    private static NpcGaze frame(ResidentPose pose,int age) {
        return frame(pose,age,1,1,0);
    }

    static void persist(GameTestHelper t) {
        var actor=worker(t,3);
        NpcLifeMap.learn(actor,"HAUL",false,24);
        t.assertTrue(!ResidentPose.read(actor).regrouping(),"A single setback became repeated frustration");
        t.runAfterDelay(2,()->{
            NpcLifeMap.learn(actor,"HAUL",false,24);
            var p=ResidentPose.read(actor);
            t.assertTrue(p.regrouping() && p.tense() && !p.acceptingSupport() && p.age()==0,
                    "The next effort did not use its own clock "+p);
            var guard=frame(p,10);
            var falter=frame(p,14);
            var breathe=frame(p,24);
            var steady=frame(p,35);
            t.assertTrue(guard.x()>.73f && guard.response().press()>.8f && guard.response().inhale()>.7f
                    && guard.motion().fold()>.6f && guard.motion().lift()>.65f
                    && falter.motion().left()>guard.motion().left() && breathe.motion().left()<.3f
                    && breathe.motion().exhale()>.4f && breathe.motion().lift()<0,
                    "The hand failed to hesitate or the breath did not release");
            t.assertTrue(steady.brow()<-.45f && steady.convergence()>.49f && steady.x()==0
                    && steady.motion().right()>1.15f && steady.motion().lean()>.13f
                    && steady.motion().turn()==-frame(p,35,1,0,0).motion().turn()
                    && frame(p,29,2,1,0).motion().right()>frame(p,29,0,1,0).motion().right()
                    && frame(p,65).motion()==NpcNuance.Motion.STILL,
                    "The second hand did not commit after recovering focus");
            t.runAfterDelay(3,()->{
                NpcLifeMap.learn(actor,"HAUL",false,24);
                var again=ResidentPose.read(actor);
                t.assertTrue(again.regrouping() && again.age()>=3,"A repeated callback restarted the hesitation "+again);
                t.succeed();
            });
        });
    }

    static void support(GameTestHelper t) {
        var actor=worker(t,3);
        var helper=worker(t,5);
        NpcLifeMap.learn(actor,"HAUL",false,24);
        t.runAfterDelay(2,()->{
            NpcLifeMap.learn(actor,"HAUL",false,24);
            NpcLifeMap.bond(actor,helper,"HAUL",true);
            var memory=actor.getPersistentData().getCompound("AstraLifeMap");
            var before=memory.copy();
            var p=ResidentPose.read(actor);
            var wary=frame(p,8);
            var release=frame(p,21);
            var meet=frame(p,32);
            var back=frame(p,44);
            t.assertTrue(p.acceptingSupport() && p.doubtful() && p.grateful() && !p.speaking() && p.age()==0
                    && wary.response().press()>.8f && wary.x()>.75f && wary.lift()<0
                    && release.motion().exhale()>.94f && release.motion().lift()<-.4f && release.lid(0)>.85f,
                    "Assistance displaced the setback or skipped the guarded glance "+p);
            t.assertTrue(meet.response().nod()>.9f && meet.response().cheek()>.6f
                    && meet.corner(1)>meet.corner(-1) && meet.voice()==NpcGaze.Voice.SILENT
                    && back.x()<-.4f && back.motion().right()>.75f && memory.equals(before),
                    "The resident did not acknowledge help and return to the unresolved task");
            NpcLifeMap.learn(actor,"DELIVER",true,26);
            var done=ResidentPose.read(actor);
            t.assertTrue(done.workingThrough() && !done.regrouping() && done.mood().equals("PRIDE"),
                    "Fresh success was hidden behind older reassurance "+done);
            var surprised=frame(done,5);
            var verify=frame(done,9);
            var relieved=frame(done,33);
            t.assertTrue(surprised.reaction().surprise()>.5f && surprised.brow()>verify.brow()
                    && surprised.reaction().soften()==0 && surprised.warmth()==0
                    && verify.reaction().inspect()>.54f && verify.convergence()>.35f
                    && relieved.reaction().soften()>.85f && relieved.corner(1)>relieved.corner(-1)
                    && frame(done,60).reaction()==NpcGaze.Reaction.STILL,
                    "The result did not register before the check and delayed smile");
            for (int age=0;age<60;age++)
                t.assertTrue(frame(done,age,1,1,1).equals(frame(done,age+1)),
                        "The retry skipped a partial tick at "+age);
            t.succeed();
        });
    }

    private static NpcGaze exchange(int elapsed,int cues,float partial) {
        var p=new ResidentPose("CALM",0,200+elapsed,1,"NOD",elapsed%31,elapsed>=31,
                256|512|cues,0,36);
        return NpcGaze.sample(p,1,90+elapsed,partial);
    }

    static void lesson(GameTestHelper t) {
        var pupil=worker(t,3);
        var mentor=worker(t,5);
        NpcLifeMap.learn(pupil,"HAUL",false,24);
        NpcLifeMap.learn(mentor,"HAUL",true,20);
        t.runAfterDelay(2,()->{
            NpcLifeMap.learn(mentor,"HAUL",true,20);
            t.assertTrue(NpcLifeMap.consult(pupil,mentor),"The mentor did not supply an example");
            t.assertTrue(!ResidentPose.read(pupil).acceptingSupport(),"The pupil skipped the conversation");
            t.runAfterDelay(65,()->{
                var p=ResidentPose.read(pupil);
                t.assertTrue(p.acceptingSupport() && p.doubtful() && !p.inConversation() && p.age()>=2 && p.age()<8,
                        "The acknowledgement did not follow both turns "+p);
                var tips=pupil.getPersistentData().getCompound("AstraLifeMap").getCompound("Tips");
                var advice=tips.getCompound("HAUL");
                tips.put("GATHER",advice.copy());
                tips.remove("HAUL");
                t.assertTrue(!ResidentPose.read(pupil).acceptingSupport(),"An unrelated lesson resolved the hesitation");
                t.succeed();
            });
        });
    }

    static void interrupt(GameTestHelper t) {
        var guest=exchange(7,0,0);
        var friend=exchange(7,2,0);
        var guarded=exchange(10,4,0);
        var withdrawn=exchange(23,4,0);
        t.assertTrue(guest.reaction().inspect()>.8f && friend.reaction().soften()>.6f
                && guest.x()>friend.x()+.3f && guest.convergence()>friend.convergence()
                && guest.lift()<friend.lift() && guest.voice()==NpcGaze.Voice.SILENT
                && exchange(18,0,0).reaction().soften()>0,
                "A tentative look and a familiar greeting were indistinguishable");
        t.assertTrue(guarded.regulation().mask()>exchange(10,6,0).regulation().mask()
                && withdrawn.reaction().retreat()>.9f && withdrawn.corner(1)<guarded.corner(1)
                && exchange(23,6,0).reaction().retreat()<withdrawn.reaction().retreat()
                && exchange(30,4,1).equals(exchange(31,4,0))
                && exchange(40,4,0).reaction()==NpcGaze.Reaction.STILL,
                "The polite smile never slipped, or restarted when the listener spoke");
        for (int dt=0;dt<=3;dt++) {
            var alarm=new ResidentPose("FEAR",1,dt,1,"NONE",255,false,4|8,0,dt,7,friend);
            var reaction=NpcGaze.sample(alarm,1,97+dt,0).reaction();
            t.assertTrue((dt!=0 || reaction.equals(friend.reaction()))
                    && (dt!=3 || reaction==NpcGaze.Reaction.STILL),
                    "A greeting snapped or survived danger at "+dt);
        }
        var actor=worker(t,3);
        var helper=worker(t,5);
        NpcLifeMap.learn(actor,"HAUL",false,24);
        t.runAfterDelay(2,()->{
            NpcLifeMap.bond(actor,helper,"HAUL",true);
            var p=ResidentPose.read(actor);
            t.assertTrue(p.acceptingSupport(),"No acknowledgement to interrupt "+p);
            for (int i=0;i<65;i++) {
                t.assertTrue(frame(p,i,1,1,1).equals(frame(p,i+1)),"Partial tick mismatch at "+i);
            }
            var release=frame(p,21);
            for (int dt=0;dt<=4;dt++) {
                var danger=new ResidentPose("FEAR",1,dt,1,"NONE",255,false,4|8,17,dt,21,release);
                var g=NpcGaze.sample(danger,1,121+dt,0);
                t.assertTrue((dt!=0 || g.motion().equals(release.motion()))
                        && (dt!=4 || g.motion().exhale()==0 && g.response()==NpcGaze.Response.STILL),
                        "The breath snapped or continued through danger at "+dt);
            }
            var data=actor.getPersistentData().getCompound("AstraLifeMap");
            long at=data.getLong("Together");
            data.putLong("Together",at+1);
            t.assertTrue(!ResidentPose.read(actor).acceptingSupport(),"Accepted future support");
            data.putLong("Together",at);
            actor.setHealth(1);
            var danger=ResidentPose.read(actor);
            actor.setHealth(actor.getMaxHealth());
            t.assertTrue(danger.scanning() && !danger.regrouping() && !ResidentPose.read(actor).regrouping(),
                    "Alarm failed to cancel the acknowledgement");
            t.succeed();
        });
    }
}
