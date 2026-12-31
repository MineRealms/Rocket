package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Imitation150Tests {
    private static final String ONE="minecraft:oak_button",TWO="minecraft:oak_pressure_plate";
    private static final String THREE="minecraft:oak_slab",STAIR="minecraft:oak_stairs";
    private static CompoundTag journal(HandEntity h) {return h.getPersistentData().getCompound("WorkLessons");}

    private static void show(WorkshopTests.Site s,String key) {
        var grid=new TransientCraftingContainer(s.owner.inventoryMenu,3,3);
        grid.setItem(0,new ItemStack(Items.OAK_PLANKS));
        if (key.equals(TWO)) grid.setItem(1,new ItemStack(Items.OAK_PLANKS));
        var holder=s.level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,grid.asCraftInput(),s.level)
                .orElseThrow();
        var recipe=holder.value();
        s.test.assertTrue(holder.id().toString().equals(key),"Unexpected recipe "+holder.id());
        FieldTeaching.crafted(new PlayerEvent.ItemCraftedEvent(s.owner,recipe.assemble(grid.asCraftInput(),s.level.registryAccess()),grid));
    }

    @GameTest(template="hand_meadow",batch="imitation150_player")
    public static void combineTwoConfirmedPlayerActions(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,239,()->Social110Tests.setup(t,239),s->{
            s.owner.moveTo(s.pad.south(2),0,0);
            var l=s.lead.mind.lessons;
            String start=FieldTeaching.command(s.owner,s.band,new String[]{"教学","合成"});
            show(s,ONE);
            show(s,TWO);
            t.assertTrue(l.method(THREE)==0 && !journal(s.lead).contains("PracticedRow"),"Copied preview");
            String result=FieldTeaching.command(s.owner,s.band,new String[]{"教学","确认"});
            t.assertTrue(l.method(ONE)<0 && l.method(TWO)<0 && l.method(THREE)==0,start+" / "+result);
            l.production(ONE,true,8);
            l.productionReport(s.one,TWO,true,8);
            t.assertTrue(l.method(THREE)==0,"Another worker's report counted as personal practice");
            l.production(TWO,true,9);
            double initial=l.method(STAIR);
            t.assertTrue(initial<0 && l.method(THREE)<0 && l.method("minecraft:oak_fence")==0
                    && l.method("minecraft:birch_slab")==0 && l.method("wood/"+THREE)==0,
                    "Missing transfer or unrelated action "+journal(s.lead));
            var proof=s.lead.getPersistentData().getCompound(FieldTeaching.SKILLS).getCompound("Methods");
            proof.remove(ONE);
            t.assertTrue(l.method(THREE)==0,"Withdrawn demonstration still supported a combination");
            proof.putUUID(ONE,s.owner.getUUID());
            l.production(THREE,false,8);
            t.assertTrue(l.method(STAIR)==0 && l.method(ONE)<0 && l.method(TWO)<0,"Failed extension affected originals");
            l.production(THREE,true,8);
            t.assertTrue(l.method(STAIR)<initial && s.lead.jobs.freight.isEmpty() && s.bench.isEmpty(),
                    "Exact retry did not repair the combination, or created inventory");
        });
    }

    private static void witness(WorkshopTests.Site s,String key) {
        s.lead.mind.lessons.production(key,true,8);
        Social110Tests.talk(s);
        var offer=journal(s.lead).getCompound("ShowPupil");
        var watch=journal(s.one).getCompound("WatchTeacher");
        s.test.assertTrue(watch.getString("Task").equals("Plan/"+key),"No invitation "+watch);
        offer.putLong("At",s.level.getGameTime()-1);
        watch.putLong("At",s.level.getGameTime()-1);
        s.one.setYHeadRot(90);
        s.lead.mind.lessons.production(key,true,8);
        s.test.assertTrue(journal(s.one).getCompound("Advice").getCompound("Plan/"+key).contains("ObservedAt"),
                "Did not witness "+key);
    }

    @GameTest(template="hand_meadow",batch="imitation150_peer")
    public static void twoEyewitnessTrialsAndALocalCounterexample(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,240,()->Social110Tests.setup(t,240),s->{
            var pupil=s.one.mind.lessons;
            witness(s,ONE);
            pupil.production(ONE,true,8);
            witness(s,TWO);
            t.assertTrue(pupil.method(THREE)==0,"One direct trial and a sighting looked like two trials");
            pupil.production(TWO,true,8);
            var copy=(HandEntity)EntityType.VILLAGER.create(s.level);
            copy.load(s.one.saveWithoutId(new CompoundTag()));
            var restored=copy.mind.lessons;
            t.assertTrue(restored.method(THREE)<0 && restored.method("minecraft:oak_fence")==0,
                    "Lost the combined row or invented sticks "+journal(copy));
            restored.production(THREE,false,7);
            t.assertTrue(restored.method(STAIR)==0 && restored.method("minecraft:spruce_button")<0
                    && restored.method("minecraft:spruce_pressure_plate")<0
                    && copy.jobs.freight.isEmpty(),"Failure erased unrelated direct evidence");
        });
    }
}
