package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcRehearsal;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Imitation170Tests {
    @GameTest(template="hand_meadow",batch="teaching170_goal")
    public static void accountForReturnedBranches(GameTestHelper t) {
        var graph=new NpcRehearsal();
        t.assertTrue(graph.take(Map.of("tin",9,"lead",9))
                && graph.append("press","tin_recipe",Map.of("tin",9),"bar",1)
                && graph.append("other","lead_recipe",Map.of("lead",9),"spare",1)
                && graph.take(Map.of("copper",28))
                && graph.putBack(Map.of("copper",1),"bronze"),graph.problem());
        for (int i=0;i<3;i++) t.assertTrue(graph.append("press","copper_recipe",Map.of("copper",9),"rod",1),graph.problem());
        t.assertTrue(graph.append("furnace","alloy",Map.of("rod",3,"bar",1),"bronze",4),graph.problem());
        t.assertTrue(graph.snapshot("bronze",4).isEmpty(),"Unaccounted product discarded");
        t.assertTrue(graph.putBack(Map.of("spare",1),"bronze") && graph.snapshot("bronze",3).isEmpty(),"Short delivery");
        var proof=graph.snapshot("bronze",4);
        var sources=proof.getCompound("Sources");
        t.assertTrue(proof.getInt("Trips")==2 && proof.getInt("Excluded")==1 && sources.size()==2
                && sources.getInt("copper")==27 && !sources.contains("lead")
                && proof.getList("Operations",10).size()==5 && NpcRehearsal.balanced(proof.copy()),"Wrong goal or provenance "+proof);
        var changed=proof.copy();
        changed.getList("Operations",10).getCompound(4).getCompound("Debit").putInt("rod",2);
        t.assertTrue(!NpcRehearsal.balanced(changed),"Tampered ratio survived");
        sources.putInt("tin",8);
        t.assertTrue(!NpcRehearsal.balanced(proof),"Unwitnessed source survived");
        t.assertTrue(!graph.take(Map.of("bar",1)),"Mixed borrowed material into witnessed intermediates");
        var forged=new NpcRehearsal();
        t.assertTrue(forged.take(Map.of("a",2)) && !forged.putBack(Map.of("a",3),"z"),"Returned more than taken");
        System.out.println("GOAL170 kept=5 excluded=1 trips=2 wrongRatio=blocked borrowed=blocked shortDelivery=blocked");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="teaching170_transfer",timeoutTicks=2200)
    public static void newMetalAndWorkstation(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        Observed160.run(t,true);
    }
}

// Keep optional GT symbols out of the class loaded by the test registrar.
final class Transfer170 {
    private static ItemStack lead(String form,int amount) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:lead_"+form)),amount);
    }

    static void prepare(GameTestHelper t,BlockPos at,HandEntity h,BandData.Band b,String recipe,String join) {
        var l=t.getLevel();
        var note=h.getPersistentData().getList(ObservedLine.KEY,10).getCompound(0);
        var trace=note.getList("Operations",10);
        t.assertTrue(note.getInt("Trips")==2 && note.getInt("Inspections")==2
                && trace.getCompound(0).getString("Made").equals("gtceu:tin_ingot")
                && NpcRehearsal.balanced(note),"Split supply, reordered branch or inspection lost");
        String original=trace.getCompound(1).getString("Recipe");
        l.setBlockAndUpdate(at.north(),GTMachines.COMPRESSOR[1].defaultBlockState());
        var spare=(SimpleTieredMachine)MetaMachine.getMachine(l,at.north());
        spare.energyContainer.setEnergyStored(spare.energyContainer.getEnergyCapacity());
        CrewOrders.bind(b.workOrder,"机器3",l,at.north(),Direction.UP);
        var mark=b.workOrder.getCompound("机器3");
        mark.putUUID("Issuer",b.commander);
        double direct=ObservedLine.preference(h,b,"机器",original);
        double moved=ObservedLine.preference(h,b,"机器3",original);
        double analogy=ObservedLine.preference(h,b,"机器3",recipe);
        t.assertTrue(direct<moved && moved<analogy && analogy<0
                && ObservedLine.preference(h,b,"机器3",join)==0,"Wrong ranking "+direct+"/"+moved+"/"+analogy);
        mark.putInt("Face",Direction.DOWN.get3DDataValue());
        t.assertTrue(ObservedLine.preference(h,b,"机器3",recipe)==0,"Wrong input face reused");
        mark.putInt("Face",Direction.UP.get3DDataValue());
        mark.putUUID("Issuer",UUID.randomUUID());
        t.assertTrue(ObservedLine.preference(h,b,"机器3",recipe)==0,"Unauthorised machine reused");
        mark.putUUID("Issuer",b.commander);
        var stock=(Container)l.getBlockEntity(at.west(2));
        stock.setItem(0,lead("nugget",9));
    }

    // Real planners see two equidistant, equally powered presses. The first
    // press has a negative trial for lead. Failure at the second and recovery
    // at the first must actually reverse the planner's selected machine.
    static void select(GameTestHelper t,BlockPos at,HandEntity h,BandData.Band b,String expected) {
        var l=t.getLevel();
        h.moveTo(at.east(2).south(2),180,0);
        for (var pos:java.util.List.of(at.west(),at.north())) {
            var mill=(SimpleTieredMachine)MetaMachine.getMachine(l,pos);
            mill.energyContainer.setEnergyStored(mill.energyContainer.getEnergyCapacity());
        }
        var goal=lead("ingot",1);
        var stock=(Container)l.getBlockEntity(at.west(2));
        var input=stock.getItem(0);
        var seen=new ListTag();
        var job=CrewOrders.build(b,b.commander,h,null,goal,1);
        job.putInt("Need",1);
        b.workOrder.put("Job",job);
        var row=NeoCivilCompat.save(input.copyWithCount(1));
        row.putString("From","仓库");
        row.putInt("Qty",input.getCount());
        seen.add(row);
        var option=new ProcessPlanner(new CrewOrder(l,h,b),seen).choose();
        t.assertTrue(option!=null,"No viable plan "+job);
        var lot=option.lot();
        b.workOrder.remove("Job");
        t.assertTrue(expected.equals(lot.getString("Key")) && input.getCount()==9,"Unexpected selected lot "+lot+" "+job);
        String recipe=lot.getString("Recipe");
        if (expected.equals("机器3")) {
            ObservedLine.result(h,b,"机器3",recipe,false);
            ObservedLine.result(h,b,"机器",recipe,true);
            t.assertTrue(ObservedLine.preference(h,b,"机器3",recipe)==0 && ObservedLine.preference(h,b,"机器",recipe)<0,
                    "Counterexample bled into other machine");
        }
        System.out.println("TRANSFER170 selected="+expected+" recipe="+recipe+" stock="+input.getCount());
    }
}
