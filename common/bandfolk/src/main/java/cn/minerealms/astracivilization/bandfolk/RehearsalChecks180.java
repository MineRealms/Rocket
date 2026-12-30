package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcRehearsal;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import static cn.minerealms.astracivilization.bandfolk.TeachingPlatform180.*;

final class RehearsalChecks180 {
    static void longLine(GameTestHelper t) {
        var line=new NpcRehearsal();
        t.assertTrue(line.take(Map.of("grain",567,"binder",1)),line.problem());
        for (int i=1;i<=63;i++) {
            t.assertTrue(line.append("press","pellet",Map.of("grain",9),"piece",1,i),line.problem());
            t.assertTrue(line.remainingRuns()==63-i,"Loop guard failed at "+i);
        }
        t.assertTrue(line.append("combine","join",Map.of("piece",63,"binder",1),"case",1,100),line.problem());
        var proof=line.snapshot("case",1);
        t.assertTrue(NpcRehearsal.balanced(proof) && proof.getInt("LongestRun")==63
                && proof.getList("Operations",10).getCompound(19).getLong("Ticks")==20,"Repeated history lost");
        proof.putInt("LongestRun",64);
        t.assertTrue(!NpcRehearsal.balanced(proof) && !line.append("press","extra",Map.of("case",1),"next",1),
                "Unverified repetition accepted");
        var loop=new NpcRehearsal();
        t.assertTrue(loop.take(Map.of("raw",1)) && loop.append("a","make",Map.of("raw",1),"part",1)
                && loop.append("b","work",Map.of("part",1),"middle",1)
                && !loop.append("c","undo",Map.of("middle",1),"part",1),"Cyclic intermediate accepted");
        System.out.println("REPEAT180 steps=64 repeated=63 guard=0 overflow=blocked loop=blocked");
        t.succeed();
    }
}

// The real machines run all five cycles. No event for a completed recipe is
// simulated and no item is created to stand in for a missing intermediate.
final class IndustrialChecks180 {
    static void start(GameTestHelper t) {
        var l=t.getLevel();
        var center=t.absolutePos(new BlockPos(2,0,2)).atY(270);
        var site=center.offset(7-Math.floorMod(center.getX(),16),0,7-Math.floorMod(center.getZ(),16));
        var chunk=new ChunkPos(site);
        boolean forced=l.setChunkForced(chunk.x,chunk.z,true);
        t.startSequence().thenWaitUntil(()->t.assertTrue(l.isPositionEntityTicking(site)
                && l.areEntitiesLoaded(chunk.toLong()),"Section not ticking"))
                .thenExecute(()->check(t,site,()->{
                    if (forced) l.setChunkForced(chunk.x,chunk.z,false);
                }));
    }

    private static ItemStack item(String id,int n) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)),n);
    }

    private static String tell(ServerPlayer p,BandData.Band b,String mode) {
        return FieldTeaching.command(p,b,new String[]{"教学",mode});
    }

    private static void machine(ServerPlayer p,SimpleTieredMachine mill,int id) {
        open(p,new ModularUIContainer(new ModularUI(176,166,mill,p),id));
    }

    private static void check(GameTestHelper t,BlockPos at,Runnable release) {
        var l=t.getLevel();
        for (var pos:BlockPos.betweenClosed(at.offset(-3,-1,-1),at.offset(3,-1,3))) {
            l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            for (int i=1;i<=4;i++) l.setBlockAndUpdate(pos.above(i),Blocks.AIR.defaultBlockState());
        }
        var b=new BandData.Band(UUID.randomUUID());
        var data=BandData.get(l);
        data.add(b);
        var p=teacher(l,b.commander);
        p.moveTo(at.south(2),180,0);
        var h=(HandEntity)EntityType.VILLAGER.create(l);
        var member=new BandData.Member("Worker",BandData.Profession.HAULER,BandData.TradeTheme.FIELD);
        data.addHand(b,h.getUUID(),member);
        h.moveTo(at.south(3),180,0);
        h.syncBand(b,member);
        h.setNoAi(true);
        l.addFreshEntity(h);
        b.workOrder.putUUID("First",h.getUUID());
        var sample=item("gtceu:bronze_ingot",1);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,sample.copy());
        l.setBlockAndUpdate(at.west(),press(1));
        l.setBlockAndUpdate(at.east(),alloy());
        l.setBlockAndUpdate(at.west(2),Blocks.BARREL.defaultBlockState());
        l.setBlockAndUpdate(at.east(2),Blocks.BARREL.defaultBlockState());
        int x=-2;
        for (String key:List.of("仓库","机器","机器2","交付箱")) {
            CrewOrders.bind(b.workOrder,key,l,at.offset(x,0,0),Direction.UP);
            b.workOrder.getCompound(key).putUUID("Issuer",b.commander);
            x+=x==-1?2:1;
        }
        var press=(SimpleTieredMachine)MetaMachine.getMachine(l,at.west());
        var mill=(SimpleTieredMachine)MetaMachine.getMachine(l,at.east());
        press.energyContainer.setEnergyStored(press.energyContainer.getEnergyCapacity());
        mill.energyContainer.setEnergyStored(mill.energyContainer.getEnergyCapacity());
        long[] battery={48000};
        boolean[] feed={true};
        t.onEachTick(()->{
            if (battery[0]>0 && feed[0]) battery[0]-=press.energyContainer.changeEnergy(Math.min(32,battery[0]));
            if (battery[0]>0) battery[0]-=mill.energyContainer.changeEnergy(Math.min(32,battery[0]));
        });
        var stock=(Container)l.getBlockEntity(at.west(2));
        var sink=(Container)l.getBlockEntity(at.east(2));
        stock.setItem(0,item("gtceu:copper_nugget",27));
        stock.setItem(1,item("gtceu:tin_nugget",9));
        var bag=p.getInventory();
        tell(p,b,"观察");
        open(p,ChestMenu.threeRows(10,bag,stock));
        bag.setItem(2,stock.removeItem(1,9));
        close(p);
        var lost=bag.removeItem(2,1);
        machine(p,press,11);
        close(p);
        String rejection=tell(p,b,"确认");
        t.assertTrue(rejection.contains("示范物料发生变化") && !h.getPersistentData().contains(ObservedLine.KEY),rejection);
        tell(p,b,"取消");
        var restored=bag.removeItem(2,8);
        restored.grow(lost.getCount());
        stock.setItem(1,restored);
        // A sink changed by someone else is never an undo.
        tell(p,b,"观察");
        open(p,ChestMenu.threeRows(21,bag,stock));
        bag.setItem(2,stock.removeItem(1,9));
        close(p);
        open(p,ChestMenu.threeRows(22,bag,sink));
        sink.setItem(0,bag.removeItem(2,9));
        close(p);
        var displaced=sink.removeItem(0,1);
        open(p,ChestMenu.threeRows(23,bag,sink));
        close(p);
        t.assertTrue(tell(p,b,"确认").contains("纠错超时") && !h.getPersistentData().contains(ObservedLine.KEY),
                "Unrelated withdrawal passed an undo");
        tell(p,b,"取消");
        displaced.grow(sink.removeItem(0,8).getCount());
        stock.setItem(1,displaced);
        stock.setItem(2,new ItemStack(net.minecraft.world.item.Items.FLINT));
        String start=tell(p,b,"观察");
        t.assertTrue(start.startsWith("从登记"),start);
        open(p,ChestMenu.threeRows(12,bag,stock));
        bag.setItem(6,stock.removeItem(2,1));
        bag.setItem(2,stock.removeItem(1,9));
        close(p);
        open(p,ChestMenu.threeRows(24,bag,stock));
        stock.setItem(2,bag.removeItem(6,1));
        bag.setItem(1,stock.removeItem(0,27));
        close(p);
        machine(p,press,13);
        t.assertTrue(press.importItems.insertItem(0,bag.removeItem(2,9),false).isEmpty(),"Tin rejected");
        t.startSequence().thenWaitUntil(()->t.assertTrue(press.getRecipeLogic().getProgress()>2,"Tin not started"))
                .thenExecute(()->{
                    close(p);
                    feed[0]=false;
                    press.energyContainer.setEnergyStored(0);
                    String wait=tell(p,b,"预览");
                    t.assertTrue(wait.contains("等待供电") && wait.contains("原机续看"),wait);
                }).thenExecuteAfter(4,()->feed[0]=true)
                .thenWaitUntil(()->t.assertTrue(press.exportItems.getStackInSlot(0).getCount()==1,"Tin still in progress"))
                .thenExecute(()->{
                    String held=tell(p,b,"确认");
                    t.assertTrue(held.contains("待取") && !h.getPersistentData().contains(ObservedLine.KEY),held);
                    machine(p,press,14);
                    bag.setItem(4,press.exportItems.extractItem(0,64,false));
                    close(p);
                    open(p,ChestMenu.threeRows(25,bag,sink));
                    sink.setItem(0,bag.removeItem(4,1));
                    close(p);
                    String misplaced=tell(p,b,"确认");
                    t.assertTrue(misplaced.contains("保留前 1 道") && !h.getPersistentData().contains(ObservedLine.KEY),misplaced);
                    open(p,ChestMenu.threeRows(26,bag,sink));
                    bag.setItem(4,sink.removeItem(0,1));
                    close(p);
                    t.assertTrue(tell(p,b,"预览").startsWith("已核对 1 道"),"Lost completed tin batch");
                }).thenWaitUntil(()->t.assertTrue(WitnessGT.idle(l,b,"机器",press),"Press busy"))
                .thenExecute(()->{
                    machine(p,press,15);
                    t.assertTrue(press.importItems.insertItem(0,bag.removeItem(1,27),false).isEmpty(),"Stacked input rejected");
                }).thenWaitUntil(()->t.assertTrue(press.exportItems.getStackInSlot(0).getCount()==3,"Waiting for three copper outputs"))
                .thenExecute(()->{
                    bag.setItem(3,press.exportItems.extractItem(0,64,false));
                    close(p);
                    String before=tell(p,b,"预览");
                    t.assertTrue(before.startsWith("已核对 4 道"),before);
                    String held=tell(p,b,"暂存");
                    t.assertTrue(held.startsWith("已暂存"),held);
                    var draft=h.getPersistentData().getCompound(ObservedLine.DRAFT).copy();
                    t.assertTrue(!draft.isEmpty() && draft.contains("Events"),"Missing lesson draft");
                    var copper=bag.removeItem(3,1);
                    t.assertTrue(!tell(p,b,"续学").startsWith("已续学"),"Missing matter was accepted");
                    bag.getItem(3).grow(copper.getCount());
                    var oldMark=b.workOrder.getCompound("机器").copy();
                    b.workOrder.remove("机器");
                    t.assertTrue(!tell(p,b,"续学").startsWith("已续学"),"Revoked station accepted");
                    b.workOrder.put("机器",oldMark);
                    var tampered=draft.copy();
                    tampered.putUUID("Teacher",UUID.randomUUID());
                    h.getPersistentData().put(ObservedLine.DRAFT,tampered);
                    t.assertTrue(!tell(p,b,"续学").startsWith("已续学"),"Wrong teacher accepted");
                    h.getPersistentData().put(ObservedLine.DRAFT,draft);
                    String resumption=tell(p,b,"续学");
                    t.assertTrue(resumption.contains("已续学") && resumption.contains("核对 4 道")
                            && !h.getPersistentData().contains(ObservedLine.DRAFT),resumption);
                    System.out.println("TEACH200_DRAFT verified=4 missing=true revoked=true foreign=true");
                    machine(p,mill,16);
                    t.assertTrue(mill.importItems.insertItem(0,bag.removeItem(3,3),false).isEmpty()
                            && mill.importItems.insertItem(1,bag.removeItem(4,1),false).isEmpty(),"Alloy inputs rejected");
                }).thenWaitUntil(()->t.assertTrue(mill.exportItems.getStackInSlot(0).getCount()==4,"Waiting for alloy"))
                .thenExecute(()->{
                    bag.setItem(5,mill.exportItems.extractItem(0,64,false));
                    close(p);
                    open(p,ChestMenu.threeRows(17,bag,sink));
                    sink.setItem(0,bag.removeItem(5,3));
                    close(p);
                    String shortfall=tell(p,b,"确认");
                    t.assertTrue(shortfall.contains("还差 1 个") && !h.getPersistentData().contains(ObservedLine.KEY),shortfall);
                    open(p,ChestMenu.threeRows(18,bag,sink));
                    sink.setItem(1,bag.removeItem(5,1));
                    close(p);
                    String answer=tell(p,b,"确认");
                    t.assertTrue(answer.startsWith("已学会") && answer.contains("连做 3 批")
                            && answer.contains("续看 2 次") && answer.contains("分 2 次交付"),answer);
                    t.assertTrue(answer.contains("同箱换料 1 次") && answer.contains("纠正误放 1 次")
                            && stock.removeItem(2,1).is(net.minecraft.world.item.Items.FLINT),answer);
                    System.out.println("TEACH190_UNDO wrongSink=true foreignRejected=true swap=true");
                    t.assertTrue(stock.isEmpty() && sink.getItem(0).getCount()==3 && sink.getItem(1).getCount()==1
                            && sink.getItem(0).is(sample.getItem()) && sink.getItem(1).is(sample.getItem())
                            && p.getMainHandItem().getCount()==1 && WitnessGT.empty(press) && WitnessGT.empty(mill),"Stock mismatch");
                    for (int i=1;i<=5;i++) t.assertTrue(bag.getItem(i).isEmpty(),"Surplus "+i);
                    transfer(t,at,h,b);
                    p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,item("gtceu:tin_ingot",1));
                    stock.setItem(0,item("gtceu:tin_nugget",9));
                    String second=tell(p,b,"观察");
                    t.assertTrue(second.startsWith("从登记"),second);
                    open(p,ChestMenu.threeRows(30,bag,stock));
                    bag.setItem(2,stock.removeItem(0,9));
                    close(p);
                    machine(p,press,31);
                    t.assertTrue(press.importItems.insertItem(0,bag.removeItem(2,9),false).isEmpty(),"Second tin rejected");
                }).thenWaitUntil(()->t.assertTrue(press.exportItems.getStackInSlot(0).getCount()==1,"Second lesson pending"))
                .thenExecute(()->{
                    bag.setItem(2,press.exportItems.extractItem(0,64,false));
                    close(p);
                    open(p,ChestMenu.threeRows(32,bag,sink));
                    sink.setItem(2,bag.removeItem(2,1));
                    close(p);
                    var answer=tell(p,b,"确认");
                    t.assertTrue(answer.startsWith("已学会") && h.getPersistentData().getList(ObservedLine.KEY,10).size()==2,answer);
                }).thenWaitUntil(()->t.assertTrue(WitnessGT.idle(l,b,"机器",press) && WitnessGT.idle(l,b,"机器2",mill),"Waiting for idle machines"))
                .thenExecute(()->{
                    press.energyContainer.setEnergyStored(press.energyContainer.getEnergyCapacity());
                    mill.energyContainer.setEnergyStored(mill.energyContainer.getEnergyCapacity());
                    p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,sample.copy());
                    stock.setItem(0,item("gtceu:copper_nugget",36));
                    stock.setItem(1,item("gtceu:tin_nugget",9));
                    stock.setItem(2,item("minecraft:copper_ingot",2));
                    stock.setItem(3,sink.removeItem(2,1));
                    var report=FieldTeaching.command(p,b,new String[]{"教学","推演","7"});
                    t.assertTrue(report.contains("依据 2 次示范") && report.contains("合计 7 批") && report.contains("余 1")
                            && !report.contains("待补") && stock.getItem(0).getCount()==36 && stock.getItem(3).getCount()==1,report);
                    verifyReceipts(t,h,b);
                    p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,item("gtceu:lead_ingot",1));
                    var variant=FieldTeaching.command(p,b,new String[]{"教学","推演","3"});
                    t.assertTrue(variant.contains("类推 换机 机器3 3 批") && variant.contains("lead_nugget=27"),variant);
                    var spare=b.workOrder.getCompound("机器3");
                    spare.putUUID("Issuer",UUID.randomUUID());
                    t.assertTrue(!tell(p,b,"推演").startsWith("推演 "),"Revoked alternative suggested");
                    spare.putUUID("Issuer",b.commander);
                    t.assertTrue(!FieldTeaching.command(p,b,new String[]{"教学","推演","0"}).startsWith("推演 "),"Zero demand accepted");
                    System.out.println("TEACH203_COMPOSE "+report);
                    System.out.println("TEACH204_TRANSFER "+variant);
                    h.discard();
                    release.run();
                }).thenSucceed();
    }

    // Verify the continuation score separately from the physical collection
    // hooks. Convert actual second-lesson input and yield to the loader's keys.
    private static void verifyReceipts(GameTestHelper t,HandEntity h,BandData.Band b) {
        var l=t.getLevel();
        var courses=h.getPersistentData().getList(ObservedLine.KEY,10);
        var join=courses.getCompound(0).getList("Operations",10).getCompound(4);
        var tin=courses.getCompound(1).getList("Operations",10).getCompound(0);
        var planned=new net.minecraft.nbt.CompoundTag();
        var debit=new net.minecraft.nbt.CompoundTag();
        var key=WitnessGT.material(l,item("gtceu:tin_ingot",1));
        debit.putInt(key,1);
        debit.putInt(WitnessGT.material(l,item("minecraft:copper_ingot",1)),3);
        planned.put("Debit",debit);
        var job=new net.minecraft.nbt.CompoundTag();
        var receipt=tin.copy();
        var input=new net.minecraft.nbt.CompoundTag();
        input.putInt(WitnessGT.material(l,item("gtceu:tin_nugget",1)),9);
        receipt.put("Debit",input);
        receipt.putString("Made",key);
        receipt.putUUID("Ticket",UUID.randomUUID());
        receipt.putInt("Actual",1);
        receipt.putLong("Start",l.getGameTime()-1);
        t.assertTrue(SignedHistory.record(job,receipt,l.getGameTime()),"Missing test receipt");
        var history=job.getList(SignedHistory.JOURNAL,10);
        String recipe=join.getString("Recipe");
        t.assertTrue(LessonPlan.continuation(l,b,h,"机器2",recipe,history,planned,false)<0,"Independent steps not connected");
        debit.putInt(key,2);
        t.assertTrue(LessonPlan.continuation(l,b,h,"机器2",recipe,history,planned,false)==0,"Changed ratio accepted");
        debit.putInt(key,1);
        var spent=planned.copy();
        spent.putLong("Start",l.getGameTime());
        spent.putUUID("Ticket",UUID.randomUUID());
        spent.putInt("Actual",4);
        spent.putString("Made",WitnessGT.material(l,item("gtceu:bronze_ingot",1)));
        t.assertTrue(SignedHistory.record(job,spent,l.getGameTime())
                && LessonPlan.continuation(l,b,h,"机器2",recipe,history,planned,false)==0,"Spent stock credited twice");
    }

    private static void transfer(GameTestHelper t,BlockPos at,HandEntity h,BandData.Band b) {
        var l=t.getLevel();
        var course=h.getPersistentData().getList(ObservedLine.KEY,10).getCompound(0);
        var steps=course.getList("Operations",10);
        t.assertTrue(steps.size()==5 && NpcRehearsal.balanced(course.copy()) && course.getInt("Count")==4,"Incomplete trace");
        l.setBlockAndUpdate(at.north(),press(2));
        var spare=(SimpleTieredMachine)MetaMachine.getMachine(l,at.north());
        CrewOrders.bind(b.workOrder,"机器3",l,at.north(),Direction.UP);
        var mark=b.workOrder.getCompound("机器3");
        mark.putUUID("Issuer",b.commander);
        spare.energyContainer.setEnergyStored(spare.energyContainer.getEnergyCapacity());
        String variant=WitnessGT.producing(l,b,"机器3","gtceu:lead_ingot").stream()
                .filter(id->WitnessGT.matches(l,b,"机器3",id,Map.of("gtceu:lead_nugget",9),"gtceu:lead_ingot",1))
                .findFirst().orElse("");
        t.assertTrue(!variant.isEmpty() && ObservedLine.preference(h,b,"机器3",variant)<0,"No live lead transfer");
        spare.energyContainer.setEnergyStored(1);
        t.assertTrue(ObservedLine.preference(h,b,"机器3",variant)==0,"Insufficient EU");
        spare.energyContainer.setEnergyStored(spare.energyContainer.getEnergyCapacity());
        mark.putUUID("Issuer",UUID.randomUUID());
        t.assertTrue(ObservedLine.preference(h,b,"机器3",variant)==0,"Foreign site");
        mark.putUUID("Issuer",b.commander);
        var join=steps.getCompound(4);
        String recipe=join.getString("Recipe");
        join.putString("Recipe","bandfolk:absent_method");
        t.assertTrue(ObservedLine.preference(h,b,"机器3",variant)==0,"Missing live upstream evidence ignored");
        join.putString("Recipe",recipe);
        t.assertTrue(ObservedLine.preference(h,b,"机器3",variant)<0
                && ObservedLine.preference(h,b,"机器2","bandfolk:absent_method")==0,"Invalid recovery");

        // Test just the two-parent predicate against installed conversions.
        // This proposed combination is never installed, taught or executed.
        var lead=WitnessGT.form(item("gtceu:lead_ingot",1),3);
        var zinc=WitnessGT.form(item("gtceu:zinc_ingot",1),1);
        var goal=WitnessGT.form(item("gtceu:brass_ingot",1),4);
        t.assertTrue(lead!=null && zinc!=null && goal!=null,"Missing material roles");
        var branches=new ObservedLine.Pattern(List.of(lead,zinc),goal,List.of("gtceu:lead_ingot","gtceu:zinc_ingot"));
        t.assertTrue(branches.fromBranches(l,b,course,join),"Live parent conversions not recognised");
        var fixed=WitnessGT.form(item("minecraft:iron_ingot",1),1);
        var mixed=join.copy();
        mixed.getCompound("Debit").putInt("minecraft:iron_ingot",1);
        var three=new ObservedLine.Pattern(List.of(zinc,fixed,lead),goal,
                List.of("gtceu:zinc_ingot","minecraft:iron_ingot","gtceu:lead_ingot"));
        t.assertTrue(fixed!=null && three.roles(mixed).size()==2 && three.fromBranches(l,b,course,mixed),
                "A fixed contributor obscured two real parent conversions");
        mixed.getCompound("Debit").putInt("minecraft:iron_ingot",2);
        t.assertTrue(three.roles(mixed).isEmpty(),"A changed fixed ratio was generalized");
        var ambiguous=join.copy();
        for (var id:ambiguous.getCompound("Debit").getAllKeys()) ambiguous.getCompound("Debit").putInt(id,1);
        var equal=new ObservedLine.Pattern(List.of(new ObservedLine.Form(lead.prefix(),lead.material(),1),zinc),
                goal,branches.itemIds());
        t.assertTrue(equal.roles(ambiguous).isEmpty(),"Equal ratios were silently assigned to arbitrary branches");
        ObservedLine.result(h,b,"机器",variant,false);
        t.assertTrue(!branches.fromBranches(l,b,course,join)
                && ObservedLine.preference(h,b,"机器3",variant)<0,"Parent failure ignored or misattributed");
        System.out.println("RESUME180 steps=5 queued=3 resumed=2 delivered=3+1 parents=2 variant="+variant
                +" missing=blocked lowPower=blocked revoke=blocked");
    }
}
