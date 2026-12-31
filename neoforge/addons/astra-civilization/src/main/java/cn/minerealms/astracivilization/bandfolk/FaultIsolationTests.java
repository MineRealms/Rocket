package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class FaultIsolationTests {
    @GameTest(template="hand_meadow",batch="haul_teachers",timeoutTicks=480)
    public static void haulMentors(GameTestHelper t) {
        var level=t.getLevel();
        var data=BandData.get(level);
        var band=new BandData.Band(UUID.randomUUID());
        var owner=new FakePlayer(level,new GameProfile(band.commander,"CourierA"));
        var admin=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"CourierB"));
        band.playerMembers.add(admin.getUUID());
        band.administrators.add(admin.getUUID());
        data.add(band);
        var at=t.absolutePos(new BlockPos(2,0,2)).atY(248);
        for (var pos:BlockPos.betweenClosed(at.offset(-3,-1,-3),at.offset(3,-1,3)))
            level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        var worker=CrewOrderTests.hand(level,band,at,BandData.Profession.TRADER);
        band.workOrder.putUUID("First",worker.getUUID());
        var from=CrewOrderTests.box(level,band,"仓库",at.west(2),new ItemStack(Items.COPPER_INGOT,6));
        var to=CrewOrderTests.box(level,band,"交付箱",at.east(2),ItemStack.EMPTY);
        for (var p:java.util.List.of(owner,admin)) {
            p.moveTo(at.north(),0,0);
            p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.COPPER_INGOT));
            String start=FieldTeaching.command(p,band,new String[]{"教学","开始"});
            var take=ChestMenu.threeRows(1,p.getInventory(),from);
            HaulLesson.observe(p,take,true);
            p.getInventory().setItem(1,from.removeItem(0,1));
            HaulLesson.observe(p,take,false);
            take.removed(p);
            var put=ChestMenu.threeRows(2,p.getInventory(),to);
            HaulLesson.observe(p,put,true);
            to.setItem(p==owner?0:1,p.getInventory().removeItem(1,1));
            HaulLesson.observe(p,put,false);
            put.removed(p);
            String end=FieldTeaching.command(p,band,new String[]{"教学","确认"});
            t.assertTrue(end.startsWith("已学会"),start+" / "+end);
        }
        band.administrators.remove(admin.getUUID());
        band.playerMembers.remove(admin.getUUID());
        var lid=level.getBlockEntity(at.east(2));
        var state=lid.saveWithoutMetadata(NeoCivilCompat.REGISTRIES);
        state.putString("Lock","second key");
            lid.loadWithComponents(state, NeoCivilCompat.REGISTRIES);
        var issued=FieldTeaching.command(owner,band,new String[]{"教学","执行","5"});
        var job=band.workOrder.getCompound("Job");
        t.assertTrue(job.hasUUID("HaulTeacher") && owner.getUUID().equals(job.getUUID("HaulTeacher")),issued);
        boolean[] unlocked={false};
        t.onEachTick(()->{
            if (!unlocked[0] && job.getBoolean("HaulWaiting")) {
                String report=TeachingEvidence.report(worker,band);
                t.assertTrue(from.countItem(Items.COPPER_INGOT)==4 && to.countItem(Items.COPPER_INGOT)==2
                        && report.contains("授权或箱锁") && report.contains("反例 0"),report);
                state.remove("Lock");
                lid.loadWithComponents(state, NeoCivilCompat.REGISTRIES);
                unlocked[0]=true;
            }
        });
        t.succeedWhen(()->{
            t.assertTrue(unlocked[0] && !job.getBoolean("Active"),CrewOrders.summary(band.workOrder));
            String report=TeachingEvidence.report(worker,band);
            t.assertTrue(to.countItem(Items.COPPER_INGOT)==5 && from.countItem(Items.COPPER_INGOT)==1
                    && job.getInt("TaughtStored")==3 && report.contains("验证 1") && report.contains("反例 0"),report);
            com.mojang.logging.LogUtils.getLogger().info("PLANT_HAUL_OK taught=2 revoked=1 locked=1 stored=3 total=5");
            data.removeHand(band,worker.getUUID());
            worker.discard();
            data.removeEmptyBand(band);
        });
    }

    @GameTest(template="hand_meadow",batch="plant_parallel",timeoutTicks=2600)
    public static void parallelStations(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) ParallelPlantChecks.run(t); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="plant_failure",timeoutTicks=2300)
    public static void simultaneous(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) CommissionChecks.run(t,false,true); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="plant_instruction")
    public static void teacherDomains(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) FaultRig.teachers(t); else t.succeed();
    }
}
