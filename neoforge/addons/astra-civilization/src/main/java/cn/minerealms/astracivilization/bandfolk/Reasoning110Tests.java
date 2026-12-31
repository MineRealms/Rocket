package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcTask;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class Reasoning110Tests {
    @GameTest(template="hand_meadow",batch="receipt110")
    public static void carryAcrossMonths(GameTestHelper t) {
        var h=(HandEntity)t.spawn(EntityType.VILLAGER,new BlockPos(2,1,2));
        var at=h.blockPosition();
        var task=new NpcTask(h);
        var bag=new SimpleContainer(new ItemStack(Items.OAK_PLANKS,12));
        task.begin("REPAIR",at,"SETTLEMENT");
        task.received(Items.OAK_PLANKS,12,at.north());
        for (int i=1;i<29;i++) task.begin("REPAIR",at.east(i),"SETTLEMENT");
        var records=h.getPersistentData().getCompound("AstraDeliberation").getList("Obligations",10);
        t.assertTrue(records.size()==1,"Progress receipt not protected");
        records.getCompound(0).putLong("When",t.getLevel().getGameTime()-24000L*75);
        var save=h.saveWithoutId(new CompoundTag());
        h.discard();
        var copy=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        copy.load(save);
        var reloaded=new NpcTask(copy);
        reloaded.begin("REPAIR",at,"OTHER");
        var d=copy.getPersistentData().getCompound(NpcTask.KEY);
        t.assertTrue(!d.contains("Receipt"),"Wrong commitment");
        reloaded.begin("REPAIR",at,"SETTLEMENT");
        t.assertTrue(d.getCompound("Receipt").getInt("Total")==12 && d.getString("Action").equals("SELECT"),"Missing receipt");
        bag.removeItem(0,7);
        reloaded.recount(bag);
        t.assertTrue(!d.contains("Receipt") && !d.contains("Milestone") && bag.countItem(Items.OAK_PLANKS)==5
                && copy.getPersistentData().getCompound("AstraDeliberation").getString("Why").contains("现有 5"),"Phantom material");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="duty110")
    public static void sharedKitsAreNotExtraWorkers(GameTestHelper t) {
        // The rover can cover either destination, not both. Local is a little slower.
        double[] loss=DutyCover.losses(new double[][]{{32,30},{28,0},{0,0}});
        t.assertTrue(loss[0]==30 && loss[1]==26 && loss[2]==0,"Overbooked responder");
        double[] same=DutyCover.losses(new double[][]{{32,32},{32,32},{32,32}});
        t.assertTrue(Arrays.stream(same).sum()==0,"Substitute ignored");
        var origin=BlockPos.ZERO;
        int seconds=StationWatch.airVia(origin,origin.east(20),origin.west(20));
        t.assertTrue(seconds>StationWatch.airFor(20,false)+20,"Two legs spent the same oxygen");
        t.assertTrue(Watch.preferCell(14,30) && !Watch.preferCell(14,18)
                && !Watch.preferCell(Double.POSITIVE_INFINITY,100),"Unusable alternative");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="imitate110")
    public static void sequenceNeedsRealIntermediate(GameTestHelper t) {
        if (!Response.gt()) { t.succeed(); return; }
        var tail=new CompoundTag();
        var part=new ItemStack(Items.COPPER_INGOT);
        part.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag().putString("Grade","A");
        tail.putString("Material",MethodTrial.material(part));
        tail.putInt("Actual",2);
        tail.putString("Recipe","mill");
        var inputs=new ListTag();
        var row=(CompoundTag)part.save(NeoCivilCompat.REGISTRIES);
        inputs.add(row);
        row.putInt("Qty",3);
        t.assertTrue(!MethodTrial.links(tail,"roll",inputs,4),"Insufficient yield");
        row.putInt("Qty",2);
        t.assertTrue(MethodTrial.links(tail,"roll",inputs,4) && !MethodTrial.links(tail,"mill",inputs,4)
                && !MethodTrial.links(tail,"roll",inputs,24001),"Missing chain or unbounded replay");
        row.getCompound("tag").putString("Grade","B");
        t.assertTrue(!MethodTrial.links(tail,"roll",inputs,4),"Mixed grades");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="reserve110",timeoutTicks=1200)
    public static void recheckDieselAfterStockout(GameTestHelper t) {
        if (!Response.gt()) { t.succeed(); return; }
        GeneratorChecks.run(t,false,true);
    }
}
