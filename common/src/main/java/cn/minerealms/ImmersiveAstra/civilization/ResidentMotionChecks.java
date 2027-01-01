package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.storage.NpcErrand;
import cn.minerealms.ImmersiveAstra.storage.NpcGaze;
import cn.minerealms.ImmersiveAstra.storage.NpcLifeMap;
import cn.minerealms.ImmersiveAstra.storage.ResidentPose;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

/** Exercise the public pose for every resident, without loading client models on the server. */
final class ResidentMotionChecks {
    private static NpcGaze sample(ResidentPose p,int age) {
        var pose=new ResidentPose(p.mood(),p.intensity(),age,p.style(),"NONE",255,false,p.cues(),0,36);
        return NpcGaze.sample(pose,1,100+age,0);
    }

    static void twoPatients(GameTestHelper test) {
        var level=test.getLevel();
        var first=test.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.VILLAGER,new net.minecraft.core.BlockPos(3,3,5));
        var second=test.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.VILLAGER,new net.minecraft.core.BlockPos(7,3,5));
        first.setNoGravity(true);
        second.setNoGravity(true);
        first.setHealth(first.getMaxHealth()*.4f);
        var people=new java.util.LinkedHashMap<String,PathfinderMob>();
        for (var type:BuiltInRegistries.ENTITY_TYPE) {
            var id=BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (!id.getNamespace().equals("immersiveastra") || !DefaultAttributes.hasSupplier(type)
                    || !(type.create(level) instanceof PathfinderMob mob) || ResidentBehavior.social(mob)==null) continue;
            mob.setNoAi(true);
            mob.setPos((first.getX()+second.getX())*.5,first.getY(),first.getZ()-2);
            NpcLifeMap.aided(mob,first,22);
            people.put(id.getPath(),mob);
        }
        test.assertTrue(people.size()>=33 && people.containsKey("interstellar_banker"),"Missing resident rigs");
        test.runAfterDelay(3,()->{
            for (var helper:people.values()) NpcLifeMap.aided(helper,second,24);
            test.runAfterDelay(60,()->{
                people.forEach((id,helper)->{
                    var glance=ResidentPose.read(helper);
                    var arm=sample(glance,64);
                    test.assertTrue(glance.checkingPatients() && glance.tense() && glance.patientYaw()>0
                                    && !glance.inConversation() && !glance.workingThrough() && arm.motion().right()>.72f
                                    && arm.feeling().concern()>.9f && arm.voice()==NpcGaze.Voice.SILENT,
                            "No silent check of the earlier patient for "+id+" "+glance);
                });
                test.runAfterDelay(30,()->{
                    people.forEach((id,helper)->{
                        var back=ResidentPose.read(helper);
                        test.assertTrue(back.checkingPatients() && back.patientYaw()<0 && sample(back,89).motion().left()>.6f,
                                "Failed to turn back to the latest patient for "+id+" "+back);
                    });
                    test.succeed();
                });
            });
        });
    }

    static void guardedThanks(GameTestHelper test) {
        var level=test.getLevel();
        var pos=test.absolutePos(new net.minecraft.core.BlockPos(3,1,3));
        var peer=net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        peer.setPos(pos.getX()+2.5,pos.getY(),pos.getZ()+.5);
        var people=new java.util.LinkedHashMap<String,PathfinderMob>();
        for (var type:BuiltInRegistries.ENTITY_TYPE) {
            var id=BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (!id.getNamespace().equals("immersiveastra") || !DefaultAttributes.hasSupplier(type)
                    || !(type.create(level) instanceof PathfinderMob mob) || ResidentBehavior.social(mob)==null) continue;
            mob.setNoAi(true);
            mob.setPos(pos.getX()+.5,pos.getY(),pos.getZ()+.5);
            NpcLifeMap.bond(mob,peer,"HAUL",false);
            test.assertTrue(!ResidentPose.read(mob).guarded(),"A breach alone triggered thanks for "+id);
            people.put(id.getPath(),mob);
        }
        test.assertTrue(people.size()>=33 && people.containsKey("interstellar_banker"),
                "Missing residents, including the banker's body rig "+people.keySet());
        test.runAfterDelay(2,()->{
            people.forEach((id,mob)->{
                NpcLifeMap.bond(mob,peer,"AID",true);
                var social=ResidentPose.read(mob);
                var hold=sample(social,23);
                var soft=sample(social,29);
                var open=sample(social,60);
                test.assertTrue(social.guarded() && social.age()==0 && social.tense() && social.grateful()
                                && !social.workingThrough() && hold.feeling().swallow()>.8f
                                && hold.motion().fold()>.5f && hold.motion().left()>.8f && hold.motion().right()==0
                                && soft.feeling().concern()>.8f && soft.feeling().smile()>.28f
                                && open.motion().lean()>.08f && open.motion().right()>.6f && open.motion().left()==0
                                && open.voice()==NpcGaze.Voice.SILENT && !sample(social,98).motion().usesArms(),
                        "Missing guarded response or wrong wrist for "+id+" "+social);
                mob.setHealth(mob.getMaxHealth()*.1f);
                var urgent=ResidentPose.read(mob);
                mob.setHealth(mob.getMaxHealth());
                test.assertTrue(urgent.scanning() && !urgent.guarded() && !ResidentPose.read(mob).guarded(),
                        "A cancelled gesture resumed for "+id);
            });
            test.succeed();
        });
    }

    static void retry(GameTestHelper test) {
        var level=test.getLevel();
        level.setDayTime(3000);
        int count=0;
        var seen=new java.util.HashSet<String>();
        for (var type:BuiltInRegistries.ENTITY_TYPE) {
            var id=BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (!id.getNamespace().equals("immersiveastra") || !DefaultAttributes.hasSupplier(type)
                    || !(type.create(level) instanceof PathfinderMob mob) || ResidentBehavior.social(mob)==null) continue;
            mob.setNoAi(true);
            // The banker shares posture and event clocks. Its skin remains
            // excluded in AlienFace, even for a replacement resource pack.
            var stop=test.absolutePos(new net.minecraft.core.BlockPos(3,1,3));
            mob.setPos(stop.getX()+.5,stop.getY(),stop.getZ()+.5);
            NpcErrand.fail(mob,stop,NpcErrand.STORE,false);
            var thinking=ResidentPose.read(mob);
            test.assertTrue(thinking.thinking() && thinking.mood().equals("THINKING")
                            && sample(thinking,8).accent().dart()<0 && sample(thinking,12).accent().tilt()<0,
                    "No first look at the missed stop for "+id+" "+thinking);
            var alt=stop.east();
            NpcErrand.depart(mob,alt,NpcErrand.STORE);
            NpcErrand.finish(mob,alt,NpcErrand.STORE);
            var recovered=ResidentPose.read(mob);
            test.assertTrue(recovered.relieved() && recovered.tense() && !recovered.waryRelief()
                            && sample(recovered,24).accent().breath()<-.75f
                            && sample(recovered,30).accent().tilt()>.7f && sample(recovered,50).accent()==NpcGaze.Accent.STILL,
                    "No release and last look for "+id+" "+recovered);
            // A previous failed stop is retained even though the active job
            // has been retired. Substitute an older repeated sample without
            // bypassing the server's actual arrival check.
            var missed=mob.getPersistentData().getList("AstraStopHistory",10).getCompound(0);
            missed.putInt("Count",2);
            var checkedAgain=ResidentPose.read(mob);
            var concern=sample(checkedAgain,34);
            var hand=sample(checkedAgain,40);
            test.assertTrue(checkedAgain.waryRelief() && !checkedAgain.workingThrough()
                            && concern.x()<-.31f && concern.feeling().concern()>.4f && concern.feeling().smile()>.28f
                            && sample(checkedAgain,25).regulation().mask()>.49f
                            && sample(checkedAgain,37).regulation().throat()>.35f
                            && sample(checkedAgain,47).regulation().settle()>.32f
                            && sample(recovered,37).regulation().throat()==0
                            && hand.motion().fold()>.2f && hand.motion().left()>.32f
                            && sample(checkedAgain,59).motion()==cn.minerealms.ImmersiveAstra.storage.NpcNuance.Motion.STILL,
                    "No delayed check or recovery for "+id+" "+checkedAgain);
            missed.putString("World","test:elsewhere");
            test.assertTrue(!ResidentPose.read(mob).waryRelief(),"Another world's failures followed "+id);
            missed.putString("World",level.dimension().location().toString());
            missed.putInt("Count",1);
            NpcLifeMap.learn(mob,"HAUL",false,24);
            var setback=ResidentPose.read(mob);
            test.assertTrue(setback.workingThrough() && setback.doubtful()
                    && sample(setback,13).reaction().retreat()>0 && sample(setback,13).feeling().press()>0
                    && sample(setback,13).feeling().smile()==0,"No setback for "+id+" "+setback);
            var history=mob.getPersistentData().getCompound("AstraLifeMap");
            var interest=history.getCompound("Interests").getCompound("HAUL");
            interest.putInt("Appeal",-3);
            var hesitant=ResidentPose.read(mob);
            var check=sample(hesitant,9);
            test.assertTrue(hesitant.reconsidering() && !hesitant.reassuring() && !hesitant.savoring()
                    && check.x()<0 && check.follow()>0 && check.feeling().smile()==0,
                    "Past disappointments did not change the new inspection for "+id);
            interest.putInt("Appeal",0);
            NpcLifeMap.learn(mob,"DELIVER",true,26);
            var retry=ResidentPose.read(mob);
            int courage=NpcLifeMap.courage(mob);
            test.assertTrue(retry.workingThrough() && !retry.doubtful() && retry.cautious()==(courage<45)
                    && retry.decisive()==(courage>=60) && sample(retry,6).reaction().inspect()>0
                    && sample(retry,6).reaction().soften()==0 && sample(retry,21).motion().exhale()>.6f
                    && sample(retry,35).reaction().soften()>.75f && sample(retry,6).feeling().smile()==0
                    && sample(retry,35).feeling().smile()>.5f,"Incorrect recovery for "+id+" "+retry);
            interest.putInt("Appeal",7);
            history.getCompound("Practice").getCompound("HAUL").putInt("Proved",4);
            var favourite=ResidentPose.read(mob);
            test.assertTrue(favourite.savoring() && !favourite.regrouping() && sample(favourite,49).feeling().smile()>.7f
                    && sample(favourite,49).motion().right()>.5f && !sample(favourite,72).motion().usesArms(),
                    "No measured follow-through for "+id);
            // Same public signal on every rig. Only this task has a matching
            // suggestion. The actual two-turn lesson runs in motion239_recovery.
            NpcLifeMap.learn(mob,"GATHER",false,24);
            var tips=new CompoundTag();
            var tip=new CompoundTag();
            tip.putUUID("Who",new java.util.UUID(0,17));
            tip.putString("World",level.dimension().location().toString());
            tip.putLong("At",level.getGameTime());
            tips.put("GATHER",tip);
            history.put("Tips",tips);
            NpcLifeMap.learn(mob,"GATHER",true,24);
            var helped=ResidentPose.read(mob);
            var nod=sample(helped,45);
            test.assertTrue(!favourite.sharingRelief() && helped.sharingRelief() && helped.grateful()
                    && nod.response().nod()>.3f && nod.motion().left()>.7f && nod.motion().fold()>.45f
                    && nod.voice()==NpcGaze.Voice.SILENT && !sample(helped,79).motion().usesArms(),
                    "No acknowledgement after a verified suggestion for "+id+" "+helped);
            // Restore the two records produced by a missed handover. The
            // actual receipt, repair and reload run in motion269_apology.
            var feelings=new CompoundTag();
            var regret=new CompoundTag();
            var note=new CompoundTag();
            var peer=new java.util.UUID(269,19);
            long now=level.getGameTime();
            note.putUUID("OwedTo",peer);
            note.putLong("EmbarrassedAt",now);
            note.putLong("EmbarrassedUntil",now+100);
            mob.getPersistentData().put("AstraDeliberation",note);
            feelings.put("Regrets",regret);
            mob.getPersistentData().put("AstraFeelings",feelings);
            test.assertTrue(!ResidentPose.read(mob).remorseful(),"Missing debt triggered an apology for "+id);
            regret.putLong(peer.toString(),now);
            var sorry=ResidentPose.read(mob);
            test.assertTrue(sorry.remorseful() && !sorry.workingThrough() && sorry.age()==0
                            && sample(sorry,9).regulation().mask()>.65f && sample(sorry,22).regulation().throat()>.6f
                            && sample(sorry,22).motion().fold()>.5f && sample(sorry,60).motion().right()>.8f
                            && !sample(sorry,90).motion().usesArms(),"No hesitation and second reach for "+id+" "+sorry);
            mob.setHealth(mob.getMaxHealth()*.1f);
            var alarm=ResidentPose.read(mob);
            test.assertTrue(alarm.scanning() && !alarm.savoring() && !alarm.sharingRelief() && !alarm.remorseful()
                    && sample(alarm,11).feeling().concern()>.9f
                    && sample(alarm,11).feeling().smile()==0,"Recovery overrode alarm for "+id);
            seen.add(id.getPath());
            count++;
        }
        test.assertTrue(count>=33 && seen.containsAll(java.util.List.of("interstellar_banker",
                "interstellar_trader","ceres_black_marketeer","exchange_guard")),
                "Missing merchant, guard or resident pose, found "+seen);
        test.succeed();
    }
}
