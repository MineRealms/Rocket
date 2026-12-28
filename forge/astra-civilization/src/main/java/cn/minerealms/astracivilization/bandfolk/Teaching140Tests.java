package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Teaching140Tests {
    @GameTest(template="hand_meadow",batch="teaching140_gt",timeoutTicks=1000)
    public static void playerCascade(GameTestHelper t) {
        Teaching130Tests.run(t,true);
    }
}

final class TeachingGT140 {
    // The two player-operated batches have actually finished. Now test a worker's
    // separate receipt callbacks. This does not insert or manufacture another item.
    static void check(GameTestHelper t,CrewOrder w,FactoryGT.Batch first,FactoryGT.Batch last,ItemStack mid,IndustryPort port) {
        var before=IndustryPort.open(w,"机器");
        var trace=w.hand.getPersistentData().getCompound(FieldTeaching.SKILLS).getCompound("Instructors")
                .getCompound(w.band.commander+"/"+first.id()).getCompound("Workflow");
        t.assertTrue(trace.hasUUID("Course") && trace.getList("Order",8).size()==2 && trace.getInt("Index")==0
                && first.produced()==last.amount() && first.amount()==9,"Missing ordered evidence "+trace);
        t.assertTrue(MethodTrial.preference(w,before,first.id())<0,"Lost first stage");
        var mark=w.book.getCompound("机器");
        mark.putUUID("Issuer",UUID.randomUUID());
        t.assertTrue(MethodTrial.preference(w,port,last.id())==0,"Discarded upstream authorization");
        mark.remove("Issuer");
        trace.putInt("Actual",first.produced()+1);
        t.assertTrue(MethodTrial.preference(w,port,last.id())==0,"Accepted changed handoff quantity");
        trace.putInt("Actual",first.produced());
        var rows=new ListTag();
        var input=mid.save(new CompoundTag());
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
        lot.put("Goal",mid.save(new CompoundTag()));
        MethodTrial.start(w,lot);
        MethodTrial.result(w,lot,true);
        var report=TeachingEvidence.report(w.hand,w.band);
        t.assertTrue(report.contains("已亲手验证") && report.contains("示范待验证"),
                "First machine receipt did not update only its own status "+report);
        t.assertTrue(MethodTrial.sequence(w,port,last.id(),rows)<0,"Did not use receipt "+lot);
        input.putInt("Qty",last.amount()+1);
        t.assertTrue(MethodTrial.sequence(w,port,last.id(),rows)==0,"Insufficient intermediate goods");
    }
}
