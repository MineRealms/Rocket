package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class LedgerDispatchTests {
    private static BandMenu view(FakePlayer user, BandData.Band band, UUID selected) {
        user.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Bandfolk.LEDGER.get()));
        var view = new BandMenu.View(BandMenu.Page.HANDS,selected,0,band.commander);
        var menu = new BandMenu(101,BandMenu.snapshot(user,view));
        user.containerMenu = menu;
        return menu;
    }

    @GameTest(template="hand_meadow",batch="ledger_direct")
    public static void quickOrdersAndCorners(GameTestHelper t) {
        var level = t.getLevel();
        var data = BandData.get(level);
        var user = new MenuTestPlayer(level,new GameProfile(UUID.randomUUID(),"DispatchLead"));
        var own = new BandData.Band(user.getUUID());
        var crew = new BandData.Band(UUID.randomUUID());
        data.add(own);
        data.add(crew);
        crew.playerMembers.add(user.getUUID());
        crew.administrators.add(user.getUUID());
        UUID id = UUID.randomUUID(), other = UUID.randomUUID();
        for (var key : new UUID[]{id,other})
            data.addHand(crew,key,new BandData.Member("Worker",BandData.Profession.HAULER,BandData.TradeTheme.FIELD));
        crew.order = BandData.Order.PATROL;
        var menu = view(user,crew,id);
        t.assertTrue(!menu.clickMenuButton(user,BandMenu.START_LINE),"Wrong-page construction");
        for (var order : BandData.Order.values()) {
            t.assertTrue(menu.clickMenuButton(user,BandMenu.QUICK_ORDER+order.ordinal()),"No action for "+order);
            t.assertTrue(crew.effectiveOrder(id)==order && crew.effectiveOrder(other)==BandData.Order.PATROL
                    && own.order==BandData.Order.WORK,"Wrong person/team");
            if (order==BandData.Order.FOLLOW)
                t.assertTrue(user.getUUID().equals(crew.hands.get(id).followPlayer),"Did not follow issuer");
            menu = (BandMenu) user.containerMenu;
        }
        t.assertTrue(menu.clickMenuButton(user,BandMenu.TERRAIN_BUTTON),"Cannot reach terrain from roster");
        menu = (BandMenu) user.containerMenu;
        t.assertTrue(menu.clickMenuButton(user,20+HandTerrain.Kind.PAVE.ordinal()),"No paving selection");
        var pos = t.absolutePos(new BlockPos(2,0,2)).atY(221);
        user.moveTo(pos.above(),0,90);
        level.setBlockAndUpdate(pos,Blocks.DIRT.defaultBlockState());
        level.setBlockAndUpdate(pos.east(),Blocks.DIRT.defaultBlockState());
        t.assertTrue(HandTerrain.mark(user,pos) && crew.project==null,"First corner dispatched work");
        t.assertTrue(HandTerrain.mark(user,pos.east()) && crew.project!=null && crew.project.size()==2
                && own.project==null,"Wrong terrain range or crew");
        HandTerrain.cancel(user,crew);
        var stale = view(user,crew,id);
        crew.administrators.remove(user.getUUID());
        t.assertTrue(!stale.clickMenuButton(user,BandMenu.QUICK_ORDER)
                && crew.effectiveOrder(id)==BandData.Order.PATROL,"Revoked admin could issue orders");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="ledger_plans")
    public static void blueprintDispatch(GameTestHelper t) {
        var level=t.getLevel();
        var data=BandData.get(level);
        var user=new MenuTestPlayer(level,new GameProfile(UUID.randomUUID(),"LineDispatcher"));
        var crew=new BandData.Band(UUID.randomUUID());
        data.add(new BandData.Band(user.getUUID()));
        data.add(crew);
        crew.playerMembers.add(user.getUUID());
        crew.administrators.add(user.getUUID());
        var base=t.absolutePos(new BlockPos(2,0,2)).atY(203);
        var hand=CrewOrderTests.hand(level,crew,base.west(2),BandData.Profession.TRADER);
        var book=crew.workOrder;
        var menu=view(user,crew,hand.getUUID());
        if (!ModList.get().isLoaded("gtceu")) {
            t.assertTrue(!menu.data.getBoolean("gt") && !menu.clickMenuButton(user,BandMenu.BLUEPRINTS),"GT absent");
            t.succeed();
            return;
        }
        for(var cell:BlockPos.betweenClosed(base.offset(-4,-1,-4),base.offset(7,-1,4)))
            level.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        t.assertTrue(menu.clickMenuButton(user,BandMenu.BLUEPRINTS),"No GT tab");
        var plans=(BandMenu)user.containerMenu;
        t.assertTrue(!plans.clickMenuButton(user,BandMenu.PLAN_BASE+12),"Unknown layout accepted");
        var storage=base.offset(-3,0,3);
        level.setBlockAndUpdate(storage,Blocks.BARREL.defaultBlockState());
        user.moveTo(storage.above(),180,90);
        t.assertTrue(plans.clickMenuButton(user,BandMenu.BIND_BOX) && LineOrders.mark(user,storage)
                && storage.equals(LineOrders.boxPos(level,book)),"Wrong crew or missing box");
        var mv=LinePlan.preset("元件技术线","mv");
        var cable=mv.cells().get(5).block();
        var markers=LineOrders.markers(mv,Map.of(mv.cells().get(0).pos(),"blocked"),LineOrders.bill(mv),Map.of(cable,1));
        t.assertTrue(markers.stream().filter(m->m.color()==0xffbc40).count()==1
                && markers.get(0).color()==0xff504f && markers.get(0).front()==mv.cells().get(0).front(),"Misleading preview");
        plans=(BandMenu)user.containerMenu;
        user.moveTo(base,180,90);
        t.assertTrue(plans.clickMenuButton(user,BandMenu.PLAN_BASE+BandMenu.PLAN_COUNT+4)
                && LineOrders.mark(user,base.below()) && !book.contains("Job") && level.isEmptyBlock(base),"Preview started work");
        var tab=new BandMenu.View(BandMenu.Page.BLUEPRINTS,null,0,crew.commander);
        var preview=BandMenu.snapshot(user,tab);
        t.assertTrue(preview.getString("draft").equals(mv.name()) && preview.getString("site").equals(base.toShortString()),"Wrong tier/anchor");
        var rotated=new BandMenu(102,preview);
        user.containerMenu=rotated;
        t.assertTrue(rotated.clickMenuButton(user,BandMenu.ROTATE),"No rotation");
        user.moveTo(base.east(),180,90);
        t.assertTrue(LineOrders.mark(user,base.east().below()),"No reposition");
        user.moveTo(base.south(3),180,0);
        level.setBlockAndUpdate(base.east(),Blocks.OBSIDIAN.defaultBlockState());
        for (int i=0;i<2;i++) {
            var confirm=new BandMenu(103+i,BandMenu.snapshot(user,tab));
            user.containerMenu=confirm;
            t.assertTrue(confirm.clickMenuButton(user,BandMenu.START_LINE),"No start action");
            if(i==0) {
                t.assertTrue(!book.contains("Job"),"Started in obstacle");
                level.removeBlock(base.east(),false);
            }
        }
        var job=book.getCompound("Job");
        t.assertTrue(job.getBoolean("Active") && !BandMenu.snapshot(user,tab).contains("draft"),"Order did not start");
        var built = LinePlan.read(job.getCompound("Line"));
        var expected = mv.transform(base.east(),net.minecraft.world.level.block.Rotation.CLOCKWISE_90);
        t.assertTrue(built.cells().equals(expected.cells()),"Incorrect rotation or anchor after moving preview");
        t.succeed();
    }
}
