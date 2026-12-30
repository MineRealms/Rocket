package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.common.block.FluidPipeBlock;
import com.gregtechceu.gtceu.common.blockentity.CableBlockEntity;
import com.gregtechceu.gtceu.common.blockentity.FluidPipeBlockEntity;
import com.gregtechceu.gtceu.common.machine.electric.TransformerMachine;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/** Real GT fixtures shared between loaders. The test rig alone operates the
 * valve, switch and supply. No callback in FactoryPower has write access. */
final class Factory210Checks {
    static void run(GameTestHelper t,BlockState mill,BlockState transformer,BlockState source,BlockState press,BlockState alloy) {
        var level=t.getLevel();
        var at=t.absolutePos(new BlockPos(5,1,3)).atY(290);
        var cable=at.west();
        var step=at.west(2);
        var gen=at.west(3);
        var valve=gen.above(2);
        var owner=UUID.randomUUID();
        try {
            level.setBlockAndUpdate(at,mill);
            level.setBlockAndUpdate(step,transformer);
            level.setBlockAndUpdate(gen,source);
            var machine=(SimpleTieredMachine)MetaMachine.getMachine(level,at);
            var tx=(TransformerMachine)MetaMachine.getMachine(level,step);
            var generator=(SimpleGeneratorMachine)MetaMachine.getMachine(level,gen);
            machine.setFrontFacing(Direction.NORTH);
            tx.setFrontFacing(Direction.WEST);
            generator.setFrontFacing(Direction.EAST);
            level.setBlockAndUpdate(cable,BuiltInRegistries.BLOCK.get(ResourceLocation.parse("gtceu:tin_hex_cable")).defaultBlockState());
            var wire=(CableBlockEntity)level.getBlockEntity(cable);
            wire.setConnection(Direction.EAST,true,false);
            wire.setConnection(Direction.WEST,true,false);
            var pipe=BuiltInRegistries.BLOCK.stream().filter(b->b instanceof FluidPipeBlock).findFirst().orElseThrow();
            for (var p:List.of(gen.above(),valve)) {
                level.setBlockAndUpdate(p,pipe.defaultBlockState());
                var tube=(FluidPipeBlockEntity)level.getBlockEntity(p);
                tube.setConnection(Direction.DOWN,true,false);
                if (!p.equals(valve)) tube.setConnection(Direction.UP,true,false);
            }
            var end=(FluidPipeBlockEntity)level.getBlockEntity(valve);
            end.setBlocked(Direction.DOWN,true);
            var reading=new FactoryPower(level,machine,owner,p->true);
            String text=reading.apply(16);
            t.assertTrue(text.contains("电缆") && text.contains("变压器") && text.contains("发电机")
                    && text.contains("燃料仓空") && text.contains("流体管封闭 "+valve.toShortString())
                    && end.isBlocked(Direction.DOWN) && generator.energyContainer.getEnergyStored()==0,text);
            String limited=new FactoryPower(level,machine,owner,p->!p.equals(step)).apply(16);
            t.assertTrue(limited.contains("未核实") && !limited.contains(gen.toShortString()) && !limited.contains("燃料仓空"),limited);
            generator.setOwnerUUID(UUID.randomUUID());
            String hidden=new FactoryPower(level,machine,owner,p->true).apply(16);
            t.assertTrue(hidden.contains("未核实") && !hidden.contains(gen.toShortString()) && !hidden.contains("流体管封闭"),hidden);
            generator.setOwnerUUID(owner);
            end.setBlocked(Direction.DOWN,false);
            tx.setWorkingEnabled(false);
            String stopped=new FactoryPower(level,machine,owner,p->true).apply(16);
            t.assertTrue(stopped.contains("停用") && !stopped.contains("燃料仓空") && !tx.isWorkingEnabled(),stopped);
            tx.setWorkingEnabled(true);
            generator.energyContainer.setEnergyStored(256);
            String fresh=new FactoryPower(level,machine,owner,p->true).apply(16);
            t.assertTrue(fresh.contains("有储能") && !fresh.contains("燃料仓空") && machine.energyContainer.getEnergyStored()==0
                    && generator.energyContainer.getEnergyStored()==256 && reading.apply(16).equals(text),fresh);
            level.setBlockAndUpdate(at,alloy);
            var side=cable.south();
            level.setBlockAndUpdate(side,press);
            wire.setConnection(Direction.SOUTH,true,false);
            wire.setConnection(Direction.EAST,true,false);
            generator.energyContainer.setEnergyStored(0);
            end.setBlocked(Direction.DOWN,true);
            shared(t,owner,at,side,gen,end);
            commonStop(t,owner,at,side,tx);
            balances(t,(SimpleTieredMachine)MetaMachine.getMachine(level,at));
            evidence(t,at);
            arrivals(t,at);
            com.mojang.logging.LogUtils.getLogger().info("BAND210_POWER_OK before={} after={}",text,fresh);
        } finally {
            for (var p:List.of(valve,gen.above(),gen,step,cable.south(),cable,at)) level.removeBlock(p,false);
        }
        t.succeed();
    }

    static void decisions(GameTestHelper t) {
        var job=new CompoundTag();
        job.putUUID("Id",UUID.randomUUID());
        job.putBoolean("Active",true);
        var copper=new ItemStack(Items.COPPER_INGOT,3);
        var iron=new ItemStack(Items.IRON_INGOT);
        var target=new ItemStack(Items.BUCKET);
        var recipe=new FactoryTrace.Rule("fixture",1,70,16,16,List.of(
                new FactoryTrace.Input(3,new ItemStack[]{copper},s->s.is(Items.COPPER_INGOT)),
                new FactoryTrace.Input(1,new ItemStack[]{iron},s->s.is(Items.IRON_INGOT))),List.of());
        var stock=List.of(new FactoryTrace.Stock(copper,3),new FactoryTrace.Stock(iron,1));
        var faults=new LinkedHashMap<String,String>();
        faults.put("Switch","手动停机");
        faults.put("Power","缺电");
        var original=new FactoryTrace.Site("合金炉",recipe,faults,null,s->true);
        var spare=new FactoryTrace.Site("备用炉",recipe,Map.of("Busy","占用中","Input","仓口失效","Output","堵塞"));
        var survey=new FactoryTrace(stock,s->List.of(original,spare));
        survey.diagnose(job,target,1,1,1,"");
        var action=job.getCompound("FactoryTrace").getCompound("Response");
        t.assertTrue(action.getInt("Checks")==2 && action.getLong("EU")==1120
                && action.getString("Summary").contains("备线") && !job.contains("Lot"),"Unpriced repairs "+action);
        var saved=job.copy();
        faults.clear();
        faults.put("Busy","原批未收");
        survey.diagnose(saved,target,1,1,45,"");
        var trace=saved.getCompound("FactoryTrace");
        t.assertTrue(trace.getCompound("Response").getInt("Waiting")==1
                && trace.getCompound("Response").getString("Summary").contains("现场变化")
                && trace.getString("Findings").contains("已排除") && !trace.contains("Verified"),"Stale diagnosis "+trace);
        survey.diagnose(saved,target,1,1,60,"仓库未加载");
        t.assertTrue(trace.getCompound("Response").getString("Choice").equals("停单复核")
                && !trace.contains("Fallback") && copper.getCount()==3 && iron.getCount()==1,"Unverified transfer");
        var supply=new FactoryPower.Supply(BlockPos.ZERO,32);
        var separate=new FactoryPower.Supply(BlockPos.ZERO.above(),32);
        t.assertTrue(FactoryDispatch.defer(supply,supply,24,16,64,70) && !FactoryDispatch.defer(supply,supply,16,16,64,70)
                && !FactoryDispatch.defer(supply,separate,24,16,64,70) && !FactoryDispatch.defer(supply,null,24,16,64,70)
                && !FactoryDispatch.defer(supply,supply,24,16,1120,70),"Incorrect power priority");
        var lot=new CompoundTag();
        lot.putInt("Debited",4);
        var rows=new net.minecraft.nbt.ListTag();
        for (int qty:List.of(3,1)) {
            var row=new CompoundTag();
            row.putInt("Qty",qty);
            rows.add(row);
        }
        lot.put("Rows",rows);
        lot.putInt("Roll",1000);
        var blend=new net.minecraft.nbt.ListTag();
        for (int amount:List.of(100,900)) {
            var row=new CompoundTag();
            row.putInt("Before",amount);
            blend.add(row);
        }
        lot.put("Blend",blend);
        var tag=new CompoundTag();
        FactoryReconcile.sign(lot,tag);
        t.assertTrue(FactoryReconcile.paid(lot.copy(),tag.copy()),"Clean bill rejected");
        var wrong=lot.copy();
        wrong.getList("Rows",10).getCompound(0).putInt("Qty",1);
        wrong.getList("Rows",10).getCompound(1).putInt("Qty",3);
        blend.getCompound(0).putInt("Before",900);
        blend.getCompound(1).putInt("Before",100);
        t.assertTrue(!FactoryReconcile.paid(wrong,tag) && !FactoryReconcile.paid(lot,tag),"Equal totals masked swapped input");
        com.mojang.logging.LogUtils.getLogger().info("BAND248_DECISIONS_OK faults=2 wait=1 unseen=hold grid=32 mixedSwaps=locked");
        t.succeed();
    }

    private static void shared(GameTestHelper t,UUID owner,BlockPos alloy,BlockPos press,BlockPos gen,FluidPipeBlockEntity valve) {
        var level=t.getLevel();
        var a=(SimpleTieredMachine)MetaMachine.getMachine(level,alloy);
        var b=(SimpleTieredMachine)MetaMachine.getMachine(level,press);
        a.setFrontFacing(Direction.NORTH);
        b.setFrontFacing(Direction.EAST);
        a.getRecipeLogic().setWorkingEnabled(false);
        var fuel=new ItemStack(BuiltInRegistries.FLUID.get(ResourceLocation.parse("gtceu:diesel")).getBucket());
        var copper=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_nugget")),27);
        var tin=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:tin_ingot")));
        var bronze=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:bronze_ingot")));
        var job=new CompoundTag();
        job.putUUID("Id",UUID.randomUUID());
        job.putBoolean("Active",true);
        var generator=(SimpleGeneratorMachine)MetaMachine.getMachine(level,gen);
        for (int i=0;i<5;i++) {
            if (i==4) generator.energyContainer.setEnergyStored(256);
            boolean visible=i!=2;
            var stations=List.of(a,b).stream().map(m->new FactoryGuide.Station<>(m.getRecipeType(),
                    "机器 "+m.getPos().toShortString(),32L,0L,0L,ItemStack.EMPTY,
                    m.getRecipeLogic().isWorkingEnabled()?Map.<String,String>of():Map.of("Switch","工作开关已关闭"),
                    new FactoryPower(level,m,owner,p->visible || !p.equals(gen)),s->true)).toList();
            var stock=new ArrayList<>(List.of(new FactoryTrace.Stock(copper,27,"仓库"),new FactoryTrace.Stock(tin,1,"仓库")));
            if (i>0) stock.add(new FactoryTrace.Stock(fuel,1,"仓库2"));
            new FactoryTrace(stock,FactoryAdvice.guide(level,stations)).diagnose(job,bronze,4,4,i>=3?1400+20*i:20*i,"");
            var trace=job.getCompound("FactoryTrace");
            var msg=trace.getString("Findings");
            t.assertTrue(!trace.contains("Verified") && trace.getCompound("Causes").getBoolean("Power"),trace.toString());
            var common=trace.getCompound("Cascade");
            if (i==0) {
                t.assertTrue(common.getLong("Source")==gen.asLong() && common.getBoolean("Empty")
                                && common.getLong("A")!=common.getLong("B") && msg.contains("共因候选"),
                        "Did not separate shared outage from disabled switch");
                String recipe=trace.getCompound("Low").getString("机器 "+alloy.toShortString());
                var weak=job.copy();
                weak.getCompound("FactoryTrace").remove("Cascade");
                t.assertTrue(FactoryTrace.outageRisk(job,"机器",alloy,recipe,1,16,0,16,100)
                                >FactoryTrace.outageRisk(weak,"机器",alloy,recipe,1,16,0,16,100)
                                && FactoryTrace.outageRisk(job,"机器",alloy,recipe,1,16,32,16,100)==0,
                        "Shared supply did not affect ranking or survived fresh inflow");
                t.assertTrue(msg.contains("同一发电机 "+gen.toShortString()) && msg.contains("供液管封闭")
                        && msg.contains("未见满足") && msg.contains("工作开关已关闭"),trace.toString());
                valve.setBlocked(Direction.DOWN,false);
                a.getRecipeLogic().setWorkingEnabled(true);
                job=job.copy();
            } else if (i==1) {
                t.assertTrue(msg.contains("逐项复测已排除") && msg.contains("供液管封闭") && msg.contains("工作开关已关闭")
                        && msg.contains("有匹配燃料 仓库2") && msg.contains("燃料仓空") && !msg.contains("未见满足"),msg);
            } else if (i==2) {
                t.assertTrue(!msg.contains(gen.toShortString()) && !msg.contains("逐项复测已排除") && !msg.contains("燃料仓空"),msg);
                t.assertTrue(common.isEmpty(),"Retained inaccessible common source");
            } else if (i==3) t.assertTrue(!msg.contains("逐项复测已排除") && msg.contains("有匹配燃料"),msg);
            else t.assertTrue(common.isEmpty() && msg.contains("仅接线相同") && !msg.contains("共因候选")
                    && generator.energyContainer.getEnergyStored()==256,"Buffered source falsely blamed for two empty machines");
        }
        t.assertTrue(fuel.getCount()==1 && copper.getCount()==27 && a.energyContainer.getEnergyStored()==0
                && b.energyContainer.getEnergyStored()==0 && !valve.isBlocked(Direction.DOWN),"Survey changed conditions");
        com.mojang.logging.LogUtils.getLogger().info("BAND221_CAUSE_OK oneRoot=1 affected=2 hidden=unknown buffered=unknown");
        com.mojang.logging.LogUtils.getLogger().info("BAND211_SHARED_OK consumers=2 source={} valve=clear tank=empty diesel=1",gen);
    }

    private static void commonStop(GameTestHelper t,UUID owner,BlockPos a,BlockPos b,TransformerMachine tx) {
        var trace=new CompoundTag();
        String id="Transformer/"+tx.getPos().asLong();
        tx.setWorkingEnabled(false);
        for (int pass=0;pass<3;pass++) {
            var evidence=new FactoryEvidence();
            for (var pos:List.of(a,b)) {
                var machine=(SimpleTieredMachine)MetaMachine.getMachine(t.getLevel(),pos);
                boolean hidden=pass==1 && pos.equals(b);
                var grid=new FactoryPower(t.getLevel(),machine,owner,p->!hidden || !p.equals(tx.getPos()));
                grid.apply(16);
                evidence.read(grid,16,List.of());
            }
            evidence.save(trace,100+pass);
            var stop=trace.getCompound("CommonStop");
            if (pass==0) {
                t.assertTrue(id.equals(stop.getString("Stop")) && stop.getLong("A")!=stop.getLong("B")
                        && trace.getString("Findings").contains("共因候选") && !trace.contains("Cascade"),
                        "Shared transformer not identified "+trace);
            } else {
                t.assertTrue(stop.isEmpty() && !trace.getString("Findings").contains("共因候选"),
                        "Unseen or restored transformer blamed "+trace);
            }
            if (pass==1) tx.setWorkingEnabled(true);
        }
        com.mojang.logging.LogUtils.getLogger().info("BAND232_CAUSE_OK transformer=1 affected=2 hidden=unknown repaired=true");
    }

    private static void balances(GameTestHelper t,SimpleTieredMachine machine) {
        var job=new CompoundTag();
        var lot=new CompoundTag();
        var receipt=new CompoundTag();
        var id=UUID.randomUUID();
        job.putUUID("Id",UUID.randomUUID());
        lot.putLong("At",machine.getPos().asLong());
        lot.putString("Recipe","test");
        lot.putLong("EU",16);
        var rows=new net.minecraft.nbt.ListTag();
        var row=new CompoundTag();
        row.putInt("Qty",1);
        rows.add(row);
        lot.put("Rows",rows);
        receipt.putUUID("Ticket",id);
        receipt.putBoolean("Done",true);
        FactoryReconcile.sign(lot,receipt);
        lot.putInt("Debited",1);
        FactoryTrace.running(job,lot,id,12,0,false,false,3,"");
        t.assertTrue(FactoryReconcile.inspect(job,lot,receipt,machine,true,true),"Clean batch rejected");
        var invalid=lot.copy();
        invalid.putInt("Debited",2);
        t.assertTrue(!FactoryReconcile.inspect(job.copy(),invalid,receipt,machine,true,true)
                && !FactoryReconcile.inspect(job,lot,receipt,machine,true,false)
                && !FactoryReconcile.inspect(job.copy(),lot,receipt,machine,true,true)
                && !job.getCompound("StalledLot").contains("Finished"),"Conflicting inputs or residual cleared");
        com.mojang.logging.LogUtils.getLogger().info("BAND234_BALANCE_OK inputs=1 conflict=true locked=true");
    }

    private static void arrivals(GameTestHelper t,BlockPos at) {
        var job=new CompoundTag();
        job.putUUID("Id",UUID.randomUUID());
        var run=new CompoundTag();
        run.putString("Recipe","press");
        run.putInt("Required",3);
        run.putInt("BaseTime",80);
        run.putLong("ExpectedEU",320);
        var carrier=UUID.randomUUID();
        var copper=new ItemStack(Items.COPPER_INGOT,3);
        t.assertTrue(!FactoryTransit.compare(job,run,carrier,at,copper,2,30,10)
                && !FactoryTransit.compare(job,run,carrier,at,copper,3,100,10)
                && FactoryTransit.compare(job,run,carrier,at,copper,3,30,10),"Did not compare amount or ETA");
        t.assertTrue(!FactoryTransit.compare(job.copy(),run,UUID.randomUUID(),at,copper,3,30,130)
                && copper.getCount()==3 && !job.contains("Lot"),"Transit deadline renewed or goods taken");
        run.putUUID("Ticket",UUID.randomUUID());
        t.assertTrue(!FactoryTransit.compare(job,run,carrier,at,copper,3,30,30),"Tried to replace a paid batch");
        var trace=new CompoundTag();
        trace.putUUID("Order",job.getUUID("Id"));
        job.put("FactoryTrace",trace);
        FactoryRecovery.low(trace,"机器 "+at.toShortString(),"press",20);
        FactoryRecovery.low(trace,"机器2 "+at.above().toShortString(),"alloy",20);
        run.putString("Key","机器");
        run.putLong("At",at.asLong());
        var ticket=run.getUUID("Ticket");
        FactoryTrace.resumed(job,run,22);
        FactoryTrace.armed(job,run,ticket);
        FactoryTrace.received(job,run,ticket,0,30);
        t.assertTrue(!trace.contains("Verified") && FactoryRecovery.recent(trace,"机器 "+at.toShortString(),"press",30),
                "No-yield receipt cleared an outage");
        FactoryTrace.received(job,run,ticket,1,32);
        t.assertTrue(FactoryTrace.outageRisk(job,"机器",at,"press",40,16,0,16,50)==0
                && FactoryTrace.outageRisk(job,"机器2",at.above(),"alloy",40,16,0,16,50)>0
                && FactoryTrace.report(job).contains("尚无匹配实收"),"An intermediate receipt cleared the entire line");
        com.mojang.logging.LogUtils.getLogger().info("BAND212_TRANSIT_OK shortWait=true lateWait=false confirmed=1 unresolved=1");
    }

    private static void evidence(GameTestHelper t,BlockPos at) {
        var stock=new ItemStack(Items.COPPER_INGOT,3);
        var target=new ItemStack(Items.BUCKET);
        var job=new CompoundTag();
        job.putUUID("Id",UUID.randomUUID());
        job.putBoolean("Active",true);
        int[] calls={0,0};
        var input=new FactoryTrace.Input(1,new ItemStack[]{stock},s->s.is(Items.COPPER_INGOT));
        var rule=new FactoryTrace.Rule("fixture",1,60,16,16,List.of(input),List.of());
        var site=new FactoryTrace.Site("机器 "+at.toShortString(),rule,Map.of("Power","不足"),v->{
            calls[1]++;
            return "实测";
        },s->{calls[0]++;s.shrink(1);return false;});
        var other=new FactoryTrace.Site("备机",rule,Map.of("Switch","已停机","Power","不足"),
                v->{throw new AssertionError("Walked a rejected candidate");},null);
        var survey=new FactoryTrace(List.of(new FactoryTrace.Stock(stock,3)),item->List.of(site,other));
        survey.diagnose(job,target,1,1,10,"");
        var trace=job.getCompound("FactoryTrace");
        t.assertTrue(calls[0]==1 && calls[1]==1 && stock.getCount()==3 && trace.getCompound("Causes").getBoolean("Filter")
                && trace.getString("Checks").contains("排除") && trace.getString("Checks").contains("账面缺料"),trace.toString());
        t.assertTrue(FactoryTrace.outageRisk(job,"机器",at,"fixture",15,16,0,16,60)>0
                && FactoryTrace.outageRisk(job,"机器",at,"fixture",15,16,32,16,60)==0
                && FactoryTrace.outageRisk(job,"机器",at,"fixture",615,16,0,16,60)==0,"Stale or unrelated outage");
        var lot=new CompoundTag();
        lot.putString("Recipe","fixture");
        lot.putString("Key","机器2");
        lot.putLong("At",at.east().asLong());
        var ticket=UUID.randomUUID();
        FactoryTrace.resumed(job,lot,20);
        FactoryTrace.armed(job,lot,ticket);
        FactoryTrace.received(job,lot,UUID.randomUUID(),1,21);
        t.assertTrue(trace.getString("PowerPlan").contains("换用") && !trace.contains("PowerReceived"),trace.toString());
        var restored=job.copy();
        FactoryTrace.received(restored,lot,ticket,1,24);
        t.assertTrue(restored.getCompound("FactoryTrace").getInt("PowerReceived")==1,restored.toString());
        t.assertTrue(FactoryTrace.outageRisk(restored,"机器",at,"fixture",25,16,0,16,60)>0,
                "Replacement machine falsely certified original controller");
        var back=lot.copy();
        back.putString("Key","机器");
        back.putLong("At",at.asLong());
        back.putLong("EU",16);
        back.putLong("StartEU",64);
        var next=UUID.randomUUID();
        FactoryTrace.armed(restored,back,next);
        FactoryTrace.received(restored,back,ticket,1,26);
        t.assertTrue(FactoryTrace.outageRisk(restored,"机器",at,"fixture",27,16,0,16,60)>0,
                "Old ticket certified a new repair");
        FactoryTrace.received(restored,back,next,1,28);
        t.assertTrue(FactoryTrace.outageRisk(restored,"机器",at,"fixture",29,16,0,16,60)==0
                && FactoryTrace.report(restored).contains("启动储能复测达标"),"Unverified same-site return");
        FactoryRecovery.low(restored.getCompound("FactoryTrace"),"机器 "+at.toShortString(),"fixture",30);
        t.assertTrue(FactoryTrace.outageRisk(restored,"机器",at,"fixture",31,16,0,16,60)>0,
                "Old recovery suppressed a new shortfall");
    }
}
