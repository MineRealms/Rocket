package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.lowdragmc.lowdraglib.gui.modular.*;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Teaching130Tests {
    @GameTest(template="hand_meadow",batch="teaching130_gt",timeoutTicks=800)
    public static void playerWiremillDemonstration(GameTestHelper t) {
        run(t,false);
    }

    static void run(GameTestHelper t,boolean cascade) {
        run(t,cascade,false);
    }

    static void run(GameTestHelper t,boolean cascade,boolean combine) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        var l=t.getLevel();
        var center=t.absolutePos(new BlockPos(2,0,2)).atY(combine?295:cascade?285:277);
        var site=center.offset(7-Math.floorMod(center.getX(),16),0,7-Math.floorMod(center.getZ(),16));
        var chunk=new ChunkPos(site);
        boolean forced=l.setChunkForced(chunk.x,chunk.z,true);
        t.startSequence().thenWaitUntil(()->t.assertTrue(l.isPositionEntityTicking(site)
                && l.areEntitiesLoaded(chunk.toLong()),"Teaching section not ticking"))
            .thenExecute(()->TeachingGT130.check(t,site,cascade,combine,()->{
                if (forced) l.setChunkForced(chunk.x,chunk.z,false);
            }));
    }
}

final class TeachingGT130 {
    private static ItemStack wire(String metal) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:"+metal+"_single_wire")));
    }

    private static String tell(FakePlayer p,BandData.Band b,String mode) {
        return FieldTeaching.command(p,b,new String[]{"教学",mode});
    }

    // Menu changes are performed by a fake player. GT executes an actual cycle
    // including the normal mixin, metered power, its circuit and actual output.
    static void check(GameTestHelper t,BlockPos at,boolean cascade,boolean combine,Runnable release) {
        var l=t.getLevel();
        for (var pos:BlockPos.betweenClosed(at.offset(-3,-1,-1),at.offset(3,-1,3))) {
            l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            for (int i=1;i<=4;i++) l.setBlockAndUpdate(pos.above(i),Blocks.AIR.defaultBlockState());
        }
        var b=new BandData.Band(UUID.randomUUID());
        BandData.get(l).add(b);
        var p=new FakePlayer(l,new com.mojang.authlib.GameProfile(b.commander,"Tutor"));
        p.moveTo(at.south(2),180,0);
        var h=hand(l,b,at.south(2).east(),BandData.Profession.FARMHAND);
        h.setNoAi(true);
        b.workOrder.putUUID("First",h.getUUID());
        var sample=combine?com.gregtechceu.gtceu.api.material.ChemicalHelper.get(
                com.gregtechceu.gtceu.api.tag.TagPrefix.plateDouble,
                com.gregtechceu.gtceu.data.material.GTMaterials.Copper):wire("copper");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,sample.copy());
        l.setBlockAndUpdate(at,(combine?GTMachines.BENDER[2]:GTMachines.WIREMILL[1]).defaultBlockState());
        String millKey=cascade?"机器2":"机器";
        CrewOrders.bind(b.workOrder,millKey,l,at,Direction.UP);
        var mill=(SimpleTieredMachine)MetaMachine.getMachine(l,at);
        mill.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(combine?2:1).getItems()[0].copy());
        mill.energyContainer.setEnergyStored(mill.energyContainer.getEnergyCapacity());
        if (combine) {
            // The MV overclock draws more than one internal buffer for this recipe.
            // Supply at most one amp per tick from a finite test source.
            long[] battery={128000};
            t.onEachTick(()->{
                if (battery[0]>0) battery[0]-=mill.energyContainer.changeEnergy(Math.min(128,battery[0]));
            });
        }
        var line=FactoryGT.line(l,at,Direction.UP,sample);
        var batch=combine?ProcessPlanner.candidates(l,mill.getRecipeType(),sample).stream()
                .map(r->FactoryGT.batch(r,sample,mill.getCircuitInventory().getStackInSlot(0)))
                .filter(r->r!=null && r.amount()==2 && r.input().test(new ItemStack(net.minecraft.world.item.Items.COPPER_INGOT,2)))
                .findFirst().orElse(null):line.batch();
        t.assertTrue(batch!=null,"No recipe "+line.problem());
        var mid=batch.input().getItems()[0].copyWithCount(batch.amount());
        if (cascade) {
            l.setBlockAndUpdate(at.west(),GTMachines.COMPRESSOR[1].defaultBlockState());
            var press=(SimpleTieredMachine)MetaMachine.getMachine(l,at.west());
            CrewOrders.bind(b.workOrder,"机器",l,at.west(),Direction.UP);
            press.energyContainer.setEnergyStored(30000);
        }
        var first=cascade?FactoryGT.line(l,at.west(),Direction.UP,mid).batch():batch;
        t.assertTrue(first!=null,"No compressor recipe for "+mid);
        var input=first.input().getItems()[0].copyWithCount(first.amount()*(combine?2:1));
        var stock=box(l,b,"仓库",at.west(2),input);
        var sink=box(l,b,"交付箱",at.east(2),ItemStack.EMPTY);
        var bag=p.getInventory();
        if (cascade) {
            String reversed=FieldTeaching.command(p,b,new String[]{"教学","连续","机器2","机器"});
            t.assertTrue(!reversed.startsWith("按顺序"),"Accepted reverse order");
            String inferred=FieldTeaching.command(p,b,new String[]{"教学","推断","机器2","机器"});
            t.assertTrue(inferred.startsWith("从目标反推") && inferred.indexOf("机器 ")<inferred.indexOf("机器2 "),inferred);
            tell(p,b,"取消");
            // From this diagonal the compressor hides the barrel's centre.
            // Verify the blind observation fails, then step into a clear aisle.
            FieldTeaching.command(p,b,new String[]{"教学","连续","机器","机器2"});
            var hidden=ChestMenu.threeRows(29,bag,stock);
            p.containerMenu=hidden;
            FieldTeaching.opened(new PlayerContainerEvent.Open(p,hidden));
            String obscured=tell(p,b,"预览");
            t.assertTrue(obscured.contains("没看清箱子"),"Expected obstructed sightline "+obscured);
            FieldTeaching.closed(new PlayerContainerEvent.Close(p,hidden));
            h.moveTo(at.south(3),180,0);
            FieldTeaching.command(p,b,new String[]{"教学","连续","机器","机器2"});
            tell(p,b,"取消");
            t.assertTrue(!tell(p,b,"预览").startsWith("按顺序"),"Cancelled course still active");
        }
        String start=cascade?FieldTeaching.command(p,b,new String[]{"教学","连续","机器","机器2"}):tell(p,b,"流程");
        t.assertTrue(start.startsWith(cascade?"按顺序":"从登记"),start);
        var take=ChestMenu.threeRows(31,bag,stock);
        p.containerMenu=take;
        FieldTeaching.opened(new PlayerContainerEvent.Open(p,take));
        bag.setItem(1,stock.removeItem(0,input.getCount()));
        FieldTeaching.closed(new PlayerContainerEvent.Close(p,take));
        String next=tell(p,b,"预览");
        t.assertTrue(next.startsWith("打开"),next);
        if (cascade) {
            var side=ChestMenu.threeRows(36,bag,sink);
            p.containerMenu=side;
            FieldTeaching.opened(new PlayerContainerEvent.Open(p,side));
            FieldTeaching.closed(new PlayerContainerEvent.Close(p,side));
            t.assertTrue(tell(p,b,"预览").startsWith("打开"),"Unrelated open became a step");
            var press=(SimpleTieredMachine)MetaMachine.getMachine(l,at.west());
            var pressing=new ModularUIContainer(new ModularUI(176,166,press,p),30);
            p.containerMenu=pressing;
            FieldTeaching.opened(new PlayerContainerEvent.Open(p,pressing));
            t.assertTrue(press.importItems.insertItem(0,bag.removeItem(1,first.amount()),false).isEmpty(),"Press refused input");
            var sequence=t.startSequence();
            if (combine) sequence.thenWaitUntil(()->t.assertTrue(!press.exportItems.getStackInSlot(0).isEmpty(),"First press incomplete"))
                .thenExecute(()->{
                    String midway=tell(p,b,"确认");
                    t.assertTrue(midway.contains("2/2") && !h.getPersistentData().contains(FieldTeaching.SKILLS),midway);
                    bag.setItem(2,press.exportItems.extractItem(0,first.produced(),false));
                    t.assertTrue(press.importItems.insertItem(0,bag.removeItem(1,first.amount()),false).isEmpty(),"Second press refused");
                });
            sequence.thenWaitUntil(()->t.assertTrue(!press.exportItems.getStackInSlot(0).isEmpty(),"Press incomplete"))
                .thenExecute(()->{
                    bag.setItem(1,press.exportItems.extractItem(0,first.produced(),false));
                    if (combine) bag.getItem(1).grow(bag.removeItem(2,first.produced()).getCount());
                    FieldTeaching.closed(new PlayerContainerEvent.Close(p,pressing));
                    String state=tell(p,b,"确认");
                    t.assertTrue(state.startsWith("打开机器2") && !h.getPersistentData().contains(FieldTeaching.SKILLS),
                            "Premature learning "+state);
                    finish(t,p,b,h,at,stock,sink,first,batch,mid,sample,millKey,mill,release);
                });
        } else finish(t,p,b,h,at,stock,sink,first,batch,mid,sample,millKey,mill,release);
    }

    private static void finish(GameTestHelper t,FakePlayer p,BandData.Band b,HandEntity h,BlockPos at,
                net.minecraft.world.Container stock,net.minecraft.world.Container sink,FactoryGT.Batch first,
                FactoryGT.Batch batch,ItemStack mid,ItemStack sample,String millKey,SimpleTieredMachine mill,Runnable release) {
        var bag=p.getInventory();
        var l=t.getLevel();
        var menu=new ModularUIContainer(new ModularUI(176,166,mill,p),32);
        p.containerMenu=menu;
        FieldTeaching.opened(new PlayerContainerEvent.Open(p,menu));
        String next=tell(p,b,"确认");
        t.assertTrue(next.startsWith("等待") && !h.getPersistentData().contains(FieldTeaching.SKILLS),next);
        var in=bag.removeItem(1,batch.amount());
        t.assertTrue(in.getCount()==batch.amount() && batch.input().test(in),"Bad handoff "+in+" for "+batch.id());
        t.assertTrue(mill.importItems.insertItem(0,in,false).isEmpty(),"Input refused");
        t.startSequence().thenWaitUntil(()-> {
            if (mill.exportItems.getStackInSlot(0).isEmpty())
                t.assertTrue(false,"GT did not finish "+batch.id()+" input="+mill.importItems.getStackInSlot(0)
                        +" EU="+mill.energyContainer.getEnergyStored()+" progress="+mill.getRecipeLogic().getProgress()
                        +" circuit="+NeoCivilCompat.data(mill.getCircuitInventory().getStackInSlot(0)));
        })
            .thenExecute(()->{
                try {
                    String report=tell(p,b,"预览");
                    t.assertTrue(report.startsWith("取出"),report);
                    bag.setItem(1,mill.exportItems.extractItem(0,batch.produced(),false));
                    FieldTeaching.closed(new PlayerContainerEvent.Close(p,menu));
                    var drop=ChestMenu.threeRows(33,bag,sink);
                    p.containerMenu=drop;
                    FieldTeaching.opened(new PlayerContainerEvent.Open(p,drop));
                    sink.setItem(0,bag.removeItem(1,batch.produced()));
                    FieldTeaching.closed(new PlayerContainerEvent.Close(p,drop));
                    String result=tell(p,b,"确认");
                    t.assertTrue(result.startsWith("已学会"),result);
                    t.assertTrue(stock.isEmpty() && CrewOrder.count(bag,sample)==1
                            && CrewOrder.count(sink,sample)==batch.produced(),"Inventory discrepancy");
                    var w=new CrewOrder(l,h,b);
                    var port=IndustryPort.open(w,millKey);
                    t.assertTrue(port!=null && MethodTrial.preference(w,port,batch.id())<0,"No proof of workflow");
                    boolean combined=first!=batch && batch.amount()==2;
                    t.assertTrue(combined || ProcessPlanner.candidates(l,mill.getRecipeType(),wire("gold")).stream()
                            .anyMatch(r->MethodTrial.preference(w,port,r.id.toString())<0),"No transfer to gold");
                    if (first!=batch) {
                        TeachingGT140.check(t,w,first,batch,mid,port);
                        com.mojang.logging.LogUtils.getLogger().info("TEACHING140 {} {}",result,tell(p,b,"复盘"));
                    }
                    t.assertTrue(!ProductionLesson.sameTechnique(new ItemStack(net.minecraft.world.item.Items.COPPER_INGOT),
                            sample,new ItemStack(net.minecraft.world.item.Items.GOLD_INGOT),sample),
                            "Accepted gold ingot to copper wire by counts alone");
                    var mark=b.workOrder.getCompound("仓库");
                    mark.putUUID("Issuer",UUID.randomUUID());
                    t.assertTrue(MethodTrial.preference(w,port,batch.id())==0,"Used revoked source");
                    mark.remove("Issuer");
                    mill.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.circuit(combined?1:2).getItems()[0].copy());
                    t.assertTrue(MethodTrial.preference(w,port,batch.id())==0,"Used wrong circuit");
                } finally {
                    h.discard();
                    var data=BandData.get(t.getLevel());
                    data.removeHand(b,h.getUUID());
                    data.removeEmptyBand(b);
                    release.run();
                }
            }).thenSucceed();
    }
}
