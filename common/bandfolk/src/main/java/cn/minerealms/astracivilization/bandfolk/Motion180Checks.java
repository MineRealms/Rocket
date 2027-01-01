package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcErrand;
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

    static void twoPatients(GameTestHelper t) {
        var helper=worker(t,5);
        var first=worker(t,3);
        var second=worker(t,7);
        var repeat=worker(t,6);
        helper.setPos(helper.getX(),helper.getY(),helper.getZ()-2);
        first.setHealth(first.getMaxHealth()*.4f);
        NpcLifeMap.aided(helper,first,20);
        NpcLifeMap.aided(repeat,first,20);
        t.runAfterDelay(3,()->{
            NpcLifeMap.aided(helper,second,22);
            NpcLifeMap.aided(repeat,first,21);
            t.assertTrue(!ResidentPose.read(helper).checkingPatients(),"Looked away during the intervention");
            t.runAfterDelay(41,()->{
                var start=ResidentPose.read(helper);
                t.assertTrue(start.checkingPatients() && start.patientYaw()<0 && !start.hasBearing()
                                && !start.speaking() && !start.workingThrough() && !ResidentPose.read(repeat).checkingPatients(),
                        "The latest patient was lost or one person became two "+start);
                t.runAfterDelay(19,()->{
                    var before=helper.getPersistentData().getCompound("AstraLifeMap").copy();
                    var glance=ResidentPose.read(helper);
                    t.assertTrue(glance.checkingPatients() && glance.patientYaw()>0 && glance.tense()
                                    && before.equals(helper.getPersistentData().getCompound("AstraLifeMap")),
                            "No return to the earlier injury, or the glance rewrote the intervention "+glance);
                    first.setInvisible(true);
                    t.assertTrue(!ResidentPose.read(helper).checkingPatients(),"Tracked an invisible patient");
                    first.setInvisible(false);
                    var copy=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
                    copy.load(helper.saveWithoutId(new CompoundTag()));
                    var loaded=ResidentPose.read(copy);
                    t.assertTrue(loaded.checkingPatients() && loaded.age()==glance.age() && loaded.patientYaw()>0,
                            "Reload restarted the check or chose the wrong patient "+loaded);
                    copy.setHealth(1);
                    var alarm=ResidentPose.read(copy);
                    copy.setHealth(copy.getMaxHealth());
                    t.assertTrue(alarm.scanning() && !alarm.checkingPatients() && !ResidentPose.read(copy).checkingPatients(),
                            "An interrupted check continued through danger");
                    t.runAfterDelay(29,()->{
                        var back=ResidentPose.read(helper);
                        t.assertTrue(back.checkingPatients() && back.patientYaw()<0 && back.age()>=89,
                                "The helper never returned to the latest patient "+back);
                        first.discard();
                        t.assertTrue(!ResidentPose.read(helper).checkingPatients(),"A removed resident kept drawing attention");
                        t.succeed();
                    });
                });
            });
        });
    }

    private static NpcGaze redirect(int beat,int style,boolean speaker,int cues,ResidentPose.Sightline line) {
        var p=new ResidentPose("CALM",0,180,style,"NOD",beat,speaker,cues,0,36,0,null,line);
        return NpcGaze.sample(p,1,100+beat,0);
    }

    static void redirectSpeech(GameTestHelper t) {
        int cues=256|(5<<10);
        var cut=new ResidentPose.Sightline(100,-45,-45,20);
        var walk=new ResidentPose.Sightline(100,-45,-45);
        var edge=new ResidentPose.Sightline(100,179,179,20);
        t.assertTrue(cut.turn(45)==1 && edge.turn(-180)==0 && walk.turn(45)==0,
                "A moving speaker or an angle crossing became a new exchange");
        for (int style=0;style<=2;style++) {
            var caught=redirect(2,style,true,cues,cut);
            var ordinary=redirect(2,style,true,cues,walk);
            var meet=redirect(5,style,true,cues,cut);
            t.assertTrue(caught.voice().seal()>.6f && caught.voice().open()<.4f*ordinary.voice().open()
                            && caught.lid(0)>.61f && meet.convergence()>.62f && meet.arch()<-.34f
                            && ordinary.equals(redirect(2,style,true,cues,null))
                            && redirect(7,style,true,cues,cut).voice().equals(redirect(7,style,true,cues,walk).voice()),
                    "A passing visitor interrupted a vowel or the next syllable was lost");
            for (int age=0;age<11;age++) {
                t.assertTrue(redirect(age,style,false,cues|512,cut).voice()==NpcGaze.Voice.SILENT
                                && redirect(age,style,true,cues|8,cut).voice()==NpcGaze.Voice.SILENT,
                        "An interrupted listener or fleeing resident acquired speech");
            }
        }
        t.assertTrue(redirect(3,0,true,cues,cut).voice().open()<redirect(3,2,true,cues,cut).voice().open(),
                "A quiet speaker lost the longer pause");
        t.succeed();
    }

    static void careRhythm(GameTestHelper t) {
        int cues=1024|(4<<11)|32|4;
        var p=new ResidentPose("HELP",1,60,1,"NONE",255,false,cues,0,36);
        var moving=new ResidentPose("HELP",1,60,1,"NONE",255,false,cues,0,36,60,null,
                new ResidentPose.Sightline(100,-45,-45));
        var first=frame(p,47);
        var second=frame(p,65);
        var breath=frame(p,75);
        var back=frame(p,91);
        t.assertTrue(p.checkingPatients() && p.patientYaw()==45 && !p.workingThrough() && !p.hasBearing()
                        && moving.patientYaw(102,true)==45 && moving.patientYaw(102,false)<-19
                        && moving.patientYaw(106,false)==45 && first.motion().left()>.82f && first.motion().right()==0
                        && second.motion().right()>1.1f && second.motion().turn()<0
                        && second.feeling().concern()>.9f && second.feeling().smile()>.32f,
                "The second patient borrowed a conversation or the two hands moved as one");
        t.assertTrue(breath.regulation().throat()>.9f && breath.feeling().press()>.8f && breath.lid(0)>.9f
                        && back.motion().left()>1 && back.motion().right()==0 && back.motion().turn()>.12f
                        && back.feeling().smile()>.65f && frame(p,111).motion()==NpcNuance.Motion.STILL
                        && frame(p,60,0,1,0).motion().right()<frame(p,60,2,1,0).motion().right()
                        && change("FEAR",4,12,back).motion().fold()==0,
                "The medic's fatigue, second reassurance or alarm was lost");
        for (int age=36;age<111;age++) {
            var a=frame(p,age,1,1,1);
            var b=frame(p,age,1,0,1);
            t.assertTrue(a.equals(frame(p,age+1)) && a.motion().left()==b.motion().right()
                            && a.voice()==NpcGaze.Voice.SILENT && Math.abs(a.eyeX(a.x(),1))<=1,
                    "Glance changed on a second draw pass or copied a voice at "+age);
        }
        t.succeed();
    }

    static void guardedThanks(GameTestHelper t) {
        var actor=worker(t,3);
        var peer=worker(t,5);
        var other=worker(t,7);
        NpcLifeMap.bond(actor,peer,"HAUL",false);
        t.runAfterDelay(2,()->{
            NpcLifeMap.bond(actor,other,"AID",true);
            t.assertTrue(!ResidentPose.read(actor).guarded(),"A different helper inherited the broken promise");
            NpcLifeMap.bond(actor,peer,"AID",true);
            var p=ResidentPose.read(actor);
            var history=actor.getPersistentData().getCompound("AstraLifeMap");
            var saved=history.copy();
            t.assertTrue(p.guarded() && p.age()==0 && p.tense() && p.grateful() && !p.workingThrough()
                            && !p.speaking() && !ResidentPose.read(peer).guarded()
                            && frame(p,23).feeling().swallow()>.9f && frame(p,57).response().nod()>.9f
                            && saved.equals(history),"The reconciliation displaced a task or used another clock "+p);
            t.runAfterDelay(8,()->{
                var copy=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
                copy.load(actor.saveWithoutId(new CompoundTag()));
                var later=ResidentPose.read(copy);
                t.assertTrue(later.guarded() && later.age()>=8 && later.age()==ResidentPose.read(actor).age(),
                        "A new observer restarted the response "+later);
                copy.setHealth(1);
                var alarm=ResidentPose.read(copy);
                copy.setHealth(copy.getMaxHealth());
                t.assertTrue(alarm.scanning() && !alarm.guarded() && !ResidentPose.read(copy).guarded(),
                        "A released arm resumed its reach after a new emergency");
                NpcLifeMap.bond(actor,peer,"HAUL",false);
                t.assertTrue(!ResidentPose.read(actor).guarded(),"A fresh breach left the old thanks active");
                t.succeed();
            });
        });
    }

    private static NpcGaze afterAlarm(NpcGaze alarm,int age) {
        var p=new ResidentPose("CALM",0,age,1,"NONE",255,false,0,13|12<<15,age,11,alarm);
        return NpcGaze.sample(p,1,111+age,0);
    }

    static void dividedReaction(GameTestHelper t) {
        var p=new ResidentPose("GUARDED",1,0,1,"NONE",255,false,6,0,36);
        var see=frame(p,4);
        var reverse=frame(p,15);
        var hold=frame(p,23);
        var smile=frame(p,29);
        var doubt=frame(p,37);
        var open=frame(p,57);
        t.assertTrue(see.x()>.8f && see.follow()==0 && reverse.x()<-.7f && reverse.follow()>.6f
                        && reverse.convergence()>.33f && hold.lid(0)>.88f && hold.feeling().press()>.86f
                        && hold.motion().fold()>.7f && hold.motion().left()>1.2f && hold.motion().lean()<0,
                "A guarded gaze failed to lead the head or the shielding arm");
        t.assertTrue(smile.feeling().concern()>.8f && smile.feeling().smile()>.5f
                        && smile.corner(1)>smile.corner(-1) && doubt.corner(1)<doubt.corner(-1)
                        && doubt.feeling().press()>.7f && doubt.motion().right()==0 && frame(p,46).lid(0)<.2f
                        && open.feeling().concern()>.5f && open.feeling().smile()>.7f
                        && open.motion().right()>1 && open.motion().left()==0 && open.motion().lean()>.12f
                        && open.response().nod()>.9f && frame(p,68).motion().exhale()>.6f
                        && frame(p,50,0,1,0).motion().right()<frame(p,50,2,1,0).motion().right()
                        && frame(p,96).motion()==NpcNuance.Motion.STILL,
                "The first smile became certain, the opposite wrist moved early, or the nod repeated");
        for (int age=0;age<100;age++) {
            var g=frame(p,age,1,1,1);
            var other=frame(p,age,1,0,1);
            t.assertTrue(g.equals(frame(p,age+1)) && g.motion().right()==other.motion().left()
                            && g.x()==-other.x() && Math.abs(g.eyeX(g.x(),-1))<=1 && g.voice()==NpcGaze.Voice.SILENT,
                    "A silent reaction spoke, broke symmetry or skipped a partial tick at "+age);
        }
        var danger=change("FEAR",10,12,open);
        var relief=afterAlarm(danger,16);
        t.assertTrue(change("FEAR",0,12,open).motion().equals(open.motion())
                        && change("FEAR",4,12,open).feeling().smile()==0 && danger.motion().fold()==0
                        && afterAlarm(danger,4).accent().dart()<-.9f && afterAlarm(danger,4).accent().tilt()==0
                        && afterAlarm(danger,10).accent().tilt()<-.9f && relief.motion().exhale()>.9f
                        && afterAlarm(danger,25).accent().dart()>.5f && afterAlarm(null,25).accent()==NpcGaze.Accent.STILL
                        && afterAlarm(danger,35).motion()==NpcNuance.Motion.STILL
                        && change("ANGER",4,12,relief).motion().exhale()==0,
                "An unwitnessed alarm was replayed, or the last fixation snapped on recovery");
        t.succeed();
    }

    static void answering(GameTestHelper t) {
        int listen=256|512|(1<<10), speak=256|(17<<10);
        var listener=new ResidentPose("CALM",0,180,1,"NOD",0,false,listen|2,0,36);
        var loss=new ResidentPose("LOSS",1,21,1,"NOD",0,true,speak|1,0,36);
        var good=new ResidentPose("PRIDE",1,19,1,"NOD",0,true,speak,0,36);
        var concerned=listener.observing(loss,0);
        var pleased=listener.observing(good,0);
        var look=reply(concerned,19,0);
        t.assertTrue(look.y()>reply(pleased,19,0).y()+.45f && look.convergence()>.5f
                        && reply(concerned,24,0).x()<reply(pleased,24,0).x()
                        && reply(concerned,24,0).follow()==reply(pleased,24,0).follow()
                        && reply(concerned,28,0).follow()<reply(pleased,28,0).follow()
                        && reply(concerned,30,1).equals(reply(concerned,31,0)),
                "The listener lost the speaker's eyes during the exchange");
        var closed=reply(concerned,40,0);
        t.assertTrue(reply(concerned,34,0).voice()==NpcGaze.Voice.SILENT
                        && reply(pleased,34,0).voice().open()>.48f
                        && reply(concerned,37,0).voice().round()>.8f && closed.voice().seal()>.95f
                        && closed.voice().open()==0 && closed.voice().emphasis()>0
                        && reply(concerned,44,0).voice().round()<-.6f
                        && change("FEAR",0,12,closed).voice()==NpcGaze.Voice.SILENT,
                "The reply ignored the visible partner, spoke through a lip closure, or outlasted danger");
        for (int tick=0;tick<61;tick++) {
            var g=reply(concerned,tick,1);
            t.assertTrue(g.equals(reply(concerned,tick+1,0)) && (tick>=31 || g.voice()==NpcGaze.Voice.SILENT),
                    "Answer started early or skipped a transition at "+tick);
        }
        t.succeed();
    }

    static void apology(GameTestHelper t) {
        var courier=worker(t,3);
        var client=worker(t,5);
        var stranger=worker(t,7);
        client.mind.receipt(courier,false);
        var data=courier.getPersistentData();
        var d=data.getCompound("AstraDeliberation");
        var debts=data.getCompound("AstraFeelings").getCompound("Regrets");
        var before=debts.copy();
        var p=ResidentPose.read(courier);
        t.assertTrue(p.remorseful() && p.embarrassed() && p.tense() && !p.workingThrough()
                        && !ResidentPose.read(client).remorseful() && p.age()==0 && before.equals(debts),
                "The missed handover did not distinguish the courier from the waiting client "+p);
        d.putUUID("OwedTo",stranger.getUUID());
        t.assertTrue(!ResidentPose.read(courier).remorseful(),"Assigned another person's apology");
        d.putUUID("OwedTo",client.getUUID());
        String key=client.getUUID().toString();
        long at=debts.getLong(key);
        debts.putLong(key,at+1);
        t.assertTrue(!ResidentPose.read(courier).remorseful(),"An apology anticipated a future debt");
        debts.putLong(key,at);
        t.runAfterDelay(7,()->{
            var copy=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
            copy.load(courier.saveWithoutId(new CompoundTag()));
            var ongoing=ResidentPose.read(copy);
            t.assertTrue(ongoing.remorseful() && ongoing.age()>=7 && before.equals(debts)
                            && frame(ongoing,22).regulation().throat()>.9f,
                    "Loading restarted the apology or lost the held breath "+ongoing);
            copy.setHealth(1);
            var urgent=ResidentPose.read(copy);
            copy.setHealth(copy.getMaxHealth());
            t.assertTrue(urgent.scanning() && !urgent.remorseful() && !ResidentPose.read(copy).remorseful(),
                    "The offer displaced danger or resumed afterwards");
            stranger.mind.receipt(courier,true);
            t.assertTrue(ResidentPose.read(courier).remorseful() && debts.contains(key),
                    "An unrelated delivery removed the apology");
            client.mind.receipt(courier,true);
            t.assertTrue(!ResidentPose.read(courier).remorseful() && !debts.contains(key),
                    "The actual handover did not end the apology");
            t.succeed();
        });
    }

    static void restraint(GameTestHelper t) {
        var missed=new ResidentPose("EMBARRASSED",1,0,1,"NONE",255,false,1024|64|4,0,36);
        var ordinary=new ResidentPose("EMBARRASSED",1,0,1,"NONE",255,false,64|4,0,36);
        var medic=new ResidentPose("HELP",1,0,1,"NONE",255,false,32,0,36);
        var patient=new ResidentPose("COMFORT",1,0,1,"NONE",255,false,3,0,36);
        var wary=new ResidentPose("RELIEVED",1,0,1,"NONE",255,false,1024|4|16384,0,36);
        var repaired=new ResidentPose("AMENDS",1,0,1,"NONE",255,false,64|4|2,0,36);
        var polite=frame(missed,9);
        var flinch=frame(missed,14);
        var swallow=frame(missed,22);
        var peek=frame(missed,29);
        t.assertTrue(polite.regulation().mask()>.8f && polite.feeling().concern()>.8f
                        && polite.feeling().smile()==0 && polite.corner(1)>polite.corner(-1)
                        && flinch.regulation().slip()>.9f && flinch.x()>.8f && flinch.follow()==0
                        && swallow.regulation().throat()>.9f && swallow.feeling().press()>.85f
                        && swallow.motion().fold()>.78f && swallow.motion().left()>1.3f
                        && peek.x()<-.7f && peek.follow()>0 && frame(missed,36).follow()<-.4f,
                "A polite smile, the glance and the delayed swallow lost their order");
        t.assertTrue(frame(missed,38).motion().right()>.5f && frame(missed,46).motion().right()<.1f
                        && frame(missed,53).motion().lean()>.1f && frame(missed,60).motion().right()>1.2f
                        && frame(missed,60).feeling().concern()>.3f && frame(missed,60).feeling().smile()==0
                        && frame(ordinary,60).regulation().offer()==0 && frame(missed,90).motion()==NpcNuance.Motion.STILL
                        && frame(missed,9,0,1,0).regulation().mask()>frame(missed,9,2,1,0).regulation().mask(),
                "A routine miss borrowed the reach, or the apology became a victory");
        t.assertTrue(frame(wary,25).regulation().mask()>.6f && frame(wary,36).regulation().throat()>.9f
                        && frame(wary,48).regulation().settle()>.5f && change("RELIEVED",36,4,null).regulation().throat()==0
                        && frame(medic,21).regulation().mask()>.8f && frame(medic,38).regulation().throat()>.9f
                        && change("HELP",21,0,null).regulation()==NpcGaze.Regulation.STILL
                        && frame(patient,27).regulation().mask()>.8f && frame(patient,49).regulation().throat()>.9f
                        && change("COMFORT",49,2,null).regulation()==NpcGaze.Regulation.STILL
                        && frame(repaired,23).regulation().throat()>.75f && frame(repaired,36).regulation().settle()>.7f,
                "Strain, recovery or a real repair produced the wrong expression");
        for (var p:new ResidentPose[]{missed,ordinary,wary,medic,patient,repaired}) {
            for (int i=0;i<92;i++) {
                var g=frame(p,i,1,1,1);
                var mirror=frame(p,i,1,0,1);
                t.assertTrue(g.equals(frame(p,i+1)) && g.x()==-mirror.x()
                                && g.motion().left()==mirror.motion().right() && Math.abs(g.eyeX(g.x(),1))<=1,
                        "Lost the leading eye or wrist between frames for "+p.mood()+" @"+i);
            }
        }
        var stop=change("CALM",2,0,swallow);
        t.assertTrue(stop.regulation().throat()>0 && change("FEAR",0,12,stop).regulation().equals(stop.regulation())
                        && change("FEAR",3,12,stop).regulation()==NpcGaze.Regulation.STILL
                        && change("FEAR",4,12,frame(missed,60)).motion().fold()==0,
                "An interrupted swallow snapped or a social gesture survived danger");
        // The ambient breath may be at its peak when the hand is lowered.
        // Check either side of that boundary as well as the throat onset.
        var strained=new ResidentPose("COMFORT",1,0,0,"NONE",255,false,7,0,36);
        t.assertTrue(Math.abs(frame(strained,88,0,1,.9375f).motion().lift()
                        -frame(strained,89,0,1,0).motion().lift())<.03f
                        && Math.abs(frame(repaired,19,1,1,0).feeling().concern()
                        -frame(repaired,19,1,1,.0625f).feeling().concern())<.03f,
                "A returning breath or lip catch jumped between adjacent poses");
        t.succeed();
    }

    static void detour(GameTestHelper t) {
        var courier=worker(t,3);
        var walker=worker(t,5);
        var first=courier.blockPosition().north();
        var blocked=walker.blockPosition().north();
        NpcErrand.fail(courier,first,NpcErrand.STORE,false);
        NpcErrand.fail(walker,blocked,NpcErrand.FETCH,true);
        var book=courier.getPersistentData();
        var note=book.getList("AstraStopHistory",10).getCompound(0);
        long now=t.getLevel().getGameTime();
        t.assertTrue(ResidentPose.read(courier).mood().equals("THINKING")
                        && ResidentPose.read(walker).thinking(),"Missed first inspection");
        note.putLong("When",now+1);
        t.assertTrue(!ResidentPose.read(courier).thinking(),"Anticipated a future stop");
        note.putLong("When",now);
        NpcErrand.fail(courier,first,NpcErrand.STORE,false);
        t.assertTrue(note.getInt("Count")==1 && !ResidentPose.read(courier).embarrassed(),
                "Repeated polling counted twice");
        t.runAfterDelay(103,()->{
            NpcErrand.fail(courier,first,NpcErrand.STORE,false);
            NpcErrand.fail(walker,blocked,NpcErrand.FETCH,true);
            var stock=ResidentPose.read(courier);
            var path=ResidentPose.read(walker);
            t.assertTrue(stock.embarrassed() && stock.shy() && stock.tense() && !stock.workingThrough()
                            && path.doubtful() && path.tense() && path.thinking() && !path.workingThrough(),
                    "A repeated inventory miss and a blocked route were indistinguishable "+stock+" "+path);
            NpcErrand.revise(walker,blocked,true);
            t.assertTrue(!ResidentPose.read(walker).doubtful(),"Revised obstacle remained active");
            var alt=first.east();
            NpcErrand.depart(courier,alt,NpcErrand.STORE);
            t.assertTrue(!ResidentPose.read(courier).relieved(),"A new destination counted as an arrival");
            NpcErrand.finish(courier,alt,NpcErrand.STORE);
            var done=ResidentPose.read(courier);
            t.assertTrue(done.waryRelief() && done.age()==0 && !done.sharingRelief() && !done.workingThrough()
                            && frame(done,32).feeling().concern()>.4f && frame(done,32).feeling().smile()>.4f,
                    "Verified detour failed to release the held breath "+done);
            var missed=book.getList("AstraStopHistory",10).getCompound(0);
            missed.putBoolean("Path",true);
            t.assertTrue(!ResidentPose.read(courier).waryRelief(),"Borrowed an unrelated path failure");
            missed.putBoolean("Path",false);
            t.runAfterDelay(5,()->{
                var copy=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
                copy.load(courier.saveWithoutId(new CompoundTag()));
                var saved=copy.getPersistentData().getList("AstraFallbacks",10).copy();
                var after=ResidentPose.read(copy);
                t.assertTrue(after.waryRelief() && after.age()>=5
                                && saved.equals(copy.getPersistentData().getList("AstraFallbacks",10)),
                        "Tracking rewrote the stop or reset the event clock "+after);
                copy.setHealth(1);
                var danger=ResidentPose.read(copy);
                copy.setHealth(copy.getMaxHealth());
                var safe=ResidentPose.read(copy);
                t.assertTrue(danger.scanning() && !danger.relieved() && !(safe.relieved() && safe.age()>=5),
                        "An interrupted detour resumed after danger");
                t.succeed();
            });
        });
    }

    static void care(GameTestHelper t) {
        var medic=worker(t,3);
        var patient=worker(t,5);
        var other=worker(t,7);
        long now=t.getLevel().getGameTime();
        var book=new CompoundTag();
        var chapters=new CompoundTag();
        var lost=new CompoundTag();
        lost.putUUID("Who",other.getUUID());
        lost.putString("Level",t.getLevel().dimension().location().toString());
        lost.putLong("At",now+1);
        chapters.put("离别",lost);
        book.put("Chapters",chapters);
        patient.getPersistentData().put("AstraLifeMap",book);
        t.assertTrue(!ResidentPose.read(patient).grieving(),"A future loss changed the face");
        lost.putLong("At",now);
        t.assertTrue(ResidentPose.read(patient).grieving(),"An older chapter was ignored");
        medic.setHealth(medic.getMaxHealth()*.44f);
        NpcLifeMap.aided(medic,patient,25);
        var before=book.copy();
        var checked=ResidentPose.read(medic);
        var comforted=ResidentPose.read(patient);
        t.assertTrue(checked.mood().equals("HELP") && checked.fatigued() && !checked.scanning()
                        && comforted.mood().equals("COMFORT") && comforted.grieving() && comforted.grateful()
                        && frame(checked,42).lid(1)>.9f && frame(checked,58).motion().right()>.9f
                        && frame(comforted,50).motion().fold()>.65f && frame(comforted,50).feeling().swallow()>.9f
                        && frame(comforted,65).feeling().smile()>.45f && frame(comforted,65).feeling().concern()>.5f
                        && book.equals(before),"Missing fatigue or mixed grief after aid "+checked+" "+comforted);
        t.runAfterDelay(6,()->{
            var copy=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
            copy.load(patient.saveWithoutId(new CompoundTag()));
            var later=ResidentPose.read(copy);
            t.assertTrue(later.age()>=6 && later.grieving() && later.grateful()
                    && !later.speaking(),"Loading restarted the recovery "+later);
            copy.setHealth(1);
            t.assertTrue(ResidentPose.read(copy).scanning(),"Aid hid a new emergency");
            copy.setHealth(copy.getMaxHealth());
            t.assertTrue(!ResidentPose.read(copy).mood().equals("COMFORT"),"Interrupted care resumed");
            t.succeed();
        });
    }

    static void afterthoughts(GameTestHelper t) {
        int wary=4|1024;
        var cautious=new ResidentPose("RELIEVED",1,0,1,"NONE",255,false,wary|16384,0,36);
        var bold=new ResidentPose("RELIEVED",1,0,1,"NONE",255,false,wary|32768,0,36);
        var helper=new ResidentPose("HELP",1,0,1,"NONE",255,false,32,0,36);
        var comfort=new ResidentPose("COMFORT",1,0,1,"NONE",255,false,3,0,36);
        var look=frame(cautious,32);
        var hold=frame(cautious,38);
        var release=frame(cautious,47);
        t.assertTrue(look.x()<-.85f && look.follow()>0 && look.feeling().concern()>.9f
                        && look.feeling().smile()>.5f && hold.follow()<-.8f && hold.motion().fold()>.65f
                        && hold.motion().left()>frame(bold,38).motion().left()+.4f
                        && release.motion().exhale()>.4f && !frame(cautious,59).motion().usesArms()
                        && change("RELIEVED",38,4,null).motion().fold()==0,
                "The last check arrived too early or paid no attention to confidence");
        t.assertTrue(frame(helper,42).motion().lift()<0 && frame(helper,47).x()>.58f
                        && frame(helper,52).follow()>.45f && frame(helper,58).motion().lean()>.1f
                        && change("HELP",42,0,null).lid(1)<.6f
                        && frame(comfort,40).x()>.55f && frame(comfort,50).y()>.6f
                        && frame(comfort,63).x()<0 && change("COMFORT",50,2,null).motion().fold()==0
                        && change("FEAR",9,12,null).accent().squeeze()<-.7f
                        && change("ANGER",9,12,null).accent().squeeze()>.6f,
                "An alert helper, weary helper and bereaved recipient shared one response");
        for (var pose:new ResidentPose[]{cautious,bold,helper,comfort}) {
            for (int tick=0;tick<96;tick++) {
                var a=frame(pose,tick,1,1,1);
                var mirror=frame(pose,tick,1,0,1);
                t.assertTrue(a.equals(frame(pose,tick+1)) && a.x()==-mirror.x()
                                && a.motion().right()==mirror.motion().left() && Math.abs(a.eyeX(a.x(),1))<=1,
                        "A second glance skipped or flipped at "+tick);
            }
            var active=frame(pose,42);
            var alarm=change("FEAR",4,12,active);
            t.assertTrue(change("FEAR",0,12,active).motion().equals(active.motion())
                            && alarm.motion().fold()==0 && alarm.feeling().smile()==0,
                    "An alarm retained the last gesture");
        }
        t.succeed();
    }

    static void accents(GameTestHelper t) {
        var eyes=change("THINKING",8,16,null).accent();
        var chin=change("THINKING",11,16,null).accent();
        var worry=change("EMBARRASSED",17,64|4,null);
        var calm=change("CALM",11,0,worry);
        var next=change("FEAR",0,4|8,calm);
        t.assertTrue(eyes.dart()<-.9f && eyes.tilt()==0 && chin.dart()==0 && chin.tilt()<-.9f
                        && change("DOUBT",21,16,null).accent().dart()>.9f
                        && worry.accent().lip()<-.9f && worry.accent().breath()>.9f
                        && worry.accent().squeeze()>change("EMBARRASSED",17,64,null).accent().squeeze(),
                "The glance, hesitation and caught breath arrived together");
        t.assertTrue(calm.accent().squeeze()==0 && calm.accent().lip()<0 && calm.accent().breath()>.4f
                        && next.accent().equals(calm.accent()) && next.corner(1)==calm.corner(1)
                        && change("FEAR",4,4|8,calm).accent()==NpcGaze.Accent.STILL
                        && change("CALM",22,0,worry).accent()==NpcGaze.Accent.STILL,
                "A second interruption snapped the face or failed to cut off a social cue");
        var proud=new ResidentPose("PRIDE",1,18,1,"NONE",255,false);
        var loss=change("LOSS",29,1,null);
        var comfort=change("COMFORT",12,1|2,loss);
        t.assertTrue(frame(proud,19,0,1,0).accent().lip()<0 && frame(proud,19,2,1,0).accent().lip()>0
                        && loss.accent().lip()<0 && change("LOSS",36,1,null).accent().lip()>0
                        && comfort.accent().lip()<0 && comfort.feeling().concern()>0
                        && change("LEARNED",13,16,null).accent().squeeze()<-.9f
                        && change("TIRED",117,32,null).accent().squeeze()>.9f
                        && change("ANGER",13,4|8,null).accent().lip()<-.9f
                        && change("ANGER",13,4|8,null).x()==0 && change("CALM",39,4,null).accent().lip()<0,
                "Lost a distinct or mixed reaction");
        for (String mood:new String[]{"THINKING","DOUBT","EMBARRASSED","LOSS","LEARNED","TIRED","PRIDE","RELIEVED"}) {
            var p=new ResidentPose(mood,1,0,1,"NONE",255,false,4,0,36);
            for (int i=0;i<=140;i++) {
                var g=frame(p,i,1,1,1);
                var mirror=frame(p,i,1,0,1);
                t.assertTrue(g.equals(frame(p,i+1)) && (mood.equals("TIRED") || g.accent().lip()==-mirror.accent().lip())
                                && Float.isFinite(g.corner(1)) && Math.abs(g.eyeX(g.x(),1))<=1,
                        "Partial tick, mirror or eye bound failed for "+mood+" at "+i);
            }
        }
        t.succeed();
    }

    static void history(GameTestHelper t) {
        var actor=worker(t,3);
        var helper=worker(t,5);
        NpcLifeMap.learn(actor,"HAUL",false,24);
        var data=actor.getPersistentData().getCompound("AstraLifeMap");
        var interest=data.getCompound("Interests").getCompound("HAUL");
        long now=t.getLevel().getGameTime();
        // Same work, results and courage. Change only the persisted preference.
        interest.putInt("Appeal",-3);
        interest.putLong("Review",now+1);
        t.assertTrue(!ResidentPose.read(actor).reconsidering(),"Anticipated a future review");
        interest.putLong("Review",now);
        var copy=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        copy.load(actor.saveWithoutId(new CompoundTag()));
        var before=data.copy();
        var cautious=ResidentPose.read(copy);
        t.assertTrue(cautious.doubtful() && cautious.reconsidering() && !cautious.reassuring()
                        && copy.getPersistentData().getCompound("AstraLifeMap").equals(before),
                "The prior experience vanished on reload or became a social promise "+cautious);
        interest.putInt("Appeal",0);
        NpcLifeMap.bond(actor,helper,"HAUL",true);
        var usual=ResidentPose.read(actor);
        var row=data.getCompound("Practice").getCompound("HAUL");
        row.putUUID("Refuted",helper.getUUID());
        row.putLong("RefutedAt",now+1);
        t.assertTrue(usual.acceptingSupport() && !ResidentPose.read(actor).reconsidering(),
                "A future disappointment coloured real help");
        row.putLong("RefutedAt",now-1);
        t.assertTrue(!ResidentPose.read(actor).reconsidering(),"A resolved obstacle cast doubt on a new one");
        row.putLong("RefutedAt",now);
        var wary=ResidentPose.read(actor);
        var glance=frame(wary,9);
        var turn=frame(wary,14);
        var answer=frame(wary,34);
        t.assertTrue(wary.reconsidering() && wary.acceptingSupport() && wary.doubtful() && wary.grateful()
                        && glance.x()<-.55f && glance.follow()>0 && turn.follow()<-.2f
                        && glance.lid(1)>glance.lid(-1) && glance.feeling().press()>.85f
                        && frame(wary,17).motion().exhale()<frame(usual,17).motion().exhale()-.45f
                        && answer.feeling().smile()>.6f && answer.response().nod()>.5f
                        && frame(wary,47).motion().right()>.7f && answer.voice()==NpcGaze.Voice.SILENT,
                "Cautious acceptance lost the double take, delayed breath or return to the job "+wary);
        actor.setHealth(1);
        var urgent=ResidentPose.read(actor);
        t.assertTrue(urgent.scanning() && !urgent.reconsidering() && !urgent.acceptingSupport(),
                "A social hesitation displaced the alarm");
        t.succeed();
    }

    static void achievement(GameTestHelper t) {
        var actor=worker(t,3);
        NpcLifeMap.learn(actor,"HAUL",false,24);
        var data=actor.getPersistentData().getCompound("AstraLifeMap");
        var interest=data.getCompound("Interests").getCompound("HAUL");
        data.getCompound("Practice").getCompound("HAUL").putInt("Proved",2);
        interest.putInt("Appeal",7);
        t.assertTrue(!ResidentPose.read(actor).savoring(),"Interest turned a setback into an achievement");
        NpcLifeMap.learn(actor,"DELIVER",true,26);
        var proud=ResidentPose.read(actor);
        interest.putInt("Appeal",0);
        var routine=ResidentPose.read(actor);
        var display=frame(proud,49);
        t.assertTrue(proud.savoring() && proud.practiced() && !proud.regrouping() && !routine.savoring()
                        && frame(proud,38).x()>.7f && frame(proud,38).follow()<.14f && frame(proud,42).follow()>.45f
                        && display.motion().right()>.78f && frame(routine,49).motion().right()==0
                        && display.feeling().smile()>.8f && frame(proud,70).motion()==NpcNuance.Motion.STILL,
                "A favourite craft failed to linger or routine work replayed the flourish "+proud);
        for (int tick=0;tick<=78;tick++) {
            var a=frame(proud,tick,1,1,1);
            var b=frame(proud,tick,1,0,1);
            t.assertTrue(a.equals(frame(proud,tick+1)) && a.x()==-b.x() && a.motion().right()==b.motion().left(),
                    "The new gaze or hand jumped between passes at "+tick);
        }
        var pause=change("CALM",3,0,display);
        t.assertTrue(pause.motion().right()>0 && pause.motion().right()<display.motion().right()
                        && change("FEAR",0,4|8,pause).motion().equals(pause.motion())
                        && change("FEAR",4,4|8,pause).feeling().smile()==0,
                "An interrupted offer snapped or lingered through danger");
        t.succeed();
    }

    static void reconciliation(GameTestHelper t) {
        var actor=worker(t,3);
        var helper=worker(t,5);
        NpcLifeMap.bond(actor,helper,"HAUL",false);
        var hurt=ResidentPose.read(actor);
        NpcLifeMap.bond(actor,helper,"HAUL",true);
        NpcLifeMap.bond(actor,helper,"HAUL",true);
        var repaired=ResidentPose.read(actor);
        var stillShy=new ResidentPose("EMBARRASSED",1,0,1,"NONE",255,false,64,0,36);
        t.assertTrue(hurt.mood().equals("DELAY") && hurt.tense() && !hurt.embarrassed()
                        && repaired.mood().equals("AMENDS") && repaired.grateful() && repaired.tense() && repaired.shy()
                        && frame(repaired,20).x()<0 && frame(repaired,36).motion().right()>.65f
                        && frame(stillShy,36).motion().right()<.2f && frame(stillShy,56).motion().right()>.3f
                        && frame(stillShy,56).feeling().smile()<frame(repaired,36).feeling().smile(),
                "Distrust, a hesitant reconciliation and embarrassment were indistinguishable "+hurt+" "+repaired);
        t.succeed();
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

    private static NpcGaze reply(ResidentPose p,int elapsed,float partial) {
        var turn=new ResidentPose(p.mood(),p.intensity(),p.age()+elapsed,p.style(),"NOD",elapsed%31,
                elapsed>=31,p.cues(),0,36,0,null,null,p.impression());
        return NpcGaze.sample(turn,1,100+elapsed,partial);
    }

    static void empathy(GameTestHelper t) {
        // Same listener, same clock. Change only the public state of the
        // person facing them. Neither a bystander nor a mirror can contribute.
        int listen=256 | 512 | (1<<10), speak=256 | (17<<10);
        var listener=new ResidentPose("CALM",0,180,1,"NOD",0,false,listen|2,0,36);
        var stranger=new ResidentPose("CALM",0,180,1,"NOD",0,false,listen,0,36);
        var guarded=new ResidentPose("CALM",0,180,0,"NOD",0,false,listen|2,0,36);
        var loss=new ResidentPose("LOSS",1,21,1,"NOD",0,true,speak|1,0,36);
        var good=new ResidentPose("PRIDE",1,19,1,"NOD",0,true,speak,0,36);
        var comfort=new ResidentPose("COMFORT",1,12,1,"NOD",0,true,speak|1|2,0,36);
        var late=new ResidentPose("LOSS",1,21,1,"NOD",12,true,speak|1,0,36);
        var alert=new ResidentPose("FEAR",1,3,1,"NOD",0,true,speak|4|8,0,36);
        t.assertTrue(listener.observing(loss,90)==listener && listener.observing(late,0)==listener
                        && listener.observing(listener,0)==listener && listener.observing(alert,0)==listener
                        && listener.observing(loss,359).impression().concern()==1,
                "Borrowed an unrelated expression or failed across the bearing seam");
        var concerned=listener.observing(loss,0);
        var pleased=listener.observing(good,0);
        var mixed=listener.observing(comfort,0);
        var early=reply(concerned,4,0);
        var crease=reply(concerned,9,0);
        var echo=reply(mixed,15,0);
        var grin=reply(pleased,15,0);
        t.assertTrue(early.feeling().glance()>.8f && early.feeling().press()==0
                        && early.x()>reply(listener,4,0).x() && crease.feeling().press()>.8f
                        && crease.motion().lean()>reply(listener,9,0).motion().lean()
                        && crease.feeling().concern()>reply(stranger.observing(loss,0),9,0).feeling().concern()
                        && early.feeling().glance()>reply(guarded.observing(loss,0),4,0).feeling().glance(),
                "No delay between eyes, concern and the sympathetic lean, or familiarity was ignored");
        t.assertTrue(grin.feeling().concern()==0 && grin.feeling().smile()>.95f
                        && grin.corner(1)>grin.corner(-1) && echo.feeling().concern()>.9f
                        && echo.feeling().smile()>.7f && echo.feeling().swallow()>.9f
                        && echo.voice()==NpcGaze.Voice.SILENT && !mixed.grieving() && mixed.mood().equals("CALM")
                        && reply(mixed,30,1).equals(reply(mixed,31,0)) && reply(mixed,50,0).feeling()==NpcGaze.Feeling.STILL,
                "An answer copied the speaker's mood or voice, or reset at the turn boundary");
        t.succeed();
    }

    private static NpcGaze change(String mood,int ticks,int cues,NpcGaze last) {
        var p=new ResidentPose(mood,1,ticks,1,"NONE",255,false,cues,0,ticks,12,last);
        return NpcGaze.sample(p,1,112+ticks,0);
    }

    static void interruption(GameTestHelper t) {
        var doubt=change("DOUBT",10,16,null);
        var mixed=change("RELIEVED",18,0,doubt);
        var stranger=change("RELIEVED",18,0,null);
        t.assertTrue(doubt.feeling().press()>.9f && doubt.feeling().glance()>.9f
                        && doubt.lid(1)>doubt.lid(-1) && mixed.feeling().concern()>stranger.feeling().concern()
                        && mixed.feeling().smile()>.5f && mixed.feeling().press()==0,
                "A lip press turned into a fixed blink or was cleared together with the brow");
        var stop=change("CALM",5,0,mixed);
        var first=change("FEAR",0,4|8,stop);
        t.assertTrue(stop.feeling().smile()>0 && first.feeling().equals(stop.feeling())
                        && first.motion().equals(stop.motion()) && first.lid(1)==stop.lid(1)
                        && change("FEAR",3,4|8,stop).feeling().smile()==0
                        && change("CALM",33,0,mixed).feeling()==NpcGaze.Feeling.STILL,
                "A second interruption restarted a destination or a smile survived the alarm");
        var unhurt=change("ANGER",13,4|8,null);
        var wounded=change("ANGER",13,4|8|32,null);
        t.assertTrue(wounded.feeling().concern()>unhurt.feeling().concern() && wounded.feeling().press()>.9f
                        && wounded.feeling().glance()==0 && change("THINKING",10,16,null).feeling().concern()<doubt.feeling().concern()
                        && change("EMBARRASSED",17,64,null).feeling().swallow()>.9f
                        && change("CALM",37,4,null).feeling().press()>.9f,
                "Concern, hesitation, embarrassment and nervousness shared one display");
        var wince=change("HURT",6,4|8,null);
        var fading=change("CALM",4,0,wince);
        var startled=change("FEAR",0,4|8,fading);
        t.assertTrue(wince.nuance().wince()>.9f && fading.nuance().wince()>.4f
                        && fading.nuance().wince()<.6f && startled.nuance().equals(fading.nuance())
                        && change("FEAR",4,4|8,fading).nuance().wince()==0,
                "A second interruption reconstructed the unsampled destination of a wince");
        t.succeed();
    }

    static void sharedRecovery(GameTestHelper t) {
        var pupil=worker(t,3);
        var mentor=worker(t,5);
        NpcLifeMap.learn(pupil,"HAUL",false,24);
        NpcLifeMap.learn(mentor,"HAUL",true,20);
        t.runAfterDelay(2,()->{
            NpcLifeMap.learn(mentor,"HAUL",true,20);
            t.assertTrue(NpcLifeMap.consult(pupil,mentor),"No suggestion for the blocked job");
            t.runAfterDelay(65,()->{
                var waiting=ResidentPose.read(pupil);
                t.assertTrue(waiting.acceptingSupport() && !waiting.sharingRelief(),
                        "An untested suggestion was credited as a successful result");
                // Branch the same lesson before either resident has tried it.
                var failed=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
                failed.load(pupil.saveWithoutId(new CompoundTag()));
                NpcLifeMap.learn(failed,"HAUL",false,26);
                var puzzled=ResidentPose.read(failed);
                var first=frame(puzzled,7);
                var second=frame(puzzled,19);
                t.assertTrue(puzzled.questioning() && !puzzled.sharingRelief()
                                && first.x()>.74f && first.motion().left()>1 && first.motion().lean()>.08f
                                && second.x()<-.75f && second.motion().fold()>.6f && second.motion().lean()<0
                                && second.feeling().press()>.9f && second.feeling().smile()==0
                                && frame(puzzled,24).follow()<-.55f && frame(puzzled,55).response().nod()==0,
                        "A failed tip did not interrupt the reaching hand "+puzzled);
                var trial=failed.getPersistentData().getCompound("AstraLifeMap").getCompound("Practice").getCompound("HAUL");
                trial.putUUID("Refuted",pupil.getUUID());
                t.assertTrue(!ResidentPose.read(failed).questioning(),"Blamed another adviser for this trial");
                NpcLifeMap.learn(pupil,"DELIVER",true,26);
                var data=pupil.getPersistentData().getCompound("AstraLifeMap");
                var row=data.getCompound("Practice").getCompound("HAUL");
                var before=data.copy();
                var helped=ResidentPose.read(pupil);
                var pause=frame(helped,31);
                var eyes=frame(helped,43);
                var nod=frame(helped,55);
                t.assertTrue(helped.sharingRelief() && helped.tense() && helped.grateful()
                                && !helped.acceptingSupport() && !helped.reassuring() && helped.age()==0
                                && pause.feeling().concern()>.45f && pause.feeling().smile()>.22f
                                && pause.feeling().press()>.4f && pause.motion().lift()>.3f
                                && eyes.motion().lift()<0 && eyes.x()>.65f && eyes.y()<-.3f
                                && frame(helped,47).follow()>eyes.follow() && eyes.response().nod()==0
                                && nod.motion().fold()>.7f && nod.motion().left()>1 && nod.response().nod()>.8f
                                && nod.voice()==NpcGaze.Voice.SILENT && frame(helped,79).motion()==NpcNuance.Motion.STILL
                                && data.equals(before),"Missing delayed relief or separate thanks "+helped);
                long at=row.getLong("AssistedAt");
                row.putLong("AssistedAt",at+1);
                var alone=ResidentPose.read(pupil);
                t.assertTrue(!alone.sharingRelief() && alone.tense() && frame(alone,55).response().nod()==0
                                && frame(alone,55).motion().left()==0,
                        "An unrelated or future tip received credit "+alone);
                row.putLong("AssistedAt",at);
                for (int tick=0;tick<80;tick++) {
                    var g=frame(helped,tick,1,1,1);
                    var mirror=frame(helped,tick,1,0,1);
                    t.assertTrue(g.equals(frame(helped,tick+1)) && g.x()==-mirror.x()
                                    && g.motion().left()==mirror.motion().right(),
                            "Discontinuous acknowledgement at "+tick);
                }
                t.runAfterDelay(3,()->{
                    NpcLifeMap.learn(pupil,"HAUL",true,26);
                    var copy=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
                    copy.load(pupil.saveWithoutId(new CompoundTag()));
                    var continued=ResidentPose.read(copy);
                    t.assertTrue(continued.sharingRelief() && continued.age()>=3,
                            "Routine work or loading a save restarted the nod "+continued);
                    pupil.setHealth(1);
                    var alarm=ResidentPose.read(pupil);
                    pupil.setHealth(pupil.getMaxHealth());
                    t.assertTrue(alarm.scanning() && !alarm.sharingRelief() && !ResidentPose.read(pupil).sharingRelief()
                                    && change("FEAR",4,4|8,nod).motion().fold()==0,
                            "Danger failed to interrupt the thank-you");
                    t.succeed();
                });
            });
        });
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
