package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import static cn.minerealms.astracivilization.bandfolk.BandData.*;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

/** Run twice with the same disposable world. The carrier has picked up, but has not deposited yet. */
@net.minecraftforge.gametest.GameTestHolder("bandfolk_restart")
@net.minecraftforge.gametest.PrefixGameTestTemplate(false)
public class WorkshopRestart {
    @GameTest(template="hand_meadow",timeoutTicks=1800)
    public static void inTransit(GameTestHelper t) {
        var level=t.getLevel();
        var data=BandData.get(level);
        var id=UUID.fromString("39bd415b-932c-49b3-a9c5-33ee25a1a6da");
        var team=data.owned(id);
        var p=new BlockPos(391,212,391);
        var chunk=new ChunkPos(p);
        level.setChunkForced(chunk.x,chunk.z,true);
        if (team==null) {
            var band=new Band(id);
            data.add(band);
            for (var tile:BlockPos.betweenClosed(p.offset(-6,-1,-3),p.offset(6,-1,5)))
                level.setBlockAndUpdate(tile,Blocks.STONE.defaultBlockState());
            box(level,band,Workshop.BOX,p,ItemStack.EMPTY);
            level.setBlockAndUpdate(p.north(),Blocks.CRAFTING_TABLE.defaultBlockState());
            var from=box(level,band,"仓库",p.west(5),new ItemStack(Items.EMERALD,17));
            box(level,band,"交付箱",p.east(3),ItemStack.EMPTY);
            var lead=hand(level,band,p.south(),Profession.FARMHAND);
            var mover=hand(level,band,p.west(4),Profession.WARDEN);
            CrewOrders.start(band,id,lead,null,new ItemStack(Items.EMERALD),16);
            var job=band.workOrder.getCompound("Job");
            job.putBoolean("Cooperate",true);
            t.succeedWhen(()->{
                t.assertTrue(mover.jobs.freight.countItem(Items.EMERALD)==16 && from.countItem(Items.EMERALD)==1
                        && CrewOrder.matches(job,"H1",mover.getUUID()),"Expected one courier "+CrewOrders.summary(band.workOrder));
                t.assertTrue(mover.mind.lessons.report().contains("路线"),"No actual journey recorded");
                job.putString("SavedTrip",mover.mind.lessons.report());
                lead.setNoAi(true);
                mover.setNoAi(true);
                data.setDirty();
                com.mojang.logging.LogUtils.getLogger().info("GROUP_STOP ticket={} carrier={} onHand=16 source=1",
                        job.getUUID("Id"),mover.getUUID());
            });
            return;
        }
        var job=team.workOrder.getCompound("Job");
        var runner=job.getCompound("H1").getUUID("Worker");
        boolean[] loaded={false};
        t.succeedWhen(()->{
            var lead=(HandEntity)level.getEntity(job.getCompound("A").getUUID("Worker"));
            var mover=(HandEntity)level.getEntity(runner);
            t.assertTrue(lead!=null && mover!=null,"Unloaded actors");
            if (!loaded[0]) {
                t.assertTrue(mover.jobs.freight.countItem(Items.EMERALD)==16
                        && job.getCompound("H1").getCompound("Claim").getString("Task").equals("送回"),"Missing receipt");
                t.assertTrue(!job.getString("SavedTrip").isEmpty() && job.getString("SavedTrip").equals(mover.mind.lessons.report()),
                        "Lost learning during restart");
                lead.setNoAi(false);
                mover.setNoAi(false);
                loaded[0]=true;
            }
            t.assertTrue(!job.getBoolean("Active") && job.getInt("Hauled")==16 && mover.jobs.freight.isEmpty()
                    && lead.jobs.freight.isEmpty() && ((Container)level.getBlockEntity(p)).isEmpty()
                    && ((Container)level.getBlockEntity(p.west(5))).countItem(Items.EMERALD)==1
                    && ((Container)level.getBlockEntity(p.east(3))).countItem(Items.EMERALD)==16,
                    "Cargo after restart "+CrewOrders.summary(team.workOrder));
            t.assertTrue(lead.mind.lessons.colleague(runner,WorkLessons.Job.HAUL)<0,
                    "Lead never received the delivery result "+lead.mind.lessons.report());
            com.mojang.logging.LogUtils.getLogger().info("GROUP_RESTART_OK ticket={} carrier={} delivered=16 source=1 learned=true",job.getUUID("Id"),runner);
            level.setChunkForced(chunk.x,chunk.z,false);
        });
    }
}
