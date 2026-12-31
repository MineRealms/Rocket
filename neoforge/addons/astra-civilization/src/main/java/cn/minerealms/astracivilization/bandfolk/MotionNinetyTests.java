package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcDeliberation;
import cn.minerealms.astracivilization.storage.NpcReasoning;
import cn.minerealms.astracivilization.storage.ResidentPose;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static cn.minerealms.astracivilization.bandfolk.WorkshopTests.Site;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class MotionNinetyTests {
    @GameTest(template="hand_meadow",batch="motion90_thought")
    public static void doubtThoughtAndRelease(GameTestHelper t) {
        var s=new Site(t,242);
        var actor=s.lead;
        NpcDeliberation.consider(actor,"核查","正在核对路线",true);
        var plan=ResidentPose.read(actor);
        t.assertTrue(plan.thinking() && plan.mood().equals("THINKING"),"No deliberation "+plan);
        NpcReasoning.failed(actor,"DELIVER",s.pad,NpcReasoning.Cause.PATH);
        var puzzled=ResidentPose.read(actor);
        t.assertTrue(puzzled.doubtful() && puzzled.thinking() && puzzled.age()==0,"Lost uncertainty "+puzzled);
        NpcReasoning.verified(actor,"DELIVER",s.pad.east());
        t.assertTrue(ResidentPose.read(actor).doubtful(),"An unrelated site relieved doubt");
        NpcReasoning.verified(actor,"DELIVER",s.pad);
        var relief=ResidentPose.read(actor);
        t.assertTrue(relief.relieved() && !relief.thinking() && !relief.speaking(),"Missing relief "+relief);
        var d=actor.getPersistentData().getCompound("AstraDeliberation");
        long now=s.level.getGameTime();
        d.putLong("RelievedUntil",now+17);
        var clone=(HandEntity)EntityType.VILLAGER.create(s.level);
        clone.load(actor.saveWithoutId(new CompoundTag()));
        var resumed=ResidentPose.read(clone);
        t.assertTrue(resumed.relieved() && resumed.age()==43,"Replayed opening sigh "+resumed);
        d.putLong("RelievedUntil",now);
        d.putLong("ThinkUntil",now+10000);
        t.assertFalse(ResidentPose.read(actor).thinking() || ResidentPose.read(actor).relieved(),
                "Expired or future performance still active");
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion90_apology")
    public static void brokenPromiseAndRecovery(GameTestHelper t) {
        var s=new Site(t,244);
        s.lead.mind.social.receipt(s.one.mind.social,false);
        var worker=ResidentPose.read(s.one);
        t.assertTrue(worker.embarrassed() && worker.shy() && !ResidentPose.read(s.lead).embarrassed(),
                "Embarrassment assigned to wrong party "+worker);
        s.one.setHealth(1);
        t.assertTrue(ResidentPose.read(s.one).mood().equals("FEAR"),"Urgent danger lost to apology");
        s.one.setHealth(s.one.getMaxHealth());
        s.lead.mind.social.receipt(s.one.mind.social,true);
        t.assertFalse(ResidentPose.read(s.one).embarrassed(),"A fulfilled obligation did not resolve embarrassment");
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion90_watch")
    public static void watchfulWithoutAggression(GameTestHelper t) {
        var s=new Site(t,246);
        var witness=s.one;
        witness.moveTo(s.pad.south(2).west(3),-90,0);
        witness.setYHeadRot(-90);
        var attacker=EntityType.HUSK.create(s.level);
        attacker.moveTo(s.pad.south(2),0,0);
        s.lead.mind.social.witnesses(s.level,HandEntity.class,attacker,h->h==witness?h.mind.social:null);
        var face=ResidentPose.read(witness);
        t.assertTrue(face.watchful() && face.scanning() && face.tense() && witness.getTarget()==null,
                "Bystander should be alert without attacking "+face);
        var book=witness.getPersistentData().getCompound(HandMind.KEY);
        var fact=book.getCompound("SawAssault");
        book.put("HeardAssault",fact.copy());
        fact.putLong("At",s.level.getGameTime()-100);
        t.assertFalse(ResidentPose.read(witness).watchful(),"Hearsay extended direct visual alarm");
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion90_pair",timeoutTicks=100)
    public static void conversationEyeContact(GameTestHelper t) {
        var s=new Site(t,248);
        var a=s.one;
        var b=s.lead;
        a.moveTo(s.pad.south().west(2),-90,0);
        a.setYHeadRot(-90);
        b.moveTo(s.pad.south(),90,0);
        b.setYHeadRot(90);
        for (int i=0;i<3;i++) a.mind.social.receipt(b.mind.social,true);
        b.mind.social.receipt(s.two.mind.social,true);
        b.mind.social.mourn(s.two);
        b.getPersistentData().getCompound(HandMind.KEY).putInt("Sociability",100);
        a.mind.social.idle(s.level,HandEntity.class,h->h==b?b.mind.social:null);
        var left=ResidentPose.read(a);
        var right=ResidentPose.read(b);
        t.assertTrue(left.speaking() && right.listening() && left.hasBearing() && right.hasBearing()
                && left.partnerYaw()==-90 && right.partnerYaw()==90 && right.conversationAge()==0,
                "The pair looked past one another "+left+" / "+right);
        a.setNoAi(true);
        b.setNoAi(true);
        t.runAfterDelay(36,()->{
            var reply=ResidentPose.read(b);
            var listener=ResidentPose.read(a);
            t.assertTrue(reply.speaking() && listener.listening() && listener.conversationAge()==reply.conversationAge()
                    && listener.conversationAge()>=31,"Eye contact did not survive the handoff");
            // Move after the old 36-tick solo timeout. Turning must continue through the reply.
            a.moveTo(s.pad.south().east(2),90,0);
            a.setYHeadRot(90);
            t.runAfterDelay(11,()->{
                var first=ResidentPose.read(a);
                var second=ResidentPose.read(b);
                t.assertTrue(first.partnerYaw()==90 && second.hasBearing() && second.partnerYaw()==-90,
                        "The reply kept stale bearings "+first+" / "+second);
                var wall=s.pad.south().east().above();
                s.level.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
                t.runAfterDelay(11,()->{
                    t.assertFalse(ResidentPose.read(a).hasBearing() || ResidentPose.read(b).inConversation(),
                            "A wall left a stale gaze target");
                    s.level.setBlockAndUpdate(wall,Blocks.AIR.defaultBlockState());
                    s.done();
                    t.succeed();
                });
            });
        });
    }

    @GameTest(template="hand_meadow",batch="motion90_fatigue")
    public static void fatigueAndDanger(GameTestHelper t) {
        var s=new Site(t,250);
        var a=s.lead;
        a.setHealth(a.getMaxHealth()*.4f);
        var tired=ResidentPose.read(a);
        t.assertTrue(tired.fatigued() && tired.mood().equals("TIRED"),"Fatigue missing "+tired);
        int seed=a.getUUID().hashCode();
        var yawn=new ResidentPose(tired.mood(),tired.intensity(),22,tired.style(),"NONE",255,false);
        t.assertTrue(yawn.yawnAge(seed)>=0 && new ResidentPose("TIRED",1,22,0,"NOD",7,true).yawnAge(seed)<0,
                "A yawn interrupted speech or failed to begin");
        a.setHealth(a.getMaxHealth());
        a.setTarget(EntityType.HUSK.create(s.level));
        var angry=ResidentPose.read(a);
        t.assertTrue(angry.mood().equals("ANGER") && angry.tense() && angry.yawnAge(seed)<0,"No combat focus "+angry);
        a.setHealth(1);
        var panic=ResidentPose.read(a);
        t.assertTrue(panic.mood().equals("FEAR") && panic.scanning() && panic.yawnAge(seed)<0,"No panic "+panic);
        a.setTarget(null);
        s.done();
        t.succeed();
    }
}
