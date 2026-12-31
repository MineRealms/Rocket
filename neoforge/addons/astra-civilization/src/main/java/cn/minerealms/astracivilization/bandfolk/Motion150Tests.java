package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcGaze;
import cn.minerealms.astracivilization.storage.ResidentPose;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Exercise the same public pose and clocks as both clients without loading a renderer. */
@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Motion150Tests {
    private static final int GRIEF=1, WARM=2, TENSE=4, SCAN=8, TALK=256, ANSWER=512;

    private static NpcGaze line(boolean respondent,int elapsed,int style,int cues,float partial) {
        boolean speaking=respondent==(elapsed>=31);
        var p=new ResidentPose("CALM",0,180+elapsed,style,"NOD",elapsed%31,speaking,
                TALK|(respondent?ANSWER:0)|cues,0,36);
        return NpcGaze.sample(p,1,100+elapsed,partial);
    }

    @GameTest(template="hand_meadow",batch="motion150_exchange")
    public static void listenerAnticipatesReplyAcrossTurnBoundary(GameTestHelper t) {
        var wait=line(true,12,1,WARM,0);
        var intake=line(true,30,1,WARM,0);
        t.assertTrue(wait.voice()==NpcGaze.Voice.SILENT && wait.response().nod()>.9f
                && wait.motion().pitch()>.15f && line(false,12,1,WARM,0).voice().open()==0,
                "Acknowledgement missed the speaker's pause");
        t.assertTrue(intake.response().inhale()>.9f && intake.motion().lift()>.35f
                && intake.y()<-.3f && intake.convergence()>.3f && intake.voice()==NpcGaze.Voice.SILENT,
                "Listener never looked back or started talking early");
        t.assertTrue(line(true,30,1,WARM,1).equals(line(true,31,1,WARM,0)),
                "The listener snapped at the turn boundary");
        for (int i=0;i<62;i++) {
            var a=line(false,i,2,0,.5f);
            var b=line(true,i,2,0,.5f);
            t.assertTrue(a.voice().open()*b.voice().open()==0 && b.equals(line(true,i,2,0,.5f)),
                    "Overlapping syllables or different second render pass at "+i);
        }
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion150_personality")
    public static void reservedAndOutgoingRepliesUseDifferentPhrasing(GameTestHelper t) {
        var reserved=line(true,33,0,0,0);
        var open=line(true,33,2,0,0);
        var mourning=line(true,33,2,GRIEF|WARM,0);
        t.assertTrue(reserved.voice()==NpcGaze.Voice.SILENT && reserved.response().inhale()>.9f
                && open.voice().open()>.5f && open.voice().round()>.7f && mourning.voice().open()<.1f,
                "All respondents entered the same syllable together");
        t.assertTrue(line(true,42,2,0,0).voice().round()<-.6f && line(true,55,2,0,0).voice().open()>.4f
                && line(true,55,0,0,0).voice()==NpcGaze.Voice.SILENT
                && line(true,61,2,0,0).voice()==NpcGaze.Voice.SILENT,
                "The final phrase did not resolve before the exchange ended");
        t.succeed();
    }

    private static HandEntity resident(GameTestHelper t) {
        var actor=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        actor.setProfession(BandData.Profession.HAULER);
        actor.setNoAi(true);
        return actor;
    }

    @GameTest(template="hand_meadow",batch="motion150_mixed")
    public static void griefAndGratitudeOutlastTheGesture(GameTestHelper t) {
        var actor=resident(t);
        var lost=resident(t);
        var guest=resident(t);
        var social=actor.mind.social;
        social.receipt(lost.mind.social,true);
        social.mourn(lost);
        guest.mind.social.helped(social);
        var book=actor.getPersistentData().getCompound(HandMind.KEY);
        book.putInt("Sociability",55);
        book.putInt("Openness",-20);
        t.assertTrue(ResidentPose.read(actor).style()==0,"Learned reserve was ignored");
        book.putInt("Openness",20);
        var copy=resident(t);
        copy.load(actor.saveWithoutId(new CompoundTag()));
        var p=ResidentPose.read(copy);
        var earlier=NpcGaze.sample(p,1,7,0).response();
        var later=NpcGaze.sample(p,1,22,0).response();
        t.assertTrue(p.style()==2 && p.grieving() && p.grateful() && !p.speaking()
                && earlier.press()>.8f && earlier.inhale()>.5f && later.cheek()>earlier.cheek()
                && later.press()>0 && later.press()<earlier.press() && copy.getTarget()==null,
                "Loss, gratitude or learned openness disappeared after loading "+p);
        copy.setHealth(1);
        var danger=ResidentPose.read(copy);
        t.assertTrue(danger.scanning() && NpcGaze.sample(danger,1,22,0).response()==NpcGaze.Response.STILL,
                "The smile took priority over injury");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion150_interruption")
    public static void dangerCutsShortAnUnfinishedReply(GameTestHelper t) {
        var old=line(true,30,1,TENSE|WARM,0);
        t.assertTrue(old.response().press()>0 && old.response().inhale()>.9f,"Missing guarded intake");
        for (int dt=0;dt<=3;dt++) {
            var p=new ResidentPose("FEAR",1,dt,1,"NOD",dt,true,TALK|ANSWER|TENSE|SCAN,0,dt,30,old);
            var g=NpcGaze.sample(p,1,130+dt,0);
            t.assertTrue(g.voice()==NpcGaze.Voice.SILENT && (dt!=0 || g.response().equals(old.response()))
                    && (dt!=3 || g.response()==NpcGaze.Response.STILL),"Interrupted reply restarted at "+dt);
        }
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion150_distance")
    public static void staggeredFramesNeverHideANewSnapshot(GameTestHelper t) {
        for (int now=100;now<140;now++) {
            int changed=0;
            for (int id=0;id<4;id++) {
                int at=ResidentPose.coarseTick(now,id,90);
                if (at==now) changed++;
                t.assertTrue(at<=now && now-at<4 && ResidentPose.coarseTick(now,id,now)==now,
                        "Stale or premature distant pose");
            }
            t.assertTrue(changed==1,"All residents refreshed on the same tick");
        }
        t.succeed();
    }
}
