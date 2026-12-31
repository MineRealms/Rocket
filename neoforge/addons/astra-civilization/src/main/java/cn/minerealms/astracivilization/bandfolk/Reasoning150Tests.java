package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcDeliberation;
import cn.minerealms.astracivilization.storage.NpcReasoning;
import cn.minerealms.astracivilization.storage.NpcReasoning.Cause;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Reasoning150Tests {
    private static void pair(HandEntity h,BlockPos site,Cause second) {
        NpcReasoning.failed(h,"HAUL",site,Cause.STOCK);
        NpcReasoning.failed(h,"HAUL",site,second);
        NpcReasoning.verified(h,"HAUL",site);
    }

    private static CompoundTag memory(HandEntity h) {
        return h.getPersistentData().getCompound("AstraDeliberation");
    }

    private static void stuck(HandEntity h,BlockPos site) {
        NpcReasoning.failed(h,"SUPPLY",site,Cause.STOCK);
        var rows=memory(h).getList("Evidence",10);
        var row=rows.getCompound(rows.size()-1);
        row.putLong("Time",h.level().getGameTime()-31);
        NpcReasoning.failed(h,"SUPPLY",site,Cause.STOCK);
    }

    @GameTest(template="hand_meadow",batch="reasoning150_compare")
    public static void askForUnfamiliarEvidenceAndReviewOnce(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,234,()->Social110Tests.setup(t,234),s->{
            var pupil=s.one;
            var expert=s.lead;
            var p=s.pad.south();
            pair(pupil,p,Cause.SPACE);
            pair(pupil,p.east(),Cause.SPACE);
            pair(expert,p,Cause.INPUT);
            pair(expert,p.east(),Cause.INPUT);
            pair(expert,p.east(2),Cause.INPUT);
            pair(expert,p.west(),Cause.SPACE);
            pair(expert,p.north(),Cause.SPACE);
            pair(expert,p.west(2),Cause.SPACE);
            pair(expert,p.north(2),Cause.SPACE);
            var site=p.south(2);
            stuck(pupil,site);
            double before=NpcReasoning.risk(pupil,"SUPPLY",site);
            Social110Tests.talk(s);
            var hint=memory(pupil).getCompound("SecondCheck");
            t.assertTrue(hint.getString("Next").equals("SPACE") && hint.getString("SecondOpinion").equals("INPUT")
                    && hint.getUUID("SecondTutor").equals(expert.getUUID())
                    && !memory(pupil).contains("Consulted") && NpcReasoning.risk(pupil,"SUPPLY",site)>before,
                    "Repeated the known answer or credited advice early "+hint);
            var copy=(HandEntity)EntityType.VILLAGER.create(s.level);
            copy.load(pupil.saveWithoutId(new CompoundTag()));
            NpcReasoning.failed(copy,"SUPPLY",site,Cause.INPUT);
            NpcReasoning.failed(copy,"SUPPLY",site,Cause.INPUT);
            var d=memory(copy);
            var local=d.getCompound("ResolvedPatterns").getCompound("DELIVER/STOCK");
            t.assertTrue(d.getCompound("Consulted").getCompound(expert.getStringUUID()).getInt("Grade")==1
                    && local.getCompound("Choices").getCompound("SPACE").getInt("Misses")==1
                    && !local.getCompound("Choices").contains("INPUT") && !d.contains("SecondCheck")
                    && NpcDeliberation.report(copy).contains("核对不同意见"),"Shared credit, leaked a rule or repeated review "+d);
            NpcReasoning.verified(copy,"SUPPLY",site);
            t.assertTrue(local.getCompound("Choices").getCompound("INPUT").getInt("Weight")==1
                    && copy.jobs.freight.isEmpty(),"Only the resolved case can teach a pattern");
        });
    }

    @GameTest(template="hand_meadow",batch="reasoning150_delivery")
    public static void directReliabilityChangesOrdinaryBids(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,235,()->Social110Tests.setup(t,235),s->{
            var client=s.lead.mind.social;
            var worker=s.one.mind.social;
            var record=s.lead.getPersistentData().getCompound(HandMind.KEY);
            var witness=record.getCompound("Bonds").getCompound(s.one.getStringUUID()).getCompound("DeliveryWitness");
            t.assertTrue(witness.getInt("Count")==1 && client.referralCost(worker,"DELIVER")==0,"Repeated one receipt");
            witness.putLong("When",s.level.getGameTime()-601);
            client.witnessDelivery(worker);
            var job=new CompoundTag();
            var lead=new CompoundTag();
            lead.putUUID("Worker",s.lead.getUUID());
            job.put("A",lead);
            var brain=new CrewBrain(job,s.level.getGameTime());
            double familiar=brain.cost(s.one,s.pad,"协作补缺",null);
            record.putInt("Caution",100);
            t.assertTrue(brain.cost(s.one,s.pad,"协作补缺",null)<familiar
                    && client.referralCost(worker,"供氧抢电")==0 && client.referralCost(worker,"AID")==0,
                    "Caution did not influence an actual bid, or took precedence over safety");
            String group=witness.getString("Group");
            witness.putString("Group","other");
            t.assertTrue(brain.cost(s.one,s.pad,"协作补缺",null)>familiar,"A receipt crossed community boundaries");
            witness.putString("Group",group);
            client.receipt(worker,false);
            t.assertTrue(client.referralCost(worker,"DELIVER")==0 && witness.getInt("Count")==0
                    && s.one.jobs.freight.isEmpty(),"Unreliable partner retained the delivery preference");
        });
    }

    @GameTest(template="hand_meadow",batch="reasoning150_transfer")
    public static void gatheredSkillsNeedBothSourcesAndExpire(GameTestHelper t) {
        var h=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        long now=t.getLevel().getGameTime();
        for (String skill:new String[]{"MINE","FELL","MINE","FELL"}) {
            NpcDeliberation.outcome(h,skill,true,80);
            memory(h).getCompound("PracticeByTask").getCompound(skill).putLong("At",now-620);
        }
        memory(h).getCompound("采集").putLong("When",now-24001);
        t.assertTrue(NpcDeliberation.familiarity(h,"GATHER")>0 && NpcDeliberation.familiarity(h,"SUPPLY")==0,
                "The combined task lacked independent practice");
        var source=memory(h).getCompound("PracticeByTask").getCompound("FELL");
        source.putLong("At",now-30L*24000);
        t.assertTrue(NpcDeliberation.familiarity(h,"GATHER")==0,"Expired component remained usable");
        source.putLong("At",now-620);
        NpcDeliberation.outcome(h,"MINE",false,80);
        t.assertTrue(NpcDeliberation.familiarity(h,"GATHER")==0,"A source failure did not revoke the combination");
        t.succeed();
    }
}
