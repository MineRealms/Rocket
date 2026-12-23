package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.*;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class StageFortyTests {
    @GameTest(template="hand_meadow",batch="adaptiveMixed",timeoutTicks=2300)
    public static void mixedFactory(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) MixedProductionChecks.run(t);
        else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="adaptiveChat",timeoutTicks=1300)
    public static void revisedProposal(GameTestHelper t) {
        var f=new WorkshopTests.Site(t,230);
        f.owner.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.STICK));
        f.store.setItem(0,new ItemStack(Items.STICK,9));
        f.second.setItem(0,new ItemStack(Items.STICK,4));
        CrewOrders.command(f.owner,"说 把手里的补到8，仓库保留3个");
        CrewOrders.command(f.owner,"说 改成10");
        t.assertTrue(!f.job().getBoolean("Active"),"Ran a proposal");
        CrewOrders.command(f.owner,"确认派工");
        t.assertTrue(f.job().getInt("Count")==10 && f.job().getInt("ProtectedQuantity")==3
                && !f.band.workOrder.contains("Keep"),"Lost one-order reserve or revised quantity "+f.job());
        f.reload();
        t.succeedWhen(()->{
            t.assertTrue(f.sink.countItem(Items.STICK)==10 && f.store.countItem(Items.STICK)==3
                    && f.second.isEmpty(),"Bad delivery "+CrewOrders.summary(f.band.workOrder));
            f.done();
        });
    }

    @GameTest(template="hand_meadow",batch="adaptiveData")
    public static void dormantForecast(GameTestHelper t) {
        var r=new CompoundTag();
        var p=new CompoundTag();
        p.putLong("Seen",80);p.putDouble("Rate",.001);p.putInt("Stock",100);p.putInt("Trigger",30);
        ColonyGrowth.project(p,80+96000L);
        t.assertTrue(p.getInt("Projection")==76 && p.getInt("Stock")==100 && p.getInt("Outlook")==4
                && p.getInt("Backlog")==26,"Projection confused with physical stock "+p);
        t.assertTrue(CrewSpeech.matchesQuantity("做16个","统筹 16") && !CrewSpeech.matchesQuantity("做1个","统筹 16")
                && !CrewSpeech.matchesQuantity("做一些","统筹 16") && !CrewSpeech.matchesQuantity("做16个，留3个","统筹 16")
                && CrewSpeech.matchesQuantity("心情如何","近况"),"Model changed request");
        var window=new FactoryProcess.Window();
        t.assertTrue(window.admit(1,500) && window.admit(1,550) && !window.admit(1,600)
                && window.admit(2,700) && !window.admit(2,2000700),"Factory planning admission");
        ColonyGrowth.project(p,80+96000L);
        t.assertTrue(p.getInt("Backlog")==26,"Offline double debit");
        ColonyGrowth.observe(r,p,1,110,80+96001L);
        t.assertTrue(p.getInt("Stock")==110 && !p.contains("Backlog") && !p.getBoolean("Offline"),"Stale urgency");
        t.assertTrue(LocalIntent.parse("{\"action\":\"统筹\",\"count\":16}").equals("统筹 16"),"Protocol");
        t.succeed();
    }
}
