package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcDeliberation;
import cn.minerealms.astracivilization.storage.NpcTask;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.*;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class DeliberationTests {
    @GameTest(template="hand_meadow",batch="memory_stack")
    public static void recheckAfterTwoInterruptions(GameTestHelper t) {
        var h=(HandEntity)t.spawn(EntityType.VILLAGER,new BlockPos(2,1,2));
        var target=h.blockPosition().east();
        var task=new NpcTask(h);
        task.begin("REPAIR",target,"SETTLEMENT");
        task.action(NpcTask.Action.FETCH);
        task.missing(Items.OAK_STAIRS,4);
        task.begin("FIRE",target.north(),"SETTLEMENT");
        task.begin("TNT",target.south(),"SETTLEMENT");
        task.end(NpcTask.Outcome.SUCCESS,NpcTask.Reason.NONE);
        var copy=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        copy.load(h.saveWithoutId(new CompoundTag()));
        task=new NpcTask(copy);
        task.begin("REPAIR",target,"OTHER");
        var d=copy.getPersistentData().getCompound(NpcTask.KEY);
        t.assertTrue(!d.contains("Resumed"),"Unrelated work inherited an obligation");
        task.end(NpcTask.Outcome.INTERVENED,NpcTask.Reason.PLAYER);
        task.begin("REPAIR",target,"SETTLEMENT");
        t.assertTrue(d.getLong("Resumed")==1 && d.getString("Action").equals("SELECT")
                && !d.contains("Need") && NpcDeliberation.report(copy).contains("重新核对"),"Failed to revalidate");
        for (int i=0;i<30;i++) task.begin("SUPPLY",target.east(i),"RESIDENT");
        t.assertTrue(copy.getPersistentData().getCompound("AstraDeliberation").getList("Paused",10).size()==4,"Unbounded history");
        h.discard();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="lesson_analogy")
    public static void analogyReversibleAndRescueFirst(GameTestHelper t) {
        var h=(HandEntity)t.spawn(EntityType.VILLAGER,new BlockPos(2,1,2));
        NpcDeliberation.outcome(h,"协产",true,30);
        NpcDeliberation.outcome(h,"协产",true,30);
        t.assertTrue(NpcDeliberation.familiarity(h,"SUPPLY")==0,"A single sample overfitted");
        NpcDeliberation.outcome(h,"HAUL",true,20);
        t.assertTrue(NpcDeliberation.familiarity(h,"SUPPLY")>0 && NpcDeliberation.familiarity(h,"REPAIR")==0,"Wrong analogy");
        NpcDeliberation.outcome(h,"SUPPLY",false,80);
        t.assertTrue(NpcDeliberation.familiarity(h,"HAUL")==0,"Kept failed analogy");
        var board=new CompoundTag();
        new CrewBrain(board,10).service("Stock",false);
        var round=new CrewBrain(board,4010);
        var steps=new ArrayList<Integer>();
        round.propose(CrewBrain.Goal.REPAIR,"Tape",()->steps.add(3));
        round.propose(CrewBrain.Goal.MAKE,"Stock",()->steps.add(2));
        round.propose(CrewBrain.Goal.LIFE_SUPPORT,"Supply",()->steps.add(1));
        round.danger(h,5,()->steps.add(0));
        round.run();
        t.assertTrue(steps.equals(java.util.List.of(0,1,2,3)),"Starvation or rescue inversion "+steps);
        h.discard();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="hunger_resume",timeoutTicks=500)
    public static void mealAndTicketResume(GameTestHelper t) {
        var l=t.getLevel();
        var data=BandData.get(l);
        var b=new BandData.Band(UUID.randomUUID());
        data.add(b);
        var at=t.absolutePos(new BlockPos(4,1,4)).atY(232);
        l.setDayTime(2000);
        for (var p:BlockPos.betweenClosed(at.offset(-4,-1,-4),at.offset(4,-1,4)))
            l.setBlockAndUpdate(p,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        var worker=CrewOrderTests.hand(l,b,at,BandData.Profession.TRADER);
        var source=CrewOrderTests.box(l,b,"仓库",at.east(),new ItemStack(Items.IRON_INGOT,6));
        var sink=CrewOrderTests.box(l,b,"交付箱",at.west(),new ItemStack(Items.IRON_INGOT,10));
        CrewOrders.start(b,b.commander,worker,null,new ItemStack(Items.IRON_INGOT),16);
        var job=b.workOrder.getCompound("Job");
        var ticket=job.getUUID("Id");
        worker.setHunger(90);
        t.runAfterDelay(25,()->{
            t.assertTrue(worker.getPersistentData().contains("BandfolkInterrupted") && source.countItem(Items.IRON_INGOT)==6,"Did not pause for hunger");
            worker.provisions.setItem(0,new ItemStack(Items.BREAD,1));
        });
        t.succeedWhen(()->{
            t.assertTrue(!job.getBoolean("Active") && sink.countItem(Items.IRON_INGOT)==16,
                    "Order "+job.getString("Stage")+" "+job.getCompound("A")+" hunger="+worker.hunger()+" alive="+worker.isAlive()+" at="+worker.blockPosition());
            t.assertTrue(job.getUUID("Id").equals(ticket) && source.isEmpty() && worker.jobs.freight.isEmpty()
                    && job.getCompound("A").getInt("Resumes")==1,"Duplicated goods or replaced order");
            worker.discard(); data.removeHand(b,worker.getUUID()); data.removeEmptyBand(b);
        });
    }

    @GameTest(template="hand_meadow",batch="rethink_shortage")
    public static void failedCraftAndNewTable(GameTestHelper t) {
        var site=new WorkshopTests.Site(t,203);
        var h=site.lead;
        h.setHealth(h.getMaxHealth());
        h.getNavigation().stop();
        h.moveTo(site.pad.south().east(4),0,0);
        h.provisions.setItem(0,new ItemStack(Items.WHEAT,3));
        var mind=h.mind.social;
        mind.outlook();
        var life=h.getPersistentData().getCompound(HandMind.KEY).getCompound("Life");
        life.putLong("EmptySince",site.level.getGameTime()-400);
        mind.idle(site.level,HandEntity.class,other->null);
        t.assertTrue(life.getString("ShortagePlan").equals("TRADE") && h.provisions.countItem(Items.WHEAT)==3,
                "Missing table did not prompt an alternative "+life);
        var again=(HandEntity)EntityType.VILLAGER.create(site.level);
        again.load(h.saveWithoutId(new CompoundTag()));
        var table=h.blockPosition().east();
        site.level.setBlockAndUpdate(table,net.minecraft.world.level.block.Blocks.CRAFTING_TABLE.defaultBlockState());
        var saved=again.getPersistentData().getCompound(HandMind.KEY).getCompound("Life");
        saved.remove("TryTable");
        saved.remove("NextActivity");
        again.mind.social.idle(site.level,HandEntity.class,other->null);
        t.assertTrue(again.provisions.countItem(Items.BREAD)==1 && again.provisions.countItem(Items.WHEAT)==0
                && !saved.contains("ShortagePlan"),"Did not recheck live inputs "+saved);
        site.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="generator_refuel",timeoutTicks=1150)
    public static void fuelToWire(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) GeneratorChecks.run(t);
        else t.succeed();
    }
}
