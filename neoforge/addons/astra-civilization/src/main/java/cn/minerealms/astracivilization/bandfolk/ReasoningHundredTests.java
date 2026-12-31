package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class ReasoningHundredTests {
    @GameTest(template="hand_meadow",batch="long_commitment")
    public static void dormantTasksRequireRealOffers(GameTestHelper t) {
        var h=(HandEntity)t.spawn(EntityType.VILLAGER,new BlockPos(2,1,2));
        var base=h.blockPosition();
        var task=new NpcTask(h);
        for (int i=0;i<51;i++) {
            task.begin("REPAIR",base.east(i),"SETTLEMENT");
            task.missing(Items.SPRUCE_STAIRS,i+1);
        }
        var d=h.getPersistentData().getCompound("AstraDeliberation");
        var archived=d.getList("Deferred",10);
        t.assertTrue(archived.size()==12 && d.getList("Paused",10).size()==4,"Unbounded deferred work");
        long now=t.getLevel().getGameTime();
        archived.getCompound(0).putLong("When",now-15*24000L);
        archived.getCompound(1).putLong("When",now-9*24000L);
        var saved=h.saveWithoutId(new CompoundTag());
        var target=BlockPos.of(archived.getCompound(1).getLong("Site"));
        var stale=BlockPos.of(archived.getCompound(0).getLong("Site"));
        h.discard();
        var copy=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        copy.load(saved);
        task=new NpcTask(copy);
        task.end(NpcTask.Outcome.INTERVENED,NpcTask.Reason.PLAYER);
        task.begin("REPAIR",stale,"SETTLEMENT");
        task.end(NpcTask.Outcome.SUCCESS,NpcTask.Reason.NONE);
        task.begin("REPAIR",target,"OTHER");
        var work=copy.getPersistentData().getCompound(NpcTask.KEY);
        t.assertTrue(!work.contains("Resumed"),"Expired or wrong origin");
        task.end(NpcTask.Outcome.INTERVENED,NpcTask.Reason.PLAYER);
        task.begin("REPAIR",target,"SETTLEMENT");
        String msg=NpcDeliberation.report(copy);
        t.assertTrue(work.getLong("Resumed")==1 && !work.contains("Need") && msg.contains("9 天")
                && msg.contains("spruce_stairs") && copy.jobs.freight.isEmpty(),"Lost dormant work "+msg);
        task.end(NpcTask.Outcome.SUCCESS,NpcTask.Reason.NONE);
        task.begin("REPAIR",target,"SETTLEMENT");
        t.assertTrue(work.getLong("Resumed")==1 && !NpcDeliberation.report(copy).contains("stairs"),"Consumed twice");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="manifest100")
    public static void sameCountsAreNotTheSameFreight(GameTestHelper t) {
        var level=t.getLevel();
        var bands=BandData.get(level);
        var team=new BandData.Band(UUID.randomUUID());
        bands.add(team);
        var home=t.absolutePos(new BlockPos(4,1,4));
        var h=CrewOrderTests.hand(level,team,home,BandData.Profession.HAULER);
        try {
            CrewOrders.start(team,team.commander,h,null,new ItemStack(Items.COPPER_INGOT),16);
            var order=new CrewOrder(level,h,team);
            var load=new ItemStack(Items.COPPER_INGOT,4);
            order.bag.setItem(0,load);
            Continuity.suspend(h,team,true,"避险");
            load.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag().putString("Spec","new");
            Continuity.review(order);
            t.assertTrue(order.actor.getString("LastResume").contains("进度已变")
                    && order.bag.countItem(Items.COPPER_INGOT)==4,"Same count masked changed spec");
            Continuity.suspend(h,team,true,"治疗");
            order.bag.setItem(0,new ItemStack(Items.IRON_INGOT,4));
            Continuity.review(order);
            t.assertTrue(order.actor.getString("LastResume").contains("进度已变")
                    && order.bag.countItem(Items.IRON_INGOT)==4,"Same count masked changed item");
            Continuity.suspend(h,team,true,"治疗");
            Continuity.review(order);
            t.assertTrue(order.actor.getInt("Resumes")==3 && !order.actor.getString("LastResume").contains("进度已变")
                    && order.bag.countItem(Items.IRON_INGOT)==4,"Unchanged freight caused a false warning");
        } finally {
            h.discard();
            bands.removeHand(team,h.getUUID());
            bands.removeEmptyBand(team);
        }
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="causes100")
    public static void revisePhysicalObstacleOnly(GameTestHelper t) {
        var actor=(HandEntity)t.spawn(EntityType.VILLAGER,new BlockPos(2,1,2));
        var at=actor.blockPosition().east();
        for (int i=0;i<30;i++) {
            var a=at.offset(i%3-1,0,i/3%3-1);
            NpcReasoning.failed(actor,"SUPPLY",a,NpcReasoning.Cause.PATH);
            NpcReasoning.failed(actor,"SUPPLY",a,NpcReasoning.Cause.PATH);
            t.assertTrue(NpcReasoning.approachCost(actor,"HAUL",a)==0,"Same-tick duplicate transferred");
            var rows=actor.getPersistentData().getCompound("AstraDeliberation").getList("Evidence",10);
            rows.getCompound(rows.size()-1).putLong("Time",t.getLevel().getGameTime()-40);
            NpcReasoning.failed(actor,"SUPPLY",a,NpcReasoning.Cause.PATH);
            t.assertTrue(NpcReasoning.approachCost(actor,"HAUL",a)>0
                    && NpcReasoning.approachCost(actor,"HAUL",a.above(3))==0,"Stair or site collision");
            NpcReasoning.verified(actor,"HAUL",a);
            t.assertTrue(NpcReasoning.approachCost(actor,"HAUL",a)==0 && NpcReasoning.risk(actor,"SUPPLY",a)>0,
                    "Other work may cancel an analogy but cannot certify the suspended order");
            NpcReasoning.failed(actor,"SUPPLY",a,NpcReasoning.Cause.ACCESS);
            t.assertTrue(NpcDeliberation.report(actor).contains("缺少权限") && NpcReasoning.approachCost(actor,"HAUL",a)==0,
                    "Transferred a grant");
            NpcReasoning.verified(actor,"SUPPLY",a);
        }
        actor.discard();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="reserve100")
    public static void sameKitDifferentReach(GameTestHelper t) {
        var a=(HandEntity)t.spawn(EntityType.VILLAGER,new BlockPos(2,1,2));
        var b=(HandEntity)t.spawn(EntityType.VILLAGER,new BlockPos(3,1,2));
        var team=List.<net.minecraft.world.entity.PathfinderMob>of(a,b);
        for (var member:team) {
            var kit=new CompoundTag();
            kit.put("Stock",new ItemStack(Items.COPPER_INGOT).save(NeoCivilCompat.REGISTRIES));
            member.getPersistentData().put(Response.KEY,kit);
        }
        var here=b.blockPosition();
        var rng=new java.util.Random(73091);
        for (int i=0;i<30;i++) {
            var far=here.relative(net.minecraft.core.Direction.from2DDataValue(rng.nextInt(4)),10+rng.nextInt(12));
            var local=i%2==0?a:b;
            var rover=i%2==0?b:a;
            local.restrictTo(here,3);
            rover.clearRestriction();
            var round=new CrewBrain(new CompoundTag(),i);
            round.propose(CrewBrain.Goal.MAKE,0,"Stock",here,()->{
                t.assertTrue(round.opportunity(rover,team,"Stock")>round.opportunity(local,team,"Stock"),
                        "Dispatched sole eligible courier on local work");
            });
            round.propose(CrewBrain.Goal.MAKE,0,"Stock",far,()->{});
            round.run();
        }
        a.discard(); b.discard();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="cycle100")
    public static void productionTransferNeedsCleanCycles(GameTestHelper t) {
        var book=new CompoundTag();
        for (int i=0;i<4;i++) {
            var lot=new CompoundTag();
            lot.putLong("At",11); lot.putString("World","a"); lot.putString("Layout","same");
            lot.putInt("BaseTime",100); lot.putLong("Started",40+i*160);
            lot.putString("Recipe","wire");
            lot.putBoolean("Interrupted",i==1);
            FactoryReview.review(book,lot,168+i*160,true);
            FactoryReview.review(book,lot,168+i*160,true);
            int extra=FactoryReview.overhead(book,"a",11,"cable","same",700,100);
            t.assertTrue((i==3?extra>0 && extra<=28:extra==0)
                    && FactoryReview.overhead(book,"a",11,"cable","changed",700,100)==0
                    && FactoryReview.overhead(book,"b",11,"cable","same",700,100)==0
                    && FactoryReview.overhead(book,"a",11,"wire","same",700,100)==0
                    && FactoryReview.overhead(book,"a",11,"cable","same",50000,100)==0,"Unsafe time transfer "+extra);
        }
        t.succeed();
    }
}
