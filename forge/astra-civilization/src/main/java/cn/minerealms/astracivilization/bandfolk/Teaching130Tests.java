package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.common.data.GTMachines;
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
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Teaching130Tests {
    @GameTest(template="hand_meadow",batch="teaching130_gt",timeoutTicks=800)
    public static void playerWiremillDemonstration(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        var l=t.getLevel();
        var center=t.absolutePos(new BlockPos(2,0,2)).atY(277);
        var site=center.offset(7-Math.floorMod(center.getX(),16),0,7-Math.floorMod(center.getZ(),16));
        var chunk=new ChunkPos(site);
        boolean forced=l.setChunkForced(chunk.x,chunk.z,true);
        t.startSequence().thenWaitUntil(()->t.assertTrue(l.isPositionEntityTicking(site)
                && l.areEntitiesLoaded(chunk.toLong()),"Teaching section not ticking"))
            .thenExecute(()->TeachingGT130.check(t,site,()->{
                if (forced) l.setChunkForced(chunk.x,chunk.z,false);
            }));
    }
}

final class TeachingGT130 {
    private static ItemStack wire(String metal) {
        return new ItemStack(ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("gtceu:"+metal+"_single_wire")));
    }

    private static String tell(FakePlayer p,BandData.Band b,String mode) {
        return FieldTeaching.command(p,b,new String[]{"教学",mode});
    }

    // Menu changes are performed by a fake player. GT executes an actual cycle
    // including the normal mixin, metered power, its circuit and actual output.
    static void check(GameTestHelper t,BlockPos at,Runnable release) {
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
        var sample=wire("copper");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,sample.copy());
        l.setBlockAndUpdate(at,GTMachines.WIREMILL[1].defaultBlockState());
        CrewOrders.bind(b.workOrder,"机器",l,at,Direction.UP);
        var mill=(SimpleTieredMachine)MetaMachine.getMachine(l,at);
        mill.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.of(1).getItems()[0].copy());
        mill.energyContainer.setEnergyStored(30000);
        var line=FactoryGT.line(l,at,Direction.UP,sample);
        var batch=line.batch();
        t.assertTrue(batch!=null,"No recipe "+line.problem());
        var input=batch.input().getItems()[0].copyWithCount(batch.amount());
        var stock=box(l,b,"仓库",at.west(2),input);
        var sink=box(l,b,"交付箱",at.east(2),ItemStack.EMPTY);
        var bag=p.getInventory();
        String start=tell(p,b,"流程");
        t.assertTrue(start.startsWith("从登记"),start);
        var take=ChestMenu.threeRows(31,bag,stock);
        p.containerMenu=take;
        FieldTeaching.opened(new PlayerContainerEvent.Open(p,take));
        bag.setItem(1,stock.removeItem(0,batch.amount()));
        FieldTeaching.closed(new PlayerContainerEvent.Close(p,take));
        String next=tell(p,b,"预览");
        t.assertTrue(next.startsWith("打开"),next);
        var menu=new ModularUIContainer(new ModularUI(176,166,mill,p),32);
        p.containerMenu=menu;
        FieldTeaching.opened(new PlayerContainerEvent.Open(p,menu));
        next=tell(p,b,"确认");
        t.assertTrue(next.startsWith("等待") && !h.getPersistentData().contains(FieldTeaching.SKILLS),next);
        t.assertTrue(mill.importItems.insertItem(0,bag.removeItem(1,batch.amount()),false).isEmpty(),"Input refused");
        t.startSequence().thenWaitUntil(()-> t.assertTrue(!mill.exportItems.getStackInSlot(0).isEmpty(),"GT did not finish"))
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
                    var port=IndustryPort.open(w,"机器");
                    t.assertTrue(port!=null && MethodTrial.preference(w,port,batch.id())<0,"No proof of workflow");
                    t.assertTrue(ProcessPlanner.candidates(l,mill.getRecipeType(),wire("gold")).stream()
                            .anyMatch(r->MethodTrial.preference(w,port,r.id.toString())<0),"No transfer to gold");
                    t.assertTrue(!ProductionLesson.sameTechnique(new ItemStack(net.minecraft.world.item.Items.COPPER_INGOT),
                            sample,new ItemStack(net.minecraft.world.item.Items.GOLD_INGOT),sample),
                            "Accepted gold ingot to copper wire by counts alone");
                    var mark=b.workOrder.getCompound("仓库");
                    mark.putUUID("Issuer",UUID.randomUUID());
                    t.assertTrue(MethodTrial.preference(w,port,batch.id())==0,"Used revoked source");
                    mark.remove("Issuer");
                    mill.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.of(2).getItems()[0].copy());
                    t.assertTrue(MethodTrial.preference(w,port,batch.id())==0,"Used wrong circuit");
                } finally {
                    h.discard();
                    release.run();
                }
            }).thenSucceed();
    }
}
