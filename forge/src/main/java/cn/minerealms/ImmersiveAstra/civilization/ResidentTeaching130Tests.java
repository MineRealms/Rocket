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
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class ResidentTeaching130Tests {
    private static CompoundTag notes(PathfinderMob who) {
        return who.getPersistentData().getCompound("AstraResidentLessons");
    }

    @GameTest(template="drift_empty",batch="resident130_player",timeoutTicks=400)
    public static void watchPlayerCraft(GameTestHelper t) {
        run(t,false);
    }

    static void run(GameTestHelper t,boolean sequence) {
        var level=t.getLevel();
        var center=t.absolutePos(new BlockPos(18,3,15)).atY(sequence?259:268);
        var site=center.offset(6-Math.floorMod(center.getX(),16),0,7-Math.floorMod(center.getZ(),16));
        var chunk=new ChunkPos(site);
        boolean forced=level.setChunkForced(chunk.x,chunk.z,true);
        t.startSequence().thenWaitUntil(()->t.assertTrue(level.isPositionEntityTicking(site)
                && level.areEntitiesLoaded(chunk.toLong()),"Player teaching section not ticking"))
            .thenExecute(()->{
                try {
                    for (var p:BlockPos.betweenClosed(site.offset(-2,-1,-2),site.offset(4,-1,2))) {
                        level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
                        for (int h=1;h<=4;h++) level.setBlockAndUpdate(p.above(h),Blocks.AIR.defaultBlockState());
                    }
                    verify(t,site,sequence);
                } finally {
                    if (forced) level.setChunkForced(chunk.x,chunk.z,false);
                }
            }).thenSucceed();
    }

    private static void verify(GameTestHelper t,BlockPos site,boolean sequence) {
        var l=t.getLevel();
        var p=new net.minecraftforge.common.util.FakePlayer(l,new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"Carpenter"));
        p.moveTo(site,-90,0);
        var grid=new TransientCraftingContainer(p.inventoryMenu,3,3);
        for (int slot:new int[]{0,3,4,6,7,8}) grid.setItem(slot,new ItemStack(Items.OAK_PLANKS));
        var recipe=l.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,grid,l).orElseThrow();
        var result=recipe.assemble(grid,l.registryAccess());
        t.assertTrue(result.is(Items.OAK_STAIRS),"Expected oak stairs");
        var craft=new PlayerEvent.ItemCraftedEvent(p,result,grid);
        var seen=new HashSet<String>();
        String stairs="wood/minecraft:oak_stairs", other="wood/minecraft:spruce_stairs";
        for (var entry:ForgeRegistries.ENTITY_TYPES.getEntries()) {
            var id=entry.getKey().location();
            var type=entry.getValue();
            if (!IA.MODID.equals(id.getNamespace()) || !DefaultAttributes.hasSupplier(type)
                    || !(type.create(l) instanceof PathfinderMob learner) || ResidentBehavior.social(learner)==null) continue;
            learner.moveTo(site.east(2),-90,0);
            learner.setYHeadRot(-90);
            learner.setOnGround(true);
            var student=new ResidentMind(learner);
            boolean allowed=ResidentBehavior.volunteer(learner);
            t.assertTrue(l.addFreshEntity(learner),"Could not index "+id);
            try {
                NpcDemonstration.crafted(craft);
                t.assertTrue(!notes(learner).contains("PlayerCut"),"Saw backwards "+id);
                learner.setYHeadRot(90);
                NpcDemonstration.crafted(new PlayerEvent.ItemCraftedEvent(p,result.copyWithCount(37),grid));
                t.assertTrue(!notes(learner).contains("PlayerCut"),"Accepted impossible yield "+id);
                if (sequence) ResidentTeaching140Tests.saw(t,p,site,learner);
                NpcDemonstration.crafted(craft);
                var book=notes(learner);
                var clue=book.getCompound("PlayerCut");
                t.assertTrue(clue.hasUUID("Who") && p.getUUID().equals(clue.getUUID("Who")) && !book.contains("Plan")
                        && !book.contains("VerifiedExample"),"Missing or unearned observation "+id+" "+clue);
                double weight=student.workCost(stairs,site);
                double unrelated=student.workCost(other,site);
                book.remove("PlayerCut");
                t.assertTrue(weight<student.workCost(stairs,site) && unrelated==student.workCost(other,site),
                        "Observation did not influence only the seen cut "+id);
                book.put("PlayerCut",clue);
                if (sequence) {
                    t.assertTrue(clue.getInt("Needed")==6 && clue.getInt("SeenUnits")==8,"Wrong board observations "+clue);
                    student.result("wood/minecraft:oak_planks",true,8);
                    student.result("wood/minecraft:oak_planks",true,8);
                    t.assertTrue(!book.contains("VerifiedExample"),"Learned before trying final cut "+id);
                }
                student.result(stairs,true,8);
                t.assertTrue(book.getCompound("VerifiedExample").getBoolean("FromPlayer")
                        && !book.contains("PlayerCut"),"Trial did not confirm cut "+id);
                double preferred=student.workCost(other,site);
                var copy=(PathfinderMob)type.create(l);
                copy.load(learner.saveWithoutId(new CompoundTag()));
                var restored=new ResidentMind(copy);
                t.assertTrue(preferred==restored.workCost(other,site),"Lost transfer after reload "+id);
                if (sequence) ResidentTeaching140Tests.check(t,restored,notes(copy),site);
                notes(copy).remove("VerifiedExample");
                t.assertTrue(preferred<restored.workCost(other,site),"No verified transfer "+id);
                student.result(other,false,6);
                t.assertTrue(!book.contains("VerifiedExample") && allowed==ResidentBehavior.volunteer(learner)
                        && learner.getTarget()==null,"Failed to correct or changed authority "+id);
                seen.add(id.getPath());
            } finally {
                learner.discard();
            }
        }
        t.assertTrue(seen.size()>=33 && seen.contains("interstellar_banker"),"Missing profiles "+seen);
        com.mojang.logging.LogUtils.getLogger().info("RESIDENT{}_PLAYER count={} witnessed=true reload=true correction=true",
                sequence?140:130,seen.size());
    }
}
