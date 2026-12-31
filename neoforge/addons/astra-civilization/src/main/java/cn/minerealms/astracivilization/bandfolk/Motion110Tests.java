package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcGaze;
import cn.minerealms.astracivilization.storage.ResidentPose;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Use the rendering clocks on a dedicated server without loading the client model classes. */
@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Motion110Tests {
    private static NpcGaze at(String mood, int age, int seed) {
        var p=new ResidentPose(mood,1,age,1,"NONE",255,false);
        return NpcGaze.sample(p,seed,age+21,0);
    }

    @GameTest(template="hand_meadow",batch="motion110_blink")
    public static void staggeredLidsStayOnOneClock(GameTestHelper t) {
        var p=ResidentPose.CALM;
        // Both seeds have the same delay. Changing just the low bit switches
        // the leading eye. Multiple passes through one frame cannot advance it.
        var a=NpcGaze.sample(p,56,163,.25f);
        var b=NpcGaze.sample(p,57,162,.25f);
        t.assertTrue(a.rightLid()>.98f && a.leftLid()<.4f && a.rightLid()==b.leftLid()
                && a.leftLid()==b.rightLid() && a.equals(NpcGaze.sample(p,56,163,.25f)),
                "The blink was symmetrical or render-order dependent "+a+" / "+b);
        t.assertTrue(NpcGaze.sample(p,56,163,1).equals(NpcGaze.sample(p,56,164,0))
                && NpcGaze.sample(p,56,169,0).lid(0)==0,"Lids jumped or failed to reopen");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion110_attention")
    public static void eyesLeadHeadThenMouthSettles(GameTestHelper t) {
        var first=at("DOUBT",3,1);
        var turn=at("DOUBT",17,1);
        var next=at("DOUBT",24,1);
        t.assertTrue(first.x()>.75f && first.follow()==0 && turn.x()<-.75f && turn.follow()>0
                && next.follow()<0 && next.convergence()>.3f,"Head moved before the eyes "+first+" / "+turn);
        var shy=at("EMBARRASSED",11,1);
        var peek=at("EMBARRASSED",36,1);
        t.assertTrue(shy.x()>0 && shy.y()>.75f && peek.x()<0 && peek.y()<0 && peek.brow()>0,
                "Avoidance never returned to the speaker");
        var ease=at("RELIEVED",23,1);
        var rebound=at("RELIEVED",38,1);
        t.assertTrue(ease.corner(1)>ease.corner(-1) && rebound.corner(1)<rebound.corner(-1)
                && at("RELIEVED",60,1).lift()==0 && at("RELIEVED",60,1).jaw()==0,
                "The two mouth corners did not relax separately "+ease+" / "+rebound);
        t.succeed();
    }

    private static NpcGaze fade(NpcGaze previous,int dt) {
        var p=new ResidentPose("CALM",0,dt,1,"NONE",255,false,0,0,dt,8,previous);
        return NpcGaze.sample(p,1,35+dt,0);
    }

    @GameTest(template="hand_meadow",batch="motion110_transition")
    public static void interruptionKeepsOnlyWitnessedLandmarks(GameTestHelper t) {
        var shock=NpcGaze.sample(new ResidentPose("FEAR",1,4,1,"NONE",255,false,12,0,32),1,35,0);
        var early=fade(shock,2);
        var later=fade(shock,15);
        t.assertTrue(shock.jaw()>.8f && early.jaw()>0 && early.jaw()<shock.jaw()
                && later.jaw()==0 && later.tension()>.45f && fade(shock,36).tension()==0,
                "A held breath either froze or disappeared instantly "+early+" / "+later);
        var again=fade(early,0);
        t.assertTrue(again.jaw()==early.jaw() && again.brow()==early.brow() && again.tension()==early.tension()
                && fade(null,0).tension()==0,"Rapid interruption or fresh observation replayed the shock");
        t.succeed();
    }

    private static HandEntity person(GameTestHelper t,BlockPos pos,int sociability) {
        var actor=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        actor.setProfession(BandData.Profession.TRADER);
        actor.setHomeVillage(t.absolutePos(BlockPos.ZERO).asLong());
        actor.mind.social.mood();
        var d=actor.getPersistentData().getCompound(HandMind.KEY);
        d.putInt("Sociability",sociability);
        d.putInt("Care",100);
        actor.moveTo(pos,-90,0);
        actor.setYHeadRot(-90);
        return actor;
    }

    @GameTest(template="hand_meadow",batch="motion110_trust")
    public static void familiarFaceAndUrgentInterruption(GameTestHelper t) {
        var level=t.getLevel();
        level.setDayTime(3000);
        var pos=t.absolutePos(new BlockPos(4,3,4));
        var chunk=new ChunkPos(pos);
        boolean forced=level.setChunkForced(chunk.x,chunk.z,true);
        t.startSequence().thenWaitUntil(()->t.assertTrue(level.isPositionEntityTicking(pos)
                && level.areEntitiesLoaded(chunk.toLong()),"Waiting for the local entity index"))
                .thenExecute(()->{
                    var a=person(t,pos.west(),0);
                    var b=person(t,pos,95);
                    try {
                        t.assertTrue(level.addFreshEntity(b),"Partner missing from scene");
                        var social=a.mind.social;
                        for (int i=0;i<3;i++) social.receipt(b.mind.social,true);
                        t.assertTrue((social.socialCues()&1)==0,"Inventory exchange became a visit");
                        social.idle(level,HandEntity.class,h->h==b?b.mind.social:null);
                        var p=ResidentPose.read(a);
                        t.assertTrue((social.socialCues()&5)==5 && p.hasBearing() && p.shy() && p.grateful()
                                && NpcGaze.sample(p,1,32,0).warmth()>.8f,
                                "A familiar companion did not put the reserved speaker at ease "+p);
                        a.setHealth(1);
                        var emergency=ResidentPose.read(a);
                        t.assertTrue(emergency.scanning() && !emergency.inConversation() && !emergency.grateful()
                                && NpcGaze.sample(emergency,1,35,0).warmth()==0 && a.getTarget()==null,
                                "A social cue interfered with a critical injury "+emergency);
                    } finally {
                        b.discard();
                        if (forced) level.setChunkForced(chunk.x,chunk.z,false);
                    }
                }).thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="motion110_memory")
    public static void rememberedDangerDoesNotInventAnotherHit(GameTestHelper t) {
        var a=person(t,t.absolutePos(new BlockPos(4,3,4)),70);
        var level=t.getLevel();
        a.mind.social.offended(EntityType.HUSK.create(level),false);
        var journal=a.getPersistentData().getCompound(HandMind.KEY);
        journal.getCompound("Reaction").putLong("Time",level.getGameTime()-200);
        var history=a.getPersistentData().getCompound("AstraFeelings");
        var before=history.copy();
        var p=ResidentPose.read(a);
        t.assertTrue(p.tense() && !p.scanning() && NpcGaze.sample(p,1,32,0).jaw()==0
                && before.equals(history) && a.getTarget()==null,"An old injury became an active threat "+p);
        history.putLong("AlarmAt",level.getGameTime()+1);
        t.assertFalse(ResidentPose.read(a).tense(),"A future injury was displayed");
        t.succeed();
    }
}
