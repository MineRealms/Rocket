package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.pipenet.IPipeNode;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraftforge.common.util.FakePlayer;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

final class LineChecks {
    static void technology(GameTestHelper t) {
        var level=t.getLevel();
        var base=t.absolutePos(new BlockPos(3,0,3)).atY(207);
        var forced=new HashSet<ChunkPos>();
        for (var p:BlockPos.betweenClosed(base.offset(-6,-1,-6),base.offset(10,-1,6))) {
            var chunk=new ChunkPos(p);
            if (level.setChunkForced(chunk.x,chunk.z,true)) forced.add(chunk);
            level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        }
        var data=BandData.get(level);
        var band=new BandData.Band(UUID.randomUUID());
        data.add(band);
        var issuer=new FakePlayer(level,new GameProfile(band.commander,"TechLead"));
        level.addNewPlayer(issuer);
        var worker=hand(level,band,base.west(2),BandData.Profession.TRADER);
        var store=base.offset(6,0,3);
        level.setBlockAndUpdate(store,Blocks.BARREL.defaultBlockState());
        var box=(Container)level.getBlockEntity(store);
        var plan=LinePlan.preset("元件技术线","mv").transform(base,Rotation.NONE);
        int slot=0;
        for(var row:LineOrders.bill(plan).entrySet()) box.setItem(slot++,new ItemStack(row.getKey(),row.getValue()));
        issuer.moveTo(store.above(),180,90);
        CrewOrders.command(issuer,"建材箱");
        t.assertTrue(store.equals(LineOrders.boxPos(level,band.workOrder)),"Site command failed");
        issuer.moveTo(base,180,90);
        CrewOrders.command(issuer,"预览 元件技术线 MV");
        t.assertTrue(!band.workOrder.contains("Job") && level.isEmptyBlock(base),"Preview mutated the world");
        CrewOrders.command(issuer,"开工");
        issuer.moveTo(base.south(4),180,0);
        var job=band.workOrder.getCompound("Job");
        t.assertTrue(job.getBoolean("Active"),"Build order not dispatched");
        boolean[] grouped={false,false};
        t.onEachTick(()->{
            var stack=worker.jobs.freight.getItem(0);
            if (stack.getCount()==5 && stack.is(plan.cells().get(5).block().asItem())) {
                if (!grouped[0]) {
                    var cargo=new CompoundTag();
                    worker.jobs.save(cargo);
                    worker.jobs.load(cargo);
                    t.assertTrue(worker.jobs.freight.getItem(0).getCount()==5,"Batch not preserved on reload");
                }
                grouped[0]=true;
            }
            if (job.getCompound("A").getString("Message").contains("无安全")) grouped[1]=true;
        });
        t.succeedWhen(()->{
            t.assertTrue(!job.getBoolean("Active"),CrewOrders.summary(band.workOrder)+" "+worker.blockPosition());
            t.assertTrue(grouped[0] && !grouped[1],"Cable pickup or false blockage "+Arrays.toString(grouped));
            t.assertTrue(box.isEmpty() && worker.jobs.freight.isEmpty() && job.getInt("Placed")==10,"Incomplete debit");
            for (var cell:plan.cells()) {
                t.assertTrue(LineGT.matches(level,cell),"Missing workstation "+cell.pos());
                for (var side:Direction.values()) if (cell.links(side))
                    t.assertTrue(((IPipeNode<?,?>)level.getBlockEntity(cell.pos())).isConnected(side),"Cable gap");
            }
            data.removeHand(band,worker.getUUID()); data.removeEmptyBand(band);
            worker.discard();
            level.removePlayerImmediately(issuer,Entity.RemovalReason.DISCARDED);
            for (var chunk:forced) level.setChunkForced(chunk.x,chunk.z,false);
        });
    }

    static void build(GameTestHelper t,boolean copy) {
        var level=t.getLevel();
        var base=t.absolutePos(new BlockPos(3,0,3)).atY(copy?222:214);
        var forced=new HashSet<ChunkPos>();
        for (var p:BlockPos.betweenClosed(base.offset(-7,-1,-7),base.offset(9,-1,8))) {
            var chunk=new ChunkPos(p);
            if (level.setChunkForced(chunk.x,chunk.z,true)) forced.add(chunk);
            level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        }
        var data=BandData.get(level);
        var band=new BandData.Band(UUID.randomUUID());
        data.add(band);
        var issuer=new FakePlayer(level,new GameProfile(band.commander,"Architect"));
        issuer.moveTo(base.south(4),180,0);
        level.addNewPlayer(issuer);
        var book=band.workOrder;
        var hand=hand(level,band,base.west(2),BandData.Profession.FARMHAND);
        var depot=box(level,band,LineOrders.BOX,base.west(3),ItemStack.EMPTY);
        for (String tier:List.of("lv","mv","hv")) for (String name:LinePlan.PRESETS)
            t.assertTrue(!LinePlan.preset(name,tier).cells().isEmpty(),"Missing "+name+" "+tier);
        var blueprint=LinePlan.preset("拉丝线","lv");
        if (copy) {
            var old=base.north(4);
            for (var cell:blueprint.transform(old,Rotation.NONE).cells()) {
                level.setBlockAndUpdate(cell.pos(),cell.state());
                LineGT.configure(level,band.commander,cell);
            }
            var cable=blueprint.transform(old,Rotation.NONE).cells().get(2);
            t.assertTrue(LineGT.connect(level,cable,Direction.SOUTH),"Source cable does not connect");
            var original=(SimpleTieredMachine) MetaMachine.getMachine(level,old.east());
            original.energyContainer.setEnergyStored(13000);
            ((Container)level.getBlockEntity(old.east(2))).setItem(0,new ItemStack(Items.DIAMOND,7));
            blueprint=LineGT.capture(level,band.commander,"样板",old.north(),old.east(2));
            t.assertTrue(!blueprint.save().toString().contains("diamond"),"Blueprint copied contents");
        }
        var plan=LinePlan.read(blueprint.save()).transform(base,copy?Rotation.CLOCKWISE_90:Rotation.NONE);
        var millPos=copy?base.south().west():base.east();
        var storage=copy?millPos.south():millPos.east();
        var cable=copy?millPos.east():millPos.north();
        var hopper=copy?millPos.north():base;
        var needs=LineOrders.bill(plan);
        int slot=0;
        for(var row:needs.entrySet()) depot.setItem(slot++,new ItemStack(row.getKey(),row.getValue()));
        var keep=new ItemStack(Blocks.HOPPER).save(new CompoundTag());
        keep.putString("Box",LineOrders.BOX);
        keep.putInt("Min",1);
        var limits=new CompoundTag();
        limits.put("S1",keep);
        book.put("Keep",limits);
        t.assertTrue(LineOrders.missing(book,needs,depot).get(Blocks.HOPPER)==1,"Reserve not counted");
        var wall=plan.cells().get(0).pos();
        level.setBlockAndUpdate(wall,Blocks.IRON_BLOCK.defaultBlockState());
        t.assertTrue(LineWork.obstacles(level,band,issuer,plan).containsKey(wall),"Blocked preview was allowed");
        level.setBlockAndUpdate(wall,Blocks.AIR.defaultBlockState());
        t.assertTrue(LineWork.obstacles(level,band,issuer,plan).isEmpty(),"Site unexpectedly blocked");
        LineOrders.start(band,issuer.getUUID(),hand,plan);
        var job=book.getCompound("Job");
        boolean[] seen=new boolean[4];
        t.onEachTick(()->{
            String message=job.getCompound("A").getString("Message");
            if (!seen[0] && message.contains("等待补料")) {
                t.assertTrue(hand.jobs.freight.isEmpty() && job.getInt("Placed")==0,"Started while short");
                depot.setItem(6,new ItemStack(Blocks.HOPPER));
                seen[0]=true;
            }
            if (seen[0] && !seen[1] && !hand.jobs.freight.isEmpty()) {
                var saved=new CompoundTag();
                hand.jobs.save(saved);
                hand.jobs.load(saved);
                var reloaded=BandData.load(data.save(new CompoundTag())).owned(band.commander);
                t.assertTrue(job.equals(reloaded.workOrder.getCompound("Job")),"Lost blueprint on reload");
                level.setBlockAndUpdate(wall,Blocks.IRON_BLOCK.defaultBlockState());
                seen[1]=true;
            }
            if (seen[1] && !seen[2] && message.contains("需玩家清理")) {
                t.assertTrue(level.getBlockState(wall).is(Blocks.IRON_BLOCK) && !hand.jobs.freight.isEmpty(),"Broke wall or lost cargo");
                level.setBlockAndUpdate(wall,Blocks.AIR.defaultBlockState());
                seen[2]=true;
            }
            if (!seen[3] && !job.getBoolean("Active")) {
                t.assertTrue(seen[2] && hand.jobs.freight.isEmpty() && depot.countItem(Items.HOPPER)==1,"Wrong stock or progress");
                for(var cell:plan.cells()) t.assertTrue(LineGT.matches(level,cell),"Wrong facing at "+cell.pos());
                var mill=(SimpleTieredMachine)MetaMachine.getMachine(level,millPos);
                t.assertTrue(mill.energyContainer.getEnergyStored()==0 && ((Container)level.getBlockEntity(storage)).isEmpty(),"Cloned contents or power");
                t.assertTrue(((IPipeNode<?,?>)level.getBlockEntity(cable)).isConnected(copy?Direction.WEST:Direction.SOUTH),"Open cable");
                t.assertTrue(mill.isAutoOutputItems() && mill.getOutputFacingItems()==(copy?Direction.SOUTH:Direction.EAST),"Wrong output mode");
                mill.energyContainer.setEnergyStored(30000);
                ((Container)level.getBlockEntity(hopper)).setItem(0,new ItemStack(Items.COPPER_INGOT));
                seen[3]=true;
            }
        });
        t.succeedWhen(()->{
            t.assertTrue(seen[3],"Build stalled "+CrewOrders.summary(book)+" flags "+Arrays.toString(seen)+" at "+hand.blockPosition());
            var output=((Container)level.getBlockEntity(storage)).getItem(0);
            t.assertTrue(output.getCount()==2 && net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(output.getItem())
                    .toString().equals("gtceu:copper_single_wire"),"No real copper wire in output: "+output);
            data.removeHand(band,hand.getUUID()); data.removeEmptyBand(band);
            hand.discard();
            level.removePlayerImmediately(issuer,Entity.RemovalReason.DISCARDED);
            for (var chunk:forced) level.setChunkForced(chunk.x,chunk.z,false);
        });
    }
}
