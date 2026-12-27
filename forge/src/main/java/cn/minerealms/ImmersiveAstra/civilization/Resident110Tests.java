package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class Resident110Tests {
    @GameTest(template="drift_empty",batch="resident110_emotions")
    public static void personalHistorySurvivesAcrossTheRoster(GameTestHelper t) {
        var level=t.getLevel();
        var seen=new HashSet<String>();
        var p=t.absolutePos(new BlockPos(4,3,4));
        for (var entry:ForgeRegistries.ENTITY_TYPES.getEntries()) {
            var id=entry.getKey().location();
            var type=entry.getValue();
            if (!IA.MODID.equals(id.getNamespace()) || !DefaultAttributes.hasSupplier(type)
                    || !(type.create(level) instanceof PathfinderMob mob)) continue;
            var mind=ResidentBehavior.social(mob);
            if (mind==null) continue;
            var peer=(PathfinderMob)type.create(level);
            var doctor=(PathfinderMob)type.create(level);
            mob.moveTo(p,0,0);
            peer.moveTo(p.east(2),90,0);
            doctor.moveTo(p.west(2),-90,0);
            var client=ResidentBehavior.social(peer);
            boolean eligible=ResidentBehavior.volunteer(mob);
            mind.airIncident(p,"运输");
            double fear=mind.emotionalCost("MOON");
            ResidentBehavior.social(doctor).helped(mind);
            t.assertTrue(fear>mind.emotionalCost("MOON") && mind.emotionalCost("供氧")==0
                    && mind.emotionalCost("救援")==0,"No reassurance or interference with emergency "+id);
            client.receipt(mind,true);
            client.receipt(mind,false);
            mind.mourn(doctor);
            var before=mind.biography();
            int cues=mind.socialCues();
            t.assertTrue((cues&58)==58 && before.contains("思念") && before.contains("自豪") && before.contains("内疚")
                    && before.contains("安全感"),"A new experience erased another feeling "+id+" "+before+" "+cues);
            var memory=mob.getPersistentData().getCompound("AstraFeelings").copy();
            for (int i=0;i<30;i++) mind.socialCues();
            t.assertTrue(memory.equals(mob.getPersistentData().getCompound("AstraFeelings")),"Read mutated feelings "+id);
            var restored=(PathfinderMob)type.create(level);
            restored.load(mob.saveWithoutId(new CompoundTag()));
            var next=ResidentBehavior.social(restored);
            t.assertTrue(next.biography().equals(before) && next.socialCues()==cues
                    && next.emotionalCost("MOON")==mind.emotionalCost("MOON")
                    && ResidentBehavior.volunteer(restored)==eligible && restored.getTarget()==null,
                    "Lost feelings or changed permissions "+id+" "+next.biography());
            client.receipt(next,true);
            t.assertTrue(!next.biography().contains("内疚") && next.biography().contains("思念"),
                    "Repayment erased an unrelated loss "+id);
            seen.add(id.getPath());
        }
        t.assertTrue(seen.size()>=33 && seen.containsAll(List.of("proxima_fungal_guard","interstellar_banker",
                "exchange_guard","venus_resident","europa_medusan","proxima_ant_queen")),"Missing profiles "+seen);
        com.mojang.logging.LogUtils.getLogger().info("RESIDENT110_EMOTIONS count={} reload=true authority=true",seen.size());
        t.succeed();
    }

    private static PathfinderMob actor(GameTestHelper t,String name) {
        var type=ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.fromNamespaceAndPath(IA.MODID,name));
        t.assertTrue(type!=null,"Missing "+name);
        return (PathfinderMob)type.create(t.getLevel());
    }

    @GameTest(template="drift_empty",batch="resident110_customs")
    public static void reassuranceDependsOnLocalPractice(GameTestHelper t) {
        var level=t.getLevel();
        var p=t.absolutePos(new BlockPos(4,3,4));
        var mars=actor(t,"ice_porter");
        var mercury=actor(t,"mercury_solar_clerk");
        var ant=actor(t,"proxima_ant_scout");
        var banker=actor(t,"interstellar_banker");
        for (var who:List.of(mars,mercury,ant,banker)) {
            who.moveTo(p,0,0);
            var mind=ResidentBehavior.social(who);
            mind.airIncident(p,"运输");
            mind.practiced("TRADE",false);
            t.assertFalse(mind.biography().contains("习俗  "),"Failed trade became reassurance");
            mind.practiced("TRADE",true);
            t.assertTrue(mind.biography().contains("习俗  ")==(who==mars),"Shared customs "+who+" "+mind.biography());
        }
        var clerk=ResidentBehavior.social(mercury);
        double before=clerk.emotionalCost("远行");
        clerk.practiced("REPAIR",true);
        t.assertTrue(clerk.biography().contains("整备机件") && clerk.emotionalCost("远行")<before,
                "Machine work did not lower anxiety");
        var nestMate=actor(t,"proxima_ant_grower");
        nestMate.moveTo(p.east(),0,0);
        for (var who:List.of(ant,nestMate)) who.restrictTo(p,8);
        var scout=ResidentBehavior.social(ant);
        ResidentBehavior.social(nestMate).receipt(scout,true);
        t.assertTrue(scout.biography().contains("协作交货"),"Colony cooperation not recognized");
        var money=ResidentBehavior.social(banker);
        money.life.exchangeAtPost(false);
        t.assertTrue(money.biography().contains("本摊办妥兑换") && !banker.getPersistentData()
                .getCompound("AstraResidentLessons").getCompound("Life").contains("MarketStop"),
                "Banker left a fixed post or forgot completed exchange");
        t.succeed();
    }
}
