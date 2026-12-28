package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.storage.NpcDemonstration;
import cn.minerealms.ImmersiveAstra.storage.ResidentMind;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class ResidentTeaching140Tests {
    @GameTest(template="drift_empty",batch="resident140_player",timeoutTicks=500)
    public static void watchWoodSequence(GameTestHelper t) {
        ResidentTeaching130Tests.run(t,true);
    }

    static void saw(GameTestHelper t,FakePlayer p,BlockPos site,PathfinderMob learner) {
        var l=t.getLevel();
        var grid=new TransientCraftingContainer(p.inventoryMenu,3,3);
        grid.setItem(0,new ItemStack(Items.OAK_LOG));
        var recipe=l.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,grid,l).orElseThrow();
        var result=recipe.assemble(grid,l.registryAccess());
        t.assertTrue(result.is(Items.OAK_PLANKS) && result.getCount()==4,"Expected oak planks");
        var bystander=new FakePlayer(l,new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"Other"));
        bystander.moveTo(site,-90,0);
        NpcDemonstration.crafted(new PlayerEvent.ItemCraftedEvent(bystander,result,grid));
        NpcDemonstration.crafted(new PlayerEvent.ItemCraftedEvent(p,result,grid));
        var journal=learner.getPersistentData().getCompound("AstraResidentLessons");
        t.assertTrue(journal.getCompound("PlayerBoards").getInt("Units")==4,"Mixed two demonstrators");
        NpcDemonstration.crafted(new PlayerEvent.ItemCraftedEvent(p,result,grid));
    }

    static void check(GameTestHelper t,ResidentMind mind,CompoundTag book,BlockPos site) {
        var verified=book.getCompound("VerifiedExample");
        t.assertTrue(verified.getBoolean("Sequence") && verified.getInt("TriedUnits")==8,"Lost two-step lesson "+verified);
        String spruce="wood/minecraft:spruce_planks", bamboo="wood/minecraft:bamboo_planks";
        double boards=mind.workCost(spruce,site), foreign=mind.workCost(bamboo,site);
        verified.remove("Sequence");
        t.assertTrue(boards<mind.workCost(spruce,site) && foreign==mind.workCost(bamboo,site),
                "Expected same yield only, no bamboo transfer");
        verified.putBoolean("Sequence",true);
        mind.result(spruce,false,8);
        t.assertTrue(!verified.getBoolean("Sequence") && book.contains("VerifiedExample"),
                "A stock failure should retire just the inferred sequence");
    }
}
