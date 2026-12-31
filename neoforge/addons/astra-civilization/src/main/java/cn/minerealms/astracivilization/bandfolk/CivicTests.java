package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class CivicTests {
    private static HandEntity hand(GameTestHelper t,int x,long town) {
        var h=(HandEntity)t.spawn(EntityType.VILLAGER,new BlockPos(x,3,4));
        h.setHomeVillage(town);
        h.getInventory().clearContent();
        return h;
    }

    private static void meet(GameTestHelper t,HandEntity a,HandEntity b) {
        a.setYHeadRot(-90);
        a.setXRot(0);
        a.mind.social.idle(t.getLevel(),HandEntity.class,h->h==b?b.mind.social:null);
    }

    @GameTest(template="hand_meadow",batch="kin37")
    public static void kinAndLegacy(GameTestHelper t) {
        var level=t.getLevel();
        level.setDayTime(3000);
        long town=UUID.randomUUID().getLeastSignificantBits();
        var a=hand(t,3,town);
        var b=hand(t,5,town);
        var child=(HandEntity)a.getBreedOffspring(level,b);
        t.assertTrue(child!=null && child.mind.social.kin(a.getUUID()) && child.mind.social.kin(b.getUUID()),
                "Birth lost parentage");
        t.assertTrue(!a.mind.social.kin(child.getUUID()),"Unborn child wrote to parents");
        for (int i=0;i<5;i++) a.mind.receipt(b,true);
        t.assertTrue(!a.mind.social.kin(b.getUUID()),"Immediate household");
        for (var h:new HandEntity[]{a,b}) {
            var other=h==a?b:a;
            var history=h.getPersistentData().getCompound(HandMind.KEY);
            var link=history.getCompound("Bonds").getCompound(other.getUUID().toString());
            link.putLong("Since",level.getGameTime()-24000);
            link.putInt("Meetings",2);
        }
        meet(t,a,b);
        t.assertTrue(a.mind.social.kin(b.getUUID()) && b.mind.social.kin(a.getUUID()),"No reciprocal household");
        double care=a.mind.social.careCost(b);
        a.mind.social.mourn(b);
        for (int i=0;i<18;i++) a.mind.social.receipt(child.mind.social,true);
        var saved=a.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        var restored=new HandEntity(EntityType.VILLAGER,level);
        restored.load(saved);
        t.assertTrue(restored.mind.social.kin(b.getUUID()) && restored.mind.report().contains("故去 1")
                && restored.getPersistentData().getCompound(HandMind.KEY).getCompound("Biography").contains("成家")
                && care<-1.5,"Loss or family history disappeared after the recent ring wrapped");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="demand38")
    public static void marketAndTraining(GameTestHelper t) {
        var level=t.getLevel();
        // Neighbours are found through the entity lookup, which a freshly loaded chunk does not serve yet.
        t.startSequence().thenWaitUntil(()->t.assertTrue(level.isPositionEntityTicking(t.absolutePos(new BlockPos(3,3,4))),
                "The market chunk is not ticking")).thenExecute(()->trade(t,level)).thenSucceed();
    }

    private static void trade(GameTestHelper t,net.minecraft.server.level.ServerLevel level) {
        level.setDayTime(3000);
        long town=UUID.randomUUID().getLeastSignificantBits();
        var buyer=hand(t,3,town);
        var maker=hand(t,5,town);
        maker.mind.report();
        maker.getPersistentData().getCompound(HandMind.KEY).putInt("Care",0);
        maker.getInventory().setItem(0,new ItemStack(Items.BREAD,3));
        for (int i=0;i<4;i++) {
            var hungry=hand(t,7+i,town);
            hungry.mind.social.idle(level,HandEntity.class,h->null);
        }
        var coin=new ItemStack(Items.EMERALD,2);
        t.assertTrue(buyer.mind.social.life.sponsor(coin) && buyer.mind.social.life.sponsor(coin)
                && coin.isEmpty() && buyer.mind.report().contains("参考价 2"),"No distinct shortage demand");
        meet(t,buyer,maker);
        t.assertTrue(buyer.getInventory().countItem(Items.BREAD)==1 && maker.getInventory().countItem(Items.BREAD)==2
                && maker.getInventory().countItem(Items.EMERALD)==2 && buyer.getInventory().countItem(Items.EMERALD)==0,
                "Shortage trade not balanced");
        var baker=hand(t,1,town);
        baker.getInventory().setItem(0,new ItemStack(Items.WHEAT,3));
        baker.getInventory().setItem(1,new ItemStack(Items.BREAD,2));
        t.setBlock(new BlockPos(1,3,3),Blocks.CRAFTING_TABLE);
        baker.mind.social.idle(level,HandEntity.class,h->null);
        t.assertTrue(baker.getInventory().countItem(Items.BREAD)==3 && baker.getInventory().countItem(Items.WHEAT)==0
                && buyer.mind.report().contains("烘焙 1"),"No forecast batch or shared knowledge");
    }
}
