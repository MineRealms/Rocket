package cn.minerealms.astracivilization.bandfolk;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static cn.minerealms.astracivilization.bandfolk.BandData.Order;
import static cn.minerealms.astracivilization.bandfolk.WorkshopTests.Site;
import static cn.minerealms.astracivilization.bandfolk.WorkLessons.Job;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class LearningTests {
    private static void complete(GameTestHelper t,Site s) {
        t.assertTrue(!s.job().getBoolean("Active"),"Still working "+CrewOrders.summary(s.band.workOrder));
    }

    @GameTest(template="hand_meadow",batch="learn_method",timeoutTicks=1800)
    public static void switchAfterFailedMethod(GameTestHelper t) {
        var s=new Site(t,237);
        var lessons=s.lead.mind.lessons;
        var planner=new WorkshopRecipes(s.level,lessons);
        var both=Map.of(Items.BAMBOO,2,Items.OAK_PLANKS,2);
        var cold=planner.plan(Items.STICK,1,both,both).next.getString("Recipe");
        s.bench.setItem(0,new ItemStack(Items.BAMBOO,2));
        s.order(Items.STICK,1);
        var broken=new ItemStack[]{ItemStack.EMPTY};
        t.startSequence().thenWaitUntil(()->complete(t,s)).thenExecute(()->{
            t.assertTrue(s.sink.countItem(Items.STICK)==1 && s.bench.isEmpty(),"Incorrect first bill");
            var next=new WorkshopRecipes(s.level,lessons).plan(Items.STICK,1,both,both).next;
            t.assertTrue(!cold.equals(next.getString("Recipe")) && next.getString("I0").equals("minecraft:bamboo"),
                    "Did not prefer the method that worked "+cold+" "+next+" "+lessons.report());
            s.bench.setItem(0,new ItemStack(Items.BAMBOO,2));
            s.bench.setItem(1,new ItemStack(Items.OAK_PLANKS,2));
            s.order(Items.STICK,2);
        }).thenWaitUntil(()->{
            var claim=s.job().getCompound("A").getCompound("Claim");
            t.assertTrue(claim.contains("Ready") && claim.getCompound("Step").getString("I0").equals("minecraft:bamboo"),
                    "Second order ignored history "+s.job());
        }).thenExecute(()->broken[0]=s.bench.removeItem(0,1))
          .thenWaitUntil(()->t.assertTrue(s.job().getCompound("Workshop").getString("Issue").contains("材料已变化"),
                  "No failure recorded"))
          .thenExecute(()->s.bench.setItem(0,new ItemStack(Items.BAMBOO,s.bench.countItem(Items.BAMBOO)+broken[0].getCount())))
          .thenWaitUntil(()->complete(t,s)).thenExecute(()->{
              t.assertTrue(s.sink.countItem(Items.STICK)==2 && s.bench.countItem(Items.STICK)==3
                      && s.bench.countItem(Items.BAMBOO)==2 && s.bench.countItem(Items.OAK_PLANKS)==0
                      && s.job().getInt("Crafted")==1,"Did not switch back to planks "+lessons.report());
              s.done();
          }).thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="learn_peer",timeoutTicks=1800)
    public static void experiencedCarrierGetsDifferentCargo(GameTestHelper t) {
        var s=new Site(t,229);
        var lessons=s.lead.mind.lessons;
        var id=s.one.getUUID();
        s.band.workOrder.remove("仓库2");
        s.store.setItem(0,new ItemStack(Items.EMERALD,3));
        s.store.setItem(1,new ItemStack(Items.GOLD_INGOT,2));
        s.band.hands.get(s.two.getUUID()).personalOrder=Order.STAY;
        s.order(Items.EMERALD,3);
        boolean[] compared={false};
        t.startSequence().thenWaitUntil(()->complete(t,s)).thenExecute(()->{
            t.assertTrue(lessons.colleague(id,Job.HAUL)<0 && lessons.colleague(id,Job.MAKE)==0
                    && lessons.colleague(s.two.getUUID(),Job.HAUL)==0,"Receipt credited wrong skill "+lessons.report());
            var tag=new CompoundTag();
            s.lead.saveWithoutId(tag);
            var loaded=(HandEntity)EntityType.VILLAGER.create(s.level);
            loaded.load(tag);
            t.assertTrue(loaded.mind.lessons.colleague(id,Job.HAUL)==lessons.colleague(id,Job.HAUL),
                    "Lost skill appraisal on reload");
            s.band.hands.get(s.two.getUUID()).personalOrder=Order.WORK;
            s.order(Items.GOLD_INGOT,2);
        }).thenWaitUntil(()->{
            var claim=s.job().getCompound("H1").getCompound("Claim");
            if (claim.isEmpty() && s.job().getCompound("Workshop").getCompound("Stores").contains("仓库")) {
                // Give the novice a one-block head start. The experienced carrier's ordinary
                // skill and bond bonuses alone are smaller than that difference.
                s.one.moveTo(s.pad.west(3),0,0);
                s.two.moveTo(s.pad.west(4),0,0);
                compared[0]=true;
            }
            t.assertTrue("领取".equals(claim.getString("Task")),"No second pickup "+s.job());
        }).thenExecute(()->t.assertTrue(compared[0] && CrewOrder.matches(s.job(),"H1",id),
                    "Did not reuse relative skill "+s.job()+" "+lessons.report()))
          .thenWaitUntil(()->complete(t,s)).thenExecute(()->{
              t.assertTrue(s.store.isEmpty() && s.sink.countItem(Items.GOLD_INGOT)==2
                      && s.sink.countItem(Items.EMERALD)==3,"Double spending");
              s.done();
          }).thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="learn_block",timeoutTicks=2300)
    public static void skipBadRoadAndRelearn(GameTestHelper t) {
        var s=new Site(t,219);
        var door=s.pad.west(3);
        var west=s.pad.west(7);
        for (var p:BlockPos.betweenClosed(door.north(5),door.south(6).above(3)))
            s.level.setBlockAndUpdate(p,Blocks.IRON_BLOCK.defaultBlockState());
        s.one.moveTo(s.pad.west(1),0,0);
        s.store.setItem(0,new ItemStack(Items.EMERALD,4));
        s.second.setItem(0,new ItemStack(Items.EMERALD,4));
        s.order(Items.EMERALD,2);
        var lessons=s.lead.mind.lessons;
        int[] phase={1};
        t.onEachTick(()->{
            if (phase[0]!=2) return;
            for (var who:Workshop.ACTORS)
                t.assertTrue(!"仓库".equals(s.job().getCompound(who).getCompound("Claim").getString("Site")),
                        "Repeated the failed trip while a good alternative was available");
        });
        t.startSequence().thenWaitUntil(()->complete(t,s)).thenExecute(()->{
            t.assertTrue(lessons.routeCost(s.pad,west)>5 && s.second.countItem(Items.EMERALD)==2
                    && s.store.countItem(Items.EMERALD)==4,"Missed blockade "+lessons.report());
            phase[0]=2;
            s.order(Items.EMERALD,4);
        }).thenWaitUntil(()->complete(t,s)).thenExecute(()->{
            t.assertTrue(s.second.isEmpty() && s.level.getBlockState(door).is(Blocks.IRON_BLOCK),
                    "Second run touched wall or missed alternative");
            phase[0]=3;
            s.level.setBlockAndUpdate(door,Blocks.AIR.defaultBlockState());
            s.level.setBlockAndUpdate(door.above(),Blocks.AIR.defaultBlockState());
            s.one.moveTo(s.pad.west(1),0,0);
            s.order(Items.EMERALD,6);
        }).thenWaitUntil(()->complete(t,s)).thenExecute(()->{
            t.assertTrue(lessons.routeCost(s.pad,west)<5 && s.sink.countItem(Items.EMERALD)==6
                    && s.store.countItem(Items.EMERALD)==2,"Did not relearn open road "+lessons.report());
            s.done();
        }).thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="learn_limits",timeoutTicks=240)
    public static void costsFadeAndStayScoped(GameTestHelper t) {
        var s=new Site(t,213);
        var h=s.lead;
        var lessons=h.mind.lessons;
        var a=s.pad.west(6);
        var b=s.pad.east(8);
        lessons.route(s.pad.south(),a,true,95);
        lessons.route(s.pad.south(),b,true,25);
        var plan=new SupplyPlan(s.level,h,SupplyPlan.Need.TOOL,"new tools",s.pad);
        h.moveTo(s.pad.south(),0,0);
        var choice=plan.add("west",a).add("east",b).choose();
        t.assertTrue(choice!=null && choice.pos().equals(b),"Short but slow road selected");
        lessons.feedback(s.one,Job.MAKE,true,30,30);
        lessons.feedback(s.two,Job.MAKE,true,140,30);
        t.assertTrue(lessons.colleague(s.one.getUUID(),Job.MAKE)<lessons.colleague(s.two.getUUID(),Job.MAKE)
                && lessons.colleague(s.one.getUUID(),Job.HAUL)==0,"No skill or timing discrimination");
        for(int i=0;i<80;i++) lessons.production("test:"+i,true,25);
        var journal=h.getPersistentData().getCompound("WorkLessons");
        t.assertTrue(journal.getCompound("Plan").size()==32,"Memory not bounded");
        var entry=journal.getCompound("Plan").getCompound("test:79");
        t.assertTrue(lessons.method("test:79")<0,"No method memory");
        entry.putLong("When",s.level.getGameTime()-48000);
        t.assertTrue(lessons.method("test:79")==0,"Obsolete method stayed active");
        journal.putUUID("Team",java.util.UUID.randomUUID());
        t.assertTrue(lessons.routeCost(s.pad.south(),a)==0 && lessons.colleague(s.one.getUUID(),Job.MAKE)==0
                && lessons.report().isEmpty(),"Leaked old team information");
        s.done();
        t.succeed();
    }
}
