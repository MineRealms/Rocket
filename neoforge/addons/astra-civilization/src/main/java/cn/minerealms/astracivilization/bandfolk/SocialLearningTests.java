package cn.minerealms.astracivilization.bandfolk;

import java.util.Map;
import java.util.UUID;
import cn.minerealms.astracivilization.storage.NpcCombat;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static cn.minerealms.astracivilization.bandfolk.WorkshopTests.Site;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class SocialLearningTests {
    @GameTest(template="hand_meadow",batch="learn_visible_hit")
    public static void visibleHitChangesTactics(GameTestHelper t) {
        var s=new Site(t,203);
        var target=t.spawnWithNoFreeWill(EntityType.HUSK,new BlockPos(3,2,4));
        var spot=s.pad.south(2);
        target.moveTo(spot,0,0);
        s.lead.moveTo(spot.west(2),-90,0);
        s.lead.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));
        s.one.setPos(target.position().add(-4.28,0,0));
        s.one.setYHeadRot(-90);
        s.one.setXRot(0);
        s.two.moveTo(spot.west().south(3),180,0);
        s.two.setYHeadRot(180);
        s.two.setXRot(0);
        for (int y=0;y<3;y++) s.level.setBlockAndUpdate(spot.west().south(2).above(y),Blocks.STONE.defaultBlockState());
        for (int i=0;i<3;i++) {
            s.one.mind.receipt(s.lead,true);
            s.two.mind.receipt(s.lead,true);
        }
        var combat=new NpcCombat(s.one,java.util.List::of,(enemy,p)->false);
        t.assertTrue(!combat.shouldCloseForMelee(target),"Baseline was already in melee range");
        t.assertTrue(s.lead.doHurtTarget(target) && target.getHealth()<target.getMaxHealth(),"No melee hit");
        target.setDeltaMovement(Vec3.ZERO);
        t.assertTrue(combat.shouldCloseForMelee(target) && !s.two.getPersistentData().contains("AstraTactics")
                && s.one.getTarget()==null,"Hit ignored, seen through wall, or created retaliation");
        var wall=s.one.blockPosition().south();
        s.level.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
        t.assertTrue(!combat.shouldCloseForMelee(target),"Wrong terrain");
        s.level.setBlockAndUpdate(wall,Blocks.AIR.defaultBlockState());
        var memory=s.one.getPersistentData().getCompound("AstraTactics").getCompound("Open");
        memory.putLong("When",s.level.getGameTime()-12000);
        t.assertTrue(!combat.shouldCloseForMelee(target),"Expired tactics persisted");
        memory.putLong("When",s.level.getGameTime());
        s.lead.moveTo(spot.north(2).west(3),0,0);
        s.one.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.BOW));
        var arrow=new Arrow(net.minecraft.world.entity.EntityType.ARROW,s.level);
        arrow.setOwner(s.one);
        arrow.setPos(target.position().add(0,1,0));
        target.invulnerableTime=0;
        t.assertTrue(target.hurt(s.level.damageSources().arrow(arrow,s.one),4),"No corrective damage");
        target.setDeltaMovement(Vec3.ZERO);
        t.assertTrue(!combat.shouldCloseForMelee(target) && memory.getDouble("Bias")<0,
                "Observed strike outweighed personal hit");
        target.discard();
        s.done();
        t.succeed();
    }

    private static String method(HandEntity h) {
        var both=Map.of(Items.BAMBOO,2,Items.OAK_PLANKS,2);
        return new WorkshopRecipes((net.minecraft.server.level.ServerLevel)h.level(),h.mind.lessons)
                .plan(Items.STICK,1,both,both).next.getString("Recipe");
    }

    private static void meet(Site s,HandEntity tutor,HandEntity pupil,boolean friends) {
        tutor.getNavigation().stop();
        pupil.getNavigation().stop();
        tutor.moveTo(s.pad.south(),-90,0);
        tutor.setYHeadRot(-90);
        pupil.moveTo(s.pad.south().east(2),90,0);
        if (friends) for (int i=0;i<3;i++) tutor.mind.receipt(pupil,true);
        // Advance only the conversation cooldown. No knowledge or work records are injected.
        for (var actor:java.util.List.of(tutor,pupil)) {
            var book=actor.getPersistentData().getCompound(HandMind.KEY);
            book.remove("NextTalk");
            var other=actor==tutor?pupil:tutor;
            book.getCompound("Bonds").getCompound(other.getUUID().toString()).remove("Talked");
        }
        new HandMind(tutor).social.idle(s.level,HandEntity.class,h->h==pupil?h.mind.social:null);
    }

    @GameTest(template="hand_meadow",batch="learn_mentor",timeoutTicks=1200)
    public static void mentorChangesRecipe(GameTestHelper t) {
        var s=new Site(t,211);
        var novice=s.one;
        String cold=method(novice);
        s.band.workOrder.remove("仓库2");
        for (var h:java.util.List.of(novice,s.two))
            s.band.hands.get(h.getUUID()).personalOrder=BandData.Order.STAY;
        s.bench.setItem(0,new ItemStack(Items.BAMBOO,2));
        s.order(Items.STICK,1);
        t.startSequence().thenWaitUntil(()->t.assertTrue(!s.job().getBoolean("Active"),"Workshop "+s.job()))
                .thenExecute(()->{
                    var learned=method(s.lead);
                    t.assertTrue(!cold.equals(learned) && s.sink.countItem(Items.STICK)==1
                            && s.bench.isEmpty(),"No actual production "+s.lead.mind.report());
                    // The same order also required a store inspection. Allow one topic per meeting.
                    for (int i=0;i<4 && !method(novice).equals(learned);i++) meet(s,s.lead,novice,true);
                    var journal=novice.getPersistentData().getCompound("WorkLessons");
                    var tip=journal.getCompound("Advice").getCompound("Plan/"+learned);
                    t.assertTrue(method(novice).equals(learned) && tip.hasUUID("Teacher")
                            && tip.getUUID("Teacher").equals(s.lead.getUUID())
                            && !journal.contains("Plan") && novice.mind.practice(HandMind.Skill.FACTORY)==0
                            && novice.jobs.freight.isEmpty() && novice.provisions.isEmpty()
                            && s.sink.countItem(Items.STICK)==1,"Mistook advice for work or goods "+journal);
                    var copy=(HandEntity)EntityType.VILLAGER.create(s.level);
                    copy.load(novice.saveWithoutId(new CompoundTag()));
                    t.assertTrue(method(copy).equals(learned),"Lost advice on reload");
                    meet(s,novice,s.two,true);
                    t.assertTrue(method(s.two).equals(cold),"Second-hand advice spread without practice");
                    novice.mind.lessons.production(learned,false,25);
                    t.assertTrue(method(novice).equals(cold) && !journal.getCompound("Advice").contains("Plan/"+learned),
                            "First-hand failure did not supersede advice");
                    meet(s,s.lead,novice,true);
                    t.assertTrue(method(novice).equals(cold),"Repeated conversation overrode personal evidence");
                    s.done();
                }).thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="learn_personality")
    public static void characterAndBoundaries(GameTestHelper t) {
        // The observation is a single immediate meeting. An unloaded entity
        // section would make both the stranger and friend invisible.
        t.startSequence().thenWaitUntil(()->{
            var at=t.absolutePos(new BlockPos(4,1,4)).atY(208).south().east(2);
            t.assertTrue(t.getLevel().isPositionEntityTicking(at) && t.getLevel().areEntitiesLoaded(
                    new net.minecraft.world.level.ChunkPos(at).toLong()),"Waiting for the pupil's section");
        }).thenExecute(()->characterTrial(t));
    }

    private static void characterTrial(GameTestHelper t) {
        var s=new Site(t,208);
        var h=s.lead;
        var memory=h.mind.social;
        double baseline=memory.risk();
        var attacker=t.spawnWithNoFreeWill(EntityType.HUSK,new net.minecraft.core.BlockPos(1,2,1));
        memory.offended(attacker,false);
        attacker.discard();
        var book=h.getPersistentData().getCompound(HandMind.KEY);
        long now=s.level.getGameTime();
        book.putLong("MoodAt",now-5000);
        // Advance the acute reaction along with the short-term mood. Otherwise
        // the tutor is still in shock and quite reasonably asks for comfort.
        book.getCompound("Reaction").putLong("Time",now-5000);
        book.putLong("WaryAt",now-480000);
        double guarded=memory.risk();
        t.assertTrue(memory.mood()==0 && guarded>baseline,"The lesson ended with the mood");
        h.mind.receipt(s.one,true);
        book.putLong("MoodAt",now-5000);
        t.assertTrue(memory.risk()<guarded,"Safe collaboration never corrected lasting wariness");
        var origin=s.pad.south().east(2);
        var near=origin.west(6);
        h.mind.lessons.route(origin,near,false,60);
        meet(s,h,s.two,false);
        t.assertTrue(s.two.mind.lessons.routeCost(origin,near)==0,"Stranger got a briefing");
        meet(s,h,s.one,true);
        var novice=s.one.mind.lessons;
        t.assertTrue(novice.routeCost(origin,near)>0 && novice.routeCost(origin.above(8),near)==0,
                "Advice ignored the route origin, pupil indexed="+s.level.getEntitiesOfClass(HandEntity.class,
                        h.getBoundingBox().inflate(5)).contains(s.one)+" local="+novice.routeCost(origin,near)
                        +" upstairs="+novice.routeCost(origin.above(8),near)+" "+memory.report());
        var journal=s.one.getPersistentData().getCompound("WorkLessons");
        var tips=journal.getCompound("Advice");
        var tip=tips.getCompound(tips.getAllKeys().iterator().next());
        tip.putLong("When",now-6001);
        t.assertTrue(novice.routeCost(origin,near)==0,"Stale road advice");
        tip.putLong("When",now);
        t.assertTrue(novice.routeCost(origin,near)>0,"Fresh advice absent before switching teams");
        journal.putUUID("Team",UUID.randomUUID());
        t.assertTrue(novice.routeCost(origin,near)==0,"Leaked advice from another team");
        s.done();
        t.succeed();
    }
}
