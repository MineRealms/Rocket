package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcDeliberation;
import cn.minerealms.astracivilization.storage.NpcReasoning;
import cn.minerealms.astracivilization.storage.NpcReasoning.Cause;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Reasoning140Tests {
    private static void pair(HandEntity h,BlockPos p) {
        NpcReasoning.failed(h,"HAUL",p,Cause.STOCK);
        NpcReasoning.failed(h,"HAUL",p,Cause.SPACE);
        NpcReasoning.verified(h,"HAUL",p);
    }

    @GameTest(template="hand_meadow",batch="teaching140_review")
    public static void privateAdviceNeedsLocalProof(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,225,()->Social110Tests.setup(t,225),s->{
            var p=s.pad.north(2);
            pair(s.lead,p);
            pair(s.lead,p.east());
            NpcReasoning.failed(s.one,"SUPPLY",p.west(),Cause.STOCK);
            var d=s.one.getPersistentData().getCompound("AstraDeliberation");
            d.getList("Evidence",10).getCompound(0).putLong("Time",s.level.getGameTime()-31);
            NpcReasoning.failed(s.one,"SUPPLY",p.west(),Cause.STOCK);
            Social110Tests.talk(s);
            t.assertTrue(d.getCompound("SecondCheck").hasUUID("Tutor") &&
                    d.getCompound("SecondCheck").getUUID("Tutor").equals(s.lead.getUUID())
                    && !d.contains("ResolvedPatterns") && !d.contains("Consulted")
                    && NpcDeliberation.report(s.one).contains("同伴提醒"),"Hearsay confused with experience "+d);
            NpcReasoning.failed(s.one,"SUPPLY",p.west(),Cause.SPACE);
            t.assertTrue(d.getCompound("Consulted").getCompound(s.lead.getUUID().toString()).getInt("Grade")==1
                    && !d.contains("SecondCheck") && !d.contains("ResolvedPatterns")
                    && s.two.jobs.freight.isEmpty(),"Advice did not wait for confirmation or leaked");
        });
    }

    @GameTest(template="hand_meadow",batch="reasoning140")
    public static void twoRecoveriesAndACounterexample(GameTestHelper t) {
        var s=new WorkshopTests.Site(t,229);
        try {
            var h=s.lead;
            var p=s.pad.south();
            pair(h,p);
            pair(h,p);
            var d=h.getPersistentData().getCompound("AstraDeliberation");
            var rule=d.getCompound("ResolvedPatterns").getCompound("DELIVER/STOCK");
            t.assertTrue(rule.getInt("Weight")==1,"Repeated polling taught a rule");
            pair(h,p.east());
            NpcReasoning.failed(h,"SUPPLY",p.west(),Cause.STOCK);
            t.assertTrue(NpcReasoning.risk(h,"SUPPLY",p.west())>4 && NpcDeliberation.report(h).contains("尚未证实")
                    && NpcReasoning.risk(h,"HAUL",p.west())==0 && NpcReasoning.risk(h,"SUPPLY",p)==0,
                    "Missing hypothesis or wrong site");
            NpcReasoning.verified(h,"SUPPLY",p.west());
            t.assertTrue(rule.getInt("Weight")==1 && NpcDeliberation.report(h).contains("推翻")
                    && !d.contains("SecondCheck"),"Ignored evidence against suggested second stop");
            pair(h,p.north());
            NpcReasoning.failed(h,"SUPPLY",p,Cause.STOCK);
            NpcReasoning.failed(h,"SUPPLY",p,Cause.ACCESS);
            t.assertTrue(!d.contains("SecondCheck") && rule.getInt("Weight")==2,"Authority turned into an analogy");
            NpcReasoning.verified(h,"SUPPLY",p);
            NpcReasoning.failed(h,"SUPPLY",p,Cause.STOCK);
            NpcReasoning.failed(h,"SUPPLY",p,Cause.SPACE);
            t.assertTrue(NpcDeliberation.report(h).contains("现场证实") && !d.contains("SecondCheck"),
                    "No confirmation after live evidence");
        } finally {s.done();}
        t.succeed();
    }
}
