package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcGaze;
import cn.minerealms.astracivilization.storage.ResidentPose;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Shared dedicated-server regression tests for the near-field clocks of both clients. */
@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Motion160Tests {
    private static final int GRIEF=1, WARM=2, TENSE=4, SCAN=8, TALK=256, ANSWER=512;

    @GameTest(template="hand_meadow",batch="motion249_detour",timeoutTicks=170)
    public static void failedStopAndVerifiedDetour(GameTestHelper t) {
        Motion180Checks.detour(t);
    }

    @GameTest(template="hand_meadow",batch="motion249_expression")
    public static void independentEyeJawAndShoulderRecovery(GameTestHelper t) {
        Motion180Checks.accents(t);
    }

    @GameTest(template="hand_meadow",batch="motion239_recovery",timeoutTicks=150)
    public static void thanksFollowVerifiedAdvice(GameTestHelper t) {
        Motion180Checks.sharedRecovery(t);
    }

    private static NpcGaze listener(int elapsed,int style,int cues,float partial) {
        var p = new ResidentPose("CALM",0,180+elapsed,style,"NOD",elapsed%31,elapsed>=31,
                TALK|ANSWER|cues,0,36);
        return NpcGaze.sample(p,1,100+elapsed,partial);
    }

    @GameTest(template="hand_meadow",batch="motion160_composure")
    public static void politeSmileSlipsAndDoesNotRestartOnReply(GameTestHelper t) {
        var start = listener(2,0,TENSE,0);
        var guarded = listener(10,0,TENSE,0);
        var open = listener(10,2,TENSE,0);
        var falter = listener(16,0,TENSE,0);
        t.assertTrue(start.regulation().slip()>.9f && start.regulation().mask()==0
                && guarded.regulation().mask()>.9f && guarded.regulation().mask()>open.regulation().mask()
                && guarded.lift()>start.lift() && falter.regulation().slip()>.7f
                && falter.regulation().mask()<guarded.regulation().mask(),
                "Guarded half-smile did not follow the first tell and falter");
        t.assertTrue(guarded.voice()==NpcGaze.Voice.SILENT
                && listener(10,0,0,0).regulation()==NpcGaze.Regulation.STILL
                && listener(10,0,GRIEF,0).regulation().mask()>.9f
                && listener(30,1,TENSE,1).regulation()==listener(31,1,TENSE,0).regulation()
                && listener(41,1,TENSE,0).regulation()==NpcGaze.Regulation.STILL,
                "Ordinary, grieving or second-turn listener used the wrong clock");
        t.succeed();
    }

    private static NpcGaze quiet(int tick,int seed,int cues) {
        var p = new ResidentPose("CALM",0,200,1,"NONE",255,false,cues,0,36);
        return NpcGaze.sample(p,seed,tick,0);
    }

    @GameTest(template="hand_meadow",batch="motion160_breath")
    public static void handComesInBeforeTheShouldersDrop(GameTestHelper t) {
        var hold = quiet(51,1,TENSE);
        var mirror = quiet(52,0,TENSE);
        var release = quiet(68,1,TENSE);
        var helped = quiet(68,1,TENSE|WARM);
        t.assertTrue(hold.regulation().brace()>.95f && hold.motion().lift()>.5f
                && hold.motion().left()>1 && hold.motion().right()<.3f && hold.motion().fold()>.5f
                && mirror.motion().right()==hold.motion().left() && mirror.motion().turn()==-hold.motion().turn(),
                "The supporting arm did not follow the resident's leading side");
        t.assertTrue(release.regulation().settle()>.6f && release.motion().lift()<0
                && helped.regulation().settle()>release.regulation().settle() && helped.jaw()>release.jaw()
                && quiet(68,1,0).regulation()==NpcGaze.Regulation.STILL
                && quiet(97,1,TENSE).regulation()==NpcGaze.Regulation.STILL && hold.equals(quiet(51,1,TENSE)),
                "Breath did not settle or changed between render passes");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion160_alarm")
    public static void alarmStopsAWordAndUnfoldsTheArm(GameTestHelper t) {
        for (var before : new NpcGaze[]{listener(10,0,TENSE,0),quiet(51,1,TENSE)}) {
            for (int dt=0;dt<=4;dt++) {
                var p = new ResidentPose("FEAR",1,dt,1,"NOD",8,true,SCAN|TENSE,0,dt,51,before);
                var g = NpcGaze.sample(p,1,51+dt,0);
                t.assertTrue(g.voice()==NpcGaze.Voice.SILENT && (dt!=0 ||
                        g.regulation().equals(before.regulation()) && g.motion().equals(before.motion()))
                        && (dt<3 || g.regulation()==NpcGaze.Regulation.STILL) && (dt<4 || g.motion().fold()==0),
                        "Lost the outgoing shape or resumed an interrupted social action at "+dt);
            }
        }
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="motion160_memory")
    public static void strainAndSupportSurviveReloadWithoutInventingADialogue(GameTestHelper t) {
        var actor = (HandEntity)EntityType.VILLAGER.create(t.getLevel());
        var memory = new CompoundTag();
        long now = t.getLevel().getGameTime();
        memory.putInt("Strain",54);
        memory.putLong("Changed",now);
        memory.putLong("Together",now);
        memory.putString("GroupWorld",t.getLevel().dimension().location().toString());
        actor.getPersistentData().put("AstraLifeMap",memory);
        var copy = (HandEntity)EntityType.VILLAGER.create(t.getLevel());
        copy.load(actor.saveWithoutId(new CompoundTag()));
        var p = ResidentPose.read(copy);
        t.assertTrue(p.tense() && p.grateful() && !p.speaking() && !p.inConversation()
                && !p.scanning() && copy.getPersistentData().getCompound("AstraLifeMap").equals(memory),
                "Sampling changed the memory or invented a visit "+p);
        copy.setHealth(1);
        var danger = ResidentPose.read(copy);
        t.assertTrue(danger.scanning() && !danger.speaking() && !danger.grateful(),
                "A prior reassurance survived critical danger "+danger);
        t.succeed();
    }
}
