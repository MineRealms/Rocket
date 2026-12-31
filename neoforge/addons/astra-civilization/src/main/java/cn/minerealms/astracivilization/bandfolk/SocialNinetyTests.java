package cn.minerealms.astracivilization.bandfolk;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static cn.minerealms.astracivilization.bandfolk.WorkshopTests.Site;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class SocialNinetyTests {
    private static CompoundTag mind(HandEntity h) {
        h.mind.social.mood();
        return h.getPersistentData().getCompound(HandMind.KEY);
    }

    private static CompoundTag tie(HandEntity a,HandEntity b) {
        return mind(a).getCompound("Bonds").getCompound(b.getUUID().toString());
    }

    private static void pause(HandEntity a,HandEntity b) {
        for (var h:List.of(a,b)) mind(h).remove("NextTalk");
        tie(a,b).remove("Talked");
        tie(b,a).remove("Talked");
    }

    private static void place(HandEntity h,BlockPos p,float yaw) {
        h.setHealth(h.getMaxHealth());
        h.getNavigation().stop();
        h.moveTo(p,yaw,0);
        h.setYHeadRot(yaw);
        h.setOnGround(true);
    }

    private static void friends(HandEntity a,HandEntity b) {
        for (int i=0;i<3;i++) a.mind.receipt(b,true);
    }

    // These conversations query the entity index in the same tick as spawn.
    // Preparing terrain alone does not ensure the section is already ticking.
    private static void whenReady(GameTestHelper t,int height,java.util.function.Consumer<Site> check) {
        whenReady(t,height,()->scene(t,height),check);
    }

    static void whenReady(GameTestHelper t,int height,java.util.function.Supplier<Site> setup,
                          java.util.function.Consumer<Site> check) {
        var origin=t.absolutePos(new BlockPos(4,1,4)).atY(height).south();
        // Include the signalling drill's final positions as well as its spawn points.
        whenIndexed(t,origin.west(4).north(),origin.east(4).south(3),()->{
            var s=setup.get();
            try {
                var near=s.level.getEntities(s.lead,s.lead.getBoundingBox().inflate(5,2,5));
                t.assertTrue(near.contains(s.one) && near.contains(s.two),"Missing participant before observation");
                check.accept(s);
            } finally {
                s.done();
            }
        });
    }

    static void whenIndexed(GameTestHelper t,BlockPos from,BlockPos to,Runnable check) {
        var level=t.getLevel();
        var claimed=new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        var area=new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        // A forced chunk can still be missing from the entity lookup this tick.
        for (var pos:BlockPos.betweenClosed(from,to)) {
            var chunk=new net.minecraft.world.level.ChunkPos(pos);
            if (area.add(chunk) && level.setChunkForced(chunk.x,chunk.z,true)) claimed.add(chunk);
        }
        t.startSequence().thenWaitUntil(()->t.assertTrue(area.stream().allMatch(chunk ->
                level.isPositionEntityTicking(chunk.getMiddleBlockPosition(from.getY()))
                && level.areEntitiesLoaded(chunk.toLong())),"Inactive social test section "+area))
            .thenExecute(()->{
                try {
                    check.run();
                } finally {
                    for (var chunk:claimed) level.setChunkForced(chunk.x,chunk.z,false);
                }
            }).thenSucceed();
    }

    private static Site scene(GameTestHelper t,int height) {
        var s=new Site(t,height);
        place(s.lead,s.pad.south(),-90);
        place(s.one,s.pad.south().east(2),90);
        place(s.two,s.pad.south().east(),90);
        friends(s.lead,s.one);
        return s;
    }

    private static CompoundTag work(HandEntity h) {
        return h.getPersistentData().getCompound("WorkLessons");
    }

    private static void lesson(Site s) {
        s.lead.mind.social.idle(s.level,HandEntity.class,h->h==s.one?h.mind.social:null);
        // Advance only the one-tick separation from the conversation. Both
        // reciprocal appointments, teacher, subject and evidence are real.
        long earlier=s.level.getGameTime()-1;
        work(s.lead).getCompound("ShowPupil").putLong("At",earlier);
        work(s.one).getCompound("WatchTeacher").putLong("At",earlier);
    }

    // Drive the real completion callback with distinct, short active shifts.
    private static void completed(CrewBrain round,HandEntity actor,String job) {
        var kit=actor.getPersistentData().getCompound(Response.KEY);
        kit.remove("Review");
        kit.putLong("Started",actor.level().getGameTime()-12);
        actor.getPersistentData().put(Response.KEY,kit);
        round.feedback(actor,actor.blockPosition(),job,true);
    }

    @GameTest(template="hand_meadow",batch="social90_witness")
    public static void observationNeedsRealRepetition(GameTestHelper t) {
        whenReady(t,246,s->{
            var round=new CrewBrain(s.job(),s.level.getGameTime());
            var pupil=s.one.mind.lessons;
            completed(round,s.lead,"协作补缺");
            lesson(s);
            var tip=work(s.one).getCompound("Advice").getCompound("Plan/crew/协作补缺");
            double heard=pupil.method("crew/协作补缺");
            t.assertTrue(heard<0 && !tip.contains("ObservedAt") && pupil.method("crew/联产备料")==0,
                    "Advice alone granted a demonstration or a related skill");
            s.one.setYHeadRot(-90);
            completed(round,s.lead,"协作补缺");
            t.assertFalse(tip.contains("ObservedAt"),"Saw an action behind the learner");
            s.one.setYHeadRot(90);
            completed(round,s.lead,"协产");
            t.assertTrue(!tip.contains("ObservedAt") && pupil.method("crew/协产")==0,"Wrong lesson");
            completed(round,s.lead,"协作补缺");
            t.assertTrue(tip.contains("ObservedAt") && pupil.method("crew/协作补缺")<heard && pupil.method("crew/联产备料")==0
                    && !work(s.one).contains("Plan") && !work(s.two).contains("Advice")
                    && s.one.mind.practice(HandMind.Skill.MOON)==0 && s.one.mind.practice(HandMind.Skill.FACTORY)==0
                    && s.one.provisions.isEmpty() && s.one.jobs.freight.isEmpty(),"Fabricated practice or missing observation "+work(s.one));
            s.one.mind.social.membership(()->"Crew/other",true);
            t.assertTrue(pupil.method("crew/协作补缺")==heard,"Observation boost crossed group boundaries");
            s.one.mind.social.membership(()->"Crew/"+s.one.commander(),true);
            completed(round,s.one,"协作补缺");
            t.assertTrue(pupil.method("crew/联产备料")<0 && pupil.method("crew/联产备料")>=-.65 && pupil.method("crew/协产")==0,
                    "Verified example failed to transfer selectively "+work(s.one));
            var copy=(HandEntity)EntityType.VILLAGER.create(s.level);
            copy.load(s.one.saveWithoutId(new CompoundTag()));
            double cost=round.cost(copy,s.pad,"联产备料",null);
            t.assertTrue(copy.mind.lessons.method("crew/联产备料")<0,"Forgot the verified example on reload");
            work(copy).getCompound("VerifiedExample").putLong("At",s.level.getGameTime()-6000);
            t.assertTrue(copy.mind.lessons.method("crew/联产备料")==0 && round.cost(copy,s.pad,"联产备料",null)>cost,
                    "Expired example still influenced the production scorer");
            completed(round,s.one,"联产备料");
            t.assertTrue(mind(s.one).getCompound("Biography").contains("变通") && !work(s.one).contains("VerifiedExample")
                    && s.one.mind.practice(HandMind.Skill.FACTORY)==1,"Missing firsthand production credit");
        });
    }

    @GameTest(template="hand_meadow",batch="social90_route")
    public static void verifiedRouteAnalogyCanFail(GameTestHelper t) {
        whenReady(t,247,s->{
            var source=s.lead.mind.lessons;
            var pupil=s.one.mind.lessons;
            var end=s.lead.blockPosition();
            var from=end.west(6);
            source.route(from,end,true,5);
            lesson(s);
            source.route(from,end,true,6);
            t.assertTrue(pupil.routeCost(from,end)<0 && pupil.routeCost(from,end.south())==0,
                    "One observation became a general rule");
            pupil.route(from,end,true,7);
            t.assertTrue(pupil.routeCost(from,end.south())<0 && pupil.routeCost(from,end.above())==0
                    && pupil.routeCost(from.north(),end.south())==0 && pupil.routeCost(from,end.south(4))==0,
                    "Wrong floor, origin or destination "+work(s.one));
            pupil.route(from,end.south(),false,90);
            t.assertTrue(pupil.routeCost(from,end.south())>0 && pupil.routeCost(from,end.north())==0
                    && !work(s.one).contains("VerifiedExample") && pupil.mentorWeight(s.lead.getUUID(),"Road","")>1,
                    "Did not retire analogy or incorrectly blamed the mentor");
        });
    }

    @GameTest(template="hand_meadow",batch="social90_group")
    public static void friendsGatherOnlyAtLeisure(GameTestHelper t) {
        whenReady(t,248,s->{
            friends(s.lead,s.two);
            friends(s.one,s.two);
            mind(s.lead).putInt("Sociability",100);
            for (var h:List.of(s.lead,s.one,s.two)) h.provisions.setItem(0,new ItemStack(Items.BREAD));
            s.level.setDayTime(10300);
            s.one.mind.social.life.duty(true);
            new HandMind(s.lead).social.idle(s.level,HandEntity.class,h->h==s.one||h==s.two?h.mind.social:null);
            t.assertFalse(mind(s.lead).contains("GatheredWith"),"Called a guard off duty");
            pause(s.lead,s.one);
            pause(s.lead,s.two);
            s.one.mind.social.life.duty(false);
            s.lead.mind.social.idle(s.level,HandEntity.class,h->h==s.one||h==s.two?h.mind.social:null);
            for (var h:List.of(s.lead,s.one,s.two)) {
                var book=mind(h);
                t.assertTrue(book.hasUUID("GatheredWith") && book.hasUUID("GatheredAlso")
                        && !book.getUUID("GatheredWith").equals(book.getUUID("GatheredAlso"))
                        && book.getCompound("Biography").contains("小聚") && book.getLong("NextGathering")>s.level.getGameTime()
                        && h.provisions.countItem(Items.BREAD)==1 && h.getTarget()==null,
                        "Meeting lost a participant or spent food "+h.mind.report());
            }
        });
    }

    @GameTest(template="hand_meadow",batch="social90_promise")
    public static void missesChangeFuturePromises(GameTestHelper t) {
        whenReady(t,249,s->{
            friends(s.lead,s.one);
            var link=tie(s.lead,s.one);
            s.lead.mind.receipt(s.one,false);
            s.lead.mind.receipt(s.one,false);
            t.assertTrue(link.getInt("Misses")==1,"Counted one delay twice");
            link.putLong("LastMiss",s.level.getGameTime()-601);
            s.lead.mind.receipt(s.one,false);
            var emotion=s.one.getPersistentData().getCompound("AstraDeliberation");
            s.one.provisions.setItem(0,new ItemStack(Items.WHEAT));
            s.lead.mind.social.idle(s.level,HandEntity.class,h->h==s.one?h.mind.social:null);
            t.assertTrue(link.getInt("Misses")==2 && emotion.getLong("EmbarrassedUntil")>s.level.getGameTime()
                    && !mind(s.one).contains("SupplyPromise") && mind(s.lead).contains("NextTalk"),
                    "Immediately renewed after repeated failures "+link);
            pause(s.lead,s.one);
            s.lead.mind.receipt(s.one,true);
            new HandMind(s.lead).social.idle(s.level,HandEntity.class,h->h==s.one?h.mind.social:null);
            t.assertTrue(link.getInt("Misses")==1 && !emotion.contains("EmbarrassedUntil")
                    && mind(s.one).contains("SupplyPromise") && mind(s.lead).contains("SupplyRequest")
                    && s.one.provisions.countItem(Items.WHEAT)==1 && s.lead.provisions.isEmpty(),
                    "Could not rebuild trust after actual delivery "+link);
        });
    }

    @GameTest(template="hand_meadow",batch="social90_reserves")
    public static void shortageVisitsUseOnlySurplus(GameTestHelper t) {
        whenReady(t,250,s->{
            s.lead.mind.social.idle(s.level,HandEntity.class,h->h==s.one?h.mind.social:null);
            var plan=mind(s.lead).getCompound("FollowUp");
            t.assertTrue(plan.hasUUID("Who") && plan.getUUID("Who").equals(s.one.getUUID()),"No appointment");
            pause(s.lead,s.one);
            plan.putLong("Due",s.level.getGameTime());
            s.lead.provisions.setItem(0,new ItemStack(Items.BREAD,2));
            new HandMind(s.lead).social.idle(s.level,HandEntity.class,h->h==s.one||h==s.two?h.mind.social:null);
            t.assertTrue(plan.getBoolean("Tried") && s.lead.provisions.countItem(Items.BREAD)==2
                    && s.one.provisions.isEmpty() && !mind(s.two).contains("NextTalk"),"Gave away reserves or visited the wrong person");
            pause(s.lead,s.one);
            plan.putLong("Due",s.level.getGameTime());
            s.lead.provisions.setItem(0,new ItemStack(Items.BREAD,3));
            new HandMind(s.lead).social.idle(s.level,HandEntity.class,h->h==s.one?h.mind.social:null);
            t.assertTrue(s.one.provisions.countItem(Items.BREAD)==1 && s.lead.provisions.countItem(Items.BREAD)==2
                    && !mind(s.lead).contains("FollowUp") && !mind(s.one).contains("SeekingHelp"),
                    "Resupply did not resolve the appointment");
        });
    }

    @GameTest(template="hand_meadow",batch="social90_checkup",timeoutTicks=130)
    public static void returningCarerWalksToPatient(GameTestHelper t) {
        var s=new Site(t,251);
        var p=s.pad.south(5);
        var visitor=(HandEntity)EntityType.VILLAGER.create(s.level);
        var patient=(HandEntity)EntityType.VILLAGER.create(s.level);
        for (var h:List.of(visitor,patient)) {
            h.setHomeVillage(p.asLong());
            h.setProfession(BandData.Profession.FARMHAND);
            h.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(h==visitor?.35:0);
            place(h,h==visitor?p.west(2):p.east(2),h==visitor?-90:90);
            s.level.addFreshEntity(h);
        }
        patient.setHealth(patient.getMaxHealth()-3);
        float health=patient.getHealth();
        visitor.mind.social.helped(patient.mind.social);
        var appointment=mind(visitor).getCompound("FollowUp");
        t.assertTrue(appointment.getBoolean("Care"),"Forgot treated patient");
        appointment.putLong("Due",s.level.getGameTime());
        var start=visitor.position();
        t.onEachTick(()->{
            s.level.setDayTime(3000);
            visitor.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            patient.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            patient.getNavigation().stop();
            visitor.setYHeadRot(-90);
            visitor.setXRot(0);
        });
        t.startSequence().thenIdle(5).thenExecute(()->{
            visitor.getNavigation().stop();
            visitor.mind.social.idle(s.level,HandEntity.class,h->h==patient?patient.mind.social:null);
            t.assertTrue(!appointment.getBoolean("Tried") && visitor.distanceToSqr(patient)>9,"Remote visit");
        }).thenWaitUntil(()->t.assertTrue(visitor.position().distanceTo(start)>.8
                && visitor.distanceToSqr(patient)<=9 && appointment.getBoolean("Tried"),
                "No physical visit "+visitor.mind.report()+" / "+patient.mind.report())).thenExecute(()->{
            t.assertTrue(patient.getHealth()==health && mind(visitor).getCompound("Biography").contains("回访")
                    && visitor.getInventory().isEmpty(),"Check-up invented a treatment");
            visitor.discard();
            patient.discard();
            s.done();
        }).thenSucceed();
    }
}
