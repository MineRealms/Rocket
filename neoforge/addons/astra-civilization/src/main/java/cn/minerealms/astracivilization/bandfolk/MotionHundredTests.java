package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcNuance;
import cn.minerealms.astracivilization.storage.NpcReasoning;
import cn.minerealms.astracivilization.storage.ResidentPose;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static cn.minerealms.astracivilization.bandfolk.WorkshopTests.Site;

/** Exercise the same public clocks used by both renderers on a dedicated server. */
@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class MotionHundredTests {
    private static NpcNuance at(ResidentPose p,int age,int seed) {
        var sample=new ResidentPose(p.mood(),p.intensity(),age,p.style(),p.gesture(),p.gestureAge(),
                p.speaking(),p.cues(),p.prior(),32);
        return NpcNuance.sample(sample,seed,0);
    }

    @GameTest(template="hand_meadow",batch="motion100_recheck")
    public static void compareThenRelaxAfterVerification(GameTestHelper t) {
        var s=new Site(t,252);
        var a=s.lead;
        NpcReasoning.failed(a,"DELIVER",s.pad,NpcReasoning.Cause.PATH);
        var doubt=ResidentPose.read(a);
        float first=at(doubt,10,1).study();
        t.assertTrue(doubt.doubtful() && first>.4f && at(doubt,24,1).study()<-.35f,
                "No change of attention during comparison "+doubt);
        t.assertTrue(at(doubt,10,0).study()==-first && at(doubt,10,1).study()==first,
                "Individual bias was unstable or shared");
        NpcReasoning.verified(a,"DELIVER",s.pad.east());
        t.assertTrue(ResidentPose.read(a).doubtful(),"A different site ended the comparison");
        NpcReasoning.verified(a,"DELIVER",s.pad);
        var relief=ResidentPose.read(a);
        t.assertTrue(relief.relieved() && at(relief,5,1).study()>0 && at(relief,5,1).release()==0
                && at(relief,27,1).release()>.45f && at(relief,59,1).release()==0,
                "Recheck must precede relaxation and subside "+relief);
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion100_defense")
    public static void aWoundedDefenderStillShowsFear(GameTestHelper t) {
        var s=new Site(t,254);
        var a=s.lead;
        var threat=EntityType.HUSK.create(s.level);
        a.mind.social.offended(threat,false);
        var hurt=ResidentPose.read(a);
        t.assertTrue(hurt.mood().equals("HURT") && at(hurt,8,1).wince()>.75f
                && at(hurt,21,1).wince()>at(hurt,17,1).wince() && at(hurt,85,1).wince()==0,
                "The reflex was missing or repeating "+hurt);
        var journal=a.getPersistentData().getCompound(HandMind.KEY);
        journal.getCompound("Reaction").putLong("Time",s.level.getGameTime()-40);
        journal.putInt("FieldExperience",4);
        a.setHealth(.4f*a.getMaxHealth());
        a.setTarget(threat);
        var defending=ResidentPose.read(a);
        var effort=at(defending,25,1);
        t.assertTrue(defending.mood().equals("ANGER") && effort.fear()>.25f && effort.resolve()>.8f
                && a.getTarget()==threat,"Wounded defender lost caution or target "+defending+" / "+effort);
        a.setHealth(1);
        var panic=ResidentPose.read(a);
        t.assertTrue(panic.mood().equals("FEAR") && at(panic,25,1).fear()>effort.fear()
                && at(panic,25,1).resolve()<effort.resolve(),"Critical danger left the same stance "+panic);
        a.setTarget(null);
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion100_grief")
    public static void acceptingHelpDoesNotEndMourning(GameTestHelper t) {
        // The timeline below needs a real, nonnegative timestamp even when
        // this test runs first on a brand new dedicated world.
        long now=t.getLevel().getGameTime();
        if (now<72) {
            t.runAfterDelay(72-now,()->acceptingHelpDoesNotEndMourning(t));
            return;
        }
        var s=new Site(t,256);
        var a=s.lead;
        a.mind.social.receipt(s.two.mind.social,true);
        a.mind.social.mourn(s.two);
        s.one.mind.social.helped(a.mind.social);
        var p=ResidentPose.read(a);
        t.assertTrue(p.grieving() && p.grateful() && at(p,26,1).gratitude()>.9f
                && at(p,26,1).release()>0 && at(p,26,1).pitch()<0,
                "No return of eye contact during mourning "+p);
        var journal=a.getPersistentData().getCompound(HandMind.KEY);
        journal.getCompound("Reaction").putLong("Time",s.level.getGameTime()-72);
        var copy=(HandEntity)EntityType.VILLAGER.create(s.level);
        copy.load(a.saveWithoutId(new CompoundTag()));
        var restored=ResidentPose.read(copy);
        var quiet=NpcNuance.sample(restored,1,0);
        t.assertTrue(restored.age()==72 && restored.grieving() && quiet.gratitude()>0
                && quiet.gratitude()<.5f && quiet.release()==0 && !restored.speaking(),
                "Reload replayed a greeting or dropped the lingering feeling "+restored+" / "+quiet);
        copy.setHealth(1);
        var critical=ResidentPose.read(copy);
        t.assertTrue(critical.grieving() && at(critical,26,1).gratitude()==0
                && at(critical,26,1).fear()>0,"Emergency did not suppress the smile");
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion100_blend")
    public static void interruptedReactionHasItsOwnClock(GameTestHelper t) {
        // Original wire codes for HURT, full strength, ordinary manner.
        int before=1 | 15<<5 | 1<<9;
        float previous=1;
        for (int tick=0;tick<=8;tick++) {
            var p=new ResidentPose("THINKING",1,90+tick,1,"NONE",255,false,0,before,tick,9);
            var n=NpcNuance.sample(p,4,0);
            float half=NpcNuance.sample(p,4,.5f).wince();
            t.assertTrue(n.wince()<=previous && n.wince()>=half && (tick==0?n.wince()==1:tick==8?
                    n.wince()==0:n.wince()>0 && n.wince()<1),"Discontinuous interrupted flinch "+tick+" / "+n);
            previous=half;
        }
        t.assertTrue(NpcNuance.sample(ResidentPose.CALM,1,0)==NpcNuance.STILL,
                "Idle residents allocated a performance");
        t.succeed();
    }
}
