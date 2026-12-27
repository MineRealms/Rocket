package cn.minerealms.astracivilization.bandfolk;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import static cn.minerealms.astracivilization.bandfolk.WorkshopTests.Site;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Social110Tests {
    private static CompoundTag mind(HandEntity h) {
        h.mind.social.mood();
        return h.getPersistentData().getCompound(HandMind.KEY);
    }

    private static CompoundTag tie(HandEntity h,HandEntity other) {
        return mind(h).getCompound("Bonds").getCompound(other.getUUID().toString());
    }

    private static Site setup(GameTestHelper t,int height) {
        var s=new Site(t,height);
        int offset=0;
        for (var h:List.of(s.lead,s.one,s.two)) {
            h.setProfession(BandData.Profession.HAULER);
            h.setHealth(h.getMaxHealth());
            h.getNavigation().stop();
            float yaw=h==s.lead?-90:90;
            h.moveTo(s.pad.south().east(offset++),yaw,0);
            h.setYHeadRot(yaw);
            h.setOnGround(true);
            var d=mind(h);
            for (var key:List.of("Care","Sociability","Curiosity","Caution")) d.putInt(key,0);
            d.putInt("Patience",100);
        }
        for (int i=0;i<3;i++) s.lead.mind.receipt(s.one,true);
        return s;
    }

    private static void talk(Site s) {
        for (var h:List.of(s.lead,s.one)) {
            mind(h).remove("NextTalk");
            tie(h,h==s.lead?s.one:s.lead).remove("Talked");
        }
        s.lead.setYHeadRot(-90);
        new HandMind(s.lead).social.idle(s.level,HandEntity.class,h->h==s.one?s.one.mind.social:null);
    }

    @GameTest(template="hand_meadow",batch="social110_trauma")
    public static void confidenceNeedsARealSafeReturn(GameTestHelper t) {
        var level=t.getLevel();
        var origin=t.absolutePos(new BlockPos(2,3,4));
        var site=origin.east(7);
        var h=(HandEntity)EntityType.VILLAGER.create(level);
        h.moveTo(origin,0,0);
        var view=h.mind.social;
        t.assertTrue(view.socialCues()==0 && !h.getPersistentData().contains("AstraFeelings"),"A glance wrote a mood");
        double baseline=h.mind.assignmentCost(HandMind.Skill.MINE);
        for (int i=0;i<14;i++) view.airIncident(site,"搬运");
        double fear=view.emotionalCost("MOON");
        var record=h.getPersistentData().getCompound("AstraFeelings");
        t.assertTrue(record.getInt("Alarm")==3 && fear>view.emotionalCost("制作")
                && h.mind.assignmentCost(HandMind.Skill.MINE)>baseline
                && view.emotionalCost("救援")==0 && view.emotionalCost("供氧抢电")==0
                && (view.socialCues()&2)!=0,"Stress overrode urgent work or counted repeated alarms");
        var copy=(HandEntity)EntityType.VILLAGER.create(level);
        copy.load(h.saveWithoutId(new CompoundTag()));
        var mind=copy.mind.social;
        t.runAfterDelay(2,()->{
            copy.moveTo(site,0,0);
            mind.airCheck(false);
            mind.safePassage(site);
            t.assertTrue(mind.emotionalCost("MOON")==fear && mind.checkAir(site),"False recovery on reload");
            copy.moveTo(origin,0,0);
            mind.airCheck(true);
            t.assertTrue(mind.emotionalCost("MOON")==fear,"A pressure reading became a safe trip");
            copy.moveTo(site,0,0);
            mind.safePassage(site);
            double eased=mind.emotionalCost("MOON");
            for (int i=0;i<12;i++) mind.safePassage(site);
            t.assertTrue(eased>0 && eased<fear && mind.emotionalCost("MOON")==eased && mind.checkAir(site)
                    && mind.biography().contains("亲自安全通过"),"Safe arrival did not give proportional reassurance");
            t.succeed();
        });
    }

    @GameTest(template="hand_meadow",batch="social110_debt")
    public static void oneApologyCannotRepairTwoFriendships(GameTestHelper t) {
        var s=setup(t,220);
        try {
            var client=s.lead.mind.social;
            var worker=s.one.mind.social;
            for (int i=0;i<3;i++) client.receipt(worker,true);
            client.receipt(worker,false);
            var claim=tie(s.lead,s.one);
            t.assertTrue(client.friend(s.one.getUUID()),"One delay ended a strong friendship");
            claim.putLong("LastMiss",s.level.getGameTime()-601);
            client.receipt(worker,false);
            t.assertTrue(client.bond(s.one.getUUID())>=3 && !client.friend(s.one.getUUID())
                    && client.biography().contains("失和") && worker.biography().contains("内疚"),
                    "Accumulated goodwill erased two real missed commitments");
            s.two.mind.receipt(s.one,false);
            s.two.mind.receipt(s.one,true);
            t.assertTrue((worker.socialCues()&24)==24 && !client.friend(s.one.getUUID())
                    && worker.biography().contains("自豪") && worker.biography().contains("内疚"),"Settled the wrong person's claim");
            client.receipt(worker,true);
            t.assertTrue(client.friend(s.one.getUUID()) && !worker.biography().contains("内疚")
                    && client.biography().contains("重修旧好") && !claim.contains("Estranged")
                    && !claim.contains("Missed") && s.one.provisions.isEmpty(),"Failed to reconcile after delivery");
        } finally {s.done();}
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="social110_mentors")
    public static void onlyThePupilCanReportAVerifiedLesson(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,223,()->setup(t,223),s->{
            s.lead.mind.lessons.production("crew/协产",true,6);
            talk(s);
            var pupil=s.one.mind.social;
            t.assertTrue(pupil.report().contains("等自己实践再判断") && !mind(s.one).contains("TeacherReturn"),
                    "Hearing advice became a completed apprenticeship");
            s.one.mind.lessons.production("crew/协产",true,8);
            pupil.review();
            t.assertTrue(pupil.biography().contains("向师傅报喜") && !s.lead.mind.social.biography().contains("带徒"),
                    "Remote lesson credit");
            var note=mind(s.one).getCompound("TeacherReturn");
            note.putString("Group","Crew/other");
            talk(s);
            t.assertFalse(s.lead.mind.social.biography().contains("带徒"),"Teacher feedback crossed teams");
            note.putString("Group","Crew/"+s.one.commander());
            talk(s);
            talk(s);
            t.assertTrue(!mind(s.one).contains("TeacherReturn") && pupil.biography().contains("师承 1 次")
                    && s.lead.mind.social.biography().contains("带徒 1 次") && s.one.jobs.freight.isEmpty()
                    && s.one.mind.practice(HandMind.Skill.FACTORY)==0,"Trial report fabricated work or was counted twice");
        });
    }

    @GameTest(template="hand_meadow",batch="social110_contest")
    public static void friendlyChallengeNeedsBothToPractise(GameTestHelper t) {
        SocialNinetyTests.whenReady(t,224,()->setup(t,224),s->{
            s.one.mind.receipt(s.lead,true);
            var lead=s.lead.mind.social;
            double before=lead.disposition("DELIVER");
            talk(s);
            t.assertTrue((lead.socialCues()&5)==5 && mind(s.lead).contains("Challenge") && mind(s.one).contains("Challenge")
                    && lead.disposition("DELIVER")>before && !mind(s.two).contains("Challenge"),"No personal challenge or leaked meeting");
            for (var h:List.of(s.lead,s.one)) {
                mind(h).getCompound("Challenge").putLong("At",s.level.getGameTime()-1);
                mind(h).getCompound("Interests").getCompound("DELIVER").putLong("At",s.level.getGameTime()-610);
            }
            lead.practiced("DELIVER",true);
            s.one.mind.social.practiced("MAKE",true);
            talk(s);
            t.assertTrue(mind(s.lead).getCompound("Challenge").contains("Ready")
                    && !mind(s.one).getCompound("Challenge").contains("Ready")
                    && !mind(s.lead).getCompound("Biography").contains("切磋"),"One-sided practice ended the challenge");
            s.one.mind.social.practiced("DELIVER",true);
            talk(s);
            t.assertTrue(!mind(s.lead).contains("Challenge") && !mind(s.one).contains("Challenge")
                    && lead.biography().contains("切磋 1 次") && s.one.mind.social.biography().contains("切磋 1 次")
                    && s.lead.getTarget()==null && s.one.getTarget()==null,"Contest did not end peacefully");
        });
    }
}
