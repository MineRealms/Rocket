package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcDeliberation;
import cn.minerealms.astracivilization.storage.NpcReasoning;
import cn.minerealms.astracivilization.storage.NpcReasoning.Cause;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class CognitionCompletionTests {
    private static void pair(HandEntity h,BlockPos site,Cause second) {
        NpcReasoning.failed(h,"HAUL",site,Cause.STOCK);
        NpcReasoning.failed(h,"HAUL",site,second);
        NpcReasoning.verified(h,"HAUL",site);
    }

    @GameTest(template="hand_meadow",batch="cognition140_survival")
    public static void exposureTeachesChecksNotAnAtmosphere(GameTestHelper t) {
        var home=t.getLevel();
        var other=home.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        t.assertTrue(other!=null,"Needs a separate destination world");
        var origin=new BlockPos(25,86,25);
        var goal=origin.east(8);
        var first=(HandEntity)net.minecraft.world.entity.EntityType.VILLAGER.create(home);
        first.moveTo(origin,0,0);
        first.mind.social.airIncident(origin,"缺氧撤离");
        var moved=(HandEntity)net.minecraft.world.entity.EntityType.VILLAGER.create(other);
        moved.load(first.saveWithoutId(new CompoundTag()));
        var mind=moved.mind.social;
        var before=new CompoundTag();
        moved.jobs.save(before);
        double wary=mind.disposition("EXPLORE");
        t.assertTrue(mind.checkAir(goal) && mind.routeRisk(goal,"远行")==0
                && mind.biography().contains("核对往返供氧"),"Copied a danger location or lost the precaution");
        mind.airCheck(false);
        moved.moveTo(goal,0,0);
        mind.safePassage(goal);
        t.assertTrue(mind.disposition("EXPLORE")==wary,"Failed reading counted as a safe trip");
        moved.moveTo(origin,0,0);
        t.assertTrue(mind.checkAir(goal),"Skipped the next reading");
        mind.airCheck(true);
        t.assertTrue(mind.disposition("EXPLORE")==wary,"A reading replaced the trip");
        moved.moveTo(goal,0,0);
        mind.safePassage(goal.north());
        t.assertTrue(mind.disposition("EXPLORE")==wary,"Retired concern at another site");
        mind.safePassage(goal);
        double calmer=mind.disposition("EXPLORE");
        mind.safePassage(goal);
        t.assertTrue(calmer>wary && calmer==mind.disposition("EXPLORE") && mind.checkAir(origin),
                "Duplicate callback or past journey replaced live checks");
        mind.airCheck(true);
        moved.moveTo(origin,0,0);
        mind.safePassage(origin);
        t.assertTrue(mind.disposition("EXPLORE")>calmer && mind.checkAir(goal),"Earlier trips certified an atmosphere");
        mind.airCheck(false);
        var after=new CompoundTag();
        moved.jobs.save(after);
        t.assertTrue(mind.disposition("EXPLORE")==wary && before.equals(after)
                && moved.jobs.freight.isEmpty(),"Unsafe conditions ignored or unauthorized supplies obtained");
        moved.getPersistentData().getCompound(HandMind.KEY).getCompound("AirPrecaution")
                .putLong("At",other.getGameTime()-15L*24000);
        t.assertTrue(!mind.checkAir(goal),"Expired lesson still imposed extra checks");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="cognition140_branches")
    public static void alternativesSurviveSeparateInvestigations(GameTestHelper t) {
        var s=new WorkshopTests.Site(t,227);
        try {
            var h=s.lead;
            var p=s.pad.south();
            pair(h,p,Cause.SPACE);
            pair(h,p.east(),Cause.SPACE);
            var d=h.getPersistentData().getCompound("AstraDeliberation");
            var rule=d.getCompound("ResolvedPatterns").getCompound("DELIVER/STOCK");
            rule.remove("Choices"); // the single-prediction save format
            pair(h,p.west(),Cause.INPUT);
            pair(h,p.north(),Cause.INPUT);
            NpcReasoning.failed(h,"SUPPLY",p.east(2),Cause.STOCK);
            NpcReasoning.failed(h,"SUPPLY",p.west(2),Cause.STOCK);
            t.assertTrue(NpcDeliberation.report(h).contains("另一种可能")
                    && NpcReasoning.risk(h,"SUPPLY",p.east(2))>5.25
                    && NpcReasoning.risk(h,"SUPPLY",p.west(2))>5.25
                    && NpcReasoning.risk(h,"HAUL",p.west(2))==0,"Lost the first site's independent check "+d);
            var alternative=Cause.valueOf(rule.getString("Alternative"));
            NpcReasoning.failed(h,"SUPPLY",p.east(2),alternative);
            t.assertTrue(NpcDeliberation.report(h).contains("现场证实")
                    && NpcReasoning.risk(h,"SUPPLY",p.west(2))>5.25,"Second explanation could not win "+d);
            NpcReasoning.verified(h,"SUPPLY",p.east(2));
            NpcReasoning.verified(h,"SUPPLY",p.west(2));
            t.assertTrue(rule.getInt("Weight")==2 && !rule.contains("Alternative")
                    && rule.getString("Next").equals(alternative.name()),"Counterexample affected the wrong branches "+rule);
            NpcReasoning.failed(h,"SUPPLY",p.south(),Cause.STOCK);
            NpcReasoning.failed(h,"SUPPLY",p.south(),Cause.ACCESS);
            NpcReasoning.verified(h,"SUPPLY",p.south());
            t.assertTrue(rule.getInt("Weight")==2 && !d.contains("SecondCheck"),"Rated an authorization error");
        } finally {s.done();}
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="cognition140_referral")
    public static void adviserNeedsDeliveryProof(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,225,()->Social110Tests.setup(t,225),s->{
            var mentor=s.one;
            var client=s.lead;
            var courier=s.two;
            for(int i=0;i<3;i++) mentor.mind.receipt(courier,true);
            var tie=mentor.getPersistentData().getCompound(HandMind.KEY).getCompound("Bonds")
                    .getCompound(courier.getUUID().toString());
            t.assertTrue(tie.getCompound("DeliveryWitness").getInt("Count")==1,"One batch became several endorsements");
            tie.getCompound("DeliveryWitness").putLong("When",s.level.getGameTime()-601);
            mentor.mind.receipt(courier,true);
            Social110Tests.talk(s);
            var mind=client.getPersistentData().getCompound(HandMind.KEY);
            t.assertTrue(client.mind.social.biography().contains("推荐了搬运搭档")
                    && client.mind.social.referralCost(courier.mind.social,"AID")==0
                    && client.mind.social.referralCost(courier.mind.social,"协产")==0
                    && !mind.contains("LastCourier"),"Advice leaked into unrelated work or became first-hand "+mind);
            var job=new CompoundTag();
            var lead=new CompoundTag();
            lead.putUUID("Worker",client.getUUID());
            job.put("A",lead);
            var brain=new CrewBrain(job,s.level.getGameTime());
            double with=brain.cost(courier,s.pad,"联产备料",null);
            var tip=mind.getCompound("DeliveryReferral");
            String group=tip.getString("Group");
            tip.putString("Group","left");
            t.assertTrue(brain.cost(courier,s.pad,"联产备料",null)>with,"A stale referral affected an actual bid");
            tip.putString("Group",group);
            client.mind.receipt(courier,false);
            var trust=mind.getCompound("Bonds").getCompound(mentor.getUUID().toString());
            t.assertTrue(trust.getInt("ReferralGrade")==-1 && !mind.contains("DeliveryReferral")
                    && client.mind.social.referralCost(courier.mind.social,"联产备料")==0,
                    "Direct experience did not displace the recommendation");
            var bond=client.mind.social.bond(courier.getUUID());
            // Replay the pending save at the successful hand-off. Repeated
            // callback from a work packet must not grade a second time.
            mind.put("DeliveryReferral",tip.copy());
            client.mind.social.witnessDelivery(courier.mind.social);
            client.mind.social.witnessDelivery(courier.mind.social);
            t.assertTrue(trust.getInt("ReferralGrade")==0 && !mind.contains("DeliveryReferral")
                    && client.mind.social.bond(courier.getUUID())==bond,
                    "Workshop failed to settle the tip once or awarded extra friendship");
        });
    }
}
