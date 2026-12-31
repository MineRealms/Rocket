package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcAid;
import cn.minerealms.astracivilization.storage.NpcDeliberation;
import cn.minerealms.astracivilization.storage.NpcMedicine;
import cn.minerealms.astracivilization.storage.NpcReasoning;
import java.util.HashMap;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class Reasoning130Tests {
    @GameTest(template="hand_meadow",batch="aid130reserve")
    public static void relayOnlyOneSpareWithConsent(GameTestHelper t) {
        var s=new WorkshopTests.Site(t,226);
        try {
            var team=new HashMap<HandEntity,NpcAid<HandEntity>>();
            for (var h:List.of(s.lead,s.one,s.two)) {
                h.setNoAi(false);
                h.setHealth(h.getMaxHealth());
                h.getNavigation().stop();
                team.put(h,new NpcAid<>(h,HandEntity.class,team::get));
            }
            var p=s.pad.south(2);
            s.lead.moveTo(p,90,0);
            s.one.moveTo(p.west(2),-90,0);
            s.two.moveTo(p.east(2),90,0);
            s.two.setHealth(5);
            var pouch=new SimpleContainer(1);
            var bag=new SimpleContainer(new ItemStack(Items.BREAD,2));
            var medic=team.get(s.lead);
            t.assertTrue(medic.select(s.level,true,h->h==s.two,h->0,s.lead.mind.social)==s.two,"No patient");
            t.assertTrue(medic.askNearby(s.level,pouch,h->h==s.one?bag:null,
                    c->NpcMedicine.treatmentSlot(c,s.two,false)),"No volunteer");
            t.assertTrue(pouch.countItem(Items.BREAD)==1 && bag.countItem(Items.BREAD)==1
                    && s.two.getHealth()==5 && NpcDeliberation.report(s.one).contains("支援救助"),"Receipt confused with treatment");
            t.assertTrue(!team.get(s.one).fieldAid(s.two,()->true),"Volunteering stole another's claim");
            medic.stop();
            t.assertTrue(!medic.askNearby(s.level,pouch,h->bag,c->0),"Unclaimed dose");
        } finally {s.done();}
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="aid130safety")
    public static void spareIsNeitherCargoNorLastMeal(GameTestHelper t) {
        var s=new WorkshopTests.Site(t,227);
        try {
            var p=s.pad.south(2);
            s.lead.moveTo(p,90,0);
            s.one.moveTo(p.west(2),-90,0);
            s.one.setNoAi(false);
            s.one.setHealth(s.one.getMaxHealth());
            s.two.moveTo(p.east(),90,0);
            s.two.setHealth(6);
            for (int i=0;i<5;i++) {
                int mode=i;
                var team=new HashMap<HandEntity,NpcAid<HandEntity>>();
                for (var h:List.of(s.lead,s.one,s.two)) team.put(h,new NpcAid<>(h,HandEntity.class,team::get));
                var medic=team.get(s.lead);
                var pocket=new SimpleContainer(1);
                if (mode==1) pocket.setItem(0,new ItemStack(Items.STONE,64));
                var item=new ItemStack(mode==2?Items.ENCHANTED_GOLDEN_APPLE:Items.BREAD,mode==0?1:2);
                var bag=new SimpleContainer(item);
                if (mode==4) s.level.setBlockAndUpdate(p.west().above(),Blocks.STONE.defaultBlockState());
                t.assertTrue(medic.select(s.level,true,h->h==s.two)==s.two,"No claim");
                t.assertTrue(!medic.askNearby(s.level,pocket,h->mode!=3 && h==s.one?bag:null,
                        c->NpcMedicine.treatmentSlot(c,s.two,false)) && bag.getItem(0).getCount()==(mode==0?1:2),
                        "Unsafe donor mode "+mode);
                medic.stop();
            }
        } finally {s.done();}
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="roads130")
    public static void aPersonalDetourExpiresOnWalkingThere(GameTestHelper t) {
        var s=new WorkshopTests.Site(t,228);
        try {
            var h=s.lead;
            var p=s.pad.west(5);
            NpcReasoning.failed(h,"SUPPLY",p,NpcReasoning.Cause.PATH);
            var d=h.getPersistentData().getCompound("AstraDeliberation");
            d.getList("Evidence",10).getCompound(0).putLong("Time",s.level.getGameTime()-50);
            NpcReasoning.failed(h,"SUPPLY",p,NpcReasoning.Cause.PATH);
            d.remove("Evidence");
            var roads=d.getList("DifficultApproaches",10);
            t.assertTrue(roads.size()==1,"Failure series not consolidated");
            roads.getCompound(0).putLong("Time",s.level.getGameTime()-24000L-600+Math.floorMod(h.getId()*139,2400));
            var saved=h.saveWithoutId(new CompoundTag());
            var copy=(HandEntity)h.getType().create(s.level);
            copy.load(saved);
            t.assertTrue(NpcReasoning.approachCost(copy,"HAUL",p)>0
                    && NpcReasoning.approachCost(copy,"HAUL",p.above(3))==0
                    && NpcReasoning.approachCost(s.one,"HAUL",p)==0,"Location or owner confusion");
            NpcReasoning.verified(copy,"HAUL",p);
            t.assertTrue(NpcReasoning.approachCost(copy,"HAUL",p)>0,"Cleared remotely");
            copy.moveTo(p,0,0);
            NpcReasoning.verified(copy,"HAUL",p);
            t.assertTrue(NpcReasoning.approachCost(copy,"HAUL",p)==0,"Could not relearn");
        } finally {s.done();}
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="setback130")
    public static void seeksAdviceThenTriesAgain(GameTestHelper t) {
        var s=new WorkshopTests.Site(t,229);
        try {
            var person=s.lead.mind.social;
            person.practiced("HAUL",false);
            person.practiced("HAUL",false);
            t.assertTrue(!person.biography().contains("想请教运输"),"Repeated poll");
            var field=s.lead.getPersistentData().getCompound(HandMind.KEY).getCompound("Interests").getCompound("DELIVER");
            field.putLong("At",s.level.getGameTime()-700);
            person.practiced("HAUL",false);
            t.assertTrue(person.biography().contains("想请教运输"),"No change after independent failures "+person.biography());
            person.practiced("TRADE",true);
            t.assertTrue(person.biography().contains("想请教运输"),"Unrelated recovery");
            field.putLong("At",s.level.getGameTime()-700);
            person.practiced("HAUL",true);
            t.assertTrue(person.biography().contains("重拾了对运输"),"No recovery");
        } finally {s.done();}
        t.succeed();
    }
}
