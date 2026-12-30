package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcGaze;
import cn.minerealms.astracivilization.storage.NpcLifeMap;
import cn.minerealms.astracivilization.storage.NpcNuance;
import cn.minerealms.astracivilization.storage.ResidentPose;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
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

    static void personality(GameTestHelper t) {
        t.getLevel().setDayTime(3000);
        var actor=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        actor.setNoAi(true);
        // The unregistered test resident has baseline courage 50, so both
        // histories fit inside the normal learned range [-18,18].
        actor.setUUID(new java.util.UUID(0,20));
        NpcLifeMap.learn(actor,"HAUL",false,24);
        var book=actor.getPersistentData().getCompound("AstraLifeMap");
        // Isolate learned confidence from sociability, handedness and skill.
        book.putInt("Growth",-10);
        var wary=ResidentPose.read(actor);
        book.putInt("Growth",15);
        var bold=ResidentPose.read(actor);
        t.assertTrue(wary.cautious() && !wary.decisive() && bold.decisive() && !bold.cautious()
                && frame(wary,14).reaction().retreat()>frame(bold,14).reaction().retreat()
                && frame(wary,14).lift()<frame(bold,14).lift(),"Confidence never reached the failed attempt");
        NpcLifeMap.learn(actor,"DELIVER",true,26);
        var offered=ResidentPose.read(actor);
        book.putInt("Growth",-10);
        var checked=ResidentPose.read(actor);
        var before=book.copy();
        var eyes=frame(checked,6);
        var head=frame(checked,9);
        var release=frame(checked,18);
        var show=frame(offered,31);
        t.assertTrue(checked.cautious() && offered.decisive() && eyes.x()<-.5f && eyes.follow()>0
                && head.follow()<-.3f && eyes.convergence()>.6f && frame(offered,6).x()>.2f
                && eyes.reaction().soften()==0 && release.motion().exhale()>.88f
                && show.motion().right()>.85f && frame(checked,31).motion().right()==0
                && show.motion().turn()<0 && frame(checked,31).motion().turn()>0,
                "The check, follow, release or confident offer lost its place");
        for (var pose:new ResidentPose[]{checked,offered}) {
            for (int tick=0;tick<58;tick++) {
                var g=frame(pose,tick,1,1,1);
                var mirrored=frame(pose,tick,1,0,1);
                t.assertTrue(g.equals(frame(pose,tick+1)) && g.x()==-mirrored.x()
                        && g.motion().left()==mirrored.motion().right(),"Unstable retry at "+tick);
            }
        }
        t.assertTrue(book.equals(before),"Sampling the animation changed the practice record");
        t.succeed();
    }

    static void sightline(GameTestHelper t) {
        var line=new ResidentPose.Sightline(100,168.75f,168.75f);
        var speaker=new ResidentPose("DOUBT",1,8,1,"NOD",8,false,256|(17<<10),0,36,0,null,line);
        t.assertTrue(speaker.hasBearing() && !speaker.workingThrough() && !speaker.cautious()
                && speaker.partnerYaw(100,true)==168.75f && speaker.partnerYaw(102,true)==-180
                && speaker.partnerYaw(102,false)>170 && speaker.partnerYaw(106,false)==-180,
                "A conversation bearing became a gesture or took the long arc");
        var reverse=new ResidentPose.Sightline(102,speaker.partnerYaw(102,true),speaker.partnerYaw(102,false));
        t.assertTrue(reverse.aim(157.5f,102,false)==speaker.partnerYaw(102,false)
                && reverse.aim(157.5f,103,true)==168.75f && reverse.aim(157.5f,108,false)==157.5f,
                "A quick reversal jumped to the last destination");
        var mixed=new ResidentPose("COMFORT",1,1,1,"NONE",255,false,1|2,0,36);
        var early=frame(mixed,8);
        var late=frame(mixed,25);
        t.assertTrue(early.reaction().retreat()>.7f && early.motion().fold()>.4f && early.y()>0
                && late.reaction().soften()>.65f && late.y()<0 && late.corner(1)>late.corner(-1)
                && late.response().press()>0 && frame(mixed,52).reaction()==NpcGaze.Reaction.STILL,
                "Gratitude erased the grief or never returned eye contact");
        t.succeed();
    }

    static void advisor(GameTestHelper t,boolean checkChapterLoss) {
        var actor=worker(t,3);
        var peer=worker(t,5);
        var data=new CompoundTag();
        var chapters=new CompoundTag();
        var row=new CompoundTag();
        long now=t.getLevel().getGameTime();
        actor.getPersistentData().put("AstraLifeMap",data);
        data.put("Chapters",chapters);
        data.putLong("ImportantAt",now);
        row.putString("Level",t.getLevel().dimension().location().toString());
        row.putUUID("Who",peer.getUUID());
        row.putLong("At",now);
        for (String event:new String[]{"消息过时","重新信任","默契搭档"}) {
            data.putString("Important",event);
            chapters.put(event,row);
            var pose=ResidentPose.read(actor);
            boolean agrees=switch(event) {
                case "消息过时" -> pose.mood().equals("DELAY") && pose.tense();
                case "重新信任" -> pose.mood().equals("AMENDS") && pose.grateful()
                        && frame(pose,8).reaction().retreat()>.7f && frame(pose,30).reaction().soften()>.6f;
                default -> pose.mood().equals("FRIEND") && pose.grateful();
            };
            t.assertTrue(agrees && !pose.workingThrough() && !pose.speaking(),"Incorrect advice outcome "+pose);
            row.putLong("At",now+1);
            t.assertTrue(!ResidentPose.read(actor).mood().equals(pose.mood()),"Another chapter replayed "+event);
            row.putLong("At",now);
            chapters.remove(event);
        }
        if (checkChapterLoss) {
            // NeoForge gets mourning from the life chapter. Forge also has
            // its own social mourning record, exercised by Motion150Tests.
            data.putString("Important","亲人离世");
            chapters.put("亲人离世",row);
            NpcLifeMap.bond(actor,peer,"COMFORT",true);
            var p=ResidentPose.read(actor);
            t.assertTrue(p.mood().equals("COMFORT") && p.grieving() && p.grateful(),
                    "Support displaced the recent loss "+p);
        }
        t.succeed();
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
