package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.*;
import net.minecraft.core.registries.BuiltInRegistries;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class DockTests {
    @GameTest(template="hand_meadow",batch="dock_stairs",timeoutTicks=740)
    public static void blockedStairs(GameTestHelper t) {
        var s=new SiteTeamTests.Site(t,251);
        var p=s.base;
        s.level.setDayTime(2000);
        s.stone(p.offset(-2,-1,-4),p.offset(11,-1,4));
        for (var at:BlockPos.betweenClosed(p.offset(-2,0,-4),p.offset(11,6,4)))
            s.level.setBlockAndUpdate(at,Blocks.AIR.defaultBlockState());
        s.stone(p.offset(3,0,-4),p.offset(3,0,4));
        s.stone(p.offset(4,0,-4),p.offset(11,1,4));
        s.stone(p.offset(4,2,-4),p.offset(4,5,4));
        var gate=p.offset(4,2,0);
        var side=gate.south(3);
        var h=s.hire(p);
        var stock=CrewOrderTests.box(s.level,s.band,"仓库",p.west(),new ItemStack(Items.IRON_INGOT,8));
        var sink=CrewOrderTests.box(s.level,s.band,"交付箱",p.offset(9,2,0),ItemStack.EMPTY);
        CrewOrders.start(s.band,s.band.commander,h,null,new ItemStack(Items.IRON_INGOT),6);
        var job=s.band.workOrder.getCompound("Job");
        job.putBoolean("HaulOnly",true);
        job.putString("Stage","现货");
        job.putInt("Need",6);
        long[] blocked={-1};
        boolean[] detour={false};
        t.onEachTick(()->{
            if (!job.getBoolean("Active")) return;
            t.assertTrue(s.level.getBlockState(gate).is(Blocks.STONE),"Worker removed a wall");
            t.assertTrue(stock.countItem(Items.IRON_INGOT)+h.jobs.freight.countItem(Items.IRON_INGOT)
                    +sink.countItem(Items.IRON_INGOT)==8,"Lost or duplicated stock");
            var a=job.getCompound("A");
            if (blocked[0]<0 && a.getString("LastAlert").contains("无安全通道")) {
                t.assertTrue(h.jobs.freight.countItem(Items.IRON_INGOT)==6,"Route failure lost the bag");
                blocked[0]=s.level.getGameTime();
                var receipt=new CompoundTag();
                h.jobs.save(receipt);
                h.jobs.load(receipt);
            }
            if (blocked[0]>=0 && s.level.getGameTime()-blocked[0]>=36 && !detour[0]) {
                s.level.setBlockAndUpdate(side,Blocks.AIR.defaultBlockState());
                s.level.setBlockAndUpdate(side.above(),Blocks.AIR.defaultBlockState());
                detour[0]=true;
            }
        });
        t.succeedWhen(()->{
            t.assertTrue(!job.getBoolean("Active"),"Waiting for bypass "+job.getCompound("A"));
            t.assertTrue(detour[0] && h.jobs.freight.isEmpty() && stock.countItem(Items.IRON_INGOT)==2
                    && sink.countItem(Items.IRON_INGOT)==6 && s.level.getBlockState(gate).is(Blocks.STONE),
                    "Delivery or barrier changed");
            s.close();
        });
    }

    private static String borrow(CrewOrder w,Item item) {
        return w.fetch(SupplyPlan.Need.CUTTER,"接电",new String[]{"工具箱"},"工具箱",it->it.is(item),1,8,false);
    }

    @GameTest(template="hand_meadow",batch="dock_shared",timeoutTicks=90)
    public static void sharedCutter(GameTestHelper t) {
        var s=new SiteTeamTests.Site(t,264);
        var level=s.level;
        var p=s.base;
        s.stone(p.offset(-3,-1,-3),p.offset(3,-1,3));
        var data=BandData.get(level);
        var second=new BandData.Band(UUID.randomUUID());
        data.add(second);
        var a=s.hire(p.west());
        var b=CrewOrderTests.hand(level,second,p.east(),BandData.Profession.HAULER);
        a.setNoAi(true);
        b.setNoAi(true);
        var tool=ModList.get().isLoaded("gtceu")
                ? BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:steel_wire_cutter")) : Items.SHEARS;
        t.assertTrue(tool!=null && tool!=Items.AIR,"Missing cutter");
        var box=CrewOrderTests.box(level,s.band,"工具箱",p,new ItemStack(tool));
        t.assertTrue(HandStorage.forOrder(level,second,p)==null,"Uninvited crew admitted");
        t.assertTrue(DockPermit.sign(level,p,s.band,s.band.commander,second,"工具箱","邀请"),"No invite");
        t.assertTrue(HandStorage.forOrder(level,second,p)==null,"One-sided grant");
        t.assertTrue(DockPermit.sign(level,p,second,second.commander,s.band,"工具箱","接受"),"No acceptance");
        CrewOrders.start(s.band,s.band.commander,a,null,new ItemStack(Items.COPPER_INGOT),1);
        CrewOrders.start(second,second.commander,b,null,new ItemStack(Items.COPPER_INGOT),1);
        a.jobs.dispatchAfter=b.jobs.dispatchAfter=level.getGameTime()+120;
        var first=new CrewOrder(level,a,s.band);
        t.assertTrue("工具箱".equals(borrow(first,tool)) && box.isEmpty() && ToolReturn.out(level,p),"No loan");
        t.assertTrue(new CrewOrder(level,b,second).box("工具箱")==null,"Simultaneous use");
        var saved=new CompoundTag();
        a.jobs.save(saved);
        a.jobs.load(saved);
        a.setHealth(4);
        t.runAfterDelay(2,()->{
            var owner=new CrewOrder(level,a,s.band);
            var guest=new CrewOrder(level,b,second);
            t.assertTrue(owner.box("工具箱")==null,"Incumbent skipped queue");
            t.assertTrue(borrow(guest,tool)==null && guest.bag.isEmpty()
                    && guest.actor.getString("Message").contains("外借"),"Promised nonexistent cutter");
        });
        t.runAfterDelay(4,()->{
            var owner=new CrewOrder(level,a,s.band);
            var home=owner.box("工具箱");
            t.assertTrue(home!=null && owner.put(home,8,1)==1 && !ToolReturn.out(level,p),"No physical return");
        });
        t.runAfterDelay(6,()->{
            var guest=new CrewOrder(level,b,second);
            DockPermit.revoke(level,s.band,"工具箱");
            t.assertTrue(guest.box("工具箱")==null && box.countItem(tool)==1,"Revoked right reused");
            t.assertTrue(DockPermit.sign(level,p,s.band,s.band.commander,second,"工具箱","邀请")
                    && HandStorage.forOrder(level,second,p)==null,"Old consent reused");
            t.assertTrue(DockPermit.sign(level,p,second,second.commander,s.band,"工具箱","接受"),"Regrant rejected");
            t.assertTrue("工具箱".equals(borrow(guest,tool)) && guest.bag.countItem(tool)==1
                    && box.isEmpty() && a.jobs.freight.isEmpty(),"Not reused exactly once");
            t.assertTrue(guest.put(box,8,1)==1 && guest.bag.isEmpty() && box.countItem(tool)==1,"Missing return");
            data.removeHand(second,b.getUUID());
            b.discard();
            data.removeEmptyBand(second);
            s.close();
            t.succeed();
        });
    }

    @GameTest(template="hand_meadow",batch="dock_relay",timeoutTicks=560)
    public static void relay(GameTestHelper t) {
        var s=new SiteTeamTests.Site(t,255);
        var p=s.base;
        s.stone(p.offset(-4,-1,-4),p.offset(7,-1,4));
        // setChunkForced schedules the section load. Workshop must reject a
        // carrier that is not yet present in the level's UUID index.
        t.startSequence().thenWaitUntil(()->{
            for (var cell:java.util.List.of(p.west(2),p.west(),p,p.east(2),p.east(5)))
                t.assertTrue(s.level.isPositionEntityTicking(cell)
                        && s.level.areEntitiesLoaded(new net.minecraft.world.level.ChunkPos(cell).toLong()),
                        "Inactive relay section "+cell);
        }).thenExecute(()->indexedRelay(t,s));
    }

    private static void indexedRelay(GameTestHelper t,SiteTeamTests.Site s) {
        var p=s.base;
        var lead=s.hire(p);
        var h=s.hire(p.west());
        h.setNoAi(true);
        t.assertTrue(s.level.getEntity(lead.getUUID())==lead && s.level.getEntity(h.getUUID())==h,
                "Relay workers absent from entity index");
        var bench=CrewOrderTests.box(s.level,s.band,Workshop.BOX,p.east(2),ItemStack.EMPTY);
        var sink=CrewOrderTests.box(s.level,s.band,"交付箱",p.east(5),ItemStack.EMPTY);
        var source=CrewOrderTests.box(s.level,s.band,"仓库",p.west(2),new ItemStack(Items.GOLD_INGOT,7));
        CrewOrders.start(s.band,s.band.commander,lead,null,new ItemStack(Items.GOLD_INGOT),5);
        var order=new CrewOrder(s.level,lead,s.band);
        order.job.putBoolean("Cooperate",true);
        t.assertTrue(Workshop.begin(order,order.product,5,"交货"),"Could not issue request");
        var helper=new CompoundTag();
        helper.putUUID("Worker",h.getUUID());
        var claim=new CompoundTag();
        helper.put("Claim",claim);
        order.job.put("H1",helper);
        claim.putString("Task","送回");
        claim.putString("Site","仓库");
        claim.putLong("Heartbeat",order.now);
        var parcel=source.removeItem(0,5);
        h.jobs.freight.setItem(5,parcel);
        claim.put("Reserved",parcel.save(NeoCivilCompat.REGISTRIES));
        claim.put("Item",parcel.copyWithCount(4).save(NeoCivilCompat.REGISTRIES));
        h.setHealth(4);
        Workshop.tick(order);
        t.assertTrue(order.bag.isEmpty(),"Claim quantity mismatch ignored");
        claim.put("Item",parcel.save(NeoCivilCompat.REGISTRIES));
        order.job.putUUID("Issuer",UUID.randomUUID());
        Workshop.tick(order);
        t.assertTrue(order.bag.isEmpty(),"Unauthorised transfer");
        order.job.putUUID("Issuer",s.band.commander);
        Workshop.tick(order);
        t.assertTrue(order.bag.countItem(Items.GOLD_INGOT)==5 && h.jobs.freight.isEmpty()
                && !order.job.contains("H1") && order.actor.getCompound("Claim").hasUUID("Relay"),"Missing physical handoff");
        var tag=new CompoundTag();
        lead.jobs.save(tag);
        lead.jobs.load(tag);
        s.band.workOrder.put("Job",order.job.copy());
        t.succeedWhen(()->{
            var job=s.band.workOrder.getCompound("Job");
            t.assertTrue(!job.getBoolean("Active"),"Waiting on relay "+job.getCompound("A"));
            t.assertTrue(source.countItem(Items.GOLD_INGOT)==2 && job.getInt("RelayCount")==1 && job.getInt("Hauled")==5
                    && bench.isEmpty() && sink.countItem(Items.GOLD_INGOT)==5 && lead.jobs.freight.isEmpty(),"Duplicate receipt");
            s.close();
        });
    }
}
