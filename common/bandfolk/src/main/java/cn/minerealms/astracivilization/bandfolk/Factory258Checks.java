package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.common.blockentity.CableBlockEntity;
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

/** Shared fixtures. Only the rig touches generator buffers, machines or
 * inventories. Wait for real GT recipe starts and two complete outputs. */
final class Factory258Checks {
    private Factory258Checks() {}

    static void load(GameTestHelper t,BlockState alloy,BlockState source) {
        var level=t.getLevel();
        var hub=t.absolutePos(new BlockPos(4,1,4)).atY(283);
        var owner=UUID.randomUUID();
        var mills=new ArrayList<SimpleTieredMachine>();
        var tin=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:tin_ingot"));
        var bronze=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:bronze_ingot"));
        for (var side:List.of(Direction.NORTH,Direction.SOUTH,Direction.UP)) {
            var at=hub.relative(side);
            level.setBlockAndUpdate(at,alloy);
            var m=(SimpleTieredMachine)MetaMachine.getMachine(level,at);
            m.setFrontFacing(Direction.WEST);
            mills.add(m);
            if (side==Direction.UP) continue;
            m.energyContainer.setEnergyStored(m.energyContainer.getEnergyCapacity());
            m.importItems.setStackInSlot(0,new ItemStack(Items.COPPER_INGOT,3));
            m.importItems.setStackInSlot(1,new ItemStack(tin));
        }
        var generators=new ArrayList<SimpleGeneratorMachine>();
        for (var side:List.of(Direction.EAST,Direction.WEST)) {
            var at=hub.relative(side);
            level.setBlockAndUpdate(at,source);
            var m=(SimpleGeneratorMachine)MetaMachine.getMachine(level,at);
            m.setFrontFacing(side.getOpposite());
            generators.add(m);
        }
        level.setBlockAndUpdate(hub,BuiltInRegistries.BLOCK.get(ResourceLocation.parse("gtceu:tin_hex_cable")).defaultBlockState());
        var cable=(CableBlockEntity)level.getBlockEntity(hub);
        for (var side:Direction.values()) if (side!=Direction.DOWN) cable.setConnection(side,true,false);
        boolean[] sampled={false};
        long[] feed={32_768};
        var newcomer=mills.get(2);
        t.onEachTick(()->{
            if (sampled[0]) {
                for (var gen:generators) if (feed[0]>0)
                    feed[0]-=gen.energyContainer.changeEnergy(Math.min(32,feed[0]));
                return;
            }
            if (!mills.get(0).getRecipeLogic().isWorking() || !mills.get(1).getRecipeLogic().isWorking()) return;
            var logic=mills.get(0).getRecipeLogic();
            if (logic.getProgress()<1) return;
            long demand=logic.getLastRecipe().getInputEUt().getTotalEU();
            int duration=logic.getDuration();
            newcomer.energyContainer.setEnergyStored(demand);
            var cold=new FactoryDispatch(level,owner,p->true);
            mills.forEach(cold::register);
            cold.register(mills.get(0));
            var alarm=cold.waitFor(newcomer,demand,duration);
            t.assertTrue(alarm.contains("共享供电端 2 处，2 条在制线") && alarm.contains("可用 "+demand+" EU")
                    && newcomer.importItems.isEmpty(),"Bad shared grid "+alarm+" "+new FactoryPower(level,newcomer,owner,p->true).apply(demand));
            var hidden=new FactoryDispatch(level,owner,p->!p.equals(hub.east()));
            mills.forEach(hidden::register);
            t.assertTrue(hidden.waitFor(newcomer,demand,duration).isEmpty(),"Guessed capacity through hidden feed");
            newcomer.energyContainer.setEnergyStored(newcomer.energyContainer.getEnergyCapacity());
            t.assertTrue(cold.waitFor(newcomer,demand,2).isEmpty()
                    && !cold.waitFor(newcomer,demand,2,newcomer.energyContainer.getEnergyStored()).isEmpty(),
                    "Ignored usable buffer or spent reserve");
            newcomer.energyContainer.setEnergyStored(0);
            for (var gen:generators) gen.energyContainer.setEnergyStored(gen.energyContainer.getEnergyCapacity());
            var live=new FactoryDispatch(level,owner,p->true);
            mills.forEach(live::register);
            var sources=new FactoryPower(level,newcomer,owner,p->true).sources();
            long available=sources.values().stream().mapToLong(Long::longValue).sum()-2*demand;
            t.assertTrue(sources.size()==2 && sources.values().stream().allMatch(v->v>0)
                    && (available<=0 || live.waitFor(newcomer,available,2).isEmpty())
                    && !live.waitFor(newcomer,Math.max(1,available+1),2).isEmpty()
                    && newcomer.energyContainer.getEnergyStored()==0,
                    "Missed alternate generator or changed storage "+sources);
            sampled[0]=true;
        });
        t.succeedWhen(()->{
            t.assertTrue(sampled[0] && newcomer.importItems.isEmpty() && newcomer.exportItems.isEmpty(),"No concurrent starts");
            for (var line:mills.subList(0,2)) {
                var lot=line.exportItems.getStackInSlot(0);
                t.assertTrue(line.importItems.isEmpty() && lot.is(bronze) && lot.getCount()==4,"Missing real bronze lot "+lot
                        +" progress="+line.getRecipeLogic().getProgress()+"/"+line.getRecipeLogic().getDuration()
                        +" EU="+line.energyContainer.getEnergyStored()+" supplied="+(32_768-feed[0]));
            }
            var idle=new FactoryDispatch(level,owner,p->true);
            mills.forEach(idle::register);
            t.assertTrue(idle.waitFor(newcomer,32,500).isEmpty(),"Phantom load after completion");
            for (var side:Direction.values()) if (side!=Direction.DOWN) level.removeBlock(hub.relative(side),false);
            level.removeBlock(hub,false);
            com.mojang.logging.LogUtils.getLogger().info("BAND258_GRID_OK sources=2 running=2 bronze=8 reserve=held hidden=unknown");
        });
    }

    static void branches(GameTestHelper t) {
        String world=t.getLevel().dimension().location().toString();
        var data=new CompoundTag();
        var a=BlockPos.ZERO;
        var b=a.east();
        var c=a.south();
        var ends=Set.of(a,b,c);
        FactoryExperiment.suspect(data,world,"Transformer/1",ends,1);
        FactoryExperiment.suspect(data,world,"Source/2",ends,1);
        var state=data.copy();
        t.assertTrue(!FactoryExperiment.needs(state,"other",b.asLong(),5)
                && !FactoryExperiment.needs(state,world,a.above().asLong(),5),"Leak to another line");
        for (var point:ends)
            FactoryExperiment.check(state,world,point.asLong(),10,id->id.startsWith("Source")
                    ?FactoryExperiment.UNKNOWN:point.equals(b)?FactoryExperiment.CLEAR:FactoryExperiment.POWERED);
        t.assertTrue(FactoryExperiment.attention(state,b.asLong(),10)==3
                && FactoryExperiment.describe(state).contains("入电 2/3")
                && FactoryExperiment.describe(state).contains("入电 0/3"),"A hidden source credited the wrong end");
        FactoryExperiment.check(state,world,b.asLong(),32,id->FactoryExperiment.POWERED);
        t.assertTrue(!FactoryExperiment.describe(state).contains("各端均见"),"Different ticks combined as one observation");
        for (var point:ends)
            FactoryExperiment.check(state,world,point.asLong(),55,id->FactoryExperiment.POWERED);
        t.assertTrue(!FactoryExperiment.needs(state,world,a.asLong(),80)
                && FactoryExperiment.describe(state).contains("待同票出料"),"All ends live did not retire prediction");
        t.assertTrue(!FactoryExperiment.needs(state,world,a.asLong(),700)
                && FactoryExperiment.describe(state).isEmpty(),"Stale predictions persisted");

        var groups=new CompoundTag();
        for (int i=0;i<4;i++) FactoryExperiment.suspect(groups,world,"Source/"+i,
                Set.of(a,b,c.east(i+2),c.south(i+1)),1);
        var seen=new java.util.HashSet<Long>();
        for (int i=0;i<4;i++) {
            int when=10+i*20;
            var window=FactoryExperiment.survey(groups,world,when);
            t.assertTrue(window.size()==4,"Cohort fragmented or exceeded budget");
            seen.addAll(window);
            if (i!=0) for (long p:window)
                FactoryExperiment.check(groups,world,p,when,id->p==b.asLong()?FactoryExperiment.CLEAR:FactoryExperiment.POWERED);
        }
        t.assertTrue(seen.size()==10,"An unloaded group starved another branch");
        for (int i=0;i<2;i++) {
            int when=100+i*20;
            for (long p:FactoryExperiment.survey(groups,world,when))
                FactoryExperiment.check(groups,world,p,when,id->p==b.asLong()?FactoryExperiment.CLEAR:FactoryExperiment.POWERED);
        }
        t.assertTrue(FactoryExperiment.attention(groups,b.asLong(),120)==4 && FactoryExperiment.describe(groups).contains("连续两轮"),
                "Persistent downstream split lost or credited without a second observation");
        var splitOrder=new CompoundTag();
        splitOrder.putUUID("Id",java.util.UUID.randomUUID());
        groups.putUUID("Order",splitOrder.getUUID("Id"));
        var outage=new CompoundTag();
        outage.putString("Wire "+b.toShortString(),"test_wire");
        groups.put("Outage",outage);
        groups.putLong("OutageAt",100);
        splitOrder.put("FactoryTrace",groups);
        t.assertTrue(FactoryTrace.outageRisk(splitOrder,"Wire",b,"test_wire",120,0,0,10,20)==180
                && FactoryTrace.outageRisk(splitOrder,"Wire",b,"test_wire",120,0,1,10,20)==0,
                "Persistent split not reflected in routing, or live power ignored");
        var dice=new java.util.Random(281);
        for (int round=0;round<100;round++) {
            var sim=new CompoundTag();
            var joint=a.offset(dice.nextInt(20),dice.nextInt(8),dice.nextInt(20));
            var attempts=new java.util.ArrayList<>(List.of("Source/1","Switch/2","Wire/3","Gate/4"));
            java.util.Collections.shuffle(attempts,dice);
            for (String id:attempts) {
                var load=switch(id) {
                    case "Source/1" -> Set.of(joint,joint.east(),joint.east(2));
                    case "Switch/2" -> Set.of(joint,joint.south());
                    default -> Set.of(joint.above(id.charAt(id.length()-1)-'0'),joint.below(id.charAt(id.length()-1)-'0'));
                };
                FactoryExperiment.suspect(sim,world,id,load,1);
            }
            long p=joint.asLong();
            var window=FactoryExperiment.survey(sim,world,2);
            t.assertTrue(window.size()==4 && window.contains(p),"Did not choose the discriminating shared load");
            boolean source=dice.nextBoolean();
            FactoryExperiment.check(sim,world,p,2,k->k.startsWith("Source")==source?0:1);
            var saved=sim.copy();
            t.assertTrue(FactoryExperiment.attention(saved,p,2)==5
                    && FactoryExperiment.nextProbe(saved,2).contains(source?"发电端":"线路"),"Incorrect causal contrast");
            FactoryExperiment.check(saved,world,p,2,k->k.startsWith("Source")==source?0:-1);
            t.assertTrue(FactoryExperiment.attention(saved,p,2)!=5 && FactoryExperiment.nextProbe(sim,22).isEmpty(),
                    "An unknown or expired observation still counted as evidence");
            t.assertTrue(!FactoryExperiment.survey(sim,world,22).contains(p),"Unseen loads starved");
        }
        System.out.println("CAUSE281 shuffled=100 contradictions=100 retractions=100");
        System.out.println("CAUSE271 endpoints=10 maxProbe=4 repeat=isolated");
        int[] stock={1,10},free={0,9};
        var quote=new FactoryOutlook.Quote(2,4,2,0,0,0);
        var join=new FactoryScenario(quote,1,64,20,stock,free);
        var fast=new FactoryScenario(quote,2,64,20,stock,free);
        var slow=new FactoryScenario(quote,3,64,100,stock,free);
        for (var lot:List.of(join,fast,slow)) lot.loan(0,1);
        join.include(slow);
        join.include(fast);
        t.assertTrue(join.missing(stock)==0 && join.blocked(stock,10).isEmpty()
                && join.missing(new int[]{0,10})==1 && join.missing(new int[]{1,9})==1,
                "Tool return must not produce or consume a spare "+join.describe(stock,20));
        int[] balance=stock.clone();
        join.accountFor(balance);
        t.assertTrue(balance[0]==1 && balance[1]==0 && join.criticalPath()==440,"Wrong loan or parallel depth");
        var a1=new ProcessPlanner.Option(new CompoundTag(),120,"quick",fast);
        var a2=new ProcessPlanner.Option(new CompoundTag(),2,"slow",slow);
        t.assertTrue(FactoryInquiry.first(a1,a2)==a2,"A costly short step took priority over the longer branch");
        a1.lot().putUUID("RestockRule",UUID.randomUUID());
        t.assertTrue(FactoryInquiry.first(a1,a2)==a1,"Lost asynchronous replenishment");
        System.out.println("BAND263_OK hypotheses=2 ends=3 stale=false branch=440 loans=1 consumed=10");
        t.succeed();
    }

    static void diagnosis(GameTestHelper t) {
        var history=new CompoundTag();
        var initial=new FactoryEvidence();
        initial.condition("Switch/A","开关关闭",true);
        initial.condition("Tank/B","燃料仓空",true);
        initial.save(history,1);
        var partial=new FactoryEvidence();
        partial.condition("Switch/A","",false);
        partial.save(history,21);
        t.assertTrue(history.getString("Findings").contains("已排除 开关关闭")
                && !history.getString("Findings").contains("燃料仓空")
                && history.getCompound("ObservedFaults").contains("Tank/B"),"Lost or exposed a hidden fault "+history);
        var restored=history.copy();
        var repeat=new FactoryEvidence();
        repeat.condition("Tank/B","",false);
        repeat.save(restored,41);
        t.assertTrue(restored.getString("Findings").contains("已排除 燃料仓空")
                && restored.getCompound("ObservedFaults").isEmpty(),"Skipped original unresolved condition");
        repeat.save(history,1202);
        t.assertTrue(!history.getString("Findings").contains("已排除"),"Expired evidence certified repair");

        var order=new CompoundTag();
        order.putUUID("Id",UUID.randomUUID());
        var seen=new ArrayList<Integer>();
        var chain=List.of(Items.BUCKET,Items.IRON_INGOT,Items.IRON_NUGGET,Items.COPPER_INGOT,Items.GOLD_INGOT,Items.GOLD_NUGGET);
        var trace=new FactoryTrace(List.of(new FactoryTrace.Stock(new ItemStack(chain.get(5)),1)),target->{
            int i=chain.indexOf(target.getItem());
            if (i<0 || i>=5) return List.of();
            var raw=new ItemStack(chain.get(i+1));
            var input=new FactoryTrace.Input(1,new ItemStack[]{raw},s->s.is(raw.getItem()));
            var recipe=new FactoryTrace.Rule("stage"+i,1,10,4,4,List.of(input),List.of());
            return List.of(new FactoryTrace.Site("工位"+i,recipe,Map.of("Power","缺电"),v->{seen.add(i);return "复查";},s->true));
        });
        trace.diagnose(order,new ItemStack(chain.get(0)),1,5,100,"");
        var record=order.getCompound("FactoryTrace");
        t.assertTrue(seen.equals(List.of(0,1,2,3)) && record.getString("InspectionOrder").contains("余 1 路"),"Walk limit "+seen);
        record.getCompound("WalkHistory").getCompound("工位0").putInt("Probes",80);
        seen.clear();
        trace.diagnose(order.copy(),new ItemStack(chain.get(0)),1,5,120,"");
        t.assertTrue(seen.equals(List.of(4,1,2,3)),"Unvisited and inexpensive tests not first "+seen);

        int[] stock={2};
        var one=new FactoryOutlook.Quote(1,100,1,0,0,0);
        var last=new FactoryScenario(one,1,100,10,stock,new int[]{1});
        var pre=new FactoryScenario(one,2,100,10,stock,new int[]{1});
        last.tank(4,0,false,300,200);
        pre.tank(4,0,false,300,200);
        last.include(pre);
        last.include(null); // An external delivery cannot authorise overspending another branch.
        var line=new FactoryPower.Supply(BlockPos.ZERO,32);
        t.assertTrue(FactoryDispatch.defer(line,line,24,16,559,70)
                && !FactoryDispatch.defer(line,line,24,16,560,70),"Failed exact shared deficit 8 EU/t × 70");
        t.assertTrue(last.blocked(stock,1).contains("余 1 批") && last.blocked(stock,2).contains("100 mB")
                && last.blocked(new int[]{1},2).contains("透支") && stock[0]==2,"Overcommitted intermediate "+last.describe(stock,1));
        com.mojang.logging.LogUtils.getLogger().info("BAND251_CHECKS_OK unseen=1 cleared=2 repriced={} budget=held",seen);
        t.succeed();
    }
}
