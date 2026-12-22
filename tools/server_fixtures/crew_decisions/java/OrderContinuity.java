package cn.minerealms.astracivilization.bandfolk;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraftforge.gametest.*;
import static net.minecraft.world.item.Items.IRON_INGOT;
import com.mojang.logging.LogUtils;

@GameTestHolder("gather_check")
@PrefixGameTestTemplate(false)
public final class OrderContinuity {
    static WorkshopTests.Site start(GameTestHelper t,int y,int west,int east) {
        var s=new WorkshopTests.Site(t,y);
        s.band.hands.get(s.two.getUUID()).personalOrder=BandData.Order.STAY;
        s.store.setItem(0,new ItemStack(IRON_INGOT,west));
        s.second.setItem(0,new ItemStack(IRON_INGOT,east));
        s.sink.setItem(0,new ItemStack(IRON_INGOT,3));
        return s;
    }
    static int n(Container c){return c.countItem(IRON_INGOT);}
    static int cargo(WorkshopTests.Site s){return n(s.lead.jobs.freight)+n(s.one.jobs.freight)+n(s.two.jobs.freight);}
    static String report(WorkshopTests.Site s){
        return " W="+n(s.store)+" E="+n(s.second)+" sink="+n(s.sink)+" bench="+n(s.bench)+" moving="+cargo(s)+" "+s.job().getString("Stage")+" "+s.job().getCompound("A").getString("Message");
    }
    static void check(WorkshopTests.Site s,int total){
        s.test.assertTrue(n(s.store)+n(s.second)+n(s.bench)+n(s.sink)+cargo(s)==total,"bad ledger"+report(s));
        s.test.assertTrue(n(s.sink)<=8,"excess"+report(s));
    }
    static void wall(WorkshopTests.Site s,int x,boolean on) {
        DecisionDrill.cover(s,x,on);
    }
    @GameTest(template="hand_meadow",batch="audit_split",timeoutTicks=1700)
    public static void split(GameTestHelper t){
        var s=start(t,180,3,2);
        s.order(IRON_INGOT,8);
        t.onEachTick(()->check(s,8));
        t.succeedWhen(()->{
            t.assertTrue(!s.job().getBoolean("Active") && n(s.sink)==8,report(s));
            s.done();LogUtils.getLogger().info("ORDER20_SPLIT_OK{}",report(s));
        });
    }
    @GameTest(template="hand_meadow",batch="audit_recount",timeoutTicks=1700)
    public static void recount(GameTestHelper t){
        var s=start(t,188,10,0);
        s.order(IRON_INGOT,8);
        boolean[] added={false};
        t.onEachTick(()->{
            if (!added[0] && cargo(s)==5 && n(s.store)==5) {
                added[0]=true;
                s.sink.setItem(0,new ItemStack(IRON_INGOT,7));
                s.reload();
                LogUtils.getLogger().info("ORDER20_IN_FLIGHT_RELOAD{}",report(s));
            }
            check(s,added[0]?17:13);
        });
        t.succeedWhen(()->{
            t.assertTrue(added[0] && !s.job().getBoolean("Active") && n(s.sink)==8 && n(s.store)==9,report(s));
            s.done();LogUtils.getLogger().info("ORDER20_RECOUNT_OK{}",report(s));
        });
    }
    @GameTest(template="hand_meadow",batch="audit_detour",timeoutTicks=1800)
    public static void detour(GameTestHelper t){
        var s=start(t,196,5,5);
        wall(s,7,true);
        s.order(IRON_INGOT,8);
        t.onEachTick(()->check(s,13));
        t.succeedWhen(()->{
            t.assertTrue(!s.job().getBoolean("Active") && n(s.sink)==8 && n(s.second)==5 &&
                s.level.getBlockState(s.pad.east(6)).is(Blocks.OBSIDIAN),report(s));
            s.done();LogUtils.getLogger().info("ORDER20_DETOUR_OK{}",report(s));
        });
    }
    @GameTest(template="hand_meadow",batch="audit_unblock",timeoutTicks=2100)
    public static void unblock(GameTestHelper t){
        var s=start(t,204,5,5);
        wall(s,7,true);wall(s,-7,true);
        s.order(IRON_INGOT,8);
        boolean[] opened={false};
        t.onEachTick(()->{
            check(s,13);
            if(!opened[0] && (report(s).contains("通道") || report(s).contains("受阻"))) {
                t.assertTrue(n(s.store)==5 && n(s.second)==5 && n(s.sink)==3,report(s));
                LogUtils.getLogger().info("ORDER20_BLOCKED{}",report(s));
                wall(s,-7,false);opened[0]=true;
            }
        });
        t.succeedWhen(()->{
            t.assertTrue(opened[0] && !s.job().getBoolean("Active") && n(s.sink)==8 && n(s.second)==5,report(s));
            s.done();LogUtils.getLogger().info("ORDER20_UNBLOCK_OK{}",report(s));
        });
    }
    @GameTest(template="hand_meadow",batch="audit_repeat",timeoutTicks=2200)
    public static void repeat(GameTestHelper t){
        var s=start(t,212,10,0);
        s.owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(IRON_INGOT));
        CrewOrders.command(s.owner,"常备 协作 8 8");
        boolean[] used={false};
        t.onEachTick(()->{
            if (!used[0] && n(s.sink)==8 && !s.job().getBoolean("Active")) {
                s.sink.removeItem(0,2);used[0]=true;
            }
            check(s,used[0]?11:13);
        });
        t.succeedWhen(()->{
            t.assertTrue(used[0] && !s.job().getBoolean("Active") && n(s.sink)==8 && n(s.store)==3,report(s));
            s.done();LogUtils.getLogger().info("ORDER20_REPEAT_OK{}",report(s));
        });
    }

    @GameTest(template="hand_meadow",batch="audit_revoke",timeoutTicks=1700)
    public static void revoke(GameTestHelper t){
        var s=start(t,220,10,0);
        var admin=java.util.UUID.randomUUID();
        var manager=new net.minecraftforge.common.util.FakePlayer(s.level,new com.mojang.authlib.GameProfile(admin,"AuditManager"));
        manager.moveTo(s.pad.south(4),0,0);
        s.band.playerMembers.add(admin);s.band.administrators.add(admin);
        manager.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(IRON_INGOT));
        CrewOrders.command(manager,"协作 8");
        t.assertTrue(s.job().hasUUID("Issuer") && admin.equals(s.job().getUUID("Issuer")),"not delegated");
        t.onEachTick(()->check(s,13));
        t.startSequence().thenWaitUntil(()->t.assertTrue(cargo(s)==5 && n(s.store)==5,report(s)))
        .thenExecute(()->{s.band.administrators.remove(admin); s.reload();})
        .thenExecuteAfter(160,()->{
            t.assertTrue(cargo(s)==5 && n(s.store)==5 && n(s.sink)==3 && s.job().getBoolean("Active"),report(s));
            LogUtils.getLogger().info("ORDER20_PAUSED_OK{}",report(s));
            s.band.administrators.add(admin);
        }).thenWaitUntil(()->t.assertTrue(!s.job().getBoolean("Active") && n(s.sink)==8,report(s)))
        .thenExecute(()->{s.done();LogUtils.getLogger().info("ORDER20_REAUTH_OK{}",report(s));}).thenSucceed();
    }
    @GameTest(template="hand_meadow",batch="audit_once",timeoutTicks=1450)
    public static void once(GameTestHelper t){
        var s=start(t,228,10,0);
        s.order(IRON_INGOT,8);
        t.startSequence().thenWaitUntil(()->t.assertTrue(!s.job().getBoolean("Active") && n(s.sink)==8,report(s)))
        .thenExecute(()->s.sink.removeItem(0,2)).thenExecuteAfter(400,()->{
            t.assertTrue(n(s.store)==5 && n(s.sink)==6 && cargo(s)==0,report(s));
            check(s,11);s.done();LogUtils.getLogger().info("ORDER20_ONCE_OK{}",report(s));
        }).thenSucceed();
    }
}