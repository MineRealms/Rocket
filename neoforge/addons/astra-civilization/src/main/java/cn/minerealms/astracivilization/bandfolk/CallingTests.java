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
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class CallingTests {
    // Two blocks apart does not mean both residents have joined the same
    // loaded world yet. Do not start a meeting on an unopened chunk edge.
    private static void whenReady(GameTestHelper t,Runnable exercise) {
        var level=t.getLevel();
        t.startSequence().thenWaitUntil(()->{
            for (int x:new int[]{3,5}) {
                var at=t.absolutePos(new BlockPos(x,3,4));
                t.assertTrue(level.isPositionEntityTicking(at)
                        && level.areEntitiesLoaded(new net.minecraft.world.level.ChunkPos(at).toLong()),
                        "Waiting for village floor "+at);
            }
        }).thenExecute(exercise).thenSucceed();
    }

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

    private static CompoundTag history(HandEntity h) {
        return h.getPersistentData().getCompound(HandMind.KEY);
    }

    private static void revisit(GameTestHelper t,HandEntity a,HandEntity b) {
        for (var who:new HandEntity[]{a,b}) {
            var partner=who==a?b:a;
            history(who).remove("NextTalk");
            history(who).getCompound("Bonds").getCompound(partner.getUUID().toString()).remove("Talked");
            who.getNavigation().stop();
        }
        t.assertTrue(t.getLevel().getEntitiesOfClass(HandEntity.class,a.getBoundingBox().inflate(5)).contains(b),
                "Missing partner in entity lookup "+b.blockPosition());
        a.setYHeadRot(-90);
        a.setXRot(0);
        new HandMind(a).social.idle(t.getLevel(),HandEntity.class,h->h==b?b.mind.social:null);
    }

    private static ItemStack[] contents(HandEntity citizen) {
        var bag=citizen.getInventory();
        var stacks=new ItemStack[bag.getContainerSize()];
        for (int i=0;i<stacks.length;i++) stacks[i]=bag.getItem(i).copy();
        return stacks;
    }

    private static void assertContents(GameTestHelper t,HandEntity citizen,ItemStack[] expected,String context) {
        for (int i=0;i<expected.length;i++)
            t.assertTrue(ItemStack.matches(citizen.getInventory().getItem(i),expected[i]),
                    context+" slot "+i+": expected "+expected[i]+", got "+citizen.getInventory().getItem(i));
    }

    @GameTest(template="hand_meadow",batch="paid_food_capacity")
    public static void paidCommissionUsesFinalInventoryCapacity(GameTestHelper t) {
        whenReady(t,()->{
            var level=t.getLevel();
            level.setDayTime(3000);
            level.updateSkyBrightness();
            t.setBlock(new BlockPos(3,3,3),Blocks.CRAFTING_TABLE);
            for (int scenario=0;scenario<3;scenario++) {
                String context=switch (scenario) {
                    case 0 -> "Last buyer emerald frees the serving slot";
                    case 1 -> "Consumed seller wheat frees the payment slot";
                    default -> "Remaining seller wheat must not turn a paid order into a gift";
                };
                long town=UUID.randomUUID().getLeastSignificantBits();
                var seller=citizen(t,3,town);
                var buyer=citizen(t,5,town);
                try {
                    for (var actor:new HandEntity[]{seller,buyer}) {
                        actor.mind.report();
                        history(actor).putInt("Care",0);
                        history(actor).putInt("Openness",100);
                    }
                    t.assertTrue(seller.mind.bond(buyer.getUUID())==0 && buyer.mind.bond(seller.getUUID())==0,
                            context+": participants were not strangers");
                    var coin=new ItemStack(Items.EMERALD);
                    t.assertTrue(buyer.mind.social.life.sponsor(coin) && coin.isEmpty(),
                            context+": personal budget was not funded with a real emerald");
                    seller.getInventory().setItem(0,new ItemStack(Items.WHEAT,scenario==2?4:3));
                    if (scenario==0) {
                        for (int i=1;i<buyer.getInventory().getContainerSize();i++)
                            buyer.getInventory().setItem(i,new ItemStack(Items.COBBLESTONE,64));
                    } else {
                        for (int i=1;i<seller.getInventory().getContainerSize();i++)
                            seller.getInventory().setItem(i,new ItemStack(Items.COBBLESTONE,64));
                    }
                    var expectedSeller=contents(seller);
                    var expectedBuyer=contents(buyer);
                    if (scenario<2) {
                        expectedSeller[0]=new ItemStack(Items.EMERALD);
                        expectedBuyer[0]=new ItemStack(Items.BREAD);
                    }
                    revisit(t,seller,buyer);
                    assertContents(t,seller,expectedSeller,context+" seller");
                    assertContents(t,buyer,expectedBuyer,context+" buyer");
                    var sellerLife=history(seller).getCompound("Life");
                    var buyerLife=history(buyer).getCompound("Life");
                    int paid=scenario<2?1:0;
                    t.assertTrue(sellerLife.getInt("Purse")==paid && buyerLife.getInt("Purse")==1-paid
                            && sellerLife.getLong("CoinsEarned")==paid && buyerLife.getLong("CoinsPaid")==paid
                            && sellerLife.getLong("CoinsPaid")==0 && buyerLife.getLong("CoinsEarned")==0
                            && sellerLife.getInt("Supplied")==paid && buyerLife.getInt("Bought")==paid,
                            context+": ledger diverged from real inventories "+sellerLife+" / "+buyerLife);
                    var market=buyerLife.getCompound("Market");
                    t.assertTrue(sellerLife.getCompound("Market").getLong("LocalContact")==1
                            && market.getLong("Commission")==paid && market.getLong("PaidCommission")==paid
                            && market.getLong("Gift")==0,
                            context+": commission was not checked through the resident conversation "+market);
                } finally {
                    seller.discard();
                    buyer.discard();
                }
            }
        });
    }

    @GameTest(template="hand_meadow",batch="food_promise")
    public static void cookedMealPromisePreparesWithoutBuyerAndDelivers(GameTestHelper t) {
        whenReady(t,()->{
            var level=t.getLevel();
            level.setDayTime(3000);
            level.updateSkyBrightness();
            t.setBlock(new BlockPos(3,3,3),Blocks.FURNACE);
            long town=UUID.randomUUID().getLeastSignificantBits();
            var cook=citizen(t,3,town);
            var recipient=citizen(t,5,town);
            try {
                recipient.mind.social.helped(cook.mind.social);
                history(cook).putInt("Care",0);
                cook.getInventory().setItem(0,new ItemStack(Items.KELP));
                cook.getInventory().setItem(1,new ItemStack(Items.COAL));
                revisit(t,cook,recipient);
                t.assertTrue(history(cook).contains("SupplyPromise") && recipient.getInventory().isEmpty()
                        && cook.getInventory().countItem(Items.KELP)==1 && cook.getInventory().countItem(Items.COAL)==1,
                        "Delayed meal did not retain real inputs while promising delivery");
                cook.tickCount+=100000;
                history(cook).getCompound("Life").remove("NextActivity");
                new HandMind(cook).social.idle(level,HandEntity.class,h->null);
                t.assertTrue(cook.getInventory().countItem(Items.DRIED_KELP)==1
                        && cook.getInventory().countItem(Items.KELP)==0 && cook.getInventory().countItem(Items.COAL)==0,
                        "Non-wheat promise did not finish local cooking without its buyer");
                revisit(t,cook,recipient);
                t.assertTrue(cook.getInventory().countItem(Items.DRIED_KELP)==0
                        && recipient.getInventory().countItem(Items.DRIED_KELP)==1
                        && !history(cook).contains("SupplyPromise") && !history(recipient).contains("SupplyRequest"),
                        "Prepared promised meal was retained as ordinary emergency stock");
            } finally {
                cook.discard();
                recipient.discard();
            }
        });
    }

    @GameTest(template="hand_meadow",batch="promise58")
    public static void promiseAndRestitution(GameTestHelper t) {
        whenReady(t,()->{
            var level=t.getLevel();
            level.setDayTime(3000);
            long town=UUID.randomUUID().getLeastSignificantBits();
            var baker=citizen(t,3,town);
            var nurse=citizen(t,5,town);
            nurse.mind.social.helped(baker.mind.social);
            history(baker).putInt("Care",0);
            baker.getInventory().setItem(0,new ItemStack(Items.WHEAT,3));
            revisit(t,baker,nurse);
            var offer=history(baker).getCompound("SupplyPromise");
            t.assertTrue(offer.hasUUID("Who") && offer.getUUID("Who").equals(nurse.getUUID())
                    && baker.getInventory().countItem(Items.WHEAT)==3 && nurse.getInventory().isEmpty(),
                    "No volunteer commitment before table was available "+baker.mind.report()+" / "+nurse.mind.report());
            // Simulate two elapsed game days. Missing time alone must not grant a reward or punishment.
            offer.putLong("At",level.getGameTime()-48000);
            offer.putLong("Due",level.getGameTime()-24000);
            var saved=baker.saveWithoutId(new CompoundTag());
            var restored=new HandEntity(EntityType.VILLAGER,level);
            restored.load(saved);
            t.assertTrue(restored.mind.report().contains("再见面确认") && !history(restored).getCompound("Biography").contains("失约"),
                    "Missing days substituted for an actual meeting");
            revisit(t,baker,nurse);
            t.assertTrue(offer.getBoolean("Late") && nurse.getInventory().isEmpty() && baker.mind.report().contains("失约 1"),
                    "Missed promise was not rechecked");
            t.setBlock(new BlockPos(3,3,3),Blocks.CRAFTING_TABLE);
            revisit(t,baker,nurse);
            var story=history(baker).getCompound("Biography");
            t.assertTrue(story.contains("报恩") && story.contains("和解")
                    && !history(baker).contains("SupplyPromise") && !history(nurse).contains("SupplyRequest")
                    && baker.getInventory().countItem(Items.WHEAT)==0 && nurse.getInventory().countItem(Items.BREAD)==1
                    && history(nurse).getCompound("Life").getCompound("Market").getLong("Commission")==1,
                    "No material-backed restitution "+baker.mind.report()+" / "+nurse.mind.report());
        });
    }

    @GameTest(template="hand_meadow",batch="short57")
    public static void shortageIsNotTrade(GameTestHelper t) {
        whenReady(t,()->{
            var level=t.getLevel();
            level.setDayTime(3000);
            long town=UUID.randomUUID().getLeastSignificantBits();
            var a=citizen(t,3,town);
            var b=citizen(t,5,town);
            for (var h:new HandEntity[]{a,b}) {
                h.getInventory().setItem(0,new ItemStack(Items.BREAD));
                h.mind.social.life.sponsor(new ItemStack(Items.EMERALD));
            }
            revisit(t,a,b);
            for (var h:new HandEntity[]{a,b}) {
                var life=history(h).getCompound("Life");
                t.assertTrue(h.getInventory().countItem(Items.BREAD)==1 && h.getInventory().countItem(Items.EMERALD)==1
                        && life.getInt("Bought")==0 && life.getInt("Supplied")==0 && life.getLong("CoinsPaid")==0,
                        "Sold emergency stock or inflated purchases");
                h.getInventory().removeItem(0,1);
            }
            revisit(t,a,b);
            var stats=history(a).getCompound("Life").getCompound("Market");
            t.assertTrue(stats.getLong("LocalContact")==2 && stats.getLong("NoSurplus")>=1
                    && stats.getLong("Paid")==0 && stats.getLong("Gift")==0,"Missing genuine shortage outcome "+stats);
        });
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
        var ledger=level.getDataStorage().<net.minecraft.world.level.saveddata.SavedData>get(new net.minecraft.world.level.saveddata.SavedData.Factory<>(
                ()->null,(tag,provider)->null),"astra_civil_contacts_v1");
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
