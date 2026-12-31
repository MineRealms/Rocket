package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class ReasoningNinetyTests {
    @GameTest(template="hand_meadow",batch="retain_causes")
    public static void interruptionsAreEvidenceOnly(GameTestHelper t) {
        var h=(HandEntity)t.spawn(EntityType.VILLAGER,new BlockPos(2,1,2));
        var task=new NpcTask(h);
        var site=h.blockPosition().north();
        task.begin("SUPPLY",site,"RESIDENT");
        task.action(NpcTask.Action.FETCH);
        task.missing(Items.SPRUCE_STAIRS,3);
        task.begin("FIRE",site.west(),"SETTLEMENT");
        task.begin("TNT",site.east(),"SETTLEMENT");
        task.end(NpcTask.Outcome.SUCCESS,NpcTask.Reason.NONE);
        var saved=h.saveWithoutId(new CompoundTag());
        h.discard();
        var other=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        other.load(saved);
        task=new NpcTask(other);
        task.begin("SUPPLY",site,"SETTLEMENT");
        t.assertTrue(!NpcDeliberation.report(other).contains("stairs"),"Unrelated issuer reused a shortage");
        task.begin("SUPPLY",site,"RESIDENT");
        t.assertTrue(NpcDeliberation.report(other).contains("spruce_stairs ×3")
                && !other.getPersistentData().getCompound(NpcTask.KEY).contains("Need") && other.jobs.freight.isEmpty(),
                "Lost the lead or converted it to a withdrawal");
        task.end(NpcTask.Outcome.FAILED,NpcTask.Reason.UNREACHABLE);
        double risk=NpcReasoning.risk(other,"SUPPLY",site);
        for (int i=0;i<50;i++) NpcReasoning.failed(other,"SUPPLY",site,NpcReasoning.Cause.PATH);
        t.assertTrue(risk>0 && NpcReasoning.risk(other,"SUPPLY",site)==risk
                && NpcReasoning.risk(other,"REPAIR",site)==0,"Repeated polls biased a different goal");
        task.begin("SUPPLY",site,"RESIDENT");
        task.end(NpcTask.Outcome.SUCCESS,NpcTask.Reason.NONE);
        t.assertTrue(NpcReasoning.risk(other,"SUPPLY",site)==0
                && NpcDeliberation.report(other).contains("问题解决"),"Live correction ignored");
        for (int i=0;i<96;i++) NpcReasoning.failed(other,"HAUL",site.east(i),NpcReasoning.Cause.PATH);
        t.assertTrue(other.getPersistentData().getCompound("AstraDeliberation").getList("Evidence",10).size()==10,"Unbounded evidence");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="order_checkpoint")
    public static void sameTicketNewProgress(GameTestHelper t) {
        var l=t.getLevel();
        var data=BandData.get(l);
        var team=new BandData.Band(UUID.randomUUID());
        data.add(team);
        var at=t.absolutePos(new BlockPos(4,1,4));
        var worker=CrewOrderTests.hand(l,team,at,BandData.Profession.TRADER);
        CrewOrders.start(team,team.commander,worker,null,new ItemStack(Items.COPPER_INGOT),16);
        var work=new CrewOrder(l,worker,team);
        work.bag.setItem(0,new ItemStack(Items.COPPER_INGOT,4));
        for (String cause:List.of("缺氧","缺氧","治疗","饥饿")) Continuity.suspend(worker,team,true,cause);
        var saved=worker.saveWithoutId(new CompoundTag());
        var copy=(HandEntity)EntityType.VILLAGER.create(l);
        copy.load(saved);
        work.job.putInt("Pending",6);
        var resumed=new CrewOrder(l,copy,team);
        Continuity.review(resumed);
        Continuity.review(resumed);
        var line=work.actor.getString("LastResume");
        t.assertTrue(work.actor.getInt("Resumes")==1 && line.contains("缺氧、治疗、饥饿") && line.contains("进度已变")
                && resumed.bag.countItem(Items.COPPER_INGOT)==4 && line.contains("待收 6"),"Lost check point "+line);
        Continuity.suspend(copy,team,true,"治疗");
        work.job.putUUID("Id",UUID.randomUUID());
        Continuity.review(new CrewOrder(l,copy,team));
        t.assertTrue(work.actor.getInt("Resumes")==1,"Cancelled ticket was resumed");
        worker.discard();
        data.removeHand(team,worker.getUUID());
        data.removeEmptyBand(team);
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="safe_handoff")
    public static void noRemoteOrUnlicensedTransfer(GameTestHelper t) {
        var l=t.getLevel();
        var data=BandData.get(l);
        var team=new BandData.Band(UUID.randomUUID());
        data.add(team);
        var at=t.absolutePos(new BlockPos(3,1,3)).atY(192);
        var donor=CrewOrderTests.hand(l,team,at,BandData.Profession.TRADER);
        var peer=CrewOrderTests.hand(l,team,at.east(2),BandData.Profession.WARDEN);
        var board=new CompoundTag();
        for (var actor:List.of(donor,peer)) {
            var kit=new CompoundTag();
            kit.putUUID("Team",team.commander);
            kit.putUUID("Issuer",team.commander);
            actor.getPersistentData().put(Response.KEY,kit);
            board.putUUID(actor.getStringUUID(),actor.getUUID());
        }
        team.workOrder.put("Responders",board);
        var a=donor.getPersistentData().getCompound(Response.KEY);
        var b=peer.getPersistentData().getCompound(Response.KEY);
        a.put("Supply",new ItemStack(Items.WATER_BUCKET).save(NeoCivilCompat.REGISTRIES));
        var target=at.north();
        var action=new ReliefRoute.Move(donor,peer,0);
        java.util.function.BooleanSupplier move=()->ReliefRoute.pass(l,team,action,"Supply","供水",target,s->s.is(Items.WATER_BUCKET));
        l.setBlockAndUpdate(at.east().above(),Blocks.STONE.defaultBlockState());
        t.assertTrue(!move.getAsBoolean(),"Passed through wall");
        l.removeBlock(at.east().above(),false);
        b.putUUID("Issuer",UUID.randomUUID());
        t.assertTrue(!move.getAsBoolean() && a.contains("Supply") && !b.contains("Supply"),"Revoked worker accepted");
        b.putUUID("Issuer",team.commander);
        t.assertTrue(move.getAsBoolean() && !move.getAsBoolean() && !a.contains("Supply")
              && NeoCivilCompat.item(b.getCompound("Supply")).is(Items.WATER_BUCKET),"Lost or duplicated supply");
        t.assertTrue(!ReliefRoute.pass(l,team,new ReliefRoute.Move(peer,donor,0),"Supply","供水",target,null),"Ping pong");
        for (var actor:List.of(donor,peer)) { actor.discard(); data.removeHand(team,actor.getUUID()); }
        data.removeEmptyBand(team);
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="right_sized_plan")
    public static void usefulYieldCountsOnlyOrderedUnits(GameTestHelper t) {
        t.assertTrue(FactoryReview.usefulYield(64,1)==1 && FactoryReview.usefulYield(4,6)==3
            && FactoryReview.usefulYield(.25,3)==.25 && FactoryReview.usefulYield(1000,1500)==750,"Surplus distorted cost");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="responder_range")
    public static void keepOnlySpareForLocalEngineer(GameTestHelper t) {
        var actor=(HandEntity)t.spawn(EntityType.VILLAGER,new BlockPos(2,1,2));
        var home=actor.blockPosition();
        var store=home.east(2).south();
        var regulator=home.east(5).south();
        actor.restrictTo(home,1);
        t.assertTrue(Watch.canServe(actor,store) && !Watch.canServe(actor,regulator),
            "Access to emergency barrel does not imply the station can be reached");
        actor.restrictTo(home.east(3),1);
        t.assertTrue(Watch.canServe(actor,store) && Watch.canServe(actor,regulator),"Eligible engineer excluded");
        actor.clearRestriction();
        t.assertTrue(Watch.canServe(actor,regulator),"Idle mobile helper excluded");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="relay_grid",timeoutTicks=1000)
    public static void blockedFuelCarrierRecovers(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) GeneratorChecks.run(t,true);
        else t.succeed();
    }
}
