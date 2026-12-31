package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.common.util.FakePlayer;

/** GT-dependent checks stay out of the test holder on installations without GTCEu. */
final class LineDesignChecks {
    private LineDesignChecks() {}

    private static LineDesignGT.Design quote(GameTestHelper t, String args) {
        return LineDesignGT.design(t.getLevel(),ItemStack.EMPTY,("设计 " + args).split(" "));
    }

    static void limits(GameTestHelper t) {
        var unit = quote(t,"铜线 1 LV");
        var route = unit.route();
        t.assertTrue(route.input().is(Items.COPPER_INGOT) && route.circuit()==1 && route.eut()>0,
                "Expected registered ingot -> single wire circuit 1, got " + route);
        var recipe = t.getLevel().getRecipeManager().byKey(route.recipe()).map(net.minecraft.world.item.crafting.RecipeHolder::value).orElseThrow();
        t.assertTrue(recipe instanceof com.gregtechceu.gtceu.api.recipe.kind.GTRecipe gt
                && gt.duration==route.baseTicks() && gt.getInputEUt().getTotalEU()==route.eut(),"Wrong live recipe");
        long rate = route.capacity(1) + 1;
        var pair = quote(t,"铜线 " + rate + " LV");
        t.assertTrue(pair.problem().isEmpty() && pair.lanes()==2 && pair.route().capacity(2)>=rate,
                "Incorrect rounding " + pair);
        t.assertTrue(!quote(t,"铜线 " + rate + " LV 0").problem().isEmpty(),"Ignored machine cap");
        t.assertTrue(!quote(t,"铜线 " + rate + " LV 16 0").problem().isEmpty(),"Ignored power cap");
        var excessive = quote(t,"铜线 1000000 LV");
        t.assertTrue(!excessive.problem().isEmpty() && excessive.plan()==null,"Over-budget preview leaked");
        var plate = quote(t,"铜板 1 MV");
        var held = LineDesignGT.design(t.getLevel(),plate.target(),new String[]{"设计","手持","1","MV"});
        t.assertTrue(held.plan().equals(plate.plan()) && held.voltage()>unit.voltage(),"Held sample or tier failed");
        var fast = quote(t,"gtceu:copper_single_wire 1 HV");
        t.assertTrue(fast.route().ticks() < route.ticks() && fast.route().eut() > route.eut(),"GT OC was ignored");
        for (int n=1; n<=16; n++) {
            var group = FactoryLayout.parallel("test","lv",LinePlan.resolve("gtceu:lv_wiremill"),1,n,
                    LinePlan.resolve("gtceu:tin_hex_cable"));
            var cells = group.cells();
            t.assertTrue(cells.size()<=LinePlan.LIMIT && cells.stream().map(LinePlan.Cell::pos).distinct().count()==cells.size(),
                    "Invalid footprint for " + n);
            t.assertTrue(cells.stream().filter(c -> c.block()==Blocks.HOPPER).count()==n
                    && cells.stream().filter(c -> c.block()==Blocks.BARREL).count()==n,"Incorrect lane counts");
            var turned = LinePlan.read(group.save());
            for (int i=0; i<4; i++) turned = turned.transform(BlockPos.ZERO,Rotation.CLOCKWISE_90);
            t.assertTrue(group.equals(turned),"Changed geometry after reload and rotation");
            for (var machine : cells) if (machine.auto()) {
                t.assertTrue(cells.stream().anyMatch(c -> c.links(machine.front())
                        && c.pos().relative(machine.front()).equals(machine.pos())),"Disconnected lane " + n);
            }
        }
        com.mojang.logging.LogUtils.getLogger().info("BAND_DESIGN_OK recipe={} baseTicks={} lvEUt={} hvTicks={} hvEUt={} target={} lanes={}",
                route.recipe(),route.baseTicks(),route.eut(),fast.route().ticks(),fast.route().eut(),rate,pair.lanes());
        t.succeed();
    }

    static void build(GameTestHelper t) {
        var level=t.getLevel();
        var design=quote(t,"铜线 " + (quote(t,"铜线 1").route().capacity(1)+1));
        var base=t.absolutePos(new BlockPos(3,0,3)).atY(236);
        var chunks=new HashSet<ChunkPos>();
        for (var pos:BlockPos.betweenClosed(base.offset(-6,-1,-5),base.offset(7,-1,7))) {
            var chunk=new ChunkPos(pos);
            if (level.setChunkForced(chunk.x,chunk.z,true)) chunks.add(chunk);
            level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        }
        var data=BandData.get(level);
        var band=new BandData.Band(UUID.randomUUID());
        data.add(band);
        var player=new FakePlayer(level,new GameProfile(band.commander,"RatePlanner"));
        level.addNewPlayer(player);
        player.moveTo(base,180,90);
        var worker=CrewOrderTests.hand(level,band,base.west(2),BandData.Profession.HAULER);
        var depot=CrewOrderTests.box(level,band,LineOrders.BOX,base.west(3),ItemStack.EMPTY);
        var bill=LineOrders.bill(design.plan());
        int slot=0;
    for (var entry : bill.entrySet()) depot.setItem(slot++,new ItemStack(entry.getKey(),entry.getValue()));
        String command="设计 铜线 "+design.rate()+" LV";
        CrewOrders.command(player,command);
        t.assertTrue(band.commander.equals(LineOrders.resume(player)) && !band.workOrder.contains("Job"),"Preview missing or started job");
        CrewOrders.command(player,command+" 0");
        t.assertTrue(LineOrders.resume(player)==null && !band.workOrder.contains("Job"),"Stale draft after rejection");
        CrewOrders.command(player,command);
        CrewOrders.command(player,"旋转");
        player.moveTo(base.south(5),180,0);
        CrewOrders.command(player,"开工");
        var job=band.workOrder.getCompound("Job");
        t.assertTrue(job.getBoolean("Active"),"Command did not start construction");
        var plan=LinePlan.read(job.getCompound("Line"));
        t.assertTrue(plan.equals(design.plan().transform(base,Rotation.CLOCKWISE_90)),"Wrong rotated design");
        boolean[] started={false};
        t.onEachTick(()->{
            if (job.getBoolean("Active") || started[0]) return;
            t.assertTrue(depot.isEmpty() && worker.jobs.freight.isEmpty(),"Build did not spend real stock");
            for (var cell:plan.cells()) {
                t.assertTrue(LineGT.matches(level,cell),"Incorrect block or orientation");
                if (MetaMachine.getMachine(level,cell.pos()) instanceof SimpleTieredMachine mill)
                    mill.energyContainer.setEnergyStored(30000);
                if (cell.block()==Blocks.HOPPER)
                    ((Container)level.getBlockEntity(cell.pos())).setItem(0,design.route().input().copy());
            }
            started[0]=true;
        });
        t.succeedWhen(()->{
            t.assertTrue(started[0],"Design stalled " + CrewOrders.summary(band.workOrder));
            int outputs=0;
            for (var cell:plan.cells()) if (cell.block()==Blocks.BARREL) {
                var box=(Container)level.getBlockEntity(cell.pos());
                t.assertTrue(box.countItem(design.target().getItem())==design.route().output(),"Incorrect output at "+cell.pos());
                outputs++;
            }
            t.assertTrue(outputs==2,"Expected two producing lanes");
            com.mojang.logging.LogUtils.getLogger().info("BAND_DESIGN_BUILD_OK lanes={} recipe={}",outputs,design.route().recipe());
            data.removeHand(band,worker.getUUID());
            data.removeEmptyBand(band);
            worker.discard();
            level.removePlayerImmediately(player,Entity.RemovalReason.DISCARDED);
            for (var chunk:chunks) level.setChunkForced(chunk.x,chunk.z,false);
        });
    }
}
