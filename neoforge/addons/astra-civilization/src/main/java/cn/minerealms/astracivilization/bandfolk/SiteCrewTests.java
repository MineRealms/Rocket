package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.*;
import static cn.minerealms.astracivilization.bandfolk.SiteTeamTests.Site;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class SiteCrewTests {
    private static LinePlan stacked(Site s,int n) {
        var cells=new ArrayList<LinePlan.Cell>();
        var mill=LinePlan.resolve("gtceu:lv_wiremill");
        for (int y=0;y<2;y++) for (int i=0;i<n;i++) {
            var at=s.base.offset((i%6)*2-5,y,-3*(i/6));
            cells.add(new LinePlan.Cell(at,y==0 ? Blocks.BARREL : mill,Direction.NORTH,Direction.SOUTH,false,-1,0));
        }
        return new LinePlan("双层车间",cells);
    }

    @GameTest(template="hand_meadow",batch="site_elevated",timeoutTicks=3800)
    public static void elevatedCompany(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) { t.succeed();return; }
        var s=new Site(t,299);
        var floor=s.base;
        s.stone(floor.offset(-9,-1,-13),floor.offset(9,-1,12));
        var plan=stacked(s,24);
        var box=CrewOrderTests.box(s.level,s.band,LineOrders.BOX,floor.south(4),new ItemStack(Blocks.BARREL,24));
        var mill=plan.cells().get(24).block();
        box.setItem(1,new ItemStack(mill,24));
        for (int i=0;i<24;i++) s.hire(floor.offset(i%6-2,0,5+i/6));
        t.assertTrue(LineWork.obstacles(s.level,s.band,s.issuer,plan).isEmpty(),"Missed planned support");
        var book=s.band.workOrder;
        long[] started={-1};
        boolean[] snapshot={false};
        t.runAfterDelay(4,()->{
            LineOrders.start(s.band,s.issuer.getUUID(),s.workers.get(0),plan,24);
            var job=book.getCompound("Job");
            started[0]=s.level.getGameTime();
            t.assertTrue(job.getInt("SiteSize")==24,"Incomplete recruitment "+job.getInt("SiteSize"));
            var sectors=job.getByteArray("SiteZones");
            for (int i=0;i<24;i++) {
                t.assertTrue(sectors[i]==sectors[i+24],"Support split between sectors");
                t.assertTrue(CrewOrder.assigned(s.level,s.workers.get(i)),"Builder not on duty "+i);
            }
        });
        t.onEachTick(()->{
            if (started[0]<0) return;
            var job=book.getCompound("Job");
            var remaining=LineSite.remaining(job,plan);
            int barrels=box.countItem(Blocks.BARREL.asItem()),mills=box.countItem(mill.asItem());
            for (var h:s.workers) {
                barrels+=h.jobs.freight.countItem(Blocks.BARREL.asItem());
                mills+=h.jobs.freight.countItem(mill.asItem());
                var role=LineSite.extraRole(job,h.getUUID());
                if (!snapshot[0] && role!=null && !h.jobs.freight.isEmpty()) {
                    var old=h.jobs.freight.countItem(mill.asItem());
                    var state=new CompoundTag();
                    h.jobs.save(state);
                    h.jobs.load(state);
                    var copy=BandData.load(BandData.get(s.level).save(NeoCivilCompat.REGISTRIES)).owned(s.band.commander);
                    var restored=copy.workOrder.getCompound("Job");
                    t.assertTrue(restored.equals(job) && role.equals(Workshop.role(restored,h.getUUID()))
                            && h.jobs.freight.countItem(mill.asItem())==old,"Lost sector or cargo on reload");
                    snapshot[0]=true;
                }
            }
            t.assertTrue(barrels==remaining.getOrDefault(Blocks.BARREL,0)
                    && mills==remaining.getOrDefault(mill,0),"Material mismatch "+barrels+"/"+mills);
        });
        t.succeedWhen(()->{
            var job=book.getCompound("Job");
            t.assertTrue(started[0]>=0 && !job.getBoolean("Active"),CrewOrders.summary(book));
            t.assertTrue(snapshot[0] && job.getInt("Placed")==48 && box.isEmpty(),"Partial build");
            for (String slot:LineSite.slots(job))
                t.assertTrue(job.getCompound(slot).getInt("Built")==2,"Wrong sector "+slot);
            for (var h:s.workers) t.assertTrue(h.jobs.freight.isEmpty() && !CrewOrder.assigned(s.level,h),"Still assigned");
            for (var c:plan.cells()) t.assertTrue(LineGT.matches(s.level,c),"Mismatch "+c.pos());
            com.mojang.logging.LogUtils.getLogger().info("BAND_COMPANY_OK workers=24 built=48 levels=2 saved=true ticks={}",
                    s.level.getGameTime()-started[0]);
            s.close();
        });
    }

    @GameTest(template="hand_meadow",batch="site_cancel",timeoutTicks=400)
    public static void cancelCompany(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) { t.succeed();return; }
        var s=new Site(t,261);
        s.stone(s.base.offset(-8,-1,-5),s.base.offset(8,-1,9));
        var depot=s.base.south(4);
        var plan=stacked(s,4);
        var mill=plan.cells().get(4).block();
        var box=CrewOrderTests.box(s.level,s.band,LineOrders.BOX,depot,new ItemStack(Blocks.BARREL,4));
        box.setItem(1,new ItemStack(mill,4));
        for (var side:Direction.Plane.HORIZONTAL) s.hire(depot.relative(side));
        LineOrders.start(s.band,s.issuer.getUUID(),s.workers.get(0),plan,4);
        var job=s.band.workOrder.getCompound("Job");
        t.assertTrue(job.getInt("SiteSize")==4,"Order failed");
        var last=job.getCompound("S4").getUUID("Worker");
        var worker=s.workers.stream().filter(h->h.getUUID().equals(last)).findFirst().orElseThrow();
        t.startSequence().thenWaitUntil(()->t.assertTrue(!worker.jobs.freight.isEmpty(),"Fourth worker failed to load"))
                .thenExecute(()->{
                    var outstanding=LineSite.remaining(job,plan);
                    CrewOrders.command(s.issuer,"取消");
                    t.assertTrue(!job.getBoolean("Active") && job.getString("Stage").equals("取消"),"Cancellation denied");
                    for (var h:s.workers) t.assertTrue(h.jobs.freight.isEmpty() && !CrewOrder.assigned(s.level,h),"Stale freight");
                    var drops=s.level.getEntitiesOfClass(ItemEntity.class,new AABB(depot).inflate(16,2,16));
                    for (var block:List.of(Blocks.BARREL,mill)) {
                        int units=box.countItem(block.asItem());
                        for (var drop:drops) if (drop.getItem().is(block.asItem())) units+=drop.getItem().getCount();
                        t.assertTrue(units==outstanding.getOrDefault(block,0),"Cancellation cargo mismatch "+units);
                    }
                    s.close();
                }).thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="site_takeover",timeoutTicks=1400)
    public static void takeover(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) { t.succeed();return; }
        var s=new Site(t,248);
        s.stone(s.base.offset(-8,-1,-5),s.base.offset(8,-1,9));
        var depot=s.base.south(4);
        var plan=stacked(s,3);
        var box=CrewOrderTests.box(s.level,s.band,LineOrders.BOX,depot,new ItemStack(Blocks.BARREL,3));
        box.setItem(1,new ItemStack(plan.cells().get(3).block(),3));
        var lead=s.hire(depot.south());
        s.hire(depot.east());
        s.hire(depot.west());
        LineOrders.start(s.band,s.issuer.getUUID(),lead,plan,3);
        var job=s.band.workOrder.getCompound("Job");
        t.assertTrue(job.getInt("SiteSize")==3,"Missing crew member");
        var id=job.getCompound("S3").getUUID("Worker");
        var other=s.workers.stream().filter(h->h.getUUID().equals(id)).findFirst().orElseThrow();
        other.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
        var ticket=new CrewOrder(s.level,lead,s.band);
        var before=LineSite.pending(ticket,plan);
        t.assertTrue(before!=null && before.cells().size()==2 && "S3".equals(Workshop.role(job,id)),
                "Unloaded worker was replaced");
        BandData.get(s.level).removeHand(s.band,id);
        var after=LineSite.pending(ticket,plan);
        t.assertTrue(after!=null && after.cells().size()==4 && Workshop.role(job,id)==null,
                "Dismissed worker retained a reservation");
        t.succeedWhen(()->{
            t.assertTrue(!job.getBoolean("Active"),CrewOrders.summary(s.band.workOrder));
            t.assertTrue(box.isEmpty() && job.getInt("Placed")==6 && job.getCompound("A").getInt("Built")==4,
                    "Takeover mismatch");
            s.close();
        });
    }

    @GameTest(template="hand_meadow",batch="site_stairs")
    public static void walkableDeck(GameTestHelper t) {
        var s=new Site(t,272);
        var p=s.base;
        s.stone(p.offset(-4,-1,-1),p.offset(1,-1,1));
        var box=p.north(3).above(2);
        s.stone(box.offset(-1,-1,-1),box.offset(1,-1,0));
        var stair=Blocks.OAK_STAIRS.defaultBlockState();
        s.level.setBlockAndUpdate(p.north(),stair);
        s.level.setBlockAndUpdate(p.north(2).above(),stair);
        s.level.setBlockAndUpdate(box,Blocks.BARREL.defaultBlockState());
        t.assertTrue(LineAccess.route(s.level,p.west(2),box,p.east()),"Cannot project stair exit");
        t.assertTrue(!LineAccess.route(s.level,p.west(2),box,p.north().above(2)),"Allowed a low overhead obstruction");
        s.level.setBlockAndUpdate(p.north(),Blocks.LAVA.defaultBlockState());
        t.assertTrue(!LineAccess.route(s.level,p.west(2),box,p.east()),"Routed through lava or over gap");
        s.close();
        t.succeed();
    }
}
