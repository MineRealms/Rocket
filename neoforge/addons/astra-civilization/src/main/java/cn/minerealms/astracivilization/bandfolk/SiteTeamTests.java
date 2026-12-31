package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class SiteTeamTests {
    static final class Site {
        final ServerLevel level;
        final BandData.Band band=new BandData.Band(UUID.randomUUID());
        final BlockPos base;
        final FakePlayer issuer;
        final Set<ChunkPos> forced=new HashSet<>();
        final List<HandEntity> workers=new ArrayList<>();

        Site(GameTestHelper t,int y) {
            level=t.getLevel();
            base=t.absolutePos(new BlockPos(3,0,3)).atY(y);
            BandData.get(level).add(band);
            issuer=new FakePlayer(level,new GameProfile(band.commander,"SiteLead"+y));
            issuer.moveTo(base.south(2),180,0);
            level.addNewPlayer(issuer);
        }

        void stone(BlockPos first,BlockPos last) {
            for (var p:BlockPos.betweenClosed(first,last)) {
                var chunk=new ChunkPos(p);
                if (level.setChunkForced(chunk.x,chunk.z,true)) forced.add(chunk);
                level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
            }
        }

        HandEntity hire(BlockPos pos) {
            var h=CrewOrderTests.hand(level,band,pos,BandData.Profession.HAULER);
            workers.add(h);
            return h;
        }

        void close() {
            var data=BandData.get(level);
            for (var h:workers) {
                data.removeHand(band,h.getUUID());
                h.discard();
            }
            data.removeEmptyBand(band);
            level.removePlayerImmediately(issuer,Entity.RemovalReason.DISCARDED);
            for (var c:forced) level.setChunkForced(c.x,c.z,false);
        }
    }

    @GameTest(template="hand_meadow",batch="site_team",timeoutTicks=3400)
    public static void teamFactory(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) { t.succeed(); return; }
        var s=new Site(t,278);
        var base=s.base;
        s.stone(base.offset(-7,-1,-16),base.offset(9,-1,4));
        var plan=LinePlan.preset("六路矿冶厂","mv").transform(base,Rotation.NONE);
        var a=s.hire(base.offset(-3,0,-7));
        var b=s.hire(base.offset(-3,0,-5));
        var book=s.band.workOrder;
        book.putUUID("Second",b.getUUID());
        var box=CrewOrderTests.box(s.level,s.band,LineOrders.BOX,base.offset(-4,0,-6),ItemStack.EMPTY);
        var bill=LineOrders.bill(plan);
        int slot=0;
        for (var row:bill.entrySet()) box.setItem(slot++,new ItemStack(row.getKey(),row.getValue()));
        var held=box.removeItem(0,1);
        boolean[] seen=new boolean[4];
        long[] resume={0};
        int[] frozen={0};
        t.runAfterDelay(10,()->{
            LineOrders.start(s.band,s.issuer.getUUID(),a,plan);
            var job=book.getCompound("Job");
            t.assertTrue(CrewOrder.matches(job,"B",b.getUUID()) && CrewOrder.assigned(s.level,b),"No second builder");
        });
        t.onEachTick(()->{
            var job=book.getCompound("Job");
            if (!seen[0] && job.getCompound("A").getString("Message").contains("等待补料")) {
                t.assertTrue(!job.getBoolean("SiteReady") && a.jobs.freight.isEmpty() && b.jobs.freight.isEmpty()
                        && job.getInt("Placed")==0,"Debited an incomplete kit");
                box.setItem(25,held);
                seen[0]=true;
            }
            if (!seen[0]) return;
            if (!a.jobs.freight.isEmpty() && !b.jobs.freight.isEmpty()) seen[1]=true;
            if (!seen[2] && job.getCompound("B").getInt("Built")>0 && !b.jobs.freight.isEmpty()) {
                var saved=new CompoundTag();
                b.jobs.save(saved);
                b.jobs.load(saved);
                var restored=BandData.load(BandData.get(s.level).save(NeoCivilCompat.REGISTRIES)).owned(s.band.commander);
                t.assertTrue(job.equals(restored.workOrder.getCompound("Job")),"Lost sector assignment across save");
                seen[2]=true;
                s.band.hands.get(b.getUUID()).personalOrder=BandData.Order.STAY;
                frozen[0]=job.getCompound("B").getInt("Built");
                resume[0]=s.level.getGameTime()+35;
            }
            if (seen[2] && !seen[3]) {
                t.assertTrue(job.getCompound("B").getInt("Built")==frozen[0] && !b.jobs.freight.isEmpty(),
                        "Assistant worked or lost cargo after work permission was withdrawn");
                if (s.level.getGameTime()>=resume[0]) {
                    s.band.hands.get(b.getUUID()).personalOrder=BandData.Order.WORK;
                    seen[3]=true;
                }
            }
            var outstanding=LineSite.remaining(job,plan);
            for (var block:bill.keySet()) {
                var item=block.asItem();
                int count=box.countItem(item)+a.jobs.freight.countItem(item)+b.jobs.freight.countItem(item);
                t.assertTrue(count==outstanding.getOrDefault(block,0),"Stock mismatch "+block+" "+count+" "+outstanding);
            }
        });
        t.succeedWhen(()->{
            var job=book.getCompound("Job");
            t.assertTrue(job.contains("Line") && !job.getBoolean("Active"),CrewOrders.summary(book)+" "+a.position()+" "+b.position());
            int left=job.getCompound("A").getInt("Built"),right=job.getCompound("B").getInt("Built");
            t.assertTrue(seen[0] && seen[1] && seen[2] && seen[3] && !job.getCompound("B").hasUUID("Worker")
                    && left>0 && right>0 && left+right==plan.cells().size()
                    && job.getInt("Placed")==left+right && a.jobs.freight.isEmpty() && b.jobs.freight.isEmpty()
                    && box.isEmpty(),"Incomplete split "+left+"/"+right+" "+Arrays.toString(seen));
            for (var cell:plan.cells()) t.assertTrue(LineGT.matches(s.level,cell),"Missing station "+cell.pos());
            com.mojang.logging.LogUtils.getLogger().info("BAND_SITE_OK A={} B={} concurrent=true saved=true",left,right);
            s.close();
        });
    }

    @GameTest(template="hand_meadow",batch="site_exit",timeoutTicks=850)
    public static void blockedExit(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) { t.succeed(); return; }
        var s=new Site(t,287);
        var gate=s.base;
        s.stone(gate.offset(-5,-1,-1),gate.offset(7,-1,2));
        for (int z:new int[]{-1,1}) s.stone(gate.offset(-5,0,z),gate.offset(7,2,z));
        var depot=gate.west(3);
        var b=s.hire(gate.west(2));
        var stock=CrewOrderTests.box(s.level,s.band,LineOrders.BOX,depot,new ItemStack(Blocks.BARREL,2));
        var inside=gate.east(5);
        var plan=new LinePlan("通道",List.of(
                new LinePlan.Cell(inside,Blocks.BARREL,Direction.WEST,Direction.UP,false,-1,0),
                new LinePlan.Cell(gate,Blocks.BARREL,Direction.WEST,Direction.UP,false,-1,0)));
        t.assertTrue(!LineAccess.route(s.level,gate.east(),depot,gate)
                && LineAccess.route(s.level,gate.east(),depot,inside),"Passage projection wrong");
        LineOrders.start(s.band,s.issuer.getUUID(),b,plan);
        var job=s.band.workOrder.getCompound("Job");
        boolean[] retreated={false};
        t.onEachTick(()->{
            if (job.getCompound("A").contains("ClearPassage")) {
                t.assertTrue(job.getInt("Placed")==1 && s.level.isEmptyBlock(gate)
                        && b.jobs.freight.countItem(Blocks.BARREL.asItem())==1,"Closed on worker or lost cargo");
                retreated[0]=true;
            }
        });
        t.succeedWhen(()->{
            t.assertTrue(!job.getBoolean("Active"),CrewOrders.summary(s.band.workOrder)+" "+b.position());
            t.assertTrue(retreated[0] && b.getX()<gate.getX() && stock.isEmpty() && b.jobs.freight.isEmpty()
                    && job.getInt("Placed")==2 && s.level.getBlockState(gate).is(Blocks.BARREL)
                    && s.level.getBlockState(inside).is(Blocks.BARREL),"Unsafe close "+b.position());
            com.mojang.logging.LogUtils.getLogger().info("BAND_EXIT_OK retreated={} gate={}",b.position(),gate);
            s.close();
        });
    }
}
