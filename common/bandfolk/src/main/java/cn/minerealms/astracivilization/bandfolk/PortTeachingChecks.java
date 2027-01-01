package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.*;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import static cn.minerealms.astracivilization.bandfolk.TeachingMenus180.*;
import static cn.minerealms.astracivilization.bandfolk.TeachingPlatform180.*;

/** One observed manual run followed by an independently funded crew order. */
final class PortTeachingChecks {
    private static String teach(WorkshopTests.Site s,String operation) {
        return FieldTeaching.command(s.owner,s.band,new String[]{"教学",operation});
    }

    static void run(GameTestHelper t,boolean multi) {
        var s=new WorkshopTests.Site(t,multi?273:289);
        var l=s.level;
        var p=s.owner;
        var b=s.band;
        var h=s.lead;
        h.setNoAi(true);
        h.moveTo(s.pad.west(6).south(2),180,0);
        p.moveTo(s.pad.west(6).south(),180,0);
        var bag=p.getInventory();
        var at=s.pad.east(4).above();
        var feed=multi?BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:hot_naquadah_alloy_ingot")):Items.SUGAR_CANE;
        var made=multi?BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:naquadah_alloy_ingot")):Items.PAPER;
        var sample=new ItemStack(made);
        p.setItemInHand(InteractionHand.MAIN_HAND,sample);
        s.store.setItem(0,new ItemStack(feed,2));
        l.setBlockAndUpdate(at,multi?freezer():bath());
        var mill=MetaMachine.getMachine(l,at);
        if (mill instanceof WorkableElectricMultiblockMachine controller) {
            controller.setFrontFacing(Direction.WEST);
            for (int x=0;x<=2;x++) for (int y=-1;y<=1;y++) for (int z=-1;z<=1;z++) {
                if (x<2 && y==0 && z==0) continue;
                l.setBlockAndUpdate(at.offset(x,y,z),casing());
            }
            var parts=hatches();
            int k=0;
            for (var pos:List.of(at.south(),at.north(),at.below(),at.above(),at.south().below(),at.north().below())) {
                l.setBlockAndUpdate(pos,parts[k++]);
                MetaMachine.getMachine(l,pos).setFrontFacing(Direction.WEST);
            }
            var power=((EnergyHatchPartMachine)MetaMachine.getMachine(l,at.below())).energyContainer;
            power.setEnergyStored(power.getEnergyCapacity());
            long[] eu={6_000_000};
            t.onEachTick(()->{if (eu[0]>0) eu[0]-=power.changeEnergy(Math.min(eu[0],8192L));});
        } else {
            var power=((SimpleTieredMachine)mill).energyContainer;
            power.setEnergyStored(power.getEnergyCapacity());
        }
        var input=multi?(ItemBusPartMachine)MetaMachine.getMachine(l,at.south()):null;
        var output=multi?(ItemBusPartMachine)MetaMachine.getMachine(l,at.north()):null;
        var from=multi?input.getInventory():((SimpleTieredMachine)mill).importItems;
        var to=multi?output.getInventory():((SimpleTieredMachine)mill).exportItems;
        var water=multi?(FluidHatchPartMachine)MetaMachine.getMachine(l,at.south().below()):null;
        var source=multi?water.tank:((SimpleTieredMachine)mill).importFluids;
        var drain=multi?((FluidHatchPartMachine)MetaMachine.getMachine(l,at.north().below())).tank:((SimpleTieredMachine)mill).exportFluids;
        source.setFluidInTank(0,medium(multi));
        CrewOrders.bind(b.workOrder,"机器",l,at,multi?Direction.WEST:Direction.UP);
        for (var key:List.of("机器","仓库","交付箱")) b.workOrder.getCompound(key).putUUID("Issuer",b.commander);
        t.startSequence().thenWaitUntil(()->t.assertTrue(l.getEntity(h.getUUID())==h
                && (!multi || ((WorkableElectricMultiblockMachine)mill).isFormed()),"Controller or worker unavailable"))
                .thenExecute(()->{
                    var started=teach(s,"观察");
                    t.assertTrue(started.startsWith("从登记"),started);
                    open(p,ChestMenu.threeRows(91,bag,s.store));
                    bag.setItem(1,s.store.removeItem(0,1));
                    close(p);
                    h.moveTo(s.pad.east(2),-90,0);
                    p.moveTo(s.pad.east(),-90,0);
                    var ui=multi?new ModularUI(176,166,input,p):new ModularUI(176,166,(SimpleTieredMachine)mill,p);
                    open(p,new ModularUIContainer(ui,92));
                    var watching=teach(s,"预览");
                    t.assertTrue(watching.contains("整批投料"),watching);
                    t.assertTrue(from.insertItem(0,bag.removeItem(1,1),false).isEmpty(),"Input bus rejected feed");
                    if (multi) close(p);
                }).thenWaitUntil(()->t.assertTrue(to.getStackInSlot(0).is(made),"Waiting on GT "+teach(s,"预览")))
                .thenExecute(()->{
                    var status=teach(s,"预览");
                    t.assertTrue(status.contains("已核对 1 道"),status);
                    if (multi) open(p,new ModularUIContainer(new ModularUI(176,166,output,p),93));
                    bag.setItem(1,to.extractItem(0,1,false));
                    close(p);
                    h.moveTo(s.pad.east().south(),0,0);
                    p.moveTo(s.pad.east().south(2),0,0);
                    open(p,ChestMenu.threeRows(94,bag,s.sink));
                    s.sink.setItem(0,bag.removeItem(1,1));
                    close(p);
                    var note=teach(s,"确认");
                    System.out.println("TEACH264_OBSERVED multi="+multi+" "+note);
                    t.assertTrue(note.startsWith("已学会") && note.contains(multi?"500 mB":"100 mB")
                            && (!multi || note.contains("250 mB")),note);
                    var tampered=h.getPersistentData().getList(ObservedLine.KEY,10).getCompound(0).copy();
                    var op=tampered.getList("Operations",10).getCompound(0);
                    LessonPorts.evidence(tampered,op).remove("Consumed");
                    t.assertTrue(!ObservedLine.valid(l,b,h,tampered),"Unrecorded tank debit accepted");
                    var denied=multi?water:mill;
                    denied.setOwnerUUID(UUID.randomUUID());
                    t.assertTrue(!teach(s,"推演").startsWith("推演 "),"Foreign machine or hatch accepted");
                    denied.setOwnerUUID(b.commander);
                    var plan=teach(s,"推演");
                    t.assertTrue(plan.contains("合计 1 批") && !plan.contains("待补"),plan);
                    var tooMany=FieldTeaching.command(p,b,new String[]{"教学","推演",multi?"2":"10"});
                    t.assertTrue(!tooMany.startsWith("推演 "),"Tank overpromised "+tooMany);
                    h.setNoAi(false);
                    issue(l,b,h,sample);
                }).thenWaitUntil(()->t.assertTrue(s.job().hasUUID("Id") && !s.job().getBoolean("Active"),
                        "Waiting for independent cycle "+s.job()))
                .thenExecute(()->{
                    var lesson=h.getPersistentData().getList(ObservedLine.KEY,10).getCompound(0);
                    t.assertTrue(lesson.getString("LastUse").contains("已核实") && s.job().getInt("Cycles")==1
                            && s.store.isEmpty() && s.sink.countItem(made)==2 && from.isEmpty() && to.isEmpty()
                            && source.getFluidInTank(0).getAmount()==(multi?0:800)
                            && (!multi || drain.getFluidInTank(0).getAmount()==500) && WitnessGT.unclaimed(l,at),
                            "Unbalanced witnessed process "+s.job());
                    System.out.println("TEACH264_WET multi="+multi+" units=2 source="+source.getFluidInTank(0).getAmount());
                    s.done();
                }).thenSucceed();
    }
}
