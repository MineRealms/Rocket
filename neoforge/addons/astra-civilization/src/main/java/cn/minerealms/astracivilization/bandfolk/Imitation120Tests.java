package cn.minerealms.astracivilization.bandfolk;

import java.util.List;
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
import static cn.minerealms.astracivilization.bandfolk.WorkshopTests.Site;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Imitation120Tests {
    private static final String OAK="minecraft:oak_stairs", SPRUCE="minecraft:spruce_stairs";
    private static final String STOCK="crew/协作补缺", FEED="crew/联产备料";

    private static Site setup(GameTestHelper t,int height) {
        var s=new Site(t,height);
        for (var actor:List.of(s.lead,s.one)) {
            actor.setHealth(actor.getMaxHealth());
            actor.getNavigation().stop();
            int yaw=actor==s.lead?-90:90;
            actor.moveTo(actor==s.lead?s.pad.south():s.pad.south().east(2),yaw,0);
            actor.setYHeadRot(yaw);
            actor.setOnGround(true);
        }
        for (int i=0;i<3;i++) s.lead.mind.receipt(s.one,true);
        return s;
    }

    private static CompoundTag book(HandEntity hand) {
        return hand.getPersistentData().getCompound("WorkLessons");
    }

    // Reuse the ordinary social meeting and work feedback hooks. Only the
    // invitation clock is advanced, so this fixture fits a single server tick.
    private static void invite(Site s,String task) {
        for (var h:List.of(s.lead,s.one)) {
            var d=h.getPersistentData().getCompound(HandMind.KEY);
            d.remove("NextTalk");
            d.getCompound("Bonds").getCompound((h==s.lead?s.one:s.lead).getUUID().toString()).remove("Talked");
        }
        s.lead.mind.lessons.production(task,true,6);
        new HandMind(s.lead).social.idle(s.level,HandEntity.class,h->h==s.one?s.one.mind.social:null);
        var offer=book(s.lead).getCompound("ShowPupil");
        var expect=book(s.one).getCompound("WatchTeacher");
        s.test.assertTrue(offer.getString("Task").equals("Plan/"+task)
                && expect.getString("Task").equals("Plan/"+task),"No appointment "+book(s.one));
        offer.putLong("At",s.level.getGameTime()-1);
        expect.putLong("At",s.level.getGameTime()-1);
    }

    @GameTest(template="hand_meadow",batch="imitation120_witness")
    public static void onlyVisibleFailuresWithdrawAdvice(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,266,()->setup(t,266),s->{
            invite(s,STOCK);
            var apprentice=s.one.mind.lessons;
            double heard=apprentice.method(STOCK);
            t.assertTrue(heard<0,"Missing proposed method");
            s.one.setYHeadRot(-90);
            s.lead.mind.lessons.production(STOCK,false,7);
            s.one.setYHeadRot(90);
            t.assertTrue(apprentice.method(STOCK)==heard,"Believed an unseen failure");
            s.lead.hurtTime=6;
            s.lead.mind.lessons.production(STOCK,false,8);
            s.lead.hurtTime=0;
            t.assertTrue(apprentice.method(STOCK)==heard,"An injury became a lesson");
            s.lead.mind.lessons.production(STOCK,false,8);
            t.assertTrue(apprentice.method(STOCK)==0 && !book(s.one).contains("Plan")
                    && !book(s.one).contains("WatchTeacher") && !book(s.lead).contains("ShowPupil")
                    && apprentice.mentorWeight(s.lead.getUUID(),"Plan",STOCK)==1
                    && s.one.mind.social.report().contains("示范受阻，等待重新请教"),"Unjustified confidence "+book(s.one));
            apprentice.production(STOCK,true,10);
            s.one.mind.social.review();
            t.assertTrue(s.one.mind.social.report().contains("示范受阻，等待重新请教")
                    && apprentice.method(FEED)==0 && !book(s.one).contains("VerifiedExample"),
                    "Later work graduated a withdrawn demonstration");
        });
    }

    @GameTest(template="hand_meadow",batch="imitation120_precision")
    public static void aReceiptIsNotPractice(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,267,()->setup(t,267),s->{
            invite(s,OAK);
            var pupil=s.one.mind.lessons;
            s.lead.mind.lessons.production(OAK,true,8);
            pupil.productionReport(s.two,OAK,true,9);
            pupil.routeReport(s.two,s.pad,s.pad.west(8),false,25);
            t.assertTrue(pupil.method(OAK)<0 && pupil.method(SPRUCE)==0 && !book(s.one).contains("Plan")
                    && !book(s.one).contains("Road") && pupil.routeCost(s.pad,s.pad.west(8))>5
                    && book(s.one).getCompound("Advice").getCompound("Plan/"+OAK).contains("ObservedAt")
                    && !book(s.one).contains("Mentors"),"Reported work became the supervisor's own");
            pupil.reconsider(s.pad,s.pad.west(8));
            t.assertTrue(pupil.routeCost(s.pad,s.pad.west(8))==0,"An old report vetoed an actual receipt");
            pupil.production(OAK,true,10);
            t.assertTrue(pupil.method(SPRUCE)<0 && pupil.method("minecraft:spruce_slab")==0
                    && pupil.method("wood/"+SPRUCE)==0 && pupil.method("minecraft:oak_door")==0,
                    "Different cutting patterns shared a score "+book(s.one));
            pupil.production(OAK,false,9);
            t.assertTrue(pupil.method(SPRUCE)==0,"Disproven original continued to transfer");
        });
    }

    @GameTest(template="hand_meadow",batch="imitation120_transfer")
    public static void compareAndRetireOnlyTheFailedTechnique(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,268,()->setup(t,268),s->{
            var pupil=s.one.mind.lessons;
            invite(s,OAK);
            s.lead.mind.lessons.production(OAK,true,8);
            pupil.production(OAK,true,9);
            invite(s,STOCK);
            s.lead.mind.lessons.production(STOCK,true,8);
            pupil.production(STOCK,true,9);
            var copy=(HandEntity)EntityType.VILLAGER.create(s.level);
            copy.load(s.one.saveWithoutId(new CompoundTag()));
            var saved=copy.mind.lessons;
            double proposed=saved.method(SPRUCE);
            t.assertTrue(saved.method(FEED)<0 && proposed<0,"Unrelated work displaced a skill "+book(copy));
            copy.mind.social.membership(()->"Crew/other",true);
            t.assertTrue(saved.method(SPRUCE)==0 && saved.method(FEED)==0,"Cross-group reuse");
            copy.mind.social.membership(()->"Crew/"+copy.commander(),true);
            saved.production(SPRUCE,true,8);
            double checked=saved.method("minecraft:birch_stairs");
            t.assertTrue(checked<proposed && checked>=-.65,"Real trial did not refine the estimate");
            double trust=saved.mentorWeight(s.lead.getUUID(),"Plan",OAK);
            saved.production("minecraft:birch_stairs",false,12);
            t.assertTrue(saved.method("minecraft:jungle_stairs")==0 && saved.method(FEED)<0
                    && saved.mentorWeight(s.lead.getUUID(),"Plan",OAK)==trust
                    && saved.method(SPRUCE)<0 && copy.jobs.freight.isEmpty(),
                    "Counterexample discarded unrelated knowledge or paid for work");
        });
    }

    @GameTest(template="hand_meadow",batch="imitation120_player")
    public static void temporaryFailureDefersThePlayerExample(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,269,()->setup(t,269),s->{
            var grid=new TransientCraftingContainer(s.owner.inventoryMenu,2,2);
            grid.setItem(0,new ItemStack(Items.OAK_PLANKS));
            grid.setItem(2,new ItemStack(Items.OAK_PLANKS));
            var holder=s.level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,grid.asCraftInput(),s.level)
                    .orElseThrow();
            var recipe=holder.value();
            String id=holder.id().toString();
            var lessons=s.lead.mind.lessons;
            var start=FieldTeaching.command(s.owner,s.band,new String[]{"教学","合成"});
            FieldTeaching.crafted(new PlayerEvent.ItemCraftedEvent(s.owner,recipe.assemble(grid.asCraftInput(),s.level.registryAccess()),grid));
            t.assertTrue(lessons.method(id)==0,"Copied an unconfirmed demonstration");
            String end=FieldTeaching.command(s.owner,s.band,new String[]{"教学","确认"});
            t.assertTrue(lessons.method(id)<0,start+" "+end);
            lessons.production(id,true,6);
            lessons.production(id,false,6);
            t.assertTrue(lessons.method(id)>0 && FieldTeaching.adjustment(s.lead,id)<0,
                    "Repeated a failed preference or erased the instructor");
            lessons.production(id,true,6);
            t.assertTrue(lessons.method(id)<-2 && s.bench.isEmpty() && s.sink.isEmpty(),
                    "Observation created inventory or blocked recovery");
        });
    }
}
