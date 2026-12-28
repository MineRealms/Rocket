package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.storage.NpcDemonstration;
import cn.minerealms.ImmersiveAstra.storage.ResidentMind;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class ResidentImitation150Tests {
    private static final String ONE="wood/minecraft:oak_button",TWO="wood/minecraft:oak_pressure_plate";
    private static final String SLAB="wood/minecraft:oak_slab",STAIR="wood/minecraft:oak_stairs";

    private static PlayerEvent.ItemCraftedEvent craft(GameTestHelper t,FakePlayer player,int boards,String expected) {
        var grid=new TransientCraftingContainer(player.inventoryMenu,3,3);
        for (int i=0;i<boards;i++) grid.setItem(i,new ItemStack(Items.OAK_PLANKS));
        var level=t.getLevel();
        var recipe=level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,grid,level).orElseThrow();
        t.assertTrue(expected.equals("wood/"+recipe.getId()),"Unexpected recipe "+recipe.getId());
        return new PlayerEvent.ItemCraftedEvent(player,recipe.assemble(grid,level.registryAccess()),grid);
    }

    @GameTest(template="drift_empty",batch="resident150_imitation",timeoutTicks=500)
    public static void watchedRowsCanBeCombinedOnlyAfterPractice(GameTestHelper t) {
        var level=t.getLevel();
        var chunk=new ChunkPos(t.absolutePos(new BlockPos(6,2,6)));
        var site=chunk.getMiddleBlockPosition(254);
        boolean forced=level.setChunkForced(chunk.x,chunk.z,true);
        t.startSequence().thenWaitUntil(()->t.assertTrue(level.isPositionEntityTicking(site)
                && level.areEntitiesLoaded(chunk.toLong()),"Waiting for the craft site"))
                .thenExecute(()->{
                    try {verify(t,site);}
                    finally {if (forced) level.setChunkForced(chunk.x,chunk.z,false);}
                }).thenSucceed();
    }

    private static void verify(GameTestHelper t,BlockPos site) {
        var level=t.getLevel();
        var player=new FakePlayer(level,new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"Carpenter"));
        player.moveTo(site,-90,0);
        var one=craft(t,player,1,ONE);
        var two=craft(t,player,2,TWO);
        var seen=new HashSet<String>();
        for (var entry:ForgeRegistries.ENTITY_TYPES.getEntries()) {
            var id=entry.getKey().location();
            var type=entry.getValue();
            if (!IA.MODID.equals(id.getNamespace()) || !DefaultAttributes.hasSupplier(type)
                    || !(type.create(level) instanceof PathfinderMob mob) || ResidentBehavior.social(mob)==null) continue;
            mob.moveTo(site.east(2),90,0);
            mob.setYHeadRot(90);
            mob.setOnGround(true);
            var mind=new ResidentMind(mob);
            boolean permitted=ResidentBehavior.volunteer(mob);
            t.assertTrue(level.addFreshEntity(mob),"Failed to index "+id);
            try {
                NpcDemonstration.crafted(one);
                mind.result(ONE,true,8);
                NpcDemonstration.crafted(two);
                var notes=mob.getPersistentData().getCompound("AstraResidentLessons");
                t.assertTrue(notes.contains("PlayerCut") && notes.contains("VerifiedExample"),"Missing demonstration "+id);
                double pending=mind.workCost(SLAB,site);
                double foreign=mind.workCost("wood/minecraft:birch_slab",site);
                mind.result(TWO,true,8);
                var copy=(PathfinderMob)type.create(level);
                copy.load(mob.saveWithoutId(new CompoundTag()));
                var restored=new ResidentMind(copy);
                double prior=restored.workCost(STAIR,site);
                t.assertTrue(restored.workCost(SLAB,site)<pending
                        && restored.workCost("wood/minecraft:birch_slab",site)==foreign,
                        "Combined the wrong material or no combination after reload "+id);
                restored.result(SLAB,false,8);
                t.assertTrue(restored.workCost(STAIR,site)>prior && copy.getTarget()==null
                        && permitted==ResidentBehavior.volunteer(copy),"Extension survived disproof or altered status "+id);
                restored.result(SLAB,true,8);
                t.assertTrue(restored.workCost(STAIR,site)<prior,"Direct retry did not repair the combination "+id);
                restored.result(ONE,false,8);
                t.assertTrue(restored.workCost(STAIR,site)>prior,"Discredited source still used "+id);
                seen.add(id.getPath());
            } finally {mob.discard();}
        }
        t.assertTrue(seen.size()>=33 && seen.contains("interstellar_banker"),"Profiles "+seen);
        com.mojang.logging.LogUtils.getLogger().info("RESIDENT150_IMITATION count={} watched=true corrected=true",seen.size());
    }
}
