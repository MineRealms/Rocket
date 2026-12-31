package cn.minerealms.astracivilization.bandfolk;

import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Factory150Tests {
    private static CompoundTag dispatch(WorkshopTests.Site s) {
        var rule=new CompoundTag();
        rule.putUUID("Id",UUID.randomUUID());
        rule.putUUID("Issuer",s.band.commander);
        rule.put("Destination",s.band.workOrder.getCompound("交付箱").copy());
        var rules=new ListTag();
        rules.add(rule);
        var office=new CompoundTag();
        office.put("Rules",rules);
        s.band.workOrder.put("Office",office);
        var order=CrewOrders.build(s.band,s.band.commander,s.lead,null,new ItemStack(Items.IRON_INGOT),12);
        order.putUUID("Rule",rule.getUUID("Id"));
        order.putBoolean("Process",true);
        FactoryFleet.append(s.band.workOrder,order);
        return order;
    }

    @GameTest(template="hand_meadow",batch="factory150_carrier")
    public static void injuredCarrierNeedsAPhysicalExchange(GameTestHelper t) {
        var s=new WorkshopTests.Site(t,215);
        var job=dispatch(s);
        var cargo=s.lead.jobs.freight;
        cargo.setItem(0,new ItemStack(Items.IRON_INGOT,9));
        job.putString("Stage","交货");
        s.lead.setHealth(3);
        t.runAfterDelay(2,()->{
            s.one.moveTo(s.pad.west(5),0,0);
            s.two.moveTo(s.pad.east(5),0,0);
            var id=job.getUUID("Id");
            long now=s.level.getGameTime();
            OfficeRelief.check(s.level,s.band,List.of(job),now);
            t.assertTrue(cargo.countItem(Items.IRON_INGOT)==9 && CrewOrder.matches(job,"A",s.lead.getUUID()),"remote transfer");
            for(var h:List.of(s.one,s.two)) h.moveTo(s.pad.south(2),0,0);
            OfficeRelief.check(s.level,s.band,List.of(job),now+1);
            t.assertTrue(cargo.isEmpty() && job.getUUID("Id").equals(id) && "交货".equals(job.getString("Stage")),"lost intent or freight");
            s.reload();
            var reloaded=FactoryFleet.lane(s.job(),"1");
            var owner=CrewOrder.matches(reloaded,"A",s.one.getUUID())?s.one:s.two;
            t.assertTrue(CrewOrder.matches(reloaded,"A",owner.getUUID()) && owner.jobs.freight.countItem(Items.IRON_INGOT)==9
                    && s.lead.jobs.freight.isEmpty(),"manifest did not survive save");
            s.sink.setItem(0,owner.jobs.freight.removeItemNoUpdate(0));
            s.band.workOrder.remove("Job");
            s.done();
            t.succeed();
        });
    }

    @GameTest(template="hand_meadow",batch="factory150_alias")
    public static void repeatedBarrelCountsOnceAndKeepsReservations(GameTestHelper t) {
        var s=new WorkshopTests.Site(t,214);
        var first=dispatch(s);
        var book=s.band.workOrder;
        book.put("原料箱",book.getCompound("仓库").copy());
        var sample=new ItemStack(Items.IRON_INGOT);
        var second=CrewOrders.build(s.band,s.band.commander,s.one,null,sample,10);
        second.putBoolean("Process",true);
        FactoryFleet.append(book,second);
        var row=(CompoundTag)sample.save(NeoCivilCompat.REGISTRIES);
        row.putString("From","原料箱");
        row.putInt("Qty",5);
        var rows=new ListTag();
        rows.add(row);
        var lot=new CompoundTag();
        lot.put("Rows",rows);
        var state=new CompoundTag();
        state.put("Lot",lot);
        first.put("Industrial",state);
        var w=new CrewOrder(s.level,s.one,s.band);
        s.store.setItem(0,sample.copyWithCount(4));
        s.store.setItem(1,sample.copyWithCount(5));
        var seen=new ListTag();
        FactoryProcess.observe(w,s.store,"仓库",seen);
        FactoryProcess.observe(w,s.store,"原料箱",seen);
        t.assertTrue(seen.size()==1 && seen.getCompound(0).getInt("Qty")==9,"counted an alias twice");
        t.assertTrue(FactoryFleet.reserved(w,"仓库",sample)==5 && w.take("仓库",s.store,sample,9,1)==4
                && s.store.countItem(Items.IRON_INGOT)==5,"reservation bypassed by alias");
        s.sink.setItem(0,w.bag.removeItemNoUpdate(1));
        book.remove("Job");
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="factory150_machine",timeoutTicks=1800)
    public static void activeBatchKeepsItsTicketAcrossRelief(GameTestHelper t) {
        if (!Response.gt()) { t.succeed(); return; }
        var s=new WorkshopTests.Site(t,213);
        var job=dispatch(s);
        var site=s.pad.south(2).east(2);
        s.level.setBlockAndUpdate(site,com.gregtechceu.gtceu.data.machine.GTMachines.WIREMILL[1].defaultBlockState());
        CrewOrders.bind(s.band.workOrder,"机器",s.level,site,net.minecraft.core.Direction.UP);
        var gt=(com.gregtechceu.gtceu.api.machine.SimpleTieredMachine)
                com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(s.level,site);
        gt.getCircuitInventory().setStackInSlot(0,
                com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient.circuit(1).getItems()[0].copy());
        gt.energyContainer.setEnergyStored(gt.energyContainer.getEnergyCapacity());
        var wire=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                net.minecraft.resources.ResourceLocation.parse("gtceu:copper_single_wire"));
        job.put("Product",new ItemStack(wire).save(NeoCivilCompat.REGISTRIES));
        job.putInt("Count",2);
        job.putInt("Batches",1);
        job.putBoolean("Triggered",true);
        s.store.setItem(0,new ItemStack(Items.COPPER_INGOT));
        var original=job.getUUID("Id");
        boolean[] changed={false};
        t.onEachTick(()->{
            if (changed[0] || !"联产加工".equals(job.getString("Stage"))) return;
            var lot=job.getCompound("Industrial").getCompound("Lot");
            var ticket=lot.getUUID("Ticket");
            s.lead.setHealth(3);
            var inspecting=job.getString("Inspecting");
            job.putString("Inspecting","机器2");
            OfficeRelief.check(s.level,s.band,List.of(job),s.level.getGameTime());
            t.assertTrue(CrewOrder.matches(job,"A",s.lead.getUUID()),"unrelated inspection transferred");
            job.putString("Inspecting",inspecting);
            OfficeRelief.check(s.level,s.band,List.of(job),s.level.getGameTime());
            t.assertTrue(!CrewOrder.matches(job,"A",s.lead.getUUID()) && lot.getBoolean("Relieved")
                    && ticket.equals(lot.getUUID("Ticket")) && original.equals(job.getUUID("Id")),"batch changed during relief");
            changed[0]=true;
        });
        t.succeedWhen(()->{
            t.assertTrue(!job.getBoolean("Active") && changed[0],"not finished "+job.getString("Stage"));
            t.assertTrue(job.getInt("Cycles")==1 && s.store.isEmpty() && s.sink.countItem(wire)==2,"receipt mismatch");
            s.done();
        });
    }

    @GameTest(template="hand_meadow",batch="factory150_priority")
    public static void longestUnblockedPrerequisiteStartsFirst(GameTestHelper t) {
        if (!Response.gt()) { t.succeed(); return; }
        var shortJob=new ProcessPlanner.Option(new CompoundTag(),4,"a");
        var longJob=new ProcessPlanner.Option(new CompoundTag(),70,"b");
        var upstream=new ProcessPlanner.Option(new CompoundTag(),3,"c");
        upstream.lot().putUUID("RestockRule",UUID.randomUUID());
        t.assertTrue(FactoryInquiry.first(shortJob,longJob)==longJob
                && FactoryInquiry.first(longJob,upstream)==upstream
                && FactoryInquiry.first(upstream,longJob)==upstream,"ordering depends on recipe list iteration");
        t.succeed();
    }
}
