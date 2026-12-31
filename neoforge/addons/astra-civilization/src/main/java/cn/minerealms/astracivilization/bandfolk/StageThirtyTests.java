package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class StageThirtyTests {
    @GameTest(template="hand_meadow",batch="intent30")
    public static void intentAndForecast(GameTestHelper t) {
        t.assertTrue(CrewSpeech.parse("请设计一条每分钟生产120根铜线的MV产线").equals("设计 铜线 120 MV"),"Bad target rate");
        t.assertTrue(CrewSpeech.parse("长期低于8补到32").equals("工厂 物品 8 32 5"),"Stock rule");
        t.assertTrue(CrewSpeech.parse("用工作台合成16个").equals("协作 16"),"Workshop");
        t.assertTrue(CrewSpeech.parse("把这批送去月球补到32").equals("月球 32"),"Moon");
        for (String text:new String[]{"补货999999999999","补到16只留4","不要补到12","补到1.2","补到-16","补货 17/kill","低于8补到4","把交付箱补到16，留下一根"})
            t.assertTrue(CrewSpeech.parse(text).isEmpty(),"Lossy interpretation "+text);
        var r=new CompoundTag();
        r.putInt("Sample",100);
        r.putInt("Power",750);
        t.assertTrue(FactoryReview.remaining(r,120,700,200)==200 && FactoryReview.remaining(r,220,500,200)==-1,"Unloaded samples");
        FactoryReview.delivered(r,2200);
        t.assertTrue(FactoryReview.horizon(r)==2750,"Did not learn lead time");
        var book=new CompoundTag();
        var lot=new CompoundTag();
        lot.putString("Recipe","wire"); lot.putString("World","A");lot.putLong("At",42);
        FactoryReview.review(book,lot,10,false);
        FactoryReview.review(book,lot,10,false);
        t.assertTrue(FactoryReview.risk(book,"A",42,"wire",10,100)==300
                && FactoryReview.risk(book,"B",42,"wire",10,100)==0
                && FactoryReview.risk(book,"A",42,"wire",48010,100)==0,"Failure leakage");
        lot.remove("Reviewed");
        FactoryReview.review(book,lot,12,true);
        t.assertTrue(FactoryReview.risk(book,"A",42,"wire",12,100)==0,"Did not correct failure");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="study30")
    public static void teachingAndConsent(GameTestHelper t) {
        var site=t.absolutePos(new BlockPos(2,0,2)).atY(206).east(2);
        var chunk=new net.minecraft.world.level.ChunkPos(site);
        var level=t.getLevel();
        boolean forced=level.setChunkForced(chunk.x,chunk.z,true);
        t.startSequence().thenWaitUntil(()->t.assertTrue(level.isPositionEntityTicking(site)
                && level.areEntitiesLoaded(chunk.toLong()),"Inactive teaching section"))
                .thenExecute(()->{
                    try { checkConsent(t); }
                    finally { if (forced) level.setChunkForced(chunk.x,chunk.z,false); }
                }).thenSucceed();
    }

    private static void checkConsent(GameTestHelper t) {
        var level=t.getLevel();
        var crew=new BandData.Band(UUID.randomUUID());
        var admin=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"Tutor"));
        var data=BandData.get(level);
        data.add(crew);
        crew.playerMembers.add(admin.getUUID());
        crew.administrators.add(admin.getUUID());
        var at=t.absolutePos(new BlockPos(2,0,2)).atY(206);
        for (var p:BlockPos.betweenClosed(at.offset(-3,-1,-3),at.offset(4,-1,3))) level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        admin.moveTo(at,0,0);
        var h=hand(level,crew,at.east(2),BandData.Profession.FARMHAND);
        crew.workOrder.putUUID("First",h.getUUID());
        box(level,crew,"交付箱",at.north(2),ItemStack.EMPTY);
        box(level,crew,"仓库",at.south(2),new ItemStack(Items.STICK,16));
        admin.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Items.STICK));
        var grid=new TransientCraftingContainer(admin.inventoryMenu,2,2);
        grid.setItem(0,new ItemStack(Items.OAK_PLANKS));grid.setItem(2,new ItemStack(Items.OAK_PLANKS));
        var holder=level.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,grid.asCraftInput(),level)
                .orElseThrow();
        var recipe=holder.value();
        String id=holder.id().toString();
        String start=FieldTeaching.command(admin,crew,new String[]{"教学","合成"});
        FieldTeaching.crafted(new PlayerEvent.ItemCraftedEvent(admin,recipe.assemble(grid.asCraftInput(),level.registryAccess()),grid));
        t.assertTrue(FieldTeaching.adjustment(h,id)==0,"Unconfirmed learning");
        String ok=FieldTeaching.command(admin,crew,new String[]{"教学","确认"});
        t.assertTrue(FieldTeaching.adjustment(h,id)<0,start+" / "+ok);
        CrewOrders.command(admin,"说 把这种补到16");
        t.assertTrue(!crew.workOrder.contains("Job"),"Unconfirmed order executed");
        admin.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Items.BREAD));
        CrewOrders.command(admin,"确认派工");
        t.assertTrue(!crew.workOrder.contains("Job"),"Sample substitution");
        admin.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Items.STICK));
        CrewOrders.command(admin,"说 把这种补到16");
        crew.administrators.clear();
        CrewOrders.command(admin,"确认派工");
        t.assertTrue(FieldTeaching.adjustment(h,id)==0 && !crew.workOrder.contains("Job"),"Recalled teacher kept access");
        crew.administrators.add(admin.getUUID());
        CrewOrders.command(admin,"确认派工");
        t.assertTrue(!crew.workOrder.contains("Job"),"Restored authority revived old proposal");
        CrewOrders.command(admin,"说 把这种补到16");
        CrewOrders.command(admin,"确认派工");
        t.assertTrue(crew.workOrder.getCompound("Job").getInt("Count")==16,"Missing confirmed order");
        h.discard();
        data.removeHand(crew,h.getUUID());
        crew.administrators.remove(admin.getUUID());
        crew.playerMembers.remove(admin.getUUID());
        data.removeEmptyBand(crew);
        t.assertTrue(data.owned(crew.commander)==null,"Tutorial kept its warehouse reservation");
    }

    @GameTest(template="hand_meadow",batch="practice30")
    public static void demonstrateMill(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) ReviewGTTests.teach(t); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="resurvey30",timeoutTicks=2000)
    public static void blockedSurveySurvives(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) ReviewGTTests.run(t); else t.succeed();
    }
}
