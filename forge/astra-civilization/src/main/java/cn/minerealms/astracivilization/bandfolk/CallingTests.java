package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class CallingTests {
    private static HandEntity citizen(GameTestHelper t,int x,long home) {
        var h=(HandEntity)t.spawn(EntityType.VILLAGER,new BlockPos(x,3,4));
        // Newly spawned villagers deliberately refuse business until the first server
        // step has restored their actual band. Keep this authorization gate in the test.
        h.customServerAiStep();
        h.getNavigation().stop();
        h.setProfession(BandData.Profession.HAULER);
        h.setHomeVillage(home);
        h.getInventory().clearContent();
        h.setYHeadRot(-90);
        h.setXRot(0);
        return h;
    }

    @GameTest(template="hand_meadow",batch="house48")
    public static void householdWatch(GameTestHelper t) {
        var level=t.getLevel();
        level.setDayTime(7900);
        long town=UUID.randomUUID().getLeastSignificantBits();
        var a=citizen(t,3,town);
        var b=citizen(t,5,town);
        for(int i=0;i<5;i++) a.mind.receipt(b,true);
        for (var actor:new HandEntity[]{a,b}) {
            var mate=actor==a?b:a;
            var history=actor.getPersistentData().getCompound(HandMind.KEY);
            var tie=history.getCompound("Bonds").getCompound(mate.getUUID().toString());
            tie.putLong("Since",level.getGameTime()-24000);
            tie.putInt("Meetings",2);
        }
        a.mind.social.idle(level,HandEntity.class,h->h==b?b.mind.social:null);
        boolean duty=a.mind.report().contains("作息 顾家");
        t.assertTrue(a.mind.social.kin(b.getUUID()) && duty!=b.mind.report().contains("作息 顾家"),
                "The household did not split its free afternoon");
        for (var actor:new HandEntity[]{a,b}) {
            t.setBlock(new BlockPos(actor==a?3:5,3,3),Blocks.CRAFTING_TABLE);
            var bag=actor.getInventory();
            bag.setItem(0,new ItemStack(Items.BREAD,2));
            bag.setItem(1,new ItemStack(Items.WHEAT,3));
            // Fresh scheduler, same persistent journal and unchanged profession.
            new HandMind(actor).social.idle(level,HandEntity.class,h->null);
            boolean baking=(actor==a)==duty;
            t.assertTrue(bag.countItem(Items.WHEAT)==(baking?0:3) && bag.countItem(Items.BREAD)==(baking?3:2),
                    "Wrong keeper or duplicated reserves "+actor.mind.report());
        }
        var backup=a.saveWithoutId(new CompoundTag());
        var restored=new HandEntity(EntityType.VILLAGER,level);
        restored.load(backup);
        t.assertTrue(restored.mind.social.kin(b.getUUID()) && restored.mind.report().contains("作息 顾家")==duty
                && restored.mind.social.outlook().contains("城邦"),"Family shift lost after reload");
        t.succeed();
    }

    private static CompoundTag links(CompoundTag towns,HandEntity from,HandEntity to) {
        return towns.getCompound("Town/"+from.homeVillage()).getCompound("Links").getCompound("Town/"+to.homeVillage());
    }

    @GameTest(template="hand_meadow",batch="market48")
    public static void marketPause(GameTestHelper t) {
        var level=t.getLevel();
        level.setDayTime(3000);
        level.updateSkyBrightness();
        long town=UUID.randomUUID().getLeastSignificantBits();
        var seller=citizen(t,3,town);
        var buyer=citizen(t,5,town+1);
        t.assertTrue(seller.atLeisure(level) && buyer.atLeisure(level),"Market residents still on duty");
        seller.getInventory().setItem(0,new ItemStack(Items.BREAD,5));
        var coin=new ItemStack(Items.EMERALD);
        t.assertTrue(buyer.mind.social.life.sponsor(coin) && coin.isEmpty(),"Personal budget not funded");
        seller.mind.social.idle(level,HandEntity.class,h->null);
        buyer.mind.social.idle(level,HandEntity.class,h->null);
        t.assertTrue(seller.mind.report().contains("初识") && buyer.getInventory().countItem(Items.BREAD)==0,
                "Sale without repeat contact");
        var ledger=level.getDataStorage().<net.minecraft.world.level.saveddata.SavedData>get(tag->null,"astra_civil_contacts_v1");
        var towns=(CompoundTag)((java.util.function.Supplier<?>)ledger).get();
        links(towns,seller,buyer).putLong("At",level.getGameTime()-1201);
        links(towns,buyer,seller).putLong("At",level.getGameTime()-1201);
        new HandMind(buyer).social.idle(level,HandEntity.class,h->null);
        t.assertTrue(buyer.getInventory().countItem(Items.BREAD)==1 && buyer.getInventory().countItem(Items.EMERALD)==0
                && seller.getInventory().countItem(Items.BREAD)==4 && seller.getInventory().countItem(Items.EMERALD)==1
                && buyer.mind.bond(seller.getUUID())==0,"Unbalanced foreign payment "+buyer.mind.report()+" / "+seller.mind.report());
        t.assertTrue(seller.getPersistentData().getCompound(HandMind.KEY).getCompound("Life").getLong("CoinsEarned")==1
                && buyer.getPersistentData().getCompound(HandMind.KEY).getCompound("Life").getLong("CoinsPaid")==1,
                "Currency ledger diverged from real stacks");
        // An incident in one town must also stop another previously uninvolved visitor.
        seller.mind.social.offended(buyer,false);
        var visitor=citizen(t,4,town+1);
        visitor.mind.social.life.sponsor(new ItemStack(Items.EMERALD));
        seller.getPersistentData().getCompound(HandMind.KEY).remove("NextTalk");
        seller.getPersistentData().getCompound(HandMind.KEY).getCompound("Life").remove("NextSwap");
        links(towns,seller,buyer).putLong("At",level.getGameTime()-1201);
        links(towns,buyer,seller).putLong("At",level.getGameTime()-1201);
        visitor.mind.social.idle(level,HandEntity.class,h->null);
        t.assertTrue(seller.mind.report().contains("暂停往来") && visitor.getInventory().countItem(Items.EMERALD)==1
                && visitor.getInventory().countItem(Items.BREAD)==0 && seller.getInventory().countItem(Items.BREAD)==4
                && seller.getTarget()==null,"Suspended trade changed items or started a fight");
        t.succeed();
    }
}
