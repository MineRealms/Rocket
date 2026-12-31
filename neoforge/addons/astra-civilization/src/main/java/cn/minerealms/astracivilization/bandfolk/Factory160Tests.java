package cn.minerealms.astracivilization.bandfolk;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Factory160Tests {
    @GameTest(template="hand_meadow",batch="factory160_quote")
    public static void estimateWholeBatchesAndInterruptions(GameTestHelper t) {
        var row=new CompoundTag();
        row.putString("From","仓库");
        row.putInt("Qty",3);
        var rows=new ListTag();
        rows.add(row);
        var other=row.copy();
        other.putString("From","仓库2");
        other.putInt("Qty",1);
        rows.add(other);
        var quote=FactoryOutlook.estimate(rows,5,4,12,100,1000);
        t.assertTrue(quote.runs()==2 && quote.units()==8 && quote.eu()==2400 && quote.shortfall()==1400,"Tail batch ignored");
        other.putString("From","仓库");
        t.assertTrue(FactoryOutlook.estimate(rows,5,4,12,100,2500).effort()<quote.effort(),"Missing logistical cost");
        var fluid=other.copy();
        fluid.putInt("mB",1000);
        rows.add(fluid);
        var mixed=FactoryOutlook.estimate(rows,5,4,12,100,2500);
        t.assertTrue(mixed.fluidPerLot()==1000 && mixed.units()==8,"Liquid containers counted as consumed items");
        var lot=new CompoundTag();
        lot.putLong("EU",12);
        FactoryOutlook.observe(lot,1000,1,true,true,0);
        FactoryOutlook.observe(lot,500,20,true,true,20);
        t.assertTrue(lot.getString("Flow").contains("工序推进"),"Normal consumption misclassified");
        FactoryOutlook.observe(lot,0,20,false,false,40);
        t.assertTrue(lot.getString("Flow").contains("开关关闭") && lot.getString("Flow").contains("供电不足"),"Second cause missed");
        FactoryOutlook.observe(lot,200,20,true,false,300);
        t.assertTrue(!lot.contains("Flow"),"Unloaded gap extrapolated");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="factory160_handoff",timeoutTicks=2100)
    public static void mixedBatchRetainsCustodyAndCompletes(GameTestHelper t) {
        if (!Response.gt()) {t.succeed();return;}
        Machines.mixed(t);
    }

    private static final class Machines {
        static void mixed(GameTestHelper t) {
            var s=new WorkshopTests.Site(t,218);
            var rule=new CompoundTag();
            rule.putUUID("Id",UUID.randomUUID());
            rule.putUUID("Issuer",s.band.commander);
            rule.put("Destination",s.band.workOrder.getCompound("交付箱").copy());
            var rules=new ListTag();
            rules.add(rule);
            var office=new CompoundTag();
            office.put("Rules",rules);
            s.band.workOrder.put("Office",office);
            var site=s.pad.south(2).east(2);
            s.level.setBlockAndUpdate(site,com.gregtechceu.gtceu.data.machine.GTMachines.ALLOY_SMELTER[1].defaultBlockState());
            CrewOrders.bind(s.band.workOrder,"机器",s.level,site,Direction.UP);
            var gt=(com.gregtechceu.gtceu.api.machine.SimpleTieredMachine)
                    com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(s.level,site);
            gt.energyContainer.setEnergyStored(gt.energyContainer.getEnergyCapacity());
            var bronze=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:bronze_ingot"));
            var tin=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:tin_ingot"));
            s.store.setItem(0,new ItemStack(Items.COPPER_INGOT,3));
            s.second.setItem(0,new ItemStack(tin));
            var order=CrewOrders.build(s.band,s.band.commander,s.lead,null,new ItemStack(bronze),4);
            order.putUUID("Rule",rule.getUUID("Id"));
            order.putBoolean("Process",true);
            order.putBoolean("Triggered",true);
            order.putInt("Batches",1);
            FactoryFleet.append(s.band.workOrder,order);
            var id=order.getUUID("Id");
            long[] supply={8192}; // finite LV feed, the internal buffer alone is too small for this recipe
            boolean[] moved={false};
            t.onEachTick(()->{
                if (supply[0]>0) supply[0]-=gt.energyContainer.changeEnergy(Math.min(32,supply[0]));
                var bag=s.lead.jobs.freight;
                if (moved[0] || bag.countItem(Items.COPPER_INGOT)!=3 || bag.countItem(tin)!=1) return;
                var lot=order.getCompound("Industrial").getCompound("Lot");
                t.assertTrue(!lot.hasUUID("Ticket") && lot.contains("Forecast"),"Preflight missing");
                long now=s.level.getGameTime();
                s.lead.setHealth(3);
                for (var peer:List.of(s.one,s.two)) peer.moveTo(s.lead.position());
                var wrong=bag.getItem(1);
                var original=wrong.copy();
                net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA,wrong,tag->tag.putBoolean("Tampered",true));
                OfficeRelief.check(s.level,s.band,List.of(order),now);
                t.assertTrue(CrewOrder.matches(order,"A",s.lead.getUUID()),"Transferred changed lot");
                bag.setItem(1,original);
                var key=lot.getList("Rows",10).getCompound(0).getString("From");
                var mark=s.band.workOrder.getCompound(key);
                mark.putUUID("Issuer",UUID.randomUUID());
                OfficeRelief.check(s.level,s.band,List.of(order),now);
                t.assertTrue(CrewOrder.matches(order,"A",s.lead.getUUID()),"Revoked source accepted");
                mark.putUUID("Issuer",s.band.commander);
                OfficeRelief.check(s.level,s.band,List.of(order),now);
                t.assertTrue(bag.isEmpty() && lot.getBoolean("Relieved"),"Original cargo was not transferred "+order);
                moved[0]=true;
                s.reload();
                var reloaded=FactoryFleet.lane(s.job(),"1");
                var owner=CrewOrder.matches(reloaded,"A",s.one.getUUID())?s.one:s.two;
                t.assertTrue(reloaded.getUUID("Id").equals(id) && owner.jobs.freight.countItem(Items.COPPER_INGOT)==3
                        && owner.jobs.freight.countItem(tin)==1 && s.store.isEmpty() && s.second.isEmpty(),"Reload changed ownership");
            });
            t.succeedWhen(()->{
                var j=FactoryFleet.lane(s.job(),"1");
                t.assertTrue(moved[0] && !j.getBoolean("Active") && j.getInt("Cycles")==1 && s.sink.countItem(bronze)==4
                        && j.getString("BatchEvidence").contains("实投 4") && s.store.isEmpty() && s.second.isEmpty(),"Mixed handoff "+j);
                com.mojang.logging.LogUtils.getLogger().info("BAND160_MIXED_OK version=forge copper=3 tin=1 bronze=4 cycles=1");
                s.done();
            });
        }
    }
}
