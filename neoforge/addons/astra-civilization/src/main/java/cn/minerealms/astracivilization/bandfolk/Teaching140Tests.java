package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Teaching140Tests {
    @GameTest(template="hand_meadow",batch="teaching140_gt",timeoutTicks=1000)
    public static void playerCascade(GameTestHelper t) {
        Teaching130Tests.run(t,true);
    }

    @GameTest(template="hand_meadow",batch="teaching140_gt",timeoutTicks=1600)
    public static void twoPressCyclesForOneBend(GameTestHelper t) {
        Teaching130Tests.run(t,true,true);
    }

    @GameTest(template="hand_meadow",batch="teaching140_gt")
    public static void exactBatchRatios(GameTestHelper t) {
        if (!net.neoforged.fml.ModList.get().isLoaded("gtceu")) { t.succeed(); return; }
        var a=new FactoryGT.Batch(null,1,2,"a",8,10);
        var b=new FactoryGT.Batch(null,3,5,"b",8,10);
        var c=new FactoryGT.Batch(null,2,1,"c",8,10);
        var plan=ProductionLesson.balance(java.util.List.of(a,b,c));
        t.assertTrue(java.util.Arrays.equals(plan,new int[]{3,2,5}),"Expected exact minimal 3:2:5 integer solution");
        t.assertTrue(ProductionLesson.balance(java.util.List.of(a,new FactoryGT.Batch(null,63,1,"d",8,10)))==null,
                "Huge run count accepted");
        t.succeed();
    }
}

final class TeachingGT140 {
    // The two player-operated batches have actually finished. Now test a worker's
    // separate receipt callbacks. This does not insert or manufacture another item.
    static void check(GameTestHelper t,CrewOrder w,FactoryGT.Batch first,FactoryGT.Batch last,ItemStack mid,IndustryPort port) {
        var before=IndustryPort.open(w,"机器");
        var trace=w.hand.getPersistentData().getCompound(FieldTeaching.SKILLS).getCompound("Instructors")
                .getCompound(w.band.commander+"/"+first.id()).getCompound("Workflow");
        int runs=last.amount()/first.produced();
        t.assertTrue(trace.hasUUID("Course") && trace.getList("Order",8).size()==2 && trace.getInt("Index")==0
                && trace.getInt("Runs")==runs && trace.getInt("Actual")==last.amount()
                && trace.getInt("Used")==9*runs,"Missing ordered evidence "+trace);
        t.assertTrue(MethodTrial.preference(w,before,first.id())<0,"Lost first stage");
        var mark=w.book.getCompound("机器");
        mark.putUUID("Issuer",UUID.randomUUID());
        t.assertTrue(MethodTrial.preference(w,port,last.id())==0,"Discarded upstream authorization");
        mark.remove("Issuer");
        trace.putInt("Actual",last.amount()+1);
        t.assertTrue(MethodTrial.preference(w,port,last.id())==0,"Accepted changed handoff quantity");
        trace.putInt("Actual",last.amount());
        var rows=new ListTag();
        var input=(CompoundTag)mid.save(NeoCivilCompat.REGISTRIES);
        input.putInt("Qty",last.amount());
        rows.add(input);
        w.job.putUUID("Id",UUID.randomUUID());
        t.assertTrue(MethodTrial.sequence(w,port,last.id(),rows)==0,"Unwitnessed sequence bonus");
        var lot=new CompoundTag();
        lot.putString("Key","机器");
        lot.putString("Recipe",first.id());
        lot.putLong("At",before.at.asLong());
        lot.putUUID("Ticket",UUID.randomUUID());
        lot.putBoolean("Checked",true);
        lot.putInt("Actual",first.produced());
        lot.put("Goal",mid.save(NeoCivilCompat.REGISTRIES));
        MethodTrial.start(w,lot);
        MethodTrial.result(w,lot,true);
        if (runs==2) {
            t.assertTrue(MethodTrial.sequence(w,port,last.id(),rows)==0,"One press counted twice");
            var again=new CompoundTag();
            for (String field:java.util.List.of("Key","Recipe","At","Checked","Actual","Goal")) again.put(field,lot.get(field).copy());
            again.putUUID("Ticket",UUID.randomUUID());
            MethodTrial.start(w,again);
            w.job.remove("LastLesson");
            MethodTrial.result(w,again,true);
        }
        var report=TeachingEvidence.report(w.hand,w.band);
        t.assertTrue(report.contains("已亲手验证") && report.contains("示范待验证"),
                "First machine receipt did not update only its own status "+report);
        t.assertTrue(MethodTrial.sequence(w,port,last.id(),rows)<0,"Did not use receipt "+lot);
        rows.add(input.copy());
        t.assertTrue(MethodTrial.sequence(w,port,last.id(),rows)==0,"Split rows double-counted a receipt");
        rows.remove(1);
        input.putInt("Qty",last.amount()+1);
        t.assertTrue(MethodTrial.sequence(w,port,last.id(),rows)==0,"Insufficient intermediate goods");
        migration(t,w,before,first);
    }

    private static void migration(GameTestHelper t,CrewOrder w,IndustryPort original,FactoryGT.Batch first) {
        var site=original.at.north(2);
        w.level.setBlockAndUpdate(site,com.gregtechceu.gtceu.data.machine.GTMachines.COMPRESSOR[2].defaultBlockState());
        var mill=(com.gregtechceu.gtceu.api.machine.SimpleTieredMachine)
                com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(w.level,site);
        mill.energyContainer.setEnergyStored(30000);
        CrewOrders.bind(w.book,"机器3",w.level,site,net.minecraft.core.Direction.UP);
        var replacement=IndustryPort.open(w,"机器3");
        double migrated=MethodTrial.preference(w,replacement,first.id());
        t.assertTrue(migrated<0 && migrated>MethodTrial.preference(w,original,first.id()),"No weaker LV to MV preference");
        w.book.getCompound("机器3").putUUID("Issuer",UUID.randomUUID());
        t.assertTrue(MethodTrial.preference(w,replacement,first.id())==0,"Used revoked destination");
        w.book.remove("机器3");
    }
}
