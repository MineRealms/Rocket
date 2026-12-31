package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.ResidentMind;
import cn.minerealms.astracivilization.storage.NpcSight;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static cn.minerealms.astracivilization.bandfolk.WorkshopTests.Site;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class SocialEightyTests {
    private static CompoundTag book(HandEntity h) {
        h.mind.social.mood();
        return h.getPersistentData().getCompound(HandMind.KEY);
    }

    private static CompoundTag tie(HandEntity a,HandEntity b) {
        return book(a).getCompound("Bonds").getCompound(b.getUUID().toString());
    }

    private static void friends(HandEntity a,HandEntity b) {
        for (int i=0;i<3;i++) a.mind.receipt(b,true);
    }

    private static void pause(HandEntity a,HandEntity b) {
        book(a).remove("NextTalk");
        book(b).remove("NextTalk");
        tie(a,b).remove("Talked");
        tie(b,a).remove("Talked");
    }

    private static void position(HandEntity h,BlockPos p,float yaw) {
        // Hiring raises the warden's cap from 20 to 36 without healing. Use healthy
        // volunteers here so the existing recovery gate can stay in force.
        h.setHealth(h.getMaxHealth());
        h.getNavigation().stop();
        h.moveTo(p,yaw,0);
        h.setYHeadRot(yaw);
        h.setOnGround(true);
    }

    private static Site site(GameTestHelper t,int y) {
        var s=new Site(t,y);
        var p=s.pad.south();
        position(s.lead,p,-90);
        position(s.one,p.east(),-90);
        position(s.two,p.east(2),90);
        return s;
    }

    @GameTest(template="hand_meadow",batch="social80_memory")
    public static void lifeStoryOutlastsRecentEvents(GameTestHelper t) {
        var s=site(t,235);
        var person=s.lead.mind.social;
        // Do not depend on whether the neighbouring chunk has started tracking s.one yet.
        var helper=(HandEntity)EntityType.VILLAGER.create(s.level);
        var patient=(HandEntity)EntityType.VILLAGER.create(s.level);
        helper.setCustomName(Component.literal("云杉"));
        helper.mind.social.helped(patient.mind.social);
        helper.setCustomName(Component.literal("已改名"));
        t.assertTrue(patient.mind.social.biography().contains("获救（云杉）"),"Unindexed witness lost a name");
        double before=person.disposition("EXPLORE");
        s.one.setCustomName(Component.literal("青松"));
        s.one.mind.social.helped(person);
        person.airIncident(s.pad,"远行");
        for (int i=0;i<16;i++) person.receipt(s.two.mind.social,true);
        var copy=(HandEntity)EntityType.VILLAGER.create(s.level);
        copy.load(s.lead.saveWithoutId(new CompoundTag()));
        var story=copy.mind.social.biography();
        t.assertTrue(story.contains("获救") && story.contains("青松") && story.contains("失压")
                && copy.mind.social.disposition("EXPLORE")<before,"Lost a life event after save and reload "+story);
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="social80_practice")
    public static void repeatedPracticeChangesInterests(GameTestHelper t) {
        var s=site(t,236);
        var person=s.lead.mind.social;
        person.biography();
        var life=book(s.lead).getCompound("Life");
        life.putString("Hobby","读书");
        double before=person.disposition("FARM");
        for (int i=0;i<20;i++) person.practiced("FARM",true);
        var farm=book(s.lead).getCompound("Interests").getCompound("FARM");
        t.assertTrue(farm.getInt("Affinity")==1 && !life.contains("FirstHobby"),"One batch counted 20 times");
        for (int i=0;i<2;i++) {
            farm.putLong("At",s.level.getGameTime()-601);
            person.practiced("FARM",true);
        }
        t.assertTrue(life.getString("FirstHobby").equals("读书") && life.getString("Hobby").equals("园艺")
                && person.disposition("FARM")>before+1 && person.biography().contains("专长"),person.biography());
        double after=person.disposition("FARM");
        farm.putLong("At",s.level.getGameTime()-601);
        person.practiced("FARM",false);
        t.assertTrue(person.disposition("FARM")<after && person.disposition("FARM")>before,"Failure erased all practice");
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="social80_partners")
    public static void partnersPreferTrustedColleagues(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,237,()->site(t,237),s->checkPartners(t,s));
    }

    private static void checkPartners(GameTestHelper t,Site s) {
        var person=s.lead.mind.social;
        friends(s.lead,s.one);
        friends(s.lead,s.two);
        s.lead.mind.receipt(s.one,true);
        t.assertFalse(person.preferredPartner(s.one.getUUID()),"Single handover became a team");
        tie(s.lead,s.two).getCompound("Together").putLong("At",s.level.getGameTime()-601);
        tie(s.two,s.lead).getCompound("Together").putLong("At",s.level.getGameTime()-601);
        s.lead.mind.receipt(s.two,true);
        t.assertTrue(person.preferredPartner(s.two.getUUID()) && s.two.mind.social.preferredPartner(s.lead.getUUID()),
                "Partners did not recognize each other");
        person.idle(s.level,HandEntity.class,h->h==s.one||h==s.two?h.mind.social:null);
        t.assertTrue(book(s.two).contains("NextTalk") && !book(s.one).contains("NextTalk"),
                "Ignored familiar partner at equal trust");
        person.membership(()->"Crew/other",true);
        t.assertFalse(person.preferredPartner(s.two.getUUID()),"Transferred group privileges");
    }

    @GameTest(template="hand_meadow",batch="social80_agreement")
    public static void mediatorNeedsBothParties(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,238,()->site(t,238),s->checkMediation(t,s));
    }

    private static void checkMediation(GameTestHelper t,Site s) {
        friends(s.lead,s.one);
        friends(s.lead,s.two);
        friends(s.one,s.two);
        book(s.lead).putInt("Patience",100);
        s.two.mind.receipt(s.one,false);
        var supplier=tie(s.one,s.two);
        var client=tie(s.two,s.one);
        // A private conversation would itself alter demand and introduce a talk
        // cooldown. Keep the absent principals out of sight for this first scan.
        s.lead.setYHeadRot(90);
        new HandMind(s.lead).social.idle(s.level,HandEntity.class,h->h==s.one||h==s.two?h.mind.social:null);
        t.assertTrue(!supplier.contains("Mediated") && !client.contains("Mediated")
                && !book(s.lead).contains("NextTalk"),"Mediated without seeing participants");
        position(s.lead,s.pad.south(),-90);
        position(s.one,s.pad.south().east(),-90);
        position(s.two,s.pad.south().east(2),90);
        for (var peer:java.util.List.of(s.one,s.two)) {
            t.assertTrue(NpcSight.isFacing(s.lead,peer.getEyePosition()) && s.lead.hasLineOfSight(peer)
                    && peer.hasLineOfSight(s.lead) && !peer.isNoAi() && !peer.isSleeping()
                    && !peer.isInvisible() && !peer.isPassenger() && !peer.isTrading()
                    && peer.getNavigation().isDone() && peer.getTarget()==null && peer.hurtTime==0,
                    "Invalid participant "+peer+" sight="+NpcSight.isFacing(s.lead,peer.getEyePosition())
                            +" visible="+s.lead.hasLineOfSight(peer)+" NoAI="+peer.isNoAi());
        }
        t.assertTrue(s.one.mind.social.friend(s.lead.getUUID()) && s.two.mind.social.friend(s.lead.getUUID())
                && s.lead.mind.social.friend(s.one.getUUID()) && s.lead.mind.social.friend(s.two.getUUID()),
                "Mediator does not have both parties' trust");
        s.one.provisions.setItem(0,new ItemStack(Items.BREAD,3));
        var seen=new java.util.HashSet<HandEntity>();
        s.lead.mind.social.idle(s.level,HandEntity.class,h->{
            if (h!=s.one && h!=s.two) return null;
            seen.add(h);
            return h.mind.social;
        });
        t.assertTrue(seen.contains(s.one) && seen.contains(s.two),"Incomplete neighborhood "+seen);
        t.assertTrue(supplier.contains("Mediated") && client.contains("Mediated") && supplier.contains("Apology")
                && client.contains("Missed") && s.two.provisions.isEmpty() && s.one.provisions.countItem(Items.BREAD)==3,
                "Mediation did not preserve the unpaid claim "+supplier+" "+client
                        +" mediator="+s.lead.mind.report()+" parties="+s.one.mind.report()+" / "+s.two.mind.report());
        pause(s.one,s.two);
        s.one.mind.social.idle(s.level,HandEntity.class,h->h==s.two?h.mind.social:null);
        t.assertTrue(s.one.provisions.countItem(Items.BREAD)==2 && s.two.provisions.countItem(Items.BREAD)==1
                && !supplier.contains("Apology") && !client.contains("Missed")
                && book(s.one).getCompound("Biography").contains("和解"),"Real repayment missing "+supplier+" "+client);
    }

    @GameTest(template="hand_meadow",batch="social80_gratitude")
    public static void returnFavorRequiresRealSupplies(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,239,()->site(t,239),s->checkFavor(t,s));
    }

    private static void checkFavor(GameTestHelper t,Site s) {
        s.one.mind.social.helped(s.lead.mind.social);
        var history=book(s.lead).getCompound("Biography");
        book(s.lead).putInt("Care",0);
        var link=tie(s.lead,s.one);
        link.putLong("Rescued",s.level.getGameTime()-8*24000L);
        s.lead.provisions.setItem(0,new ItemStack(Items.BREAD,2));
        new HandMind(s.lead).social.idle(s.level,HandEntity.class,h->h==s.one?h.mind.social:null);
        t.assertTrue(!history.contains("报恩") && !history.getCompound("获救").getBoolean("Repaid")
                && s.lead.provisions.countItem(Items.BREAD)==2 && s.one.provisions.isEmpty(),"Gave away reserves");
        pause(s.lead,s.one);
        link.putInt("Trust",1);
        s.lead.provisions.setItem(0,new ItemStack(Items.BREAD,3));
        s.lead.mind.social.idle(s.level,HandEntity.class,h->h==s.one?h.mind.social:null);
        t.assertTrue(history.contains("报恩") && history.getCompound("获救").getBoolean("Repaid")
                && s.lead.provisions.countItem(Items.BREAD)==2 && s.one.provisions.countItem(Items.BREAD)==1,
                "Forgot first rescuer after short debt expired "+history);
    }

    @GameTest(template="hand_meadow",batch="social80_culture")
    public static void cultureChangesVolunteerChoice(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,240,()->site(t,240),s->checkCulture(t,s));
    }

    private static void checkCulture(GameTestHelper t,Site s) {
        var person=s.lead.mind.social;
        book(s.lead).putInt("Care",0);
        new HandMind(s.one).social.idle(s.level,HandEntity.class,h->h==s.two?h.mind.social:null);
        var request=book(s.one).getCompound("SeekingHelp");
        t.assertTrue(request.hasUUID("Who") && request.getUUID("Who").equals(s.two.getUUID())
                && s.two.provisions.isEmpty() && s.one.provisions.isEmpty() && !book(s.one).contains("SupplyRequest"),
                "No real request, or an empty neighbor promised nonexistent food");
        pause(s.one,s.two);
        s.lead.provisions.setItem(0,new ItemStack(Items.BREAD,3));
        new HandMind(s.lead).social.idle(s.level,HandEntity.class,h->h==s.one?h.mind.social:null);
        t.assertTrue(s.one.provisions.isEmpty() && s.lead.provisions.countItem(Items.BREAD)==3,"Unexpected free trade");
        pause(s.lead,s.one);
        person.culture(()->"PROXIMA_ANT","CIVILIAN");
        s.one.setYHeadRot(90);
        position(s.two,s.pad.south().west(),-90);
        s.one.mind.social.idle(s.level,HandEntity.class,h->h==s.lead||h==s.two?h.mind.social:null);
        t.assertTrue(s.one.provisions.countItem(Items.BREAD)==1 && s.lead.provisions.countItem(Items.BREAD)==2
                && !book(s.one).contains("SeekingHelp") && s.two.provisions.isEmpty(),
                "Collective did not share own surplus");
        person.culture(()->"MARTIAN","CIVILIAN");
        double trade=person.disposition("TRADE"),power=person.disposition("POWER");
        person.culture(()->"MERCURY","CIVILIAN");
        t.assertTrue(person.disposition("TRADE")<trade && person.disposition("POWER")>power,
                "Origin did not affect work preferences");
    }

    @GameTest(template="hand_meadow",batch="social80_lesson")
    public static void teachingChangesPracticalInterest(GameTestHelper t) {
        // The lesson performs a real neighbourhood query on the spawn tick.
        // Wait for both spawn and meeting sections before adding the actors.
        SocialNinetyTests.whenReady(t,241,()->site(t,241),s->checkTeaching(t,s));
    }

    private static void checkTeaching(GameTestHelper t,Site s) {
        var teacher=new ResidentMind(s.lead);
        var pupil=new ResidentMind(s.one);
        teacher.social.culture(()->"VENUS","CIVILIAN");
        pupil.social.culture(()->"VENUS","CIVILIAN");
        for (int i=0;i<3;i++) teacher.social.receipt(pupil.social,true);
        teacher.result("REPAIR",true,15);
        var student=s.one.getPersistentData().getCompound("AstraResidentLessons");
        double before=pupil.social.disposition("STUDY");
        boolean[] seen={false};
        teacher.social.idle(s.level,HandEntity.class,h->{
            if (h!=s.one) return null;
            seen[0]=true;
            return pupil.social;
        });
        t.assertTrue(seen[0],"Teacher never encountered the indexed pupil");
        t.assertTrue(pupil.social.disposition("STUDY")>before && student.getCompound("Advice").contains("Plan/REPAIR")
                && !student.getCompound("Plan").contains("REPAIR") && !student.getCompound("Biography").contains("出师"),
                "Lesson missing or was treated as firsthand experience "+student);
        pupil.result("REPAIR",true,21);
        t.assertTrue(student.getCompound("Biography").contains("出师"),"Forgot verified lesson "+student);
    }
}
