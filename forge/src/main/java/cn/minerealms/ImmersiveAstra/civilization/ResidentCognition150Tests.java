package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.storage.NpcDeliberation;
import java.util.HashSet;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class ResidentCognition150Tests {
    private static CompoundTag book(PathfinderMob mob) {
        return mob.getPersistentData().getCompound("AstraResidentLessons");
    }

    private static void practice(PathfinderMob mob,String task) {
        NpcDeliberation.outcome(mob,task,true,100);
        var memory=mob.getPersistentData().getCompound("AstraDeliberation");
        memory.getCompound("物流").putLong("When",mob.level().getGameTime()-620);
        memory.getCompound("PracticeByTask").getCompound(task).putLong("At",mob.level().getGameTime()-620);
    }

    private static void ordinaryChallenge(PathfinderMob mob,boolean success) {
        ResidentBehavior.social(mob).practiced("MAKE",success);
        book(mob).getCompound("Interests").getCompound("MAKE").putLong("At",mob.level().getGameTime()-620);
    }

    @GameTest(template="drift_empty",batch="resident150_cognition")
    public static void lifetimeAndSeparateSkillsAcrossSpecies(GameTestHelper t) {
        var level=t.getLevel();
        var seen=new HashSet<String>();
        long now=level.getGameTime();
        for (var entry:ForgeRegistries.ENTITY_TYPES.getEntries()) {
            var id=entry.getKey().location();
            var type=entry.getValue();
            if (!IA.MODID.equals(id.getNamespace()) || !DefaultAttributes.hasSupplier(type)
                    || !(type.create(level) instanceof PathfinderMob mob) || ResidentBehavior.social(mob)==null) continue;
            boolean volunteer=ResidentBehavior.volunteer(mob);
            ordinaryChallenge(mob,false);
            ordinaryChallenge(mob,false);
            ordinaryChallenge(mob,true);
            practice(mob,"HAUL");
            practice(mob,"HAUL");
            practice(mob,"DELIVER");
            var d=mob.getPersistentData().getCompound("AstraDeliberation");
            d.getCompound("物流").putLong("When",now-24001);
            t.assertTrue(NpcDeliberation.familiarity(mob,"SUPPLY")==0,"Single delivery completed a pair "+id);
            practice(mob,"DELIVER");
            d.getCompound("物流").putLong("When",now-24001);
            var copy=(PathfinderMob)type.create(level);
            copy.load(mob.saveWithoutId(new CompoundTag()));
            var social=ResidentBehavior.social(copy);
            var journal=book(copy);
            var chapters=journal.getCompound("Breakthroughs");
            var first=chapters.getCompound("MAKE");
            first.putLong("First",now-120L*24000);
            double aid=social.disposition("AID"),make=social.disposition("MAKE");
            journal.remove("Breakthroughs");
            t.assertTrue(social.disposition("MAKE")<make && social.disposition("AID")==aid,
                    "Milestone had no effect or changed aid "+id);
            journal.put("Breakthroughs",chapters);
            t.assertTrue(first.getInt("Recovered")==1 && social.biography().contains("第一次克服手艺难关")
                    && NpcDeliberation.familiarity(copy,"SUPPLY")>0 && NpcDeliberation.familiarity(copy,"POWER")==0
                    && NpcDeliberation.familiarity(copy,"联产备料")==0,"Lost memory or combined unrelated work "+id);
            NpcDeliberation.outcome(copy,"SUPPLY",false,60);
            t.assertTrue(NpcDeliberation.report(copy).contains("结合两种经验"),"Missing explanation "+id);
            practice(copy,"HAUL");
            practice(copy,"DELIVER");
            t.assertTrue(NpcDeliberation.familiarity(copy,"SUPPLY")==0,"Other jobs erased a counterexample "+id);
            NpcDeliberation.outcome(copy,"SUPPLY",true,60);
            t.assertTrue(NpcDeliberation.familiarity(copy,"SUPPLY")>0,"Own recovery did not reopen a possibility "+id);
            ordinaryChallenge(copy,false);
            ordinaryChallenge(copy,false);
            t.assertTrue(first.getBoolean("Reconsider") && first.getLong("First")==now-120L*24000
                    && social.biography().contains("换个办法") && copy.getTarget()==null
                    && volunteer==ResidentBehavior.volunteer(copy),"Lost first turning point or changed authority "+id);
            seen.add(id.getPath());
        }
        t.assertTrue(seen.size()>=33 && seen.contains("interstellar_banker"),"Profiles "+seen);
        com.mojang.logging.LogUtils.getLogger().info("RESIDENT150_COGNITION count={} milestones=true combined=true revoked=true",seen.size());
        t.succeed();
    }
}
