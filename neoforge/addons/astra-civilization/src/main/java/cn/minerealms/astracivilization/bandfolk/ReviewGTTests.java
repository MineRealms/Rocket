package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.registries.BuiltInRegistries;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

final class ReviewGTTests {
    static void teach(GameTestHelper t) {
        var at=t.absolutePos(new BlockPos(2,0,2)).atY(203);
        SocialNinetyTests.whenIndexed(t,at.west(3).north(2),at.east(3).south(2),()->teachOnSite(t,at));
    }

    private static void teachOnSite(GameTestHelper t,BlockPos at) {
        var l=t.getLevel();
        var data=BandData.get(l);
        var b=new BandData.Band(UUID.randomUUID());
        data.add(b);
        var p=new net.neoforged.neoforge.common.util.FakePlayer(l,new com.mojang.authlib.GameProfile(b.commander,"Foreman"));
        for (var pos:BlockPos.betweenClosed(at.offset(-3,-1,-2),at.offset(3,-1,2)))
            l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        p.moveTo(at.above(),0,90);
        var h=hand(l,b,at.east(2),BandData.Profession.FARMHAND);
        t.assertTrue(l.getEntity(h.getUUID())==h,"Demonstration worker is not loaded");
        b.workOrder.putUUID("First",h.getUUID());
        String start=FieldTeaching.command(p,b,new String[]{"教学","建造"});
        // The teacher remains visible above the wall, the placement does not.
        l.setBlockAndUpdate(at.east(),Blocks.STONE_BRICKS.defaultBlockState());
        l.setBlockAndUpdate(at.east().above(),Blocks.STONE_BRICK_SLAB.defaultBlockState());
        var before=net.neoforged.neoforge.common.util.BlockSnapshot.create(l.dimension(),l,at);
        l.setBlockAndUpdate(at,GTMachines.WIREMILL[1].defaultBlockState());
        FieldTeaching.placed(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(before,l.getBlockState(at.below()),p));
        t.assertTrue(!FieldTeaching.command(p,b,new String[]{"教学","确认","遮挡"}).startsWith("已学会"),"Saw through wall");
        l.setBlockAndUpdate(at.east(),Blocks.AIR.defaultBlockState());
        l.setBlockAndUpdate(at.east().above(),Blocks.AIR.defaultBlockState());
        l.setBlockAndUpdate(at,Blocks.AIR.defaultBlockState());
        before=net.neoforged.neoforge.common.util.BlockSnapshot.create(l.dimension(),l,at);
        l.setBlockAndUpdate(at,GTMachines.WIREMILL[1].defaultBlockState());
        FieldTeaching.placed(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(before,l.getBlockState(at.below()),p));
        var save=FieldTeaching.command(p,b,new String[]{"教学","确认","试制"});
        t.assertTrue(b.workOrder.getCompound("LineLibrary").contains("试制"),start+" / "+save);
        var plan=LinePlan.read(b.workOrder.getCompound("LineLibrary").getCompound("试制"));
        t.assertTrue(plan.cells().size()==1 && plan.cells().get(0).block()==l.getBlockState(at).getBlock(),"Wrong layout");
        CrewOrders.bind(b.workOrder,"机器",l,at,Direction.UP);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_single_wire"))));
        var machine=(SimpleTieredMachine)MetaMachine.getMachine(l,at);
        start=FieldTeaching.command(p,b,new String[]{"教学","调机"});
        t.assertTrue(!FieldTeaching.command(p,b,new String[]{"教学","确认"}).startsWith("已学会"),"Learned unpowered line");
        machine.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(1).getItems()[0].copy());
        machine.energyContainer.setEnergyStored(30000);
        var finish=FieldTeaching.command(p,b,new String[]{"教学","确认"});
        t.assertTrue(finish.startsWith("已学会"),start+" / "+finish);
        t.assertTrue(FieldTeaching.adjustment(h,FactoryGT.line(l,at,Direction.UP,p.getMainHandItem()).batch().id())<0,"Lost setup");
        var gold=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:gold_single_wire")));
        t.assertTrue(ProcessPlanner.candidates(l,machine.getRecipeType(),gold).stream()
                .anyMatch(r->FieldTeaching.adjustment(h,r.id.toString())==-1),"Did not transfer wiremill setup to gold");
        var w=new CrewOrder(l,h,b);
        var port=IndustryPort.open(w,"机器");
        var id=FactoryGT.line(l,at,Direction.UP,p.getMainHandItem()).batch().id();
        t.assertTrue(port!=null && MethodTrial.preference(w,port,id)<0,"No demonstrated conditions");
        double initial=MethodTrial.preference(w,port,id);
        for (int i=0;i<3;i++) {
            var task=new net.minecraft.nbt.CompoundTag();
            task.putLong("At",at.asLong());
            task.putString("Key","机器");
            task.putString("Recipe",id);
            MethodTrial.start(w,task);
            MethodTrial.result(w,task,i<2);
            MethodTrial.result(w,task,i<2);
            double score=MethodTrial.preference(w,port,id);
            t.assertTrue(i==0?score==initial:i==1?score<initial:score>initial,"Wrong result weight "+score);
        }
        machine.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(2).getItems()[0].copy());
        t.assertTrue(MethodTrial.preference(w,port,id)==0,"Wrong circuit kept learned preference");
        machine.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(1).getItems()[0].copy());
        b.workOrder.getCompound("机器").putInt("Face",Direction.DOWN.get3DDataValue());
        t.assertTrue(MethodTrial.preference(w,port,id)==0,"Changed face inherited stale demonstration");
        h.discard();data.removeHand(b,h.getUUID());data.removeEmptyBand(b);
    }

    static void run(GameTestHelper t) {
        var l=t.getLevel();
        var base=t.absolutePos(new BlockPos(2,0,2)).atY(219);
        var data=BandData.get(l);
        var b=new BandData.Band(UUID.randomUUID());
        data.add(b);
        var chunks=new HashSet<ChunkPos>();
        for(var pos:BlockPos.betweenClosed(base.offset(-4,-1,-4),base.offset(8,-1,5))) {
            var c=new ChunkPos(pos);
            if(l.setChunkForced(c.x,c.z,true)) chunks.add(c);
            l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        }
        var product=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_single_wire")));
        var sink=box(l,b,"交付箱",base.west(2),ItemStack.EMPTY);
        var raw=box(l,b,"原料箱",base.north(2),new ItemStack(Items.COPPER_INGOT,16));
        var store=box(l,b,"仓库",base.east(2),new ItemStack(Items.COPPER_INGOT,1));
        var mill=base.south(2);
        l.setBlockAndUpdate(mill,GTMachines.WIREMILL[1].defaultBlockState());
        var machine=(SimpleTieredMachine)MetaMachine.getMachine(l,mill);
        machine.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(1).getItems()[0].copy());
        machine.energyContainer.setEnergyStored(0);
        var worker=hand(l,b,base,BandData.Profession.TRADER);
        CrewOrders.bind(b.workOrder,"机器",l,mill,Direction.UP);
        CrewOrders.start(b,b.commander,worker,null,product,2);
        var job=b.workOrder.getCompound("Job");
        job.putBoolean("Process",true);
        job.putInt("Batches",4);
        var ticket=job.getUUID("Id");
        // A wall completely blocks the first store. The order must not borrow from it or dig.
        for (var at:BlockPos.betweenClosed(base.offset(-1,0,-3),base.offset(1,3,-1)))
            if (!at.equals(base.north(2))) l.setBlockAndUpdate(at,Blocks.STONE_BRICKS.defaultBlockState());
        boolean[] flags=new boolean[2];
        t.onEachTick(()->{
            var reason=job.getString("Reason");
            if (reason.contains("未知库存")) flags[0]=true;
            if (!flags[1] && reason.contains("储能") && job.getBoolean("Blackout")) {
                t.assertTrue(store.countItem(Items.COPPER_INGOT)==1,"Debited before power");
                machine.energyContainer.setEnergyStored(30000);
                flags[1]=true;
            }
        });
        t.succeedWhen(()->{
            t.assertTrue(!job.getBoolean("Active") && sink.countItem(product.getItem())==2,
                    FactoryReview.report(b.workOrder)+" "+Arrays.toString(flags));
            t.assertTrue(flags[0] && flags[1] && ticket.equals(job.getUUID("Id")),"Wrong recovery "+Arrays.toString(flags));
            t.assertTrue(store.isEmpty() && raw.countItem(Items.COPPER_INGOT)==16 && worker.jobs.freight.isEmpty()
                    && l.getBlockState(base.north()).is(Blocks.STONE_BRICKS),"Lost material or broke wall");
            t.assertTrue(b.workOrder.getList("FactoryLessons",10).size()==1,"No review");
            com.mojang.logging.LogUtils.getLogger().info("BAND_RECOVERED sealed=16 consumed=1 wire=2 same_ticket=true");
            worker.discard();data.removeHand(b,worker.getUUID());data.removeEmptyBand(b);
            for(var c:chunks) l.setChunkForced(c.x,c.z,false);
        });
    }
}
