package cn.minerealms.astracivilization.bandfolk;

import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class OfficeCompletionTests {
    @GameTest(template="hand_meadow",batch="office140_witness")
    public static void seeingTheResultAloneIsNotAMachineLesson(GameTestHelper t) {
        if (!Response.gt()) {t.succeed();return;}
        var s=new WorkshopTests.Site(t,235);
        try {
            var pos=s.pad.south(2);
            s.level.setBlockAndUpdate(pos,com.gregtechceu.gtceu.data.machine.GTMachines.WIREMILL[1].defaultBlockState());
            CrewOrders.bind(s.band.workOrder,"机器",s.level,pos,net.minecraft.core.Direction.NORTH);
            var job=CrewOrders.build(s.band,s.band.commander,s.lead,null,new ItemStack(Items.COPPER_INGOT),1);
            s.band.workOrder.put("Job",job);
            var order=new CrewOrder(s.level,s.lead,s.band);
            var port=IndustryPort.open(order,"机器");
            var lot=new CompoundTag();
            lot.putUUID("Ticket",UUID.randomUUID());
            lot.putString("Recipe","gtceu:wiremill/mill_copper_wire");
            lot.putLong("Started",order.now);
            lot.putInt("Actual",2);
            lot.putBoolean("Sent",true);
            s.one.moveTo(pos.west(3),-90,0);
            s.one.setYHeadRot(-90);
            s.two.moveTo(pos.east(3),-90,0);
            s.two.setYHeadRot(-90);
            ShopWitness.feed(order,port,lot);
            s.two.setYHeadRot(90);
            ShopWitness.collect(order,port,lot);
            t.assertTrue(!s.one.getPersistentData().contains("BandfolkShopLessons"),"unverified output taught a lesson");
            lot.putBoolean("Checked",true);
            ShopWitness.collect(order,port,lot);
            var notes=s.one.getPersistentData().getList("BandfolkShopLessons",10);
            t.assertTrue(notes.size()==1 && !notes.getCompound(0).getBoolean("Verified"),"missing observation or unearned skill");
            t.assertTrue(!s.two.getPersistentData().contains("BandfolkShopLessons"),"saw only output");
            t.assertTrue(!ShopWitness.fresh(notes.getCompound(0),UUID.randomUUID(),order.now),"another team");
            var next=new CrewOrder(s.level,s.one,s.band);
            t.assertTrue(ShopWitness.preference(next,port,lot.getString("Recipe"))<0,"observed setup not recognised");
            ShopWitness.chosen(next,port,lot);
            ShopWitness.outcome(next,lot,TeachingEvidence.Cause.POWER);
            t.assertTrue(ShopWitness.preference(next,port,lot.getString("Recipe"))<0,"outage blamed on instructor");
            ShopWitness.outcome(next,lot,TeachingEvidence.Cause.METHOD);
            t.assertTrue(ShopWitness.preference(next,port,lot.getString("Recipe"))==0,"failed transfer not withdrawn");
            ShopWitness.feed(order,port,lot);
            ShopWitness.collect(order,port,lot);
            t.assertTrue(ShopWitness.preference(next,port,lot.getString("Recipe"))==0,"second sighting overrode firsthand failure");
        } finally {discardTestOrder(s);}
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="office140_rotation")
    public static void injuredLeaderNeverTransfersUnsettledStock(GameTestHelper t) {
        if (!Response.gt()) {t.succeed();return;}
        var s=new WorkshopTests.Site(t,233);
        try {
            var book=s.band.workOrder;
            var task=CrewOrders.build(s.band,s.band.commander,s.lead,null,new ItemStack(Items.COPPER_INGOT),16);
            var rule=new CompoundTag();
            rule.putUUID("Id",UUID.randomUUID());
            rule.putUUID("Issuer",s.band.commander);
            rule.put("Destination",book.getCompound("交付箱"));
            var list=new ListTag();
            list.add(rule);
            var office=new CompoundTag();
            office.put("Rules",list);
            office.putBoolean("Run",true);
            book.put("Office",office);
            task.putUUID("Rule",rule.getUUID("Id"));
            task.putBoolean("Process",true);
            FactoryFleet.append(book,task);
            s.lead.setHealth(2);
            var ledger=s.lead.jobs.freight;
            ledger.setItem(0,new ItemStack(Items.COPPER_INGOT,3));
            var jobs=List.of(task);
            OfficeRelief.check(s.level,s.band,jobs,s.level.getGameTime());
            t.assertTrue(!rule.hasUUID("Relief") && ledger.getItem(0).getCount()==3,"cargo abandoned");
            ledger.clearContent();
            var ind=new CompoundTag();
            ind.put("Lot",new CompoundTag());
            task.put("Industrial",ind);
            OfficeRelief.check(s.level,s.band,jobs,s.level.getGameTime());
            t.assertTrue(!rule.hasUUID("Relief"),"open lot abandoned");
            task.remove("Industrial");
            rule.putUUID("Issuer",UUID.randomUUID());
            OfficeRelief.check(s.level,s.band,jobs,s.level.getGameTime());
            t.assertTrue(!rule.hasUUID("Relief"),"issuer mismatch");
            task.remove("Rule");
            t.assertTrue(!OfficeRelief.clean(task),"explicit assignment changed");
        } finally {discardTestOrder(s);}
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="office140_supply")
    public static void upstreamQuotesAreReadOnlyAndRespectLocalFloors(GameTestHelper t) {
        if (!Response.gt()) {t.succeed();return;}
        var s=new WorkshopTests.Site(t,234);
        try {
            var book=s.band.workOrder;
            var depot=book.getCompound("仓库");
            var r=new CompoundTag();
            r.putUUID("Id",UUID.randomUUID());
            r.putUUID("Issuer",s.band.commander);
            r.putString("Mode","采收");
            r.putBoolean("Cycle",true);
            r.put("Depot",depot);
            r.put("Destination",book.getCompound("仓库2"));
            var kind=new ItemStack(Items.COPPER_INGOT);
            r.put("Sample",kind.save(NeoCivilCompat.REGISTRIES));
            r.putInt("Target",5);
            r.putInt("Rank",8);
            var rules=new ListTag();rules.add(r);
            var office=new CompoundTag();office.put("Rules",rules);office.putBoolean("Run",true);
            book.put("Office",office);
            var job=CrewOrders.build(s.band,s.band.commander,s.lead,null,new ItemStack(Items.IRON_INGOT),1);
            job.putUUID("Rule",UUID.randomUUID());
            job.put("Depot",depot);
            book.put("Job",job);
            s.second.setItem(0,kind.copyWithCount(3));
            var worker=new CrewOrder(s.level,s.lead,s.band);
            var offer=new SupplyAlternatives(worker).quote(kind,3,null);
            t.assertTrue(offer!=null && offer.lot().hasUUID("RestockRule") && !r.contains("AskedUntil"),"bad supply bid");
            var cheap=new ProcessPlanner.Option(new CompoundTag(),1,"cheaper local recipe");
            t.assertTrue(new SupplyAlternatives(worker).quote(kind,3,cheap)==cheap,"ignored cheaper production");
            var extra=r.copy();
            extra.putUUID("Id",UUID.randomUUID());
            rules.add(extra);
            t.assertTrue(new SupplyAlternatives(worker).quote(kind,5,null)==null,"duplicate address covered shortage");
            extra.put("Destination",book.getCompound("交付箱"));
            s.sink.setItem(0,kind.copyWithCount(2));
            var split=new SupplyAlternatives(worker).quote(kind,5,null);
            t.assertTrue(split!=null && split.steps().contains("2 个采收口") && !extra.contains("AskedUntil"),"two sources");
            extra.putInt("Target",4);
            r.putInt("Target",4);
            t.assertTrue(new SupplyAlternatives(worker).quote(kind,5,null)==null,"local ceiling bypass");
            rules.remove(1);
            r.putInt("Target",5);
            r.putInt("Keep",3);
            t.assertTrue(new SupplyAlternatives(worker).quote(kind,3,null)==null,"dipped below reserve");
            r.putInt("Keep",0);
            r.putUUID("Issuer",UUID.randomUUID());
            t.assertTrue(new SupplyAlternatives(worker).quote(kind,1,null)==null && s.second.countItem(Items.COPPER_INGOT)==3,"lost authority");
        } finally {discardTestOrder(s);}
        t.succeed();
    }

    // These are single-tick probes, not submitted production orders. Remove the
    // synthetic active marker before Site checks its normal end-of-run invariants.
    private static void discardTestOrder(WorkshopTests.Site site) {
        site.band.workOrder.remove("Job");
        site.done();
    }
}
