package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.common.util.FakePlayer;

final class ChainDesignChecks {
    private static final String COMMAND="规划 铜线 16 粗铜 LV";
    private static ChainDesignGT.Design plan(GameTestHelper t,String args) {
        try { return ChainDesignGT.design(t.getLevel(),ItemStack.EMPTY,args.split(" ")); }
        catch (IllegalArgumentException e) {
            if (args.contains("青铜板")) {
                for (String material:List.of("粗铜","铜锭","锡锭","青铜锭","青铜板")) {
                    var stack=LineDesignGT.product(material,ItemStack.EMPTY);
                    for (var type:List.of(com.gregtechceu.gtceu.data.recipe.GTRecipeTypes.ALLOY_SMELTER_RECIPES,
                            com.gregtechceu.gtceu.data.recipe.GTRecipeTypes.COMPRESSOR_RECIPES,
                            com.gregtechceu.gtceu.data.recipe.GTRecipeTypes.BENDER_RECIPES)) {
                        for (var r:ProcessPlanner.candidates(t.getLevel(),type,stack)) {
                            var spec=LineDesignGT.inspect("diagnostic",r,stack,32,true);
                            com.mojang.logging.LogUtils.getLogger().info("CHAIN_CANDIDATE {} {} {}",material,r.id,spec);
                        }
                    }
                }
            }
            throw new IllegalArgumentException(args+" "+e.getMessage(),e);
        }
    }

    private static void shape(GameTestHelper t,LinePlan plan) {
        var cells=plan.cells();
        t.assertTrue(cells.stream().map(LinePlan.Cell::pos).distinct().count()==cells.size(),"Overlapping cells");
        var wires=new HashSet<BlockPos>();
        var queue=new ArrayDeque<BlockPos>();
        queue.add(cells.stream().filter(c->c.links()!=0).findFirst().orElseThrow().pos());
        while (!queue.isEmpty()) {
            var at=queue.removeFirst();
            if (!wires.add(at)) continue;
            var wire=cells.stream().filter(c->c.pos().equals(at)).findFirst().orElseThrow();
            for (var d:net.minecraft.core.Direction.values()) if (wire.links(d)) queue.add(at.relative(d));
        }
        for (var c:cells) {
            if (c.auto() || c.links()!=0) t.assertTrue(wires.contains(c.pos()),"Unpowered branch at "+c.pos());
            if (c.auto() || c.block()==Blocks.HOPPER) {
                var dest=c.pos().relative(c.auto()?c.out():c.front());
                t.assertTrue(cells.stream().anyMatch(d->d.pos().equals(dest) && (d.auto() || d.block()==Blocks.BARREL)),
                        "Broken handoff "+c.pos());
            }
        }
        var turn=LinePlan.read(plan.save());
        for (int i=0;i<4;i++) turn=turn.transform(BlockPos.ZERO,Rotation.CLOCKWISE_90);
        t.assertTrue(turn.equals(plan),"Plan changed during save or rotation");
    }

    static void stock(GameTestHelper t) {
        var raw=plan(t,COMMAND);
        t.assertTrue(raw.root().size()==2 && raw.root().recipe().machine().equals("wiremill")
                && raw.root().main().node().recipe().machine().equals("electric_furnace"),"No raw copper chain "+raw);
        var needs=new LinkedHashMap<Item,Long>();
        raw.root().needs(16,needs);
        t.assertTrue(needs.equals(Map.of(Items.RAW_COPPER,8L)),"Wrong ore bill "+needs);
        shape(t,raw.plan());
        var parallel=plan(t,"规划 铜线 100 粗铜 LV");
        t.assertTrue(parallel.lanes()>1 && parallel.lanes()*parallel.root().perMinute()>=100,"Undersized furnace bank");
        shape(t,parallel.plan());
        var ready=plan(t,"规划 铜线 16 粗铜+铜锭 LV");
        t.assertTrue(ready.root().size()==1 && ready.root().main().node().item().is(Items.COPPER_INGOT),"Missed shorter path");
        var alloy=plan(t,"规划 青铜板 1 铜锭+gtceu:tin_nugget LV");
        t.assertTrue(alloy.root().size()>=3 && alloy.root().uses(Items.COPPER_INGOT),"No alloy feed "+alloy);
        shape(t,alloy.plan());
        var dual=plan(t,"规划 青铜板 1 粗铜+gtceu:tin_nugget LV");
        t.assertTrue(dual.root().forks()==1 && dual.root().size()>=4,"Expected two processed branches "+dual);
        shape(t,dual.plan());
        t.assertTrue(plan(t,COMMAND+" 1").plan()==null && plan(t,COMMAND+" 8 0").plan()==null,"Budget ignored");
        boolean rejected=false;
        try { plan(t,"规划 铜线 16 minecraft:bread LV"); }
        catch (IllegalArgumentException expected) { rejected=true; }
        t.assertTrue(rejected,"Invented wire from food");
        com.mojang.logging.LogUtils.getLogger().info("BAND_CHAIN_PLAN_OK raw={} parallel={} fork={} need={}",
                raw.root().signature(),parallel.lanes(),dual.root().signature(),needs);
        t.succeed();
    }

    private static Item leaf(ChainDesignGT.Node branch) {
        while (!branch.raw()) branch=branch.main().node();
        return branch.item().getItem();
    }

    static void build(GameTestHelper t,boolean fork) {
        var level=t.getLevel();
        String command=fork?"规划 青铜板 1 粗铜+gtceu:tin_nugget LV":COMMAND;
        var design=plan(t,command);
        var needs=new LinkedHashMap<Item,Long>();
        design.root().needs(1,needs);
        var batch=design.root().recipe().output();
        var junction=design.root();
        while (fork && !junction.merge()) junction=junction.main().node();
        var left=leaf(junction);
        var right=fork?leaf(junction.extra().node()):left;
        var base=t.absolutePos(new BlockPos(2,0,2)).atY(220);
        var chunks=new HashSet<ChunkPos>();
        for(var pos:BlockPos.betweenClosed(base.offset(-5,-1,-4),base.offset(9,-1,5))) {
            var chunk=new ChunkPos(pos);
            if(level.setChunkForced(chunk.x,chunk.z,true)) chunks.add(chunk);
            level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        }
        var data=BandData.get(level);
        var band=new BandData.Band(UUID.randomUUID());
        data.add(band);
        var player=new FakePlayer(level,new GameProfile(band.commander,"ChainPlanner"));
        level.addNewPlayer(player);
        player.moveTo(base,180,90);
        var worker=CrewOrderTests.hand(level,band,base.west(2),BandData.Profession.TRADER);
        var depot=CrewOrderTests.box(level,band,LineOrders.BOX,base.west(3),ItemStack.EMPTY);
        int slot=0;
        for (var item:LineOrders.bill(design.plan()).entrySet())
            depot.setItem(slot++,new ItemStack(item.getKey(),item.getValue()));
        CrewOrders.command(player,command);
        t.assertTrue(band.commander.equals(LineOrders.resume(player)) && !band.workOrder.contains("Job"),"No preview");
        CrewOrders.command(player,command+" 1");
        t.assertTrue(LineOrders.resume(player)==null,"Old plan survived budget failure");
        CrewOrders.command(player,command);
        player.moveTo(base.south(3),180,0);
        CrewOrders.command(player,"开工");
        var job=band.workOrder.getCompound("Job");
        t.assertTrue(job.getBoolean("Active"),"Construction did not start");
        var plan=LinePlan.read(job.getCompound("Line"));
        t.assertTrue(plan.equals(design.plan().transform(base,Rotation.NONE)),"Wrong absolute plan");
        boolean[] started={false};
        t.onEachTick(()->{
            // Model a live LV supply for the full run. A single initial charge
            // can run out before the last furnace cycle and stall the merge.
            if (started[0]) {
                if (t.getTick()%10==0) for (var cell:plan.cells())
                    if (MetaMachine.getMachine(level,cell.pos()) instanceof SimpleTieredMachine mill)
                        mill.energyContainer.setEnergyStored(2048);
                return;
            }
            if (job.getBoolean("Active")) return;
            t.assertTrue(depot.isEmpty() && worker.jobs.freight.isEmpty(),"Resource conservation");
            for (var cell:plan.cells()) {
                t.assertTrue(LineGT.matches(level,cell),"Placement or orientation");
                if (MetaMachine.getMachine(level,cell.pos()) instanceof SimpleTieredMachine mill)
                    mill.energyContainer.setEnergyStored(2048);
                if (cell.block()==Blocks.HOPPER) {
                    var feed=fork && cell.front()==net.minecraft.core.Direction.WEST
                            ? right : left;
                    t.assertTrue(needs.containsKey(feed),"Unexpected hopper feed "+feed);
                    ((Container)level.getBlockEntity(cell.pos())).setItem(0,new ItemStack(feed,Math.toIntExact(needs.get(feed))));
                }
            }
            started[0]=true;
        });
        t.succeedWhen(()->{
            t.assertTrue(started[0],"Stalled "+CrewOrders.summary(band.workOrder));
            int bins=0;
            for (var cell:plan.cells()) if (cell.block()==Blocks.BARREL) {
                int count=((Container)level.getBlockEntity(cell.pos())).countItem(design.root().item().getItem());
                t.assertTrue(count==batch,"Expected "+batch+" from "+needs+", received "+count+" at "+cell.pos());
                bins++;
            }
            t.assertTrue(bins==design.lanes(),"Missing lane");
            com.mojang.logging.LogUtils.getLogger().info("BAND_CHAIN_BUILD_OK inputs={} lanes={} outputs={} product={} cells={}",
                    needs,bins,batch*bins,design.root().item().getItem(),plan.cells().size());
            data.removeHand(band,worker.getUUID());
            data.removeEmptyBand(band);
            worker.discard();
            level.removePlayerImmediately(player,Entity.RemovalReason.DISCARDED);
            for (var chunk:chunks) level.setChunkForced(chunk.x,chunk.z,false);
        });
    }
}
