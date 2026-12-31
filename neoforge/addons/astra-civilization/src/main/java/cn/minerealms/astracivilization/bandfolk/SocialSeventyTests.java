package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcAid;
import cn.minerealms.astracivilization.storage.ResidentMind;
import java.util.HashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static cn.minerealms.astracivilization.bandfolk.WorkshopTests.Site;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class SocialSeventyTests {
    private static CompoundTag book(HandEntity h) {
        return h.getPersistentData().getCompound(HandMind.KEY);
    }

    private static void friends(HandEntity a,HandEntity b) {
        for (int i=0;i<3;i++) a.mind.receipt(b,true);
    }

    private static void position(HandEntity h,BlockPos p,float yaw) {
        h.getNavigation().stop();
        h.moveTo(p,yaw,0);
        h.setYHeadRot(yaw);
        h.setOnGround(true);
    }

    private static void ask(Site s,HandEntity observer,HandEntity friend) {
        // Recreate the short-lived view used by job scorers. This resets only the scan timer.
        new HandMind(observer).social.idle(s.level,HandEntity.class,h->h==friend?friend.mind.social:null);
    }

    @GameTest(template="hand_meadow",batch="social70_support")
    public static void visibleDistressAndOneCompanion(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,220,()->new Site(t,220),s->{
            var p=s.pad.south();
            position(s.lead,p,90);
            position(s.one,p.west(2),-90);
            position(s.two,p.east(2),90);
            friends(s.one,s.lead);
            friends(s.two,s.lead);
            var attacker=t.spawnWithNoFreeWill(EntityType.HUSK,BlockPos.ZERO);
            s.lead.mind.social.offended(attacker,false);
            int mood=s.lead.mind.social.mood();
            s.one.provisions.setItem(0,new ItemStack(Items.BREAD,4));
            for (int i=0;i<3;i++) s.level.setBlockAndUpdate(p.west().above(i),Blocks.STONE.defaultBlockState());
            ask(s,s.one,s.lead);
            t.assertTrue(!book(s.lead).contains("TalkSupport") && s.lead.mind.social.mood()==mood
                    && !book(s.one).getCompound("Life").contains("Heard"),"Observed distress through a wall");
            for (int i=0;i<3;i++) s.level.setBlockAndUpdate(p.west().above(i),Blocks.AIR.defaultBlockState());
            s.one.setYHeadRot(90);
            ask(s,s.one,s.lead);
            t.assertFalse(book(s.lead).contains("TalkSupport"),"Read a signal behind the observer");
            s.one.setYHeadRot(-90);
            ask(s,s.one,s.lead);
            ask(s,s.two,s.lead);
            t.assertTrue(s.lead.mind.social.mood()==mood+16
                    && book(s.lead).getCompound("Reaction").getUUID("Who").equals(s.one.getUUID())
                    && !book(s.two).contains("NextTalk"),"Duplicate or missing companion "+s.lead.mind.report());
            t.assertTrue(s.one.mind.bond(attacker.getUUID())==0 && !book(s.one).getCompound("Life").contains("Heard")
                    && s.one.provisions.countItem(Items.BREAD)==4 && s.lead.provisions.isEmpty(),
                    "Comfort exposed a private source or moved food");
            attacker.discard();
        });
    }

    @GameTest(template="hand_meadow",batch="social70_refusal")
    public static void reservedFriendCanDeclineAndReturn(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,222,()->new Site(t,222),s->{
            position(s.lead,s.pad.south(),90);
            position(s.one,s.pad.south().west(2),-90);
            position(s.two,s.pad.south().east(2),90);
            friends(s.one,s.lead);
            friends(s.two,s.lead);
            book(s.lead).putInt("Sociability",0);
            var lost=(HandEntity)EntityType.VILLAGER.create(s.level);
            friends(s.lead,lost);
            s.lead.mind.social.mourn(lost);
            var mind=s.lead.mind.social;
            int before=mind.mood();
            ask(s,s.one,s.lead);
            t.assertTrue(mind.needsSpace() && before==mind.mood() && !book(s.lead).contains("TalkSupport")
                    && s.one.mind.social.nextStep().contains("再问"),"Refusal was ignored");
            var saved=s.lead.saveWithoutId(new CompoundTag());
            s.lead.load(saved);
            t.assertTrue(mind.needsSpace(),"Reload forgot the request for quiet");
            ask(s,s.one,s.lead);
            t.assertTrue(before==mind.mood(),"Pestered a friend after refusal");
            // Advance the agreed appointment, keeping the original cause and both parties' cooldowns intact.
            var d=book(s.lead);
            d.putLong("Invited",s.level.getGameTime()-241);
            d.putLong("QuietUntil",s.level.getGameTime()-1);
            ask(s,s.two,s.lead);
            t.assertTrue(before==mind.mood(),"Somebody else took the appointment");
            ask(s,s.one,s.lead);
            t.assertTrue(mind.mood()==before+16 && !d.hasUUID("Companion") && d.contains("Mourning")
                    && d.getCompound("Reaction").getString("What").equals("COMFORT"),"Scheduled support lost "+mind.report());
        });
    }

    @GameTest(template="hand_meadow",batch="social70_responder")
    public static void cautiousAndExperiencedResponders(GameTestHelper t) {
        // A ticket for the high platform is not sufficient for an entity search.
        SocialNinetyTests.whenReady(t,224,()->new Site(t,224),s->triage(t,s));
    }

    private static void triage(GameTestHelper t,Site s) {
        var p=s.pad.south();
        position(s.lead,p.west(4),-90);
        position(s.one,p.east(4),90);
        position(s.two,p,0);
        s.two.setHealth(5);
        s.one.setProfession(BandData.Profession.FARMHAND);
        var aid=new HashMap<HandEntity,NpcAid<HandEntity>>();
        for (var h:List.of(s.one,s.two,s.lead)) {
            aid.put(h,new NpcAid<>(h,HandEntity.class,aid::get));
            h.mind.social.mood();
        }
        book(s.lead).putInt("FieldExperience",3);
        var veteran=aid.get(s.lead);
        var helper=aid.get(s.one);
        var veteranChoice=veteran.select(s.level,true,h->h==s.two,s.lead.mind::aidCost,s.lead.mind.social);
        var newcomerChoice=helper.select(s.level,true,h->h==s.two,s.one.mind::aidCost,s.one.mind.social);
        t.assertTrue(veteranChoice==null && s.lead.mind.social.nextStep().contains("危险")
                && !veteran.assigned() && newcomerChoice==s.two && helper.assigned()
                && s.lead.getTarget()==null && s.lead.getNavigation().isDone(),"Experience did not change triage");
        helper.requestSupport();
        helper.stop();
        t.assertTrue(s.one.mind.social.nextStep().contains("缺药") && s.two.getHealth()==5,
                "Request fabricated a treatment");
        var enemy=t.spawnWithNoFreeWill(EntityType.HUSK,BlockPos.ZERO);
        enemy.moveTo(p.north(),0,0);
        enemy.setTarget(s.two);
        var other=new NpcAid<>(s.one,HandEntity.class,aid::get);
        t.assertTrue(other.select(s.level,true,h->h==s.two,s.one.mind::aidCost,s.one.mind.social)==null
                && s.one.mind.social.nextStep().contains("交战") && s.one.getTarget()==null,
                "Approached an active threat or acquired an unauthorized target");
        enemy.discard();
    }

    @GameTest(template="hand_meadow",batch="social70_signal")
    public static void supplyRequestReachesNearbyCarer(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,230,()->new Site(t,230),s->{
            var p=s.pad.south(2);
            position(s.lead,p.west(4),-90);
            position(s.one,p.south(2),180);
            position(s.two,p,0);
            t.assertTrue(s.level.getEntities(s.one,s.one.getBoundingBox().inflate(3)).contains(s.two),
                    "The injured participant is missing from the witness's entity section");
            s.two.setHealth(5);
            for (int i=0;i<3;i++) s.level.setBlockAndUpdate(p.west(2).above(i),Blocks.STONE.defaultBlockState());
            var aid=new HashMap<HandEntity,NpcAid<HandEntity>>();
            for (var h:List.of(s.one,s.two,s.lead)) aid.put(h,new NpcAid<>(h,HandEntity.class,aid::get));
            t.assertTrue(!s.lead.hasLineOfSight(s.two) && s.lead.hasLineOfSight(s.one)
                    && aid.get(s.lead).select(s.level,true,h->h==s.two,s.lead.mind::aidCost,s.lead.mind.social)==null,
                    "Received a request before anyone called");
            var first=aid.get(s.one);
            t.assertTrue(first.select(s.level,true,h->h==s.two,s.one.mind::aidCost,s.one.mind.social)==s.two,
                    "Eyewitness failed to identify the injury");
            first.requestSupport();
            first.stop();
            var relief=new NpcAid<>(s.lead,HandEntity.class,aid::get);
            t.assertTrue(relief.select(s.level,true,h->h==s.two,s.lead.mind::aidCost,s.lead.mind.social)==s.two
                    && s.lead.mind.social.nextStep().contains("听见") && !relief.inReach(s.two),
                    "Did not distinguish a local request from direct access");
            relief.stop();
        });
    }

    @GameTest(template="hand_meadow",batch="social70_gaze")
    public static void sociabilityChangesGazeAndFrequency(GameTestHelper t) {
        var s=new Site(t,232);
        var p=s.pad.south();
        position(s.lead,p.west(2),-90);
        position(s.one,p.west(2),-90);
        position(s.two,p,90);
        s.one.setProfession(BandData.Profession.FARMHAND);
        s.lead.mind.social.mood();
        s.one.mind.social.mood();
        book(s.lead).putInt("Sociability",0);
        book(s.one).putInt("Sociability",100);
        ask(s,s.lead,s.two);
        book(s.two).remove("NextTalk");
        ask(s,s.one,s.two);
        t.assertTrue(s.lead.getLookControl().isLookingAtTarget() && s.one.getLookControl().isLookingAtTarget()
                && s.lead.getLookControl().getWantedY()<s.one.getLookControl().getWantedY()-.3
                && book(s.lead).getLong("NextTalk")>book(s.one).getLong("NextTalk")
                && s.lead.commander().equals(s.one.commander()) && s.lead.getTarget()==null && s.one.getTarget()==null,
                "Changing temperament did not affect gaze and free conversation");
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="social70_visit",timeoutTicks=260)
    public static void companionWalksAndRechecksOnArrival(GameTestHelper t) {
        var s=new Site(t,234);
        var p=s.pad.south(5);
        var visitor=(HandEntity)EntityType.VILLAGER.create(s.level);
        var friend=(HandEntity)EntityType.VILLAGER.create(s.level);
        for (var h:List.of(visitor,friend)) {
            h.setHomeVillage(p.asLong());
            h.setProfession(BandData.Profession.FARMHAND);
            h.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED)
                    .setBaseValue(h==visitor?.35:0);
            position(h,h==visitor?p.west(2):p.east(2),-90);
            s.level.addFreshEntity(h);
        }
        friends(visitor,friend);
        friends(friend,s.lead);
        book(friend).putInt("Sociability",100);
        friend.mind.social.mourn(s.lead);
        var start=visitor.position();
        t.onEachTick(()->{
            s.level.setDayTime(3000);
            // Isolate the registered social goal from unrelated village errands, without
            // writing a movement command for the visitor or moving either actor.
            visitor.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
            friend.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
            friend.getNavigation().stop();
            visitor.setYHeadRot(-90);
            visitor.setXRot(0);
        });
        t.startSequence().thenIdle(5).thenExecute(()->{
            visitor.getNavigation().stop();
            visitor.mind.social.idle(s.level,HandEntity.class,h->h==friend?friend.mind.social:null);
            t.assertTrue(book(friend).hasUUID("Companion") && !book(friend).contains("TalkSupport")
                    && visitor.distanceToSqr(friend)>9,"Comfort was applied before walking");
        }).thenWaitUntil(()->t.assertTrue(visitor.position().distanceTo(start)>.8
                && visitor.distanceToSqr(friend)<=9 && book(friend).contains("TalkSupport")
                && !book(friend).hasUUID("Companion"),"No visit after approach "+visitor.position()+" "+friend.position()
                +" "+visitor.mind.report()+" "+friend.mind.report())).thenExecute(()->{
            visitor.discard();
            friend.discard();
            s.done();
        }).thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="social70_route")
    public static void safeJourneysRestoreConfidence(GameTestHelper t) {
        var s=new Site(t,226);
        var origin=s.pad.south().west(7);
        var danger=s.pad.south();
        var safe=origin.south(3);
        position(s.lead,origin,-90);
        s.lead.jobs.receive(new ItemStack(Items.COPPER_INGOT,7),GlobalPos.of(s.level.dimension(),origin),
                GlobalPos.of(s.level.dimension(),danger));
        var order=new CompoundTag();
        s.lead.jobs.save(order);
        s.lead.mind.social.airIncident(danger,"搬运");
        var saved=s.lead.saveWithoutId(new CompoundTag());
        var copy=(HandEntity)EntityType.VILLAGER.create(s.level);
        copy.load(saved);
        var social=copy.mind.social;
        double initial=social.routeRisk(danger,"搬运");
        t.assertTrue(social.checkAir(danger.east(3)) && !social.checkAir(safe) && initial>0
                && initial>social.routeRisk(danger,"采矿"),"Location or task association lost on reload");
        t.runAfterDelay(2,()->{
            position(copy,danger,0);
            social.airCheck(false);
            social.safePassage(danger);
            t.assertTrue(social.routeRisk(danger,"搬运")==initial,"Unsafe arrival was treated as success");
            double previous=initial;
            for (int i=0;i<3;i++) {
                position(copy,origin,-90);
                social.airCheck(true);
                position(copy,danger,0);
                social.safePassage(danger);
                double after=social.routeRisk(danger,"搬运");
                for (int j=0;j<4;j++) social.safePassage(danger);
                t.assertTrue(after<previous && after==social.routeRisk(danger,"搬运") && (i==2 || after>0),
                        "Wrong recovery rate or duplicate arrival after trip "+i);
                previous=after;
            }
            var after=new CompoundTag();
            copy.jobs.save(after);
            t.assertTrue(!social.checkAir(danger) && order.equals(after)
                    && copy.jobs.shipment().is(Items.COPPER_INGOT) && copy.jobs.shipment().getCount()==7,
                    "Lost route confidence, shipment or order "+after);
            s.done();
            t.succeed();
        });
    }

    @GameTest(template="hand_meadow",batch="social70_memory")
    public static void rememberedPlaceChangesWork(GameTestHelper t) {
        var s=new Site(t,228);
        var place=s.pad.south();
        position(s.lead,place,90);
        position(s.one,place.west(2),-90);
        friends(s.one,s.lead);
        var mind=s.lead.mind.social;
        double before=mind.workPreference("DELIVER");
        position(s.lead,place.east(6),90);
        mind.mourn(s.one);
        double affected=mind.workPreference("DELIVER");
        t.assertTrue(affected<before && mind.routeRisk(place,"DELIVER")>0
                && mind.routeRisk(place.east(9),"DELIVER")==0,"Lost meeting place or work effect");
        var row=book(s.lead).getList("Places",Tag.TAG_COMPOUND).getCompound(0);
        t.assertTrue(row.getUUID("Who").equals(s.one.getUUID()) && row.getLong("At")==place.asLong(),
                "Remembered the death site instead of the meeting place");
        row.putLong("When",s.level.getGameTime()-24000);
        position(s.lead,place,90);
        int events=book(s.lead).getList("SocialHistory",Tag.TAG_COMPOUND).size();
        mind.idle(s.level,HandEntity.class,h->null);
        t.assertTrue(mind.nextStep().contains("碰面") && row.contains("Recalled")
                && book(s.lead).getList("SocialHistory",Tag.TAG_COMPOUND).size()==events,"Replayed the original death");
        // Exercise the same planner API used by alien workers with two equidistant, already known stores.
        var resident=new ResidentMind(s.two);
        position(s.two,place.west(6),0);
        var other=s.two.blockPosition().south(6);
        resident.social.airIncident(place,"HAUL");
        var stores=new java.util.ArrayList<>(List.of(place,other));
        resident.rankStores(stores);
        t.assertTrue(stores.get(0).equals(other),"Resident ignored the safer store");
        s.done();
        t.succeed();
    }
}
