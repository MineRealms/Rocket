package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.ResidentPose;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static cn.minerealms.astracivilization.bandfolk.WorkshopTests.Site;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class ResidentExpressionTests {
    private static CompoundTag book(HandEntity hand) {
        hand.mind.social.mood();
        return hand.getPersistentData().getCompound(HandMind.KEY);
    }

    @GameTest(template="hand_meadow",batch="emotion75_layers")
    public static void mixedGratitudeAndAlarm(GameTestHelper t) {
        var s=new Site(t,236);
        var patient=s.lead.mind.social;
        patient.receipt(s.two.mind.social,true);
        patient.mourn(s.two);
        patient.receipt(s.one.mind.social,true);
        var nod=ResidentPose.read(s.lead);
        t.assertTrue(nod.grieving() && nod.grateful() && nod.mood().equals("LOSS") && nod.gesture().equals("NOD"),
                "Receiving a parcel displaced grief or lost acknowledgement: "+nod);
        s.one.mind.social.helped(patient);
        var face=ResidentPose.read(s.lead);
        t.assertTrue(face.mood().equals("RESCUE") && face.grieving() && face.grateful(),
                "Gratitude did not coexist with grief: "+face);
        var loaded=(HandEntity)EntityType.VILLAGER.create(s.level);
        loaded.load(s.lead.saveWithoutId(new CompoundTag()));
        var again=ResidentPose.read(loaded);
        t.assertTrue(again.grieving() && again.grateful() && !again.speaking() && again.gesture().equals("NONE"),
                "A reload replayed thanks or lost grief: "+again);
        loaded.setHealth(1);
        var emergency=ResidentPose.read(loaded);
        t.assertTrue(emergency.mood().equals("FEAR") && emergency.scanning() && emergency.tense()
                && !emergency.grateful() && emergency.grieving(),"Danger did not take precedence: "+emergency);
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="emotion75_focus")
    public static void thoughtExpiresAndFatigueRemains(GameTestHelper t) {
        var s=new Site(t,238);
        var d=book(s.lead);
        long now=s.level.getGameTime();
        d.putInt("Stress",80);
        d.putLong("HurtAt",now);
        d.putInt("Sociability",0);
        var thought=new CompoundTag();
        thought.putLong("ThinkUntil",now+24);
        s.lead.getPersistentData().put("AstraDeliberation",thought);
        var first=ResidentPose.read(s.lead);
        t.assertTrue(first.thinking() && first.fatigued() && first.tense() && first.shy(),
                "Missing simultaneous cues: "+first);
        thought.putLong("ThinkUntil",now);
        var after=ResidentPose.read(s.lead);
        t.assertTrue(!after.thinking() && after.fatigued() && !after.scanning() && !after.speaking(),
                "The end of deliberation erased the underlying condition: "+after);
        var work=new CompoundTag();
        work.putBoolean("Active",true);
        work.putString("Action","INSPECT");
        work.putLong("At",now);
        s.lead.getPersistentData().put("AstraWork",work);
        var saved=work.copy();
        t.assertTrue(ResidentPose.read(s.lead).thinking() && work.equals(saved) && s.lead.getTarget()==null,
                "A pose changed an order or target");
        work.putBoolean("Active",false);
        t.assertFalse(ResidentPose.read(s.lead).thinking(),"Cancelled work was still being inspected");
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="emotion75_conversation",timeoutTicks=100)
    public static void partnersTakeTurnsAndBreakOff(GameTestHelper t) {
        var s=new Site(t,240);
        var a=s.one;
        var b=s.lead;
        a.moveTo(s.pad.south().west(2),-90,0);
        a.setYHeadRot(-90);
        b.moveTo(s.pad.south(),90,0);
        b.setYHeadRot(90);
        a.getNavigation().stop();
        b.getNavigation().stop();
        for (int i=0;i<3;i++) a.mind.social.receipt(b.mind.social,true);
        b.mind.social.receipt(s.two.mind.social,true);
        b.mind.social.mourn(s.two);
        book(b).putInt("Sociability",100);
        a.mind.social.idle(s.level,HandEntity.class,h->h==b?b.mind.social:null);
        var opening=ResidentPose.read(a);
        var listening=ResidentPose.read(b);
        t.assertTrue(opening.speaking() && opening.reassuring() && listening.listening()
                && listening.grieving() && listening.grateful(),"Both talked or failed to console: "+opening+" / "+listening);
        var clone=(HandEntity)EntityType.VILLAGER.create(s.level);
        clone.load(b.saveWithoutId(new CompoundTag()));
        t.assertFalse(ResidentPose.read(clone).inConversation(),"A saved conversation resumed without its partner");
        // Freeze unrelated task selection only after a real social visit was accepted.
        a.setNoAi(true);
        b.setNoAi(true);
        t.runAfterDelay(36,()->{
            t.assertTrue(ResidentPose.read(a).listening() && ResidentPose.read(b).speaking(),
                    "The reply never started: "+ResidentPose.read(a)+" / "+ResidentPose.read(b));
            b.setHealth(1);
            t.assertFalse(ResidentPose.read(b).inConversation() || ResidentPose.read(a).inConversation(),
                    "A critical injury left the other side talking");
            b.setHealth(b.getMaxHealth());
            t.assertFalse(ResidentPose.read(b).speaking(),"A cancelled turn replayed after recovery");
            s.done();
            t.succeed();
        });
    }
}
