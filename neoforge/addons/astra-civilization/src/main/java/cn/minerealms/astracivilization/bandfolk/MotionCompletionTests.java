package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcGaze;
import cn.minerealms.astracivilization.storage.NpcNuance;
import cn.minerealms.astracivilization.storage.NpcReasoning;
import cn.minerealms.astracivilization.storage.ResidentPose;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The clock and landmarks are shared by both resident rigs. No client classes here. */
@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class MotionCompletionTests {
    @GameTest(template="hand_meadow",batch="motion_completion")
    public static void onlyCurrentComparisonsProduceAnOffer(GameTestHelper t) {
        var level=t.getLevel();
        level.setDayTime(3000);
        var hand=(HandEntity)EntityType.VILLAGER.create(level);
        hand.setProfession(BandData.Profession.HAULER);
        hand.setNoAi(true);
        var site=hand.blockPosition();
        NpcReasoning.plan(hand,"Inspect",site,"one",1);
        t.assertFalse(ResidentPose.read(hand).proposing(),"One path became a comparison");
        NpcReasoning.failed(hand,"Inspect",site,NpcReasoning.Cause.STOCK);
        NpcReasoning.plan(hand,"Inspect",site,"two",2);
        var d=hand.getPersistentData().getCompound("AstraDeliberation");
        var plan=d.getCompound("Proposal");
        long now=level.getGameTime();
        var before=d.copy();
        var p=ResidentPose.read(hand);
        t.assertTrue(p.doubtful() && p.proposing() && p.gestureAge()==0 && !p.speaking()
                && before.equals(d),"Reading the proposal replaced doubt, changed the plan or invented speech "+p);
        plan.putLong("Time",now-21);
        d.putLong("ReflectionAt",now-22);
        var late=ResidentPose.read(hand);
        t.assertTrue(late.proposing() && late.gestureAge()==21,"Tracking replayed the offer "+late);
        plan.putLong("Time",now+1);
        t.assertFalse(ResidentPose.read(hand).proposing(),"A future choice was shown");
        plan.putLong("Time",now-36);
        d.putLong("ReflectionAt",now-40);
        t.assertFalse(ResidentPose.read(hand).proposing(),"An old choice replayed");
        plan.putLong("Time",now);
        hand.setHealth(1);
        var urgent=ResidentPose.read(hand);
        t.assertTrue(urgent.scanning() && !urgent.proposing() && hand.getTarget()==null,"Danger lost priority");
        t.succeed();
    }

    private static NpcGaze offer(int beat,int seed,float partial) {
        var p=new ResidentPose("CALM",0,200+beat,1,"PROPOSE",beat,false);
        return NpcGaze.sample(p,seed,44+beat,partial);
    }

    @GameTest(template="hand_meadow",batch="motion_completion")
    public static void binocularFixationLeadsShouldersAndReturns(GameTestHelper t) {
        var find=offer(2,1,0);
        var hold=offer(7,1,0);
        var choose=offer(12,1,0);
        var present=offer(21,1,0);
        var back=offer(24,1,0);
        t.assertTrue(find.x()>.7f && find.follow()==0 && !find.motion().usesArms()
                && hold.eyeX(hold.x(),1)<find.eyeX(find.x(),1) && hold.motion().left()>.5f
                && choose.x()<-.8f && choose.follow()>0 && present.motion().right()>1
                && back.y()<-.4f && back.brow()>.5f && back.motion().open()>.25f
                && offer(35,1,0).motion()==NpcNuance.Motion.STILL,"The offer lost its order or repeated");
        for (int i=0;i<35;i++) {
            var a=offer(i,1,.5f);
            var b=offer(i,0,.5f);
            float right=a.eyeX(a.x(),-1),left=a.eyeX(a.x(),1);
            t.assertTrue(right>=left && right<=1 && left>=-1 && right==-b.eyeX(b.x(),1)
                    && offer(i,1,1).equals(offer(i+1,1,0)),"Eye alignment or render clock broke at "+i);
        }
        t.succeed();
    }

    private static NpcGaze relieved(NpcGaze prior,int dt) {
        var p=new ResidentPose("RELIEVED",1,dt,1,"NONE",255,false,0,17,dt,23,prior);
        return NpcGaze.sample(p,1,45+dt,0);
    }

    @GameTest(template="hand_meadow",batch="motion_completion")
    public static void verifiedRecoveryKeepsOnlyTheWitnessedFixation(GameTestHelper t) {
        var prior=NpcGaze.sample(new ResidentPose("DOUBT",1,23,1,"NONE",255,false),1,45,0);
        var held=relieved(prior,5);
        var unseen=relieved(null,5);
        var released=relieved(prior,15);
        t.assertTrue(held.x()==prior.x() && held.x()<-.7f && held.convergence()>.3f
                && held.motion().lift()>0 && unseen.x()==0 && unseen.motion().lift()==0
                && released.x()==0 && released.motion().lift()<0 && released.motion().pitch()>.1f
                && relieved(prior,35).equals(relieved(null,35)),"Relief snapped, replayed or held the check");
        t.succeed();
    }
}
