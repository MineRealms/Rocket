package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.*;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Rotation;
import static cn.minerealms.astracivilization.bandfolk.TeachingMenus180.*;
import static cn.minerealms.astracivilization.bandfolk.TeachingPlatform180.*;

/** Observed manual cycles followed by an independently funded crew order. */
final class PortTeachingChecks {
    private static String teach(WorkshopTests.Site s,String operation) {
        return FieldTeaching.command(s.owner,s.band,new String[]{"教学",operation});
    }

    private static MetaMachine install(GameTestHelper t,BlockPos at,boolean multi,Rotation turn) {
        var l=t.getLevel();
        l.setBlockAndUpdate(at,multi?freezer():bath());
        var mill=MetaMachine.getMachine(l,at);
        if (mill instanceof WorkableElectricMultiblockMachine controller) {
            controller.setFrontFacing(turn.rotate(Direction.WEST));
            for (int x=0;x<=2;x++) for (int y=-1;y<=1;y++) for (int z=-1;z<=1;z++) {
                if (x<2 && y==0 && z==0) continue;
                l.setBlockAndUpdate(at.offset(new BlockPos(x,y,z).rotate(turn)),casing());
            }
            var parts=hatches();
            int k=0;
            for (var part:List.of(at.south(),at.north(),at.below(),at.above(),at.south().below(),at.north().below())) {
                var pos=at.offset(part.subtract(at).rotate(turn));
                l.setBlockAndUpdate(pos,parts[k++]);
                MetaMachine.getMachine(l,pos).setFrontFacing(turn.rotate(Direction.WEST));
            }
            var power=((EnergyHatchPartMachine)MetaMachine.getMachine(l,at.below())).energyContainer;
            power.setEnergyStored(power.getEnergyCapacity());
            long[] eu={12_000_000};
            t.onEachTick(()->{if (eu[0]>0) eu[0]-=power.changeEnergy(Math.min(eu[0],8192L));});
        } else {
            var power=((SimpleTieredMachine)mill).energyContainer;
            power.setEnergyStored(power.getEnergyCapacity());
        }
        return mill;
    }

    private static boolean formed(MetaMachine mill) {
        if (!(mill instanceof WorkableElectricMultiblockMachine controller)) return true;
        // Accelerated GameTests can run thousands of ticks between GT's
        // background scans. Ask GT to validate the real structure here.
        if (!controller.isFormed() && controller.checkPatternWithTryLock() && !controller.isFormed())
            controller.onStructureFormed();
        return controller.isFormed() && !controller.getParts().isEmpty();
    }

    static void run(GameTestHelper t,boolean multi) {run(t,multi,false,false);}
    static void transfer(GameTestHelper t,boolean multi) {run(t,multi,true,false);}
    static void changeMetal(GameTestHelper t) {run(t,true,true,true);}

    private static ItemStack metal(String name,int count) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:"+name+"_ingot")),count);
    }

    private static void changeMetal(GameTestHelper t,WorkshopTests.Site s,BlockPos local) {
        var l=s.level;
        var p=s.owner;
        var b=s.band;
        var h=s.lead;
        var book=h.getPersistentData().getList(ObservedLine.KEY,10);
        var original=book.getCompound(0).copy();
        var convert=new String[]{"教学","迁移","gtceu:naquadah_alloy_ingot"};
        CrewOrders.bind(b.workOrder,"机器",l,local,Direction.EAST);
        b.workOrder.getCompound("机器").putUUID("Issuer",b.commander);
        var supply=((FluidHatchPartMachine)MetaMachine.getMachine(l,local.north().below())).tank;
        supply.setFluidInTank(0,medium(true));
        // The tungsten recipe cools a hot ingot without this helium cycle.
        p.setItemInHand(InteractionHand.MAIN_HAND,metal("tungsten",1));
        var dry=FieldTeaching.command(p,b,convert);
        t.assertTrue(!dry.startsWith("已迁移") && dry.contains("介质") && original.equals(book.getCompound(0)),dry);
        p.setItemInHand(InteractionHand.MAIN_HAND,metal("naquadah",1));
        supply.setFluidInTank(0,medium(false));
        var wrong=FieldTeaching.command(p,b,convert);
        t.assertTrue(!wrong.startsWith("已迁移") && original.equals(book.getCompound(0))
                && wrong.contains("缺少预装介质") && wrong.contains("500 mB"),wrong);
        var low=medium(true);
        low.setAmount(480);
        supply.setFluidInTank(0,low);
        var shortfall=FieldTeaching.command(p,b,convert);
        t.assertTrue(shortfall.contains("还差 20 mB") && original.equals(book.getCompound(0)),shortfall);
        supply.setFluidInTank(0,medium(true));
        var moved=FieldTeaching.command(p,b,convert);
        var course=book.getCompound(0);
        t.assertTrue(moved.contains("换型推演") && moved.contains("hot_naquadah_ingot") && moved.contains("250 mB")
                && original.getList("Operations",10).equals(course.getList("Operations",10))
                && original.getCompound("Preparation").equals(course.getCompound("Preparation"))
                && ObservedLine.valid(l,b,h,course.copy()),moved);
        var edited=course.copy();
        var recovery=LessonVariant.methods(edited).getCompound(0).getCompound("Cell").getCompound("Recovered");
        recovery.putInt(recovery.getAllKeys().iterator().next(),249);
        t.assertTrue(!ObservedLine.valid(l,b,h,edited),"Wrong recovery ratio in changed recipe accepted");
        var fake=course.copy();
        fake.getCompound("Preparation").getCompound("机器").remove("Methods");
        t.assertTrue(!ObservedLine.valid(l,b,h,fake),"Missing original media accepted");
        var two=new String[]{"教学","推演","2"};
        var missing=FieldTeaching.command(p,b,two);
        t.assertTrue(missing.contains("待补") && missing.contains("hot_naquadah_ingot=2"),missing);
        s.store.setItem(1,metal("hot_naquadah",2));
        String plan=FieldTeaching.command(p,b,two);
        t.assertTrue(plan.contains("换型") && !plan.contains("待补") && plan.contains("1000 mB") && plan.contains("500 mB")
                && supply.getFluidInTank(0).getAmount()==1000 && s.store.getItem(1).getCount()==2,plan);
        System.out.println("TEACH284_METAL dry=blocked wrongTank=blocked altered=blocked "+plan);
    }

    private static void relocate(GameTestHelper t,WorkshopTests.Site s,BlockPos local,MetaMachine next,boolean multi,int dose) {
        var b=s.band;
        var l=s.level;
        var h=s.lead;
        var book=h.getPersistentData().getList(ObservedLine.KEY,10);
        var original=book.getCompound(0).copy();
        var mark=b.workOrder.getCompound("机器").copy();
        var before=MetaMachine.getMachine(l,BlockPos.of(mark.getLong("At")));
        var hatch=multi?(FluidHatchPartMachine)MetaMachine.getMachine(l,local.north().below()):null;
        var supply=multi?hatch.tank:((SimpleTieredMachine)next).importFluids;
        Direction face=multi?Direction.EAST:Direction.UP;
        CrewOrders.bind(b.workOrder,"机器",l,local,face);
        var registration=b.workOrder.getCompound("机器");
        registration.putUUID("Issuer",b.commander);
        t.assertTrue(!teach(s,"迁移").startsWith("已迁移") && original.equals(book.getCompound(0)),
                "Migrated with an empty local tank or altered original receipt");
        var enough=medium(multi);
        enough.setAmount(dose);
        supply.setFluidInTank(0,enough);
        registration.putInt("Face",Direction.DOWN.get3DDataValue());
        t.assertTrue(!teach(s,"迁移").startsWith("已迁移"),"Unrelated inlet accepted");
        registration.putInt("Face",face.get3DDataValue());
        if (multi) {
            var recovery=(FluidHatchPartMachine)MetaMachine.getMachine(l,local.south().below());
            var empty=recovery.tank.getFluidInTank(0).copy();
            recovery.tank.setFluidInTank(0,medium(false));
            t.assertTrue(!teach(s,"迁移").startsWith("已迁移"),"Wrong recovery medium accepted");
            recovery.tank.setFluidInTank(0,empty);
            hatch.setFrontFacing(Direction.NORTH);
            t.assertTrue(!teach(s,"迁移").startsWith("已迁移"),"Turned hatch accepted");
            hatch.setFrontFacing(Direction.EAST);
        }
        var denied=multi?hatch:next;
        denied.setOwnerUUID(UUID.randomUUID());
        t.assertTrue(!teach(s,"迁移").startsWith("已迁移") && original.equals(book.getCompound(0)),
                "Foreign destination accepted or receipt overwritten");
        denied.setOwnerUUID(b.commander);
        var moved=teach(s,"迁移");
        t.assertTrue(moved.startsWith("已迁移") && moved.contains("介质"),moved);
        var relocated=book.getCompound(0);
        t.assertTrue(original.getList("Operations",10).equals(relocated.getList("Operations",10))
                && original.getCompound("Preparation").equals(relocated.getCompound("Preparation"))
                && original.getCompound("Stations").equals(relocated.getCompound("Origin"))
                && ObservedLine.valid(l,b,h,relocated.copy()),"Relocation modified the original evidence");
        before.setOwnerUUID(UUID.randomUUID());
        t.assertTrue(!teach(s,"推演").startsWith("推演 "),"Origin revocation ignored");
        before.setOwnerUUID(b.commander);
        var two=new String[]{"教学","推演","2"};
        var three=new String[]{"教学","推演","3"};
        t.assertTrue(!FieldTeaching.command(s.owner,b,two).startsWith("推演 "),"Unregistered tank used");
        b.workOrder.put("机器2",mark);
        b.workOrder.put("机器3",mark.copy());
        t.assertTrue(!FieldTeaching.command(s.owner,b,three).startsWith("推演 "),"Duplicate mark doubled one tank");
        b.workOrder.remove("机器3");
        var pair=FieldTeaching.command(s.owner,b,two);
        t.assertTrue(pair.contains("合计 2 批") && pair.contains("等效工位") && pair.contains("换机 机器2")
                && !pair.contains("待补") && supply.getFluidInTank(0).getAmount()==dose && s.store.getItem(0).getCount()==2
                && !s.job().contains("Id"),"No feasible split or mutated stock "+pair);
        System.out.println("TEACH274_PLAN multi="+multi+" "+pair);
    }

    private static void run(GameTestHelper t,boolean multi,boolean move,boolean variant) {
        var s=new WorkshopTests.Site(t,variant?301:move?(multi?259:283):(multi?273:289));
        var l=s.level;
        var p=s.owner;
        var b=s.band;
        var h=s.lead;
        h.setNoAi(true);
        h.moveTo(s.pad.west(6).south(2),180,0);
        p.moveTo(s.pad.west(6).south(),180,0);
        var bag=p.getInventory();
        var at=s.pad.east(4).above();
        var local=s.pad.west(3).north(3).above();
        var feed=multi?BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:hot_naquadah_alloy_ingot")):Items.SUGAR_CANE;
        var made=multi?BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:naquadah_alloy_ingot")):Items.PAPER;
        var sample=new ItemStack(made);
        int runs=move?2:1;
        boolean overfeed=move && !multi;
        int taken=overfeed?runs+1:runs;
        int dose=multi?500:100;
        p.setItemInHand(InteractionHand.MAIN_HAND,sample);
        s.store.setItem(0,new ItemStack(feed,2*runs));
        var mill=install(t,at,multi,Rotation.NONE);
        var next=move?install(t,local,multi,Rotation.CLOCKWISE_180):null;
        var input=multi?(ItemBusPartMachine)MetaMachine.getMachine(l,at.south()):null;
        var output=multi?(ItemBusPartMachine)MetaMachine.getMachine(l,at.north()):null;
        var from=multi?input.getInventory():((SimpleTieredMachine)mill).importItems;
        var to=multi?output.getInventory():((SimpleTieredMachine)mill).exportItems;
        var water=multi?(FluidHatchPartMachine)MetaMachine.getMachine(l,at.south().below()):null;
        var source=multi?water.tank:((SimpleTieredMachine)mill).importFluids;
        var drain=multi?((FluidHatchPartMachine)MetaMachine.getMachine(l,at.north().below())).tank:((SimpleTieredMachine)mill).exportFluids;
        var initial=medium(multi);
        if (move) initial.setAmount((overfeed?2:3)*dose);
        source.setFluidInTank(0,initial);
        CrewOrders.bind(b.workOrder,"机器",l,at,multi?Direction.WEST:Direction.UP);
        for (var key:List.of("机器","仓库","交付箱")) b.workOrder.getCompound(key).putUUID("Issuer",b.commander);
        long startedAt=l.getGameTime();
        t.startSequence().thenWaitUntil(()->t.assertTrue(l.getEntity(h.getUUID())==h
                && formed(mill) && (!move || formed(next)),"Controller or worker unavailable"))
                .thenExecute(()->{
                    if (move) System.out.println("TEACH273_READY multi="+multi+" ticks="+(l.getGameTime()-startedAt));
                    var started=teach(s,"观察");
                    t.assertTrue(started.startsWith("从登记"),started);
                    open(p,ChestMenu.threeRows(91,bag,s.store));
                    bag.setItem(1,s.store.removeItem(0,taken));
                    close(p);
                    h.moveTo(s.pad.east(2),-90,0);
                    p.moveTo(s.pad.east(),-90,0);
                    var ui=multi?new ModularUI(176,166,input,p):new ModularUI(176,166,(SimpleTieredMachine)mill,p);
                    open(p,new ModularUIContainer(ui,92));
                    var watching=teach(s,"预览");
                    t.assertTrue(watching.contains("整批投料"),watching);
                    t.assertTrue(from.insertItem(0,bag.removeItem(1,taken),false).isEmpty(),"Input bus rejected feed");
                    if (multi || move) close(p);
                }).thenWaitUntil(()->t.assertTrue(to.getStackInSlot(0).is(made)
                        && to.getStackInSlot(0).getCount()==runs,"Waiting on GT "+teach(s,"预览")))
                .thenExecute(()->{
                    var status=teach(s,"预览");
                    t.assertTrue(status.contains("已核对 "+runs+" 道"),status);
                    if (overfeed) {
                        t.assertTrue(status.contains("尚未开工") && source.getFluidInTank(0).isEmpty(),status);
                        var simple=(SimpleTieredMachine)mill;
                        open(p,new ModularUIContainer(new ModularUI(176,166,simple,p),95));
                        bag.setItem(2,simple.importItems.extractItemInternal(0,1,false));
                        close(p);
                        t.assertTrue(bag.getItem(2).is(feed) && teach(s,"预览").contains("已完工"),teach(s,"预览"));
                    }
                    if (multi) open(p,new ModularUIContainer(new ModularUI(176,166,output,p),93));
                    else if (move) open(p,new ModularUIContainer(new ModularUI(176,166,(SimpleTieredMachine)mill,p),93));
                    bag.setItem(1,to.extractItem(0,runs,false));
                    close(p);
                    if (move) {
                        if (overfeed) {
                            h.moveTo(s.pad.west(6).south(2),180,0);
                            p.moveTo(s.pad.west(6).south(),180,0);
                            open(p,ChestMenu.threeRows(96,bag,s.store));
                            s.store.getItem(0).grow(bag.removeItem(2,1).getCount());
                            close(p);
                        }
                        t.assertTrue(teach(s,"暂存").startsWith("已暂存"),"Unable to pause between stations");
                        t.assertTrue(teach(s,"续学").startsWith("已续学"),"Unable to replay measured batch sequence");
                    }
                    h.moveTo(s.pad.east().south(),0,0);
                    p.moveTo(s.pad.east().south(2),0,0);
                    open(p,ChestMenu.threeRows(94,bag,s.sink));
                    s.sink.setItem(0,bag.removeItem(1,runs));
                    close(p);
                    var note=teach(s,"确认");
                    System.out.println((move?"TEACH273_CONTINUOUS":"TEACH264_OBSERVED")+" multi="+multi+" "+note);
                    t.assertTrue(note.startsWith("已学会") && note.contains(multi?"500 mB":"100 mB")
                            && (!multi || note.contains("250 mB")) && (!move || note.contains("连做 2 批")),note);
                    var tampered=h.getPersistentData().getList(ObservedLine.KEY,10).getCompound(0).copy();
                    var op=tampered.getList("Operations",10).getCompound(0);
                    LessonPorts.evidence(tampered,op).remove("Consumed");
                    t.assertTrue(!ObservedLine.valid(l,b,h,tampered),"Unrecorded tank debit accepted");
                    var denied=multi?water:mill;
                    if (overfeed) {
                        t.assertTrue(note.contains("取回未加工余料") && !teach(s,"推演").startsWith("推演 "),
                                "Lesson promised more output from spent liquid");
                        var additional=medium(false);
                        additional.setAmount(dose);
                        source.setFluidInTank(0,additional);
                        // The LV bath stores 2048 EU. Two 700 EU demonstrations
                        // leave only 648 EU, 52 short of the independent cycle.
                        var power=((SimpleTieredMachine)mill).energyContainer;
                        power.changeEnergy(700L);
                        t.assertTrue(power.getEnergyStored()>=700L,"Bath fixture did not supply the third batch");
                    }
                    denied.setOwnerUUID(UUID.randomUUID());
                    t.assertTrue(!teach(s,"推演").startsWith("推演 "),"Foreign machine or hatch accepted");
                    denied.setOwnerUUID(b.commander);
                    var plan=teach(s,"推演");
                    t.assertTrue(plan.contains("合计 1 批") && !plan.contains("待补"),plan);
                    var tooMany=FieldTeaching.command(p,b,new String[]{"教学","推演",multi?"2":"10"});
                    t.assertTrue(!tooMany.startsWith("推演 "),"Tank overpromised "+tooMany);
                    if (move) {
                        t.assertTrue(source.getFluidInTank(0).getAmount()==dose && (!multi || drain.getFluidInTank(0).getAmount()==500),
                                "Wrong physical debit or recovery after two observed runs");
                        if (variant) changeMetal(t,s,local);
                        else relocate(t,s,local,next,multi,dose);
                    }
                    h.setNoAi(false);
                    if (variant) issue(l,b,h,metal("naquadah",1));
                    else if (!move) issue(l,b,h,sample);
                    else {
                        CrewOrders.start(b,b.commander,h,null,sample,4);
                        s.job().putBoolean("Process",true);
                        s.job().putInt("Batches",2);
                    }
                }).thenWaitUntil(()->t.assertTrue(s.job().hasUUID("Id") && !s.job().getBoolean("Active"),
                        "Waiting for independent cycle "+s.job().getInt("Cycles")+"/"+runs+" "+s.job().getString("Stage")
                                +" "+s.job().getCompound("A").getString("Message")+" "+s.job().getString("Reason")))
                .thenExecute(()->{
                    var lesson=h.getPersistentData().getList(ObservedLine.KEY,10).getCompound(0);
                    if (variant) {
                        var port=IndustryPort.open(new CrewOrder(l,h,b),"机器");
                        t.assertTrue(port!=null && port.emptyInput() && !port.outputOccupied() && port.fluidOutput()==500
                                && port.tanks(true).iterator().next().getFluidInTank(0).isEmpty()
                                && source.getFluidInTank(0).getAmount()==500 && drain.getFluidInTank(0).getAmount()==500
                                && s.job().getInt("Cycles")==2 && s.sink.countItem(made)==2 && s.sink.countItem(metal("naquadah",1).getItem())==2
                                && s.store.countItem(feed)==2 && s.store.countItem(metal("hot_naquadah",1).getItem())==0
                                && WitnessGT.unclaimed(l,local) && lesson.getBoolean("LastUseOk") && lesson.contains("LastUseAt"),
                                "Unbalanced variant or missing independent verification "+lesson.getString("LastUse"));
                        System.out.println("TEACH284_ORDER alloy=2 naquadah=2 cycles=2 newFeed=1000 newRecovery=500 oldFeedLeft=500");
                        s.done();
                        return;
                    }
                    t.assertTrue(lesson.getString("LastUse").contains("已核实") && s.job().getInt("Cycles")==runs
                            && s.store.isEmpty() && s.sink.countItem(made)==2*runs && from.isEmpty() && to.isEmpty()
                            && source.getFluidInTank(0).getAmount()==(multi || move?0:800)
                            && (!multi || drain.getFluidInTank(0).getAmount()==(move?750:500)) && WitnessGT.unclaimed(l,at),
                            "Unbalanced witnessed process "+s.job());
                    if (move) {
                        var port=IndustryPort.open(new CrewOrder(l,h,b),"机器");
                        t.assertTrue(port!=null && port.at.equals(local) && port.emptyInput() && !port.outputOccupied()
                                && port.tanks(true).iterator().next().getFluidInTank(0).isEmpty()
                                && port.fluidOutput()==(multi?250:0) && WitnessGT.unclaimed(l,local),"Unsettled second cell");
                    }
                    System.out.println((move?"TEACH274_TRANSFER":"TEACH264_WET")+" multi="+multi+" units="+(2*runs)
                            +" source="+source.getFluidInTank(0).getAmount()+" recovered="+(multi?drain.getFluidInTank(0).getAmount():0)
                            +" ticks="+(l.getGameTime()-startedAt));
                    s.done();
                }).thenSucceed();
    }
}
