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
import net.neoforged.neoforge.common.util.FakePlayer;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

final class LineChecks {
    static void technology(GameTestHelper t) {
        technology(t,false);
    }

    static void technology(GameTestHelper t,boolean blocked) {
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
        worker.setHunger(96);
        var bread = new ItemStack(Items.BREAD);
        var pantry=box(level,band,"食物箱",base.west(5),bread.copy());
        var keep=(CompoundTag)bread.save(NeoCivilCompat.REGISTRIES);
        keep.putString("Box","食物箱");
        keep.putInt("Min",1);
        var limits=new CompoundTag();
        limits.put("S1",keep);
        band.workOrder.put("Keep",limits);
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
        boolean[] seen=new boolean[4];
        var cable=base.offset(2,0,-1);
        var source=cable.north();
        var cutter=new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                net.minecraft.resources.ResourceLocation.parse("gtceu:steel_wire_cutter")));
        t.onEachTick(()->{
            var note=job.getCompound("A");
            if (!seen[0] && note.getString("Meal").contains("没有可取用")) {
                t.assertTrue(pantry.countItem(Items.BREAD)==1 && job.getInt("Placed")==0,"Food reserve ignored");
                pantry.setItem(0,bread.copyWithCount(2));
                seen[0]=true;
            }
            if (seen[0] && !seen[1] && !job.getBoolean("Active")) {
                t.assertTrue(pantry.countItem(Items.BREAD)==1 && !worker.recovery.hungry(),"Hungry worker failed to eat");
            level.setBlockAndUpdate(source,net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                        net.minecraft.resources.ResourceLocation.parse("gtceu:creative_energy")).defaultBlockState());
                var tile=level.getBlockEntity(source);
                var tag=tile.saveWithFullMetadata(level.registryAccess());
                tag.putLong("voltage",128L);
                tag.putInt("amps",5);
                tag.putInt("setTier",2);
                tag.putBoolean("active",true);
                tag.putBoolean("source",true);
                tile.loadWithComponents(tag,level.registryAccess());
                seen[1]=true;
            }
            if (seen[1] && !seen[2] && note.getString("Message").contains("剪线钳")) {
                t.assertTrue(!((IPipeNode<?,?>)level.getBlockEntity(cable)).isConnected(Direction.NORTH),"Connected without tool");
                if (blocked) {
                    // Seal a stocked tool depot above the worker. The material store
                    // remains reachable and must be the actual lender.
                    var origin = worker.blockPosition().above(5);
                    var toolStore = box(level,band,"工具箱",origin,cutter.copy());
                    for (var side:Direction.values()) level.setBlockAndUpdate(origin.relative(side),Blocks.IRON_BLOCK.defaultBlockState());
                    t.assertTrue(toolStore.countItem(cutter.getItem())==1,"No sealed tool");
                }
                box.setItem(0,cutter.copy());
                seen[2]=true;
            }
            if (!worker.jobs.freight.getItem(8).isEmpty()) seen[3]=true;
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
            t.assertTrue(job.getBoolean("PowerDone") && !job.getBoolean("Active"),
                    CrewOrders.summary(band.workOrder)+" "+worker.blockPosition()+" "+Arrays.toString(seen)+" "+job.getString("LinkIssue"));
            t.assertTrue(seen[2] && seen[3] && box.countItem(cutter.getItem())==1 && box.getItem(0).getDamageValue()>0,
                    "Missing tool or durability charge "+NeoCivilCompat.data(box.getItem(0)));
            if (blocked) {
                var where=BlockPos.of(band.workOrder.getCompound("工具箱").getLong("At"));
                t.assertTrue(((Container)level.getBlockEntity(where)).getItem(0).getDamageValue()==0
                        && level.getBlockState(where.below()).is(Blocks.IRON_BLOCK)
                        && worker.getPersistentData().getCompound("BandfolkSupplyCUTTER").getCompound("工具箱")
                        .getString("Reason").equals("BLOCKED"), "Did not recognize the sealed tool route");
            }
            for (var cell:plan.cells()) if (MetaMachine.getMachine(level,cell.pos()) instanceof SimpleTieredMachine m)
                t.assertTrue(m.energyContainer.getEnergyStored()>0,"External supply did not reach "+cell.pos());
            t.assertTrue(grouped[0] && !grouped[1],"Cable pickup or false blockage "+Arrays.toString(grouped));
            t.assertTrue(box.getItem(0).is(cutter.getItem()) && worker.jobs.freight.isEmpty() && job.getInt("Placed")==10,"Incomplete debit");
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
        build(t,copy,false);
    }

    static void build(GameTestHelper t,boolean copy,boolean backup) {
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
        var spare=backup ? box(level,band,"后备箱",base.west(3).north(5),ItemStack.EMPTY) : null;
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
        var keep=(CompoundTag)new ItemStack(Blocks.HOPPER).save(NeoCivilCompat.REGISTRIES);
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
        long[] firstWarning={-1};
        t.onEachTick(()->{
            var actor=job.getCompound("A");
            String message=actor.getString("Message");
            if (!seen[0] && message.contains("等待补料")) {
                t.assertTrue(hand.jobs.freight.isEmpty() && job.getInt("Placed")==0,"Started while short");
                if (backup) {
                    if (firstWarning[0]<0) firstWarning[0]=actor.getLong("AlertAt");
                    t.assertTrue(actor.getLong("AlertAt")==firstWarning[0] && actor.getString("LastAlert").equals(message),
                            "Repeated shortage notification while retrying");
                    if (level.getGameTime()-firstWarning[0]<85) return;
                }
                (backup ? spare : depot).setItem(6,new ItemStack(Blocks.HOPPER));
                seen[0]=true;
            }
            if (seen[0] && !seen[1] && !hand.jobs.freight.isEmpty()) {
                var saved=new CompoundTag();
                hand.jobs.save(saved);
                hand.jobs.load(saved);
                if (backup) t.assertTrue(spare.isEmpty() && hand.jobs.freight.getItem(6).is(Blocks.HOPPER.asItem())
                        && job.contains("Restock"),"Missing real restock transfer");
                var reloaded=BandData.load(data.save(NeoCivilCompat.REGISTRIES)).owned(band.commander);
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
            t.assertTrue(seen[3],"Build stalled "+CrewOrders.summary(book)+" flags "+Arrays.toString(seen)
                    +" at "+hand.position()+" reach="+HandStorage.inReach(level,hand,hopper)
                    +" overlap="+new net.minecraft.world.phys.AABB(hopper).intersects(hand.getBoundingBox()));
            var output=((Container)level.getBlockEntity(storage)).getItem(0);
            t.assertTrue(output.getCount()==2 && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(output.getItem())
                    .toString().equals("gtceu:copper_single_wire"),"No real copper wire in output: "+output);
            data.removeHand(band,hand.getUUID()); data.removeEmptyBand(band);
            hand.discard();
            level.removePlayerImmediately(issuer,Entity.RemovalReason.DISCARDED);
            for (var chunk:forced) level.setChunkForced(chunk.x,chunk.z,false);
        });
    }
}
