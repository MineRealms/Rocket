package cn.minerealms.ImmersiveAstra.frontier.banking;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class BankingEightyTests {
    @GameTest(template="drift_empty",batch="banking80",timeoutTicks=125)
    public static void currencyDemandAndLocalTravel(GameTestHelper t) {
        var level=t.getLevel();
        level.setDayTime(3000);
        var home=t.absolutePos(new BlockPos(6,3,5));
        for (var p:BlockPos.betweenClosed(home.offset(-5,-1,-2),home.offset(2,-1,2))) {
            level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
            for (int y=1;y<=3;y++) level.setBlockAndUpdate(p.above(y),Blocks.AIR.defaultBlockState());
        }
        var banker=t.spawn(Banking.BANKER.get(),new BlockPos(6,3,5));
        banker.restrictTo(home,5);
        banker.setOnGround(true);
        banker.refreshOffers(0);
        var offers=banker.getOffers();
        var demand=offers.get(offers.size()-1);
        int price=demand.getCostA().getCount();
        int units=demand.getResult().getCount();
        var pay=demand.getCostA().copy();
        var visitor=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"Traveler"));
        visitor.moveTo(home.east(),90,0);
        banker.setTradingPlayer(visitor);
        t.assertTrue(demand.take(pay,ItemStack.EMPTY) && pay.isEmpty(),"Missing payment");
        banker.notifyTrade(demand);
        banker.refreshOffers(1);
        t.assertTrue(offers.get(0)!=demand && demand.getUses()==1,"Changed terms or order during live exchange");
        banker.setTradingPlayer(null);
        banker.refreshOffers(1);
        t.assertTrue(offers.get(0)==demand && demand.getUses()==0 && price==demand.getCostA().getCount()
                && units==demand.getResult().getCount(),"Demand did not change presentation at unchanged rates");
        var social=ResidentBehavior.expressionOwner(banker);
        var book=banker.getPersistentData().getCompound("AstraResidentLessons");
        var life=book.getCompound("Life");
        t.assertTrue(social!=null && social.biography().contains("星际银行") && life.getLong("MarketStop")==home.asLong(),
                "Did not remember own trading location "+book);
        banker.moveTo(home.west(4),-90,0);
        banker.setOnGround(true);
        banker.getNavigation().stop();
        social.idle(level,PathfinderMob.class,other->null);
        t.assertTrue(life.getString("Last").contains("摊位") && banker.blockPosition().distSqr(home)>9,
                "Wrong or instant visit "+life);
        t.succeedWhen(()->t.assertTrue(book.getCompound("Interests").contains("EXPLORE")
                && banker.blockPosition().distSqr(home)<=9,"Did not walk back to own post "+life));
    }
}
