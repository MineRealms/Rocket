package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcStoragePath;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class DockFlowTests {
    private static SiteTeamTests.Site pad(GameTestHelper t,int y) {
        var s=new SiteTeamTests.Site(t,y);
        s.level.setDayTime(2000);
        s.stone(s.base.offset(-7,-1,-4),s.base.offset(8,-1,4));
        for(var pos:BlockPos.betweenClosed(s.base.offset(-7,0,-4),s.base.offset(8,3,4)))
            s.level.setBlockAndUpdate(pos,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        return s;
    }

    @GameTest(template="hand_meadow",batch="dock_priority",timeoutTicks=100)
    public static void fairQueue(GameTestHelper t) {
        var s=pad(t,237);
        var level=s.level;
        var pos=s.base;
        CrewOrderTests.box(level,s.band,"仓库",pos,new ItemStack(Items.BREAD,4));
        var first=s.hire(pos.north());
        var worker=s.hire(pos.east());
        var nurse=s.hire(pos.west());
        var aid=s.hire(pos.south());
        var third=s.hire(pos.north().west());
        s.workers.forEach(h->h.setNoAi(true));
        t.assertTrue(HandJobs.turn(level,pos,first),"Cannot access idle dock");
        t.assertTrue(!HandJobs.turn(level,pos,worker) && !HandJobs.turn(level,pos,nurse,true)
                && !HandJobs.turn(level,pos,aid,true) && !HandJobs.turn(level,pos,third,true),"Duplicate transaction");
        t.assertTrue(nurse.getUUID().equals(NpcStoragePath.ahead(level,pos)),"Urgent care did not receive priority");
        t.runAfterDelay(1,()->t.assertTrue(HandJobs.turn(level,pos,nurse,true),"First emergency blocked"));
        t.runAfterDelay(2,()->t.assertTrue(HandJobs.turn(level,pos,aid,true),"Second emergency blocked"));
        t.runAfterDelay(3,()->t.assertTrue(!HandJobs.turn(level,pos,third,true) && HandJobs.turn(level,pos,worker),
                "Routine worker starved by emergency arrivals"));
        t.runAfterDelay(4,()->{
            t.assertTrue(HandJobs.turn(level,pos,third,true),"Queued emergency dropped");
            s.close();
            t.succeed();
        });
    }

    @GameTest(template="hand_meadow",batch="dock_route",timeoutTicks=600)
    public static void busyDetour(GameTestHelper t) {
        var s=pad(t,243);
        var p=s.base;
        var level=s.level;
        var runner=s.hire(p);
        var near=p.east(3);
        var far=p.west(5);
        var sink=p.north(3);
        var other=s.hire(near.south());
        other.setNoAi(true);
        var stock=CrewOrderTests.box(level,s.band,"仓库",near,new ItemStack(Items.GOLD_INGOT,7));
        var spare=CrewOrderTests.box(level,s.band,"仓库2",far,new ItemStack(Items.GOLD_INGOT,7));
        var dest=CrewOrderTests.box(level,s.band,"交付箱",sink,ItemStack.EMPTY);
        var item=new ItemStack(Items.GOLD_INGOT);
        var keep=new CompoundTag();
        var row=(CompoundTag)item.save(NeoCivilCompat.REGISTRIES);
        row.putString("Box","仓库2");
        row.putInt("Min",1);
        keep.put("K",row);
        s.band.workOrder.put("Keep",keep);
        var plan=new SupplyPlan(level,runner,SupplyPlan.Need.STOCK,"test",sink).add("仓库",near).add("仓库2",far);
        t.assertTrue(near.equals(plan.choose().pos()),"Unoccupied near source ignored");
        t.assertTrue(HandJobs.lease(level,GlobalPos.of(level.dimension(),near),other),"No active lease");
        t.assertTrue(near.equals(plan.choose().pos()),"Unnecessary reversal during stabilisation");
        t.assertTrue(DockRoute.oxygenSeconds(5,5,10,0)<DockRoute.oxygenSeconds(5,5,10,60),"Queue ignored in oxygen budget");
        t.runAfterDelay(14,()->{
            t.assertTrue(HandJobs.lease(level,GlobalPos.of(level.dimension(),near),other),"Lease did not renew");
            var check=new SupplyPlan(level,runner,SupplyPlan.Need.STOCK,"test",sink)
                    .add("仓库",near).add("仓库2",far);
            t.assertTrue(far.equals(check.choose().pos()),"Did not change high-cost dock");
            CrewOrders.start(s.band,s.band.commander,runner,null,item,6);
            var job=s.band.workOrder.getCompound("Job");
            job.putInt("Need",6);
            job.putString("Stage","现货");
        });
        t.succeedWhen(()->{
            var job=s.band.workOrder.getCompound("Job");
            t.assertTrue(job.contains("Stage") && !job.getBoolean("Active"),"Delivery pending "+job.getCompound("A"));
            var witness=job.getCompound("Evidence").getCompound("仓库2");
            t.assertTrue(witness.hasUUID("Who") && witness.getUUID("Who").equals(runner.getUUID())
                    && witness.getInt("Stock")==7 && witness.getInt("Keep")==1
                    && stock.countItem(Items.GOLD_INGOT)==7 && spare.countItem(Items.GOLD_INGOT)==1
                    && dest.countItem(Items.GOLD_INGOT)==6 && runner.jobs.freight.isEmpty(),"Bad source or receipt "+witness);
            HandJobs.release(level,other);
            s.close();
        });
    }

    private static String cutter(CrewOrder w,Item tool) {
        return w.fetch(SupplyPlan.Need.CUTTER,"接电",new String[]{"工具箱"},"工具箱",i->i.is(tool),1,8,false);
    }

    @GameTest(template="hand_meadow",batch="dock_cycle",timeoutTicks=160)
    public static void crossTeamCycle(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) { t.succeed(); return; }
        var s=pad(t,249);
        var p=s.base;
        var level=s.level;
        var data=BandData.get(level);
        var team=new BandData.Band(UUID.randomUUID());
        data.add(team);
        var a=s.hire(p.west());
        var b=CrewOrderTests.hand(level,team,p.east(),BandData.Profession.WARDEN);
        var helper=s.hire(p.north());
        var cart=p.south();
        var tool=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:steel_wire_cutter"));
        var tools=CrewOrderTests.box(level,s.band,"工具箱",p,new ItemStack(tool));
        var supplies=CrewOrderTests.box(level,s.band,"备件箱",cart,new ItemStack(Items.MINECART));
        for (String key:java.util.List.of("工具箱","备件箱")) {
            var at=key.equals("工具箱")?p:cart;
            t.assertTrue(DockPermit.sign(level,at,s.band,s.band.commander,team,key,"邀请")
                    && DockPermit.sign(level,at,team,team.commander,s.band,key,"接受"),"Sharing refused");
        }
        LineOrders.start(s.band,s.band.commander,a,LinePlan.preset("拉丝线","mv"),1);
        CrewOrders.start(team,team.commander,b,null,new ItemStack(Items.IRON_INGOT),1);
        a.jobs.dispatchAfter=b.jobs.dispatchAfter=level.getGameTime()+150;
        var owner=new CrewOrder(level,a,s.band);
        owner.stage("还钳");
        t.assertTrue("工具箱".equals(cutter(owner,tool)) && tools.isEmpty(),"No physical cutter");
        owner.job.putString("ToolBox","工具箱");
        owner.job.putLong("ToolHome",p.asLong());
        var lease=GlobalPos.of(level.dimension(),cart);
        t.assertTrue(HandJobs.lease(level,lease,b),"Cart was not reserved");
        t.assertTrue(owner.box("备件箱")==null,"Bypassed second team's cart reservation");
        t.runAfterDelay(2,()->{
            var guest=new CrewOrder(level,b,team);
            t.assertTrue(cutter(guest,tool)==null && guest.bag.isEmpty(),"Duplicate cutter");
            t.assertTrue(b.jobs.traffic.releases()==1 && HandJobs.holder(level,cart)==null
                    && !HandJobs.lease(level,lease,b),"Unresolved wait cycle or immediate reacquisition");
            var foreman=new CrewOrder(level,a,s.band);
            t.assertTrue(foreman.box("备件箱")!=null && supplies.countItem(Items.MINECART)==1
                    && foreman.bag.countItem(tool)==1,"Cycle resolution seized cargo");
            a.setHealth(4);
            owner.job.putUUID("Issuer",UUID.randomUUID());
            t.assertTrue(!ToolReturn.interrupted(level,a,s.band) && a.jobs.freight.countItem(tool)==1,"Revoked handover");
            owner.job.putUUID("Issuer",s.band.commander);
            owner.actor.remove("ReliefAfter");
            t.assertTrue(ToolReturn.interrupted(level,a,s.band) && a.jobs.freight.isEmpty()
                    && helper.jobs.freight.countItem(tool)==1 && helper.getUUID().equals(ToolReturn.holder(level,p)),
                    "Missing physical relief "+owner.actor);
            var saved=new CompoundTag();
            helper.jobs.save(saved);
            helper.jobs.load(saved);
            s.band.workOrder.put("Job",owner.job.copy());
        });
        t.succeedWhen(()->{
            var job=s.band.workOrder.getCompound("Job");
            t.assertTrue(!job.getBoolean("Active"),"Waiting for return "+job.getCompound("A"));
            t.assertTrue(job.getInt("ToolRelays")==1 && a.jobs.freight.isEmpty() && helper.jobs.freight.isEmpty()
                    && tools.countItem(tool)==1 && supplies.countItem(Items.MINECART)==1 && b.jobs.freight.isEmpty(),
                    "Unbalanced relief");
            data.removeHand(team,b.getUUID());
            b.discard();
            data.removeEmptyBand(team);
            s.close();
        });
    }
}
